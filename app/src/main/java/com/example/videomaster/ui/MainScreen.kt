package com.example.videomaster.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videomaster.VideoMasterApp
import com.example.videomaster.model.DownloadStatus
import com.example.videomaster.model.DownloadTaskState
import com.example.videomaster.model.RequestHeaders
import com.example.videomaster.model.VideoFormatOption
import com.example.videomaster.service.VideoDownloadService
import com.example.videomaster.sniffer.WebSnifferScreen
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(sharedUrl: String? = null) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var refererInput by remember { mutableStateOf("") }
    var userAgentInput by remember { mutableStateOf(RequestHeaders.DEFAULT_USER_AGENT) }
    var cookieInput by remember { mutableStateOf("") }

    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank()) {
            urlInput = sharedUrl
            selectedTab = 0
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (selectedTab == 0) "VideoMaster Pro • Tải tốc độ cao" else "Trình duyệt bắt Link ẩn",
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Download, contentDescription = null) },
                    label = { Text("Trình tải Video") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Language, contentDescription = null) },
                    label = { Text("Web Sniffer") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> DownloaderTab(
                    urlInput = urlInput,
                    onUrlChange = { urlInput = it },
                    refererInput = refererInput,
                    onRefererChange = { refererInput = it },
                    userAgentInput = userAgentInput,
                    onUserAgentChange = { userAgentInput = it },
                    cookieInput = cookieInput,
                    onCookieChange = { cookieInput = it }
                )

                1 -> WebSnifferScreen(
                    initialUrl = urlInput.ifBlank { "https://" },
                    onSelectSniffedMedia = { sniffed ->
                        urlInput = sniffed.url
                        refererInput = sniffed.headers.referer
                        userAgentInput = sniffed.headers.userAgent
                        cookieInput = sniffed.headers.cookie
                        selectedTab = 0
                    }
                )
            }
        }
    }
}

