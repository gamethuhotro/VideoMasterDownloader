package com.example.videomaster.util

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream

object StorageHelper {

    private const val APP_FOLDER = "VideoMaster"

    /**
     * Thư mục tạm trong bộ nhớ riêng của app để yt-dlp và FFmpeg tải phân đoạn + ghép file tốc độ cao
     * mà không gặp rào cản quyền POSIX trên Android 10-15.
     */
    fun getTempWorkDir(context: Context): File {
        val dir = File(context.cacheDir, "ytdl_work")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Xuất file đã ghép hoàn chỉnh sang thư mục công cộng Movies/VideoMaster (tương thích Scoped Storage Android 10-15).
     */
    fun exportToPublicMovies(context: Context, sourceFile: File): String {
        val safeName = sanitizeFileName(sourceFile.name)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Video.Media.MIME_TYPE, detectMimeType(safeName))
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/$APP_FOLDER"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }

            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: throw IllegalStateException("Không thể tạo mục MediaStore cho $safeName")

            resolver.openOutputStream(uri)?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output, bufferSize = 256 * 1024)
                }
            } ?: throw IllegalStateException("Không thể mở luồng ghi MediaStore")

            contentValues.clear()
            contentValues.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, contentValues, null, null)

            sourceFile.delete()
            return "Movies/$APP_FOLDER/$safeName"
        } else {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                APP_FOLDER
            )
            if (!publicDir.exists()) publicDir.mkdirs()
            val destFile = File(publicDir, safeName)
            sourceFile.copyTo(destFile, overwrite = true)
            sourceFile.delete()

            MediaScannerConnection.scanFile(
                context,
                arrayOf(destFile.absolutePath),
                arrayOf(detectMimeType(safeName)),
                null
            )
            return destFile.absolutePath
        }
    }

    private fun detectMimeType(fileName: String): String {
        return when {
            fileName.endsWith(".mkv", ignoreCase = true) -> "video/x-matroska"
            fileName.endsWith(".webm", ignoreCase = true) -> "video/webm"
            else -> "video/mp4"
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\/:*?"<>|]"), "_").take(140)
    }
}
