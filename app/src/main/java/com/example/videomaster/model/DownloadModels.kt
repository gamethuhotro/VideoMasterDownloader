package com.example.videomaster.model

import java.util.UUID

data class VideoFormatOption(
    val formatId: String,
    val label: String,
    val resolution: String,
    val ext: String,
    val fileSizeApprox: String,
    val isBestAuto: Boolean = false
)

data class RequestHeaders(
    val referer: String = "",
    val userAgent: String = DEFAULT_USER_AGENT,
    val cookie: String = ""
) {
    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}

data class SniffedMediaItem(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val mediaType: String, // "HLS (m3u8)", "DASH (mpd)", "MP4/Direct"
    val headers: RequestHeaders,
    val timestamp: Long = System.currentTimeMillis()
)

enum class DownloadStatus {
    QUEUED,
    ANALYZING,
    DOWNLOADING,
    MERGING,
    COMPLETED,
    FAILED,
    CANCELED
}

data class DownloadTaskState(
    val taskId: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String = "Đang lấy thông tin video...",
    val formatSelector: String,
    val concurrentFragments: Int = 8,
    val headers: RequestHeaders = RequestHeaders(),
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progressPercent: Float = 0f,
    val speedText: String = "0.0 MB/s",
    val sizeText: String = "--",
    val etaText: String = "--",
    val outputPath: String? = null,
    val errorMessage: String? = null
)
