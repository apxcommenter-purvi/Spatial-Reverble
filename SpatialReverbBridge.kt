package dev.spatialreverb.app.audio

import android.util.Base64
import android.webkit.JavascriptInterface
import java.io.File
import java.io.FileOutputStream

class SpatialReverbBridge(
    private val cacheDir: File,
    private val onFileDecodedCb: (name: String, durationSec: Double, sampleRate: Int) -> Unit,
    private val onProgressCb: (phase: String, progress: Float) -> Unit,
    private val onRenderCompleteCb: (durationSec: Double, wavByteSize: Long) -> Unit,
    private val onWavReadyCb: (tempWavFile: File) -> Unit,
    private val onPlaybackEndedCb: () -> Unit,
    private val onErrorCb: (message: String) -> Unit
) {
    private var wavOutFile: File? = null
    private var wavOutStream: FileOutputStream? = null

    @JavascriptInterface
    fun onFileDecoded(name: String, durationSec: Double, sampleRate: Int) {
        onFileDecodedCb(name, durationSec, sampleRate)
    }

    @JavascriptInterface
    fun onProgress(phase: String, progress: Double) {
        onProgressCb(phase, progress.toFloat().coerceIn(0f, 1f))
    }

    @JavascriptInterface
    fun onRenderComplete(durationSec: Double, wavByteSize: Long) {
        onRenderCompleteCb(durationSec, wavByteSize)
    }

    @JavascriptInterface
    fun onWavExportStart() {
        runCatching { wavOutStream?.close() }
        val file = File(cacheDir, "spatial_reverb_export.wav")
        if (file.exists()) file.delete()
        wavOutFile = file
        wavOutStream = FileOutputStream(file)
    }

    @JavascriptInterface
    fun onWavExportChunk(base64Chunk: String) {
        wavOutStream?.write(Base64.decode(base64Chunk, Base64.DEFAULT))
    }

    @JavascriptInterface
    fun onWavExportComplete() {
        runCatching {
            wavOutStream?.flush()
            wavOutStream?.close()
            wavOutStream = null
            wavOutFile?.let(onWavReadyCb)
        }.onFailure {
            onErrorCb(it.message ?: "Failed saving WAV file")
        }
    }

    @JavascriptInterface
    fun onPlaybackEnded() {
        onPlaybackEndedCb()
    }

    @JavascriptInterface
    fun onError(message: String) {
        onErrorCb(message)
    }
}
