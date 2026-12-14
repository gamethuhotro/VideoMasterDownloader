package com.example.videomaster.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.videomaster.MainActivity
import com.example.videomaster.model.DownloadStatus
import com.example.videomaster.model.DownloadTaskState
import com.example.videomaster.model.RequestHeaders
import com.example.videomaster.model.VideoFormatOption
import com.example.videomaster.util.StorageHelper
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

class VideoDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VideoMaster::DownloadWakeLock")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_DOWNLOAD -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return START_NOT_STICKY
                val task = _tasks.value.find { it.taskId == taskId } ?: return START_NOT_STICKY

                promoteToForeground(buildNotification("Đang chuẩn bị tải...", task.url, 0))
                acquireWakeLock()
                launchDownloadJob(task)
            }

            ACTION_CANCEL_DOWNLOAD -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return START_NOT_STICKY
                cancelTask(taskId)
            }
        }
        return START_NOT_STICKY
    }

    private fun launchDownloadJob(initialTask: DownloadTaskState) {
        val job = serviceScope.launch {
            val taskId = initialTask.taskId
            val cleanUrl = sanitizeVideoUrl(initialTask.url)
            val workDir = File(StorageHelper.getTempWorkDir(applicationContext), taskId).apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }

            try {
                updateTask(taskId) {
                    it.copy(
                        url = cleanUrl,
                        status = DownloadStatus.ANALYZING,
                        errorMessage = null,
                        progressPercent = 0f
                    )
                }

                val resolvedTitle = runCatching {
                    val infoReq = YoutubeDLRequest(cleanUrl).apply {
                        applyCommonOptions(this, cleanUrl, initialTask.headers)
                    }
                    YoutubeDL.getInstance().getInfo(infoReq).title
                }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "Video_${System.currentTimeMillis()}"

                updateTask(taskId) {
                    it.copy(
                        title = resolvedTitle,
                        status = DownloadStatus.DOWNLOADING
                    )
                }

                val request = YoutubeDLRequest(cleanUrl).apply {
                    addOption("-o", "${workDir.absolutePath}/%(title).100s [%(id)s].%(ext)s")
                    addOption("--restrict-filenames")
                    addOption("-f", initialTask.formatSelector)
                    addOption("--merge-output-format", "mp4")

                    val threads = initialTask.concurrentFragments.coerceIn(1, 32)
                    addOption("--concurrent-fragments", threads)
                    addOption("-N", threads)
                    addOption("--buffer-size", "64K")
                    addOption("--http-chunk-size", "10M")
                    addOption("--retries", "10")
                    addOption("--fragment-retries", "10")
                    addOption("--file-access-retries", "5")
                    addOption("--newline")

                    applyCommonOptions(this, cleanUrl, initialTask.headers)
                }

                YoutubeDL.getInstance().execute(request, taskId) { progress, _, line ->
                    val parsed = parseYtDlpLine(line)
                    val pct = if (progress >= 0f) progress else (parsed.percent ?: 0f)
                    val isMerging = line.contains("[Merger]") || line.contains("[Fixup")

                    updateTask(taskId) { current ->
                        current.copy(
                            status = if (isMerging) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING,
                            progressPercent = pct.coerceIn(0f, 100f),
                            speedText = parsed.speed ?: current.speedText,
                            sizeText = parsed.totalSize ?: current.sizeText,
                            etaText = parsed.eta ?: current.etaText
                        )
                    }

                    updateNotification(
                        title = if (isMerging) "Đang ghép Video + Audio..." else resolvedTitle,
                        content = "${pct.toInt()}% • ${parsed.speed ?: ""} • ${parsed.totalSize ?: ""}",
                        progress = pct.toInt()
                    )
                }

                val outputFile = workDir.listFiles()
                    ?.filter { it.isFile && it.length() > 0L }
                    ?.maxByOrNull { it.length() }
                    ?: throw IllegalStateException("Không tìm thấy file đầu ra sau khi tải.")

                val savedLocation = StorageHelper.exportToPublicMovies(applicationContext, outputFile)
                workDir.deleteRecursively()

                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.COMPLETED,
                        progressPercent = 100f,
                        speedText = "Hoàn tất",
                        outputPath = savedLocation
                    )
                }

                updateNotification(
                    title = "Tải hoàn tất: $resolvedTitle",
                    content = "Đã lưu tại $savedLocation",
                    progress = 100,
                    ongoing = false
                )
            } catch (e: Exception) {
                workDir.deleteRecursively()
                val currentStatus = _tasks.value.find { it.taskId == taskId }?.status
                if (currentStatus != DownloadStatus.CANCELED) {
                    Log.e("VideoDownloadService", "Lỗi tải task $taskId", e)
                    updateTask(taskId) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            errorMessage = e.message ?: "Lỗi không xác định khi tải video"
                        )
                    }
                    updateNotification(
                        title = "Tải thất bại",
                        content = e.message ?: "Kiểm tra lại link hoặc Header",
                        progress = 0,
                        ongoing = false
                    )
                }
            } finally {
                activeJobs.remove(taskId)
                checkStopForegroundIfIdle()
            }
        }

        activeJobs[initialTask.taskId] = job
    }

    private fun cancelTask(taskId: String) {
        YoutubeDL.getInstance().destroyProcessById(taskId)
        activeJobs[taskId]?.cancel()
        activeJobs.remove(taskId)
        updateTask(taskId) {
            it.copy(
                status = DownloadStatus.CANCELED,
                speedText = "Đã hủy"
            )
        }
        checkStopForegroundIfIdle()
    }

    private fun checkStopForegroundIfIdle() {
        if (activeJobs.isEmpty()) {
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(
        title: String,
        content: String,
        progress: Int,
        ongoing: Boolean = true
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(title, content, progress, ongoing))
    }

    private fun buildNotification(
        title: String,
        content: String,
        progress: Int,
        ongoing: Boolean = true
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0 && ongoing)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tiến trình tải Video",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Hiển thị tốc độ và tiến trình tải video chạy nền"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class ParsedProgress(
        val percent: Float? = null,
        val totalSize: String? = null,
        val speed: String? = null,
        val eta: String? = null
    )

    private fun parseYtDlpLine(line: String): ParsedProgress {
        val matcher = PROGRESS_PATTERN.matcher(line)
        return if (matcher.find()) {
            ParsedProgress(
                percent = matcher.group(1)?.toFloatOrNull(),
                totalSize = matcher.group(2),
                speed = matcher.group(3),
                eta = matcher.group(4)
            )
        } else {
            ParsedProgress()
        }
    }

    companion object {
        private const val CHANNEL_ID = "video_download_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START_DOWNLOAD = "com.example.videomaster.ACTION_START_DOWNLOAD"
        private const val ACTION_CANCEL_DOWNLOAD = "com.example.videomaster.ACTION_CANCEL_DOWNLOAD"
        private const val EXTRA_TASK_ID = "extra_task_id"

        private val PROGRESS_PATTERN = Pattern.compile(
            "\\[download\\]\\s+(\\d+(?:\\.\\d+)?)%\\s+of\\s+~?(\\S+)\\s+at\\s+(\\S+)\\s+ETA\\s+(\\S+)"
        )

        private val _tasks = MutableStateFlow<List<DownloadTaskState>>(emptyList())
        val tasks: StateFlow<List<DownloadTaskState>> = _tasks

        fun sanitizeVideoUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            return if (trimmed.contains("youtu.be/", ignoreCase = true)) {
                trimmed.substringBefore("?")
            } else {
                trimmed
            }
        }

        private fun updateTask(taskId: String, transform: (DownloadTaskState) -> DownloadTaskState) {
            _tasks.update { list ->
                list.map { if (it.taskId == taskId) transform(it) else it }
            }
        }

        private fun applyCommonOptions(
            request: YoutubeDLRequest,
            url: String,
            headers: RequestHeaders
        ) {
            request.addOption("--no-check-certificates")
            request.addOption("--no-playlist")

            val isYouTube = url.contains("youtube.com", ignoreCase = true) ||
                url.contains("youtu.be", ignoreCase = true)
            if (isYouTube) {
                request.addOption(
                    "--extractor-args",
                    "youtube:player_client=android_vr,web,mweb"
                )
            }

            if (headers.userAgent.isNotBlank()) {
                request.addOption("--user-agent", headers.userAgent.trim())
            }
            if (headers.referer.isNotBlank()) {
                request.addOption("--referer", headers.referer.trim())
            }
            if (headers.cookie.isNotBlank()) {
                request.addOption("--add-header", "Cookie:${headers.cookie.trim()}")
            }
        }

        suspend fun updateEngine(context: Context): Result<String> = withContext(Dispatchers.IO) {
            runCatching {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    context.applicationContext,
                    YoutubeDL.UpdateChannel.STABLE
                )
                val version = YoutubeDL.getInstance().version(context.applicationContext) ?: "mới nhất"
                when (status) {
                    YoutubeDL.UpdateStatus.DONE -> "Đã cập nhật yt-dlp thành công (phiên bản $version)"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp đã ở phiên bản mới nhất ($version)"
                    else -> "Trạng thái cập nhật: $status ($version)"
                }
            }
        }

        suspend fun fetchAvailableFormats(
            rawUrl: String,
            headers: RequestHeaders
        ): Result<Pair<String, List<VideoFormatOption>>> = withContext(Dispatchers.IO) {
            runCatching {
                val cleanUrl = sanitizeVideoUrl(rawUrl)
                val request = YoutubeDLRequest(cleanUrl).apply {
                    applyCommonOptions(this, cleanUrl, headers)
                }
                val info = YoutubeDL.getInstance().getInfo(request)
                val title = info.title ?: "Video"

                val options = mutableListOf(
                    VideoFormatOption(
                        formatId = "bestvideo+bestaudio/best",
                        label = "Tự động chất lượng cao nhất (4K / 1080p)",
                        resolution = "MAX",
                        ext = "mp4",
                        fileSizeApprox = "Tự động ghép",
                        isBestAuto = true
                    )
                )

                val allFormats = info.formats.orEmpty()
                val heightList: List<Int> = allFormats
                    .mapNotNull { fmt -> fmt.height?.toInt() }
                    .filter { h -> h > 0 }
                    .distinct()
                    .sortedDescending()

                for (height in heightList) {
                    val formatsAtHeight = allFormats.filter { fmt -> fmt.height?.toInt() == height }
                    val bestAtHeight = formatsAtHeight.maxByOrNull { fmt ->
                        fmt.tbr?.toDouble() ?: 0.0
                    }
                    val exactSize: Long = bestAtHeight?.fileSize?.toLong() ?: 0L
                    val approxSize: Long = bestAtHeight?.fileSizeApproximate?.toLong() ?: 0L
                    val sizeBytes: Long = if (exactSize > 0L) exactSize else approxSize
                    val sizeStr = if (sizeBytes > 0L) {
                        String.format("%.1f MB", sizeBytes.toDouble() / (1024.0 * 1024.0))
                    } else {
                        "~MB"
                    }

                    options.add(
                        VideoFormatOption(
                            formatId = "bestvideo[height<=$height]+bestaudio/best[height<=$height]",
                            label = "${height}p (${bestAtHeight?.ext ?: "mp4"})",
                            resolution = "${height}p",
                            ext = "mp4",
                            fileSizeApprox = sizeStr
                        )
                    )
                }

                Pair(title, options)
            }
        }

        fun enqueueDownload(context: Context, task: DownloadTaskState) {
            val sanitizedTask = task.copy(url = sanitizeVideoUrl(task.url))
            _tasks.update { list ->
                val filtered = list.filterNot { it.taskId == sanitizedTask.taskId }
                listOf(sanitizedTask) + filtered
            }
            val intent = Intent(context, VideoDownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_TASK_ID, sanitizedTask.taskId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelDownload(context: Context, taskId: String) {
            val intent = Intent(context, VideoDownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
                putExtra(EXTRA_TASK_ID, taskId)
            }
            context.startService(intent)
        }
    }
}