@Composable
private fun DownloaderTab(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    refererInput: String,
    onRefererChange: (String) -> Unit,
    userAgentInput: String,
    onUserAgentChange: (String) -> Unit,
    cookieInput: String,
    onCookieChange: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val engineState by VideoMasterApp.engineState.collectAsState()
    val tasks by VideoDownloadService.tasks.collectAsState()

    var threadCountSlider by remember { mutableFloatStateOf(8f) }
    var showAdvancedHeaders by remember { mutableStateOf(false) }

    var isAnalyzing by remember { mutableStateOf(false) }
    var analyzeError by remember { mutableStateOf<String?>(null) }
    var detectedTitle by remember { mutableStateOf<String?>(null) }
    var availableFormats by remember {
        mutableStateOf(
            listOf(
                VideoFormatOption(
                    formatId = "bestvideo+bestaudio/best",
                    label = "Tự động chất lượng cao nhất (4K / 1080p)",
                    resolution = "MAX",
                    ext = "mp4",
                    fileSizeApprox = "Tự động ghép",
                    isBestAuto = true
                )
            )
        )
    }
    var selectedFormatId by remember { mutableStateOf("bestvideo+bestaudio/best") }

    fun currentHeaders() = RequestHeaders(
        referer = refererInput.trim(),
        userAgent = userAgentInput.trim().ifBlank { RequestHeaders.DEFAULT_USER_AGENT },
        cookie = cookieInput.trim()
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Trạng thái khởi tạo lõi yt-dlp + FFmpeg
        item {
            when (val state = engineState) {
                is VideoMasterApp.EngineInitState.Initializing -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Đang khởi tạo lõi yt-dlp & FFmpeg arm64...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                is VideoMasterApp.EngineInitState.Error -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(
                            text = "Lỗi lõi media: ${state.message}",
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                is VideoMasterApp.EngineInitState.Ready -> Unit
            }
        }

        // Ô nhập Link Video / m3u8 / mpd
        item {
            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    onUrlChange(it)
                    analyzeError = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Dán link Video, .m3u8, .mpd hoặc URL trang web") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = {
                        clipboard.getText()?.text?.let { onUrlChange(it.trim()) }
                    }) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Dán từ bộ nhớ tạm")
                    }
                }
            )
        }

        // Thanh trượt chỉnh số luồng tải song song (Concurrent Fragments)
        item {
            val threads = threadCountSlider.roundToInt()
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Số luồng tải song song (Multi-connection)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "$threads luồng",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = threadCountSlider,
                    onValueChange = { threadCountSlider = it },
                    valueRange = 1f..16f,
                    steps = 14
                )
            }
        }

        // Cấu hình Header nâng cao (Referer, User-Agent, Cookie)
        item {
            Column {
                TextButton(onClick = { showAdvancedHeaders = !showAdvancedHeaders }) {
                    Icon(
                        if (showAdvancedHeaders) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Tùy chỉnh Header (Referer, User-Agent, Cookie)")
                }

                AnimatedVisibility(visible = showAdvancedHeaders) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = refererInput,
                            onValueChange = onRefererChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Referer (VD: https://example.com/)") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = userAgentInput,
                            onValueChange = onUserAgentChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("User-Agent") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = cookieInput,
                            onValueChange = onCookieChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Cookie (nếu video yêu cầu đăng nhập/session)") },
                            maxLines = 3
                        )
                    }
                }
            }
        }

        // Nút Phân tích chất lượng & Nút Tải ngay
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = urlInput.isNotBlank() && !isAnalyzing && engineState is VideoMasterApp.EngineInitState.Ready,
                    onClick = {
                        isAnalyzing = true
                        analyzeError = null
                        scope.launch {
                            val result = VideoDownloadService.fetchAvailableFormats(
                                url = urlInput.trim(),
                                headers = currentHeaders()
                            )
                            isAnalyzing = false
                            result.onSuccess { (title, formats) ->
                                detectedTitle = title
                                availableFormats = formats
                                selectedFormatId = formats.first().formatId
                            }.onFailure { err ->
                                analyzeError = err.message ?: "Không phân tích được danh sách định dạng"
                            }
                        }
                    }
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Quét độ phân giải")
                }

                Button(
                    modifier = Modifier.weight(1f),
                    enabled = urlInput.isNotBlank() && engineState is VideoMasterApp.EngineInitState.Ready,
                    onClick = {
                        val task = DownloadTaskState(
                            url = urlInput.trim(),
                            title = detectedTitle ?: "Đang lấy tên video...",
                            formatSelector = selectedFormatId,
                            concurrentFragments = threadCountSlider.roundToInt(),
                            headers = currentHeaders()
                        )
                        VideoDownloadService.enqueueDownload(context, task)
                    }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Tải ngay")
                }
            }
        }

        // Hiển thị danh sách độ phân giải quét được
        item {
            analyzeError?.let {
                Text(
                    text = "Lưu ý quét định dạng: $it (Bạn vẫn có thể bấm 'Tải ngay' để tải trực tiếp luồng gốc)",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            detectedTitle?.let {
                Text(
                    text = "Video: $it",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                availableFormats.forEach { option ->
                    FilterChip(
                        selected = selectedFormatId == option.formatId,
                        onClick = { selectedFormatId = option.formatId },
                        label = {
                            Text("${option.label} • ${option.fileSizeApprox}")
                        }
                    )
                }
            }
        }

        // Danh sách tiến trình tải
        if (tasks.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Danh sách tải xuống (${tasks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(tasks, key = { it.taskId }) { task ->
                DownloadTaskCard(
                    task = task,
                    onCancel = { VideoDownloadService.cancelDownload(context, task.taskId) },
                    onRetry = {
                        VideoDownloadService.enqueueDownload(
                            context,
                            task.copy(
                                status = DownloadStatus.QUEUED,
                                progressPercent = 0f,
                                errorMessage = null
                            )
                        )
                    }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskState,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(6.dp))

            when (task.status) {
                DownloadStatus.QUEUED, DownloadStatus.ANALYZING -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("Đang phân tích luồng dữ liệu...", style = MaterialTheme.typography.bodySmall)
                }

                DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> {
                    LinearProgressIndicator(
                        progress = { task.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (task.status == DownloadStatus.MERGING)
                                "Đang ghép luồng FFmpeg..."
                            else
                                "${String.format("%.1f", task.progressPercent)}% • ${task.sizeText}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "${task.speedText} • ETA ${task.etaText}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                DownloadStatus.COMPLETED -> {
                    Text(
                        text = "Hoàn tất • Đã lưu vào: ${task.outputPath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                DownloadStatus.FAILED -> {
                    Text(
                        text = "Thất bại: ${task.errorMessage ?: "Lỗi mạng/link hết hạn"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                DownloadStatus.CANCELED -> {
                    Text(
                        text = "Đã hủy tác vụ tải.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (task.status == DownloadStatus.DOWNLOADING ||
                    task.status == DownloadStatus.ANALYZING ||
                    task.status == DownloadStatus.MERGING
                ) {
                    TextButton(onClick = onCancel) {
                        Icon(Icons.Default.Cancel, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Hủy")
                    }
                }

                if (task.status == DownloadStatus.FAILED || task.status == DownloadStatus.CANCELED) {
                    TextButton(onClick = onRetry) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Thử lại")
                    }
                }
            }
        }
    }
}
