package dev.spatialreverb.app

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.webkit.WebViewAssetLoader
import dev.spatialreverb.app.audio.SpatialReverbBridge
import dev.spatialreverb.app.ui.SpatialReverbScreen
import dev.spatialreverb.app.ui.theme.SpatialReverbTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpatialReverbTheme {
                SpatialReverbApp()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SpatialReverbApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var progressPhase by remember { mutableStateOf("") }
    var progressValue by remember { mutableFloatStateOf(0f) }
    var isReady by remember { mutableStateOf(false) }
    var outputSizeBytes by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false

            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
                .build()

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)
            }
        }
    }

    val saveWavLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/wav")
    ) { targetUri: Uri? ->
        val srcFile = pendingSaveFile ?: return@rememberLauncherForActivityResult
        if (targetUri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    srcFile.inputStream().use { it.copyTo(out) }
                }
            }.onSuccess {
                withContext(Dispatchers.Main) { statusMessage = "Saved WAV file." }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { statusMessage = err.message ?: "Save failed." }
            }
        }
    }

    val openAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (name, size) = withContext(Dispatchers.IO) { queryFileMeta(context, uri) }
            if (size > 200L * 1048576L) {
                statusMessage = "Please use a file under 200 MB."
                return@launch
            }
            webView.evaluateJavascript("window.SpatialReverbEngine.stopPreview();", null)
            isPlaying = false
            isReady = false
            statusMessage = null
            fileName = name
            isProcessing = true
            progressPhase = "Reading file..."
            progressValue = 0.04f

            webView.evaluateJavascript("window.SpatialReverbEngine.beginFileUpload();", null)
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buf = ByteArray(192 * 1024)
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        val b64 = Base64.encodeToString(buf, 0, read, Base64.NO_WRAP)
                        withContext(Dispatchers.Main) {
                            webView.evaluateJavascript("window.SpatialReverbEngine.appendFileChunk('$b64');", null)
                        }
                    }
                }
            }
            val safeName = name.replace("'", "")
            webView.evaluateJavascript("window.SpatialReverbEngine.finishFileUpload('$safeName');", null)
        }
    }

    DisposableEffect(webView) {
        val bridge = SpatialReverbBridge(
            cacheDir = context.cacheDir,
            onFileDecodedCb = { name, _, _ ->
                scope.launch(Dispatchers.Main) { fileName = name }
            },
            onProgressCb = { phase, p ->
                scope.launch(Dispatchers.Main) {
                    progressPhase = phase
                    progressValue = p
                }
            },
            onRenderCompleteCb = { _, wavBytes ->
                scope.launch(Dispatchers.Main) {
                    outputSizeBytes = wavBytes
                    isProcessing = false
                    isReady = true
                }
            },
            onWavReadyCb = { tempFile ->
                scope.launch(Dispatchers.Main) {
                    pendingSaveFile = tempFile
                    val base = (fileName ?: "audio").substringBeforeLast('.')
                    saveWavLauncher.launch("${base}_reverb.wav")
                }
            },
            onPlaybackEndedCb = {
                scope.launch(Dispatchers.Main) { isPlaying = false }
            },
            onErrorCb = { msg ->
                scope.launch(Dispatchers.Main) {
                    isProcessing = false
                    statusMessage = msg
                }
            }
        )
        webView.addJavascriptInterface(bridge, "AndroidBridge")
        webView.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        onDispose { webView.destroy() }
    }

    SpatialReverbScreen(
        fileName = fileName,
        isProcessing = isProcessing,
        progressPhase = progressPhase,
        progressValue = progressValue,
        isReady = isReady,
        outputSizeBytes = outputSizeBytes,
        isPlaying = isPlaying,
        statusMessage = statusMessage,
        onOpenAudio = { openAudioLauncher.launch(arrayOf("audio/*")) },
        onTogglePreview = { useWet ->
            if (isPlaying) {
                webView.evaluateJavascript("window.SpatialReverbEngine.stopPreview();", null)
                isPlaying = false
            } else {
                webView.evaluateJavascript("window.SpatialReverbEngine.playPreview($useWet);", null)
                isPlaying = true
            }
        },
        onSaveWav = {
            webView.evaluateJavascript("window.SpatialReverbEngine.requestWavExport();", null)
        },
        onReset = {
            webView.evaluateJavascript("window.SpatialReverbEngine.stopPreview();", null)
            isPlaying = false
            fileName = null
            isReady = false
            statusMessage = null
            outputSizeBytes = 0L
            progressValue = 0f
            progressPhase = ""
        }
    )
}

private fun queryFileMeta(context: android.content.Context, uri: Uri): Pair<String, Long> {
    var name = "audio.wav"
    var size = 0L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            name = c.getString(0) ?: name
            size = if (!c.isNull(1)) c.getLong(1) else 0L
        }
    }
    return name to size
}
