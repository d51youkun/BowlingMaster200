package com.example.bowlingmaster200.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.detection.OpenCvInitState
import com.example.bowlingmaster200.ocr.detection.OpenCvInitializer
import com.example.bowlingmaster200.ocr.detection.ScoreFrameDetectionDiagnostics
import com.example.bowlingmaster200.ocr.detection.ScoreFrameFindContoursDebugConfig
import com.example.bowlingmaster200.ocr.detection.ScoreFrameDetector
import com.example.bowlingmaster200.ocr.service.OcrLogger
import com.example.bowlingmaster200.ocr.service.OcrMlKitInputDebugSnapshot
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.bowlingmaster200.camera.CameraFrameCapture
import com.example.bowlingmaster200.camera.CapturedCameraFrame
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CAPTURE_AUTO_SHUTTER_DEBUG_TAG = "CaptureAutoShutterDebug"
private const val SCORE_FRAME_DEBUG_TAG = "ScoreFrameDebug"

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scanGeneration by viewModel.scanGeneration.collectAsStateWithLifecycle()

    CameraScreenContent(
        uiState = uiState,
        scanGeneration = scanGeneration,
        onFrameCaptured = viewModel::onFrameCaptured,
        onRescanClick = viewModel::requestRescan,
        modifier = modifier,
    )
}

