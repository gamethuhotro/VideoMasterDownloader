package com.example.videomaster

import android.app.Application
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class VideoMasterApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        initMediaEngines()
    }

    private fun initMediaEngines() {
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@VideoMasterApp)
                FFmpeg.getInstance().init(this@VideoMasterApp)
                _engineState.value = EngineInitState.Ready
            } catch (e: Exception) {
                Log.e("VideoMasterApp", "Lỗi khởi tạo YoutubeDL/FFmpeg", e)
                _engineState.value = EngineInitState.Error(e.message ?: "Lỗi khởi tạo lõi xử lý")
            }
        }
    }

    sealed interface EngineInitState {
        data object Initializing : EngineInitState
        data object Ready : EngineInitState
        data class Error(val message: String) : EngineInitState
    }

    companion object {
        private val _engineState = MutableStateFlow<EngineInitState>(EngineInitState.Initializing)
        val engineState: StateFlow<EngineInitState> = _engineState
    }
}
