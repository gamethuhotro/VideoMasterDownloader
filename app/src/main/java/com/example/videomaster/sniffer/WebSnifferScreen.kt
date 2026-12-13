package com.example.videomaster.sniffer

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.videomaster.model.RequestHeaders
import com.example.videomaster.model.SniffedMediaItem

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebSnifferScreen(
    initialUrl: String = "https://",
    onSelectSniffedMedia: (SniffedMediaItem) -> Unit
) {
    var addressInput by remember { mutableStateOf(initialUrl) }
    var currentPageUrl by remember { mutableStateOf("") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showDetectedSheet by remember { mutableStateOf(false) }

    val detectedStreams = remember { mutableStateListOf<SniffedMediaItem>() }
    val seenUrls = remember { mutableSetOf<String>() }
    val focusManager = LocalFocusManager.current

    fun loadUrlFromBar() {
        focusManager.clearFocus()
        val trimmed = addressInput.trim()
        if (trimmed.isEmpty()) return
        val formatted = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        addressInput = formatted
        webViewRef?.loadUrl(formatted)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Thanh địa chỉ + Nút danh sách luồng bắt được
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
            }

            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Nhập URL trang web chứa video...") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { loadUrlFromBar() }),
                trailingIcon = {
                    IconButton(onClick = { loadUrlFromBar() }) {
                        Icon(Icons.Default.Search, contentDescription = "Đi tới")
                    }
                }
            )

            IconButton(onClick = { webViewRef?.reload() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Tải lại")
            }

            BadgedBox(
                badge = {
                    if (detectedStreams.isNotEmpty()) {
                        Badge { Text("${detectedStreams.size}") }
                    }
                }
            ) {
                IconButton(onClick = { showDetectedSheet = true }) {
                    Icon(Icons.Default.Download, contentDescription = "Link đã bắt")
                }
            }
        }

        if (pageProgress in 1..99) {
            LinearProgressIndicator(
                progress = { pageProgress / 100f },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // WebView Sniffer lắng nghe toàn bộ network request của trình phát nhúng
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        userAgentString = RequestHeaders.DEFAULT_USER_AGENT
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            pageProgress = newProgress
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            if (!url.isNullOrBlank()) {
                                currentPageUrl = url
                                addressInput = url
                            }
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString() ?: return null
                            val mediaType = classifyMediaUrl(reqUrl)

                            if (mediaType != null && seenUrls.add(reqUrl)) {
                                val reqHeaders = request.requestHeaders ?: emptyMap()
                                val referer = reqHeaders["Referer"]
                                    ?: reqHeaders["referer"]
                                    ?: currentPageUrl
                                val userAgent = reqHeaders["User-Agent"]
                                    ?: reqHeaders["user-agent"]
                                    ?: RequestHeaders.DEFAULT_USER_AGENT
                                val cookie = runCatching {
                                    CookieManager.getInstance().getCookie(reqUrl)
                                        ?: CookieManager.getInstance().getCookie(currentPageUrl)
                                }.getOrNull().orEmpty()

                                val item = SniffedMediaItem(
                                    url = reqUrl,
                                    mediaType = mediaType,
                                    headers = RequestHeaders(
                                        referer = referer,
                                        userAgent = userAgent,
                                        cookie = cookie
                                    )
                                )

                                post {
                                    detectedStreams.add(0, item)
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }
                    }

                    webViewRef = this
                    if (initialUrl.length > 8) {
                        loadUrl(initialUrl)
                    }
                }
            }
        )
    }

    if (showDetectedSheet) {
        ModalBottomSheet(onDismissRequest = { showDetectedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Luồng Video phát hiện (${detectedStreams.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (detectedStreams.isNotEmpty()) {
                        AssistChip(
                            onClick = {
                                detectedStreams.clear()
                                seenUrls.clear()
                            },
                            label = { Text("Xóa danh sách") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (detectedStreams.isEmpty()) {
                    Text(
                        text = "Chưa bắt được luồng .m3u8 / .mpd / .mp4 nào. Hãy bấm nút Play trên trình phát video của trang web.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(360.dp)
                    ) {
                        items(detectedStreams, key = { it.id }) { item ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.mediaType,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Button(
                                            onClick = {
                                                showDetectedSheet = false
                                                onSelectSniffedMedia(item)
                                            }
                                        ) {
                                            Icon(Icons.Default.Download, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Chuyển sang tải")
                                        }
                                    }
                                    Text(
                                        text = item.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun classifyMediaUrl(url: String): String? {
    val cleanPath = url.substringBefore('?').lowercase()
    return when {
        cleanPath.endsWith(".m3u8") || url.contains(".m3u8?", ignoreCase = true) -> "HLS (.m3u8)"
        cleanPath.endsWith(".mpd") || url.contains(".mpd?", ignoreCase = true) -> "DASH (.mpd)"
        cleanPath.endsWith(".mp4") || url.contains(".mp4?", ignoreCase = true) -> "MP4 Direct"
        cleanPath.endsWith(".mkv") -> "MKV Direct"
        cleanPath.endsWith(".webm") -> "WebM Direct"
        // Loại bỏ các phân đoạn nhỏ lẻ (.ts / .m4s) để chỉ lấy file manifest tổng
        else -> null
    }
}