@Composable
fun CameraScreenContent(
    uiState: CameraUiState,
    scanGeneration: Int,
    onFrameCaptured: (CapturedCameraFrame) -> Unit,
    onRescanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var autoShutterState by remember { mutableStateOf(CaptureAutoShutterState()) }
    var ocrOverlayUpdate by remember { mutableStateOf<OcrPreviewOverlayUpdate?>(null) }
    val autoShutterAnalyzer = remember {
        CaptureAutoShutterAnalyzer(
            onStateChanged = { state ->
                mainHandler.post { autoShutterState = state }
            },
            onDebugOverlayUpdated = if (BuildConfig.DEBUG) {
                { update -> mainHandler.post { ocrOverlayUpdate = update } }
            } else {
                null
            },
        )
    }
    var autoShutterPaused by remember { mutableStateOf(false) }
    var showDebugSnapshot by remember { mutableStateOf(false) }
    var debugSnapshotBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var scoreFrameDebugBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var scoreFrameWarpedBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var scoreFrameDetectionFailed by remember { mutableStateOf(false) }
    var scoreFrameDetecting by remember { mutableStateOf(false) }
    var scoreFrameDiagnostics by remember { mutableStateOf<ScoreFrameDetectionDiagnostics?>(null) }
    var openCvInitState by remember { mutableStateOf(OpenCvInitState.NOT_INITIALIZED) }
    val hasDebugSnapshot = !uiState.isProcessing && OcrMlKitInputDebugSnapshot.exists(context)

    LaunchedEffect(Unit) {
        openCvInitState = OpenCvInitializer.currentState()
        scoreFrameDiagnostics = ScoreFrameDetectionDiagnostics.fromInitState(
            startMessage = "CameraScreen startup",
            endMessage = "OpenCV state: ${openCvInitState.displayStatus()}",
            initState = openCvInitState,
        )
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            debugSnapshotBitmap?.recycle()
            debugSnapshotBitmap = null
            scoreFrameDebugBitmap?.recycle()
            scoreFrameDebugBitmap = null
            scoreFrameWarpedBitmap?.recycle()
            scoreFrameWarpedBitmap = null
        }
    }

    LaunchedEffect(showDebugSnapshot) {
        if (!showDebugSnapshot) {
            debugSnapshotBitmap?.recycle()
            debugSnapshotBitmap = null
            scoreFrameDebugBitmap?.recycle()
            scoreFrameWarpedBitmap?.recycle()
            scoreFrameDebugBitmap = null
            scoreFrameWarpedBitmap = null
            scoreFrameDetectionFailed = false
            scoreFrameDiagnostics = null
            scoreFrameDetecting = false
            return@LaunchedEffect
        }

        if (!BuildConfig.DEBUG) {
            return@LaunchedEffect
        }

        scoreFrameDetecting = true
        val initState = OpenCvInitializer.currentState()
        openCvInitState = initState

        val file = OcrMlKitInputDebugSnapshot.snapshotFile(context)
        val snapshot = withContext(Dispatchers.IO) {
            if (file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                null
            }
        }
        debugSnapshotBitmap?.recycle()
        debugSnapshotBitmap = snapshot
        OcrLogger.logSnapshotBitmapCorrelation(
            context = context,
            phase = "debug_snapshot_open",
            bitmap = snapshot,
        )

        if (!initState.isReady) {
            scoreFrameDetecting = false
            scoreFrameDetectionFailed = true
            scoreFrameDiagnostics = ScoreFrameDetectionDiagnostics.fromInitState(
                startMessage = "detect flow",
                endMessage = "detect skipped: OpenCV phase=${initState.displayStatus()}",
                initState = initState,
                forDetectExecution = true,
            )
            return@LaunchedEffect
        }

        if (snapshot == null) {
            Log.d(
                SCORE_FRAME_DEBUG_TAG,
                "detect skipped showDebugSnapshot=$showDebugSnapshot debugSnapshotBitmap=null",
            )
            scoreFrameDetecting = false
            scoreFrameDiagnostics = ScoreFrameDetectionDiagnostics.fromInitState(
                startMessage = "detect flow",
                endMessage = "detect skipped: snapshot bitmap is null",
                initState = initState,
            )
            return@LaunchedEffect
        }

        scoreFrameDebugBitmap?.recycle()
        scoreFrameWarpedBitmap?.recycle()
        scoreFrameDebugBitmap = null
        scoreFrameWarpedBitmap = null
        scoreFrameDetectionFailed = false

        val inputBitmap = snapshot
        val detectStartMessage =
            "bitmap=${inputBitmap.width}x${inputBitmap.height} " +
                "recycled=${inputBitmap.isRecycled} config=${inputBitmap.config}"
        scoreFrameDiagnostics = ScoreFrameDetectionDiagnostics.fromInitState(
            startMessage = detectStartMessage,
            endMessage = "detect starting: OpenCV phase=${initState.displayStatus()}",
            initState = initState,
            forDetectExecution = true,
        )
        try {
            ScoreFrameFindContoursDebugConfig.snapshotContext = context.applicationContext
            val appContext = context.applicationContext
            val detectionResult = withContext(Dispatchers.Default) {
                ScoreFrameDetector.detect(inputBitmap, appContext)
            }
            if (!showDebugSnapshot) {
                detectionResult.debugBitmap?.recycle()
                detectionResult.warpedBitmap?.recycle()
                detectionResult.contour?.release()
                detectionResult.polygon?.release()
                return@LaunchedEffect
            }
            detectionResult.contour?.release()
            detectionResult.polygon?.release()

            scoreFrameDebugBitmap = detectionResult.debugBitmap
            scoreFrameWarpedBitmap = detectionResult.warpedBitmap
            scoreFrameDiagnostics = detectionResult.diagnostics
            scoreFrameDetectionFailed = detectionResult.diagnostics.failureReason != null
            Log.d(
                SCORE_FRAME_DEBUG_TAG,
                "detect finished debugBitmap=${detectionResult.debugBitmap?.width}x" +
                    "${detectionResult.debugBitmap?.height} " +
                    "warpedBitmap=${detectionResult.warpedBitmap?.width}x" +
                    "${detectionResult.warpedBitmap?.height} " +
                    "scoreFrameWarpedBitmap=${scoreFrameWarpedBitmap?.width}x" +
                    "${scoreFrameWarpedBitmap?.height} " +
                    "failed=$scoreFrameDetectionFailed",
            )
        } catch (error: Exception) {
            Log.d(SCORE_FRAME_DEBUG_TAG, "detect failed", error)
            scoreFrameDiagnostics = ScoreFrameDetectionDiagnostics.fromException(
                startMessage = detectStartMessage,
                error = error,
            )
            scoreFrameDetectionFailed = true
        } finally {
            ScoreFrameFindContoursDebugConfig.snapshotContext = null
            scoreFrameDetecting = false
        }
    }

    DisposableEffect(hasCameraPermission, lifecycleOwner) {
        if (!hasCameraPermission) {
            imageCapture = null
            return@DisposableEffect onDispose { }
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder()
                    .setTargetRotation(Surface.ROTATION_0)
                    .build()
                    .also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(Surface.ROTATION_0)
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setTargetRotation(Surface.ROTATION_0)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, autoShutterAnalyzer) }
                imageCapture = capture
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                    analysis,
                )
            } catch (_: Exception) {
                imageCapture = null
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            imageCapture = null
            autoShutterAnalyzer.reset()
            analysisExecutor.shutdown()
            runCatching { cameraProviderFuture.get().unbindAll() }
        }
    }

    LaunchedEffect(scanGeneration) {
        autoShutterPaused = false
        autoShutterAnalyzer.reset()
        ocrOverlayUpdate = null
    }

    Log.d(
        CAPTURE_AUTO_SHUTTER_DEBUG_TAG,
        "Compose recomposed ready=${autoShutterState.ready}",
    )

    LaunchedEffect(autoShutterState.ready, uiState.isProcessing, autoShutterPaused, imageCapture) {
        if (autoShutterState.ready) {
            Log.d(CAPTURE_AUTO_SHUTTER_DEBUG_TAG, "LaunchedEffect entered with ready=true")
        }
        Log.d(
            CAPTURE_AUTO_SHUTTER_DEBUG_TAG,
            "imageCapture is null=${imageCapture == null}",
        )

        val capture = imageCapture ?: return@LaunchedEffect
        if (
            !autoShutterState.ready ||
            uiState.isProcessing ||
            autoShutterPaused
        ) {
            return@LaunchedEffect
        }

        autoShutterPaused = true
        Log.d(CAPTURE_AUTO_SHUTTER_DEBUG_TAG, "calling takePicture")
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    Log.d(CAPTURE_AUTO_SHUTTER_DEBUG_TAG, "onCaptureSuccess")
                    onFrameCaptured(CameraFrameCapture.fromImageProxy(image))
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.d(
                        CAPTURE_AUTO_SHUTTER_DEBUG_TAG,
                        "onError: ${exception.message}",
                        exception,
                    )
                    autoShutterPaused = false
                    autoShutterAnalyzer.reset()
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (hasCameraPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize(),
                    )
                    CaptureGuideOverlay(
                        frameReady = autoShutterState.ready,
                        previewView = previewView,
                        overlayUpdate = ocrOverlayUpdate,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Camera permission required")
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
            if (uiState.isProcessing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 8.dp),
                )
            }

            Text(
                text = "OCR Score Scan",
                style = MaterialTheme.typography.titleMedium,
            )

            Spacer(modifier = Modifier.height(8.dp))
            OcrStatusBanner(uiState = uiState)

            Spacer(modifier = Modifier.height(8.dp))
            OcrScoreHeader(uiState = uiState)

            if (uiState.isScoreComplete) {
                Text(
                    text = "Complete game",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OcrFrameScoreGrid(frames = uiState.frameDisplays)

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))

            OcrRecognizedTextPanel(rawText = uiState.rawOcrText)

            Spacer(modifier = Modifier.height(8.dp))
            OcrWarningsPanel(warnings = uiState.warnings)

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (BuildConfig.DEBUG) {
                    OutlinedButton(
                        onClick = {
                            OcrLogger.logSnapshotBitmapCorrelation(
                                context = context,
                                phase = "debug_snapshot_open_requested",
                            )
                            showDebugSnapshot = true
                        },
                        enabled = hasDebugSnapshot,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text("Open Debug Snapshot")
                    }
                }
                Button(
                    onClick = onRescanClick,
                    enabled = hasCameraPermission && !uiState.isProcessing,
                ) {
                    Text("Rescan")
                }
            }
            }
        }

        if (showDebugSnapshot && BuildConfig.DEBUG) {
            AlertDialog(
                onDismissRequest = { showDebugSnapshot = false },
                title = { Text("ML Kit Input Snapshot") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        val bitmap = debugSnapshotBitmap
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "ML Kit debug snapshot",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 480.dp)
                                    .heightIn(max = 220.dp),
                                contentScale = ContentScale.FillWidth,
                            )
                        } else {
                            Text("No snapshot yet. Run OCR first.")
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(12.dp))

                        ScoreFrameDetectionDebugSection(
                            diagnostics = scoreFrameDiagnostics,
                            isDetecting = scoreFrameDetecting,
                            debugBitmap = scoreFrameDebugBitmap,
                            warpedBitmap = scoreFrameWarpedBitmap,
                            detectionFailed = scoreFrameDetectionFailed,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDebugSnapshot = false }) {
                        Text("Close")
                    }
                },
            )
        }
    }
}

@Composable
private fun ScoreFrameDetectionDebugSection(
    diagnostics: ScoreFrameDetectionDiagnostics?,
    isDetecting: Boolean,
    debugBitmap: android.graphics.Bitmap?,
    warpedBitmap: android.graphics.Bitmap?,
    detectionFailed: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Score Frame Detection",
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (isDetecting) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        debugBitmap?.takeUnless { it.isRecycled }?.let { bitmap ->
            Text(
                text = "debugBitmap (${bitmap.width}x${bitmap.height})",
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = "Score frame detection debug",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .heightIn(min = 64.dp, max = 200.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        warpedBitmap?.takeUnless { it.isRecycled }?.let { bitmap ->
            Text(
                text = "warpedBitmap",
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                text = "${bitmap.width} × ${bitmap.height}",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = "Score frame warped",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .heightIn(min = 64.dp, max = 200.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        diagnostics?.warpVerificationSummary?.let { summary ->
            Text(
                text = "Warp verification",
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Text(
            text = diagnostics?.toDisplayText()
                ?: ScoreFrameDetectionDiagnostics.pendingUiState().toDisplayText(),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        )

        if (detectionFailed || diagnostics?.failureReason != null) {
            Text(
                text = "Score frame not detected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
