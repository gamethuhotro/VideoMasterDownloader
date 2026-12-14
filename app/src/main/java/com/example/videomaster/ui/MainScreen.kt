package com.example.videomaster.ui

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by VideoDownloadService.tasks.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var threadCount by remember { mutableFloatStateOf(8f) }

    var showHeaders by remember { mutableStateOf(false) }
    var refererInput by remember { mutableStateOf("") }
    var userAgentInput by remember { mutableStateOf("") }
    var cookieInput by remember { mutableStateOf("") }

    var isScanning by remember { mutableStateOf(false) }
    var isUpdatingEngine by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scannedTitle by remember { mutableStateOf<String?>(null) }
    var availableFormats by remember { mutableStateOf<List<VideoFormatOption>>(emptyList()) }
    var selectedFormatId by remember { mutableStateOf("bestvideo+bestaudio/best") }

    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank()) {
            urlInput = sharedUrl.trim()
            selectedTab = 0
            availableFormats = emptyList()
            scannedTitle = null
            scanError = null
        }
    }

    Scaffold(
        topBar = {
            if (selectedTab == 0) {
                TopAppBar(
                    title = {
                        Text(
                            text = "VideoMaster Pro • Tải tốc độ cao",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        TextButton(
                            enabled = !isUpdatingEngine,
                            onClick = {
                                isUpdatingEngine = true
                                scope.launch {
                                    val result = VideoDownloadService.updateEngine(context)
                                    isUpdatingEngine = false
                                    val msg = result.getOrElse {
                                        "Lỗi cập nhật yt-dlp: ${it.message}"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        ) {
                            if (isUpdatingEngine) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Đang cập nhật...")
                            } else {
                                Icon(
                                    imageVector = Icons.Default.SystemUpdate,
                                    contentDescription = "Cập nhật yt-dlp",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Cập nhật yt-dlp")
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Download, contentDescription = "Trình tải") },
                    label = { Text("Trình tải Video") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Language, contentDescription = "Bắt link web") },
                    label = { Text("Web Sniffer") }
                )
            }
        }
    ) { innerPadding ->
        if (selectedTab == 1) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                WebSnifferScreen(
                    onSelectSniffedMedia = { capturedUrl: String, referer: String, userAgent: String, cookie: String ->
                        urlInput = capturedUrl
                        refererInput = referer
                        userAgentInput = userAgent
                        cookieInput = cookie
                        showHeaders = true
                        availableFormats = emptyList()
                        scannedTitle = null
                        selectedFormatId = "bestvideo+bestaudio/best"
                        selectedTab = 0
                    }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            scanError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("Dán link Video, .m3u8, .mpd hoặc URL trang web") },
                        trailingIcon = {
                            Row {
                                if (urlInput.isNotEmpty()) {
                                    IconButton(onClick = {
                                        urlInput = ""
                                        availableFormats = emptyList()
                                        scannedTitle = null
                                        scanError = null
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Xóa")
                                    }
                                }
                                IconButton(onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                    if (!text.isNullOrBlank()) {
                                        urlInput = text.trim()
                                    }
                                }) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Dán")
                                }
                            }
                        }
                    )
                }

                item {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Số luồng tải song song (Multi-connection)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${threadCount.roundToInt()} luồng",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = threadCount,
                            onValueChange = { threadCount = it },
                            valueRange = 1f..16f,
                            steps = 14
                        )
                    }
                }

                item {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showHeaders = !showHeaders }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (showHeaders) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Tùy chỉnh Header (Referer, User-Agent, Cookie)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        AnimatedVisibility(visible = showHeaders) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = refererInput,
                                    onValueChange = { refererInput = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Referer (tùy chọn)") }
                                )
                                OutlinedTextField(
                                    value = userAgentInput,
                                    onValueChange = { userAgentInput = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("User-Agent (tùy chọn)") }
                                )
                                OutlinedTextField(
                                    value = cookieInput,
                                    onValueChange = { cookieInput = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Cookie (tùy chọn)") }
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val target = urlInput.trim()
                                if (target.isEmpty()) {
                                    Toast.makeText(context, "Vui lòng nhập link video", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                isScanning = true
                                scanError = null
                                availableFormats = emptyList()
                                val headers = RequestHeaders(
                                    referer = refererInput,
                                    userAgent = userAgentInput,
                                    cookie = cookieInput
                                )
                                scope.launch {
                                    val result = VideoDownloadService.fetchAvailableFormats(target, headers)
                                    isScanning = false
                                    result.onSuccess { (title, formats) ->
                                        scannedTitle = title
                                        availableFormats = formats
                                        selectedFormatId = formats.firstOrNull()?.formatId ?: "bestvideo+bestaudio/best"
                                    }.onFailure { err ->
                                        scanError = err.message ?: "Không quét được định dạng"
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isScanning
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Đang quét...")
                            } else {
                                Icon(Icons.Default.Search, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Quét độ phân giải")
                            }
                        }

                        Button(
                            onClick = {
                                val target = urlInput.trim()
                                if (target.isEmpty()) {
                                    Toast.makeText(context, "Vui lòng nhập link video", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val task = DownloadTaskState(
                                    url = target,
                                    title = scannedTitle ?: target,
                                    formatSelector = selectedFormatId,
                                    concurrentFragments = threadCount.roundToInt(),
                                    headers = RequestHeaders(
                                        referer = refererInput,
                                        userAgent = userAgentInput,
                                        cookie = cookieInput
                                    )
                                )
                                VideoDownloadService.enqueueDownload(context, task)
                                Toast.makeText(context, "Đã thêm vào hàng đợi tải nền", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Tải ngay")
                        }
                    }
                }

                scanError?.let { err ->
                    item {
                        Text(
                            text = "Lưu ý quét định dạng: $err\n(Bạn vẫn có thể bấm 'Tải ngay' để tải trực tiếp luồng gốc)",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (availableFormats.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.HighQuality, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = scannedTitle ?: "Chọn chất lượng video",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                availableFormats.forEach { option ->
                                    FilterChip(
                                        selected = selectedFormatId == option.formatId,
                                        onClick = { selectedFormatId = option.formatId },
                                        label = {
                                            Text("${option.label} • ${option.fileSizeApprox}")
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }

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
                            onCancel = { VideoDownloadService.cancelDownload(context, task.taskId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskState,
    onCancel: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (task.status == DownloadStatus.DOWNLOADING ||
                    task.status == DownloadStatus.ANALYZING ||
                    task.status == DownloadStatus.MERGING
                ) {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Close, contentDescription = "Hủy tải")
                    }
                }
            }

            LinearProgressIndicator(
                progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val statusLabel = when (task.status) {
                    DownloadStatus.QUEUED -> "Đang chờ..."
                    DownloadStatus.ANALYZING -> "Đang phân tích luồng..."
                    DownloadStatus.DOWNLOADING -> "Đang tải (${task.progressPercent.toInt()}%)"
                    DownloadStatus.MERGING -> "FFmpeg đang ghép hình + tiếng..."
                    DownloadStatus.COMPLETED -> "Hoàn tất"
                    DownloadStatus.FAILED -> "Thất bại"
                    DownloadStatus.CANCELED -> "Đã hủy"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == DownloadStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${task.speedText} • ${task.sizeText} • ETA ${task.etaText}",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            task.outputPath?.let { path ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Đã lưu: $path",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            task.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
