package com.example.bowlingmaster200.ocr.detection

import android.util.Log

/**
 * [ScoreFrameDetector.detect] の診断情報。
 */
data class ScoreFrameDetectionDiagnostics(
    val startMessage: String,
    val endMessage: String,
    val failureReason: String?,
    val applicationStatus: String,
    val openCvSupportedAbis: String,
    val openCvInitializeDiagnosis: String,
    val openCvInitPhase: String,
    val openCvInitMethod: String,
    val openCvInitDetail: String,
    val openCvInitException: String,
    val openCvInitLocalReturned: String,
    val openCvInitDebugReturned: String,
    val openCvSystemLoadLibrary: String,
    val openCvAbiCheck: String,
    val openCvApkNativeLibCheck: String,
    val openCvLoadNativeLibResult: String,
    val openCvInitResult: String,
    val openCvDetectGate: String,
    val contourCountLabel: String,
    val debugBitmapGenerated: Boolean,
    val warpedBitmapGenerated: Boolean,
    val warpVerificationSummary: String? = null,
    val quadCandidateSummary: String? = null,
) {
    fun toDisplayText(): String = buildString {
        appendLine("Start: $startMessage")
        appendLine("End: $endMessage")
        appendLine("Application: $applicationStatus")
        appendLine("OpenCV supported ABIs: $openCvSupportedAbis")
        appendLine("OpenCV diagnosis: $openCvInitializeDiagnosis")
        appendLine("OpenCV phase: $openCvInitPhase")
        appendLine("OpenCV init method: $openCvInitMethod")
        appendLine("OpenCV init detail: $openCvInitDetail")
        appendLine("OpenCV init exception: $openCvInitException")
        appendLine("OpenCV initLocal returned: $openCvInitLocalReturned")
        appendLine("OpenCV initDebug returned: $openCvInitDebugReturned")
        appendLine("OpenCV System.loadLibrary: $openCvSystemLoadLibrary")
        appendLine("OpenCV ABI check: $openCvAbiCheck")
        appendLine("OpenCV APK native lib: $openCvApkNativeLibCheck")
        appendLine("OpenCV load native lib: $openCvLoadNativeLibResult")
        appendLine("OpenCV init result: $openCvInitResult")
        appendLine("OpenCV detect gate: $openCvDetectGate")
        appendLine("Contour count: $contourCountLabel")
        appendLine("debugBitmap: ${if (debugBitmapGenerated) "generated" else "not generated"}")
        appendLine("warpedBitmap: ${if (warpedBitmapGenerated) "generated" else "not generated"}")
        quadCandidateSummary?.let { appendLine(it) }
        if (failureReason != null) {
            append("Failure: $failureReason")
        }
    }

    companion object {
        private const val TAG = "ScoreFrameDetectionDiagnostics"

        fun pendingUiState(): ScoreFrameDetectionDiagnostics = fromInitState(
            startMessage = "UI",
            endMessage = "DIAGNOSTICS_PENDING",
            initState = OpenCvInitializer.currentState(),
        )

        fun interim(
            startMessage: String,
            endMessage: String,
            failureReason: String? = null,
            contourCount: Int? = null,
            debugBitmapGenerated: Boolean = false,
            warpedBitmapGenerated: Boolean = false,
            warpVerificationSummary: String? = null,
            quadCandidateSummary: String? = null,
        ): ScoreFrameDetectionDiagnostics =
            fromInitState(
                startMessage = startMessage,
                endMessage = endMessage,
                failureReason = failureReason,
                initState = OpenCvInitializer.currentState(),
                contourCount = contourCount,
                debugBitmapGenerated = debugBitmapGenerated,
                warpedBitmapGenerated = warpedBitmapGenerated,
                warpVerificationSummary = warpVerificationSummary,
                quadCandidateSummary = quadCandidateSummary,
            )

        fun fromException(startMessage: String, error: Throwable): ScoreFrameDetectionDiagnostics {
            val exceptionSummary =
                "${error.javaClass.name}: ${error.message ?: error.javaClass.simpleName}"
            return fromInitState(
                startMessage = startMessage,
                endMessage = "detect failed with exception",
                failureReason = exceptionSummary,
                initState = OpenCvInitializer.currentState(),
                detectException = exceptionSummary,
            )
        }

        fun fromInitState(
            startMessage: String,
            endMessage: String,
            failureReason: String? = null,
            initState: OpenCvInitState,
            contourCount: Int? = null,
            debugBitmapGenerated: Boolean = false,
            warpedBitmapGenerated: Boolean = false,
            warpVerificationSummary: String? = null,
            quadCandidateSummary: String? = null,
            detectException: String? = null,
            forDetectExecution: Boolean = false,
        ): ScoreFrameDetectionDiagnostics {
            val applicationStatus = if (OpenCvInitializer.wasApplicationOnCreateCalled()) {
                "APPLICATION_ON_CREATE_CALLED"
            } else {
                "APPLICATION_NOT_RUNNING"
            }
            val diagnosis = if (!OpenCvInitializer.wasApplicationOnCreateCalled()) {
                OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED
            } else {
                OpenCvInitializer.diagnose()
            }
            val initException = detectException
                ?: initState.exceptionSummary?.takeIf { it.isNotBlank() }
                ?: OpenCvInitializer.failureExceptionSummary()
            val detectGate = when {
                forDetectExecution && initState.isReady -> "DETECT_ALLOWED_READY"
                forDetectExecution && !initState.isReady -> "DETECT_BLOCKED_${initState.displayStatus()}"
                initState.isReady -> "READY"
                else -> "NOT_READY_${initState.displayStatus()}"
            }
            val resolvedFailureReason = failureReason ?: when {
                !OpenCvInitializer.wasApplicationOnCreateCalled() ->
                    "APPLICATION_NOT_RUNNING: BowlingApplication.onCreate was not executed"
                diagnosis == OpenCvInitializeDiagnosis.INITIALIZE_FAILED ->
                    initState.exceptionSummary?.takeIf { it.isNotBlank() } ?: initException
                else -> diagnosisFailureReason(diagnosis, initState, initException)
            }
            Log.d(
                TAG,
                "UI diagnosis=$diagnosis phase=${initState.displayStatus()} application=$applicationStatus",
            )
            return ScoreFrameDetectionDiagnostics(
                startMessage = startMessage,
                endMessage = endMessage,
                failureReason = resolvedFailureReason,
                applicationStatus = applicationStatus,
                openCvSupportedAbis = OpenCvInitializer.supportedAbisSummary(),
                openCvInitializeDiagnosis = diagnosis.name,
                openCvInitPhase = initState.displayStatus(),
                openCvInitMethod = initState.method ?: initMethodForPhase(initState),
                openCvInitDetail = initState.detail ?: initDetailForPhase(initState),
                openCvInitException = initException,
                openCvInitLocalReturned = OpenCvInitializer.initLocalReturned(),
                openCvInitDebugReturned = OpenCvInitializer.initDebugReturned(),
                openCvSystemLoadLibrary = OpenCvInitializer.systemLoadLibraryStatus(),
                openCvAbiCheck = OpenCvInitializer.abiCheckSummary(),
                openCvApkNativeLibCheck = OpenCvInitializer.apkNativeLibCheckSummary(),
                openCvLoadNativeLibResult = OpenCvInitializer.lastLoadNativeLibResult(),
                openCvInitResult = OpenCvInitializer.lastInitResult(),
                openCvDetectGate = detectGate,
                contourCountLabel = contourCount?.toString() ?: "CONTOUR_NOT_RUN",
                debugBitmapGenerated = debugBitmapGenerated,
                warpedBitmapGenerated = warpedBitmapGenerated,
                warpVerificationSummary = warpVerificationSummary,
                quadCandidateSummary = quadCandidateSummary,
            )
        }

        private fun initMethodForPhase(initState: OpenCvInitState): String =
            when (initState.phase) {
                OpenCvInitPhase.NOT_INITIALIZED -> "INITIALIZE_NOT_CALLED"
                OpenCvInitPhase.INITIALIZING -> "INITIALIZE_IN_PROGRESS"
                OpenCvInitPhase.READY -> "READY_WITHOUT_METHOD_RECORD"
                OpenCvInitPhase.FAILED -> "INITIALIZE_FAILED"
            }

        private fun initDetailForPhase(initState: OpenCvInitState): String =
            when (initState.phase) {
                OpenCvInitPhase.NOT_INITIALIZED ->
                    "OpenCV initialize() has not been called"
                OpenCvInitPhase.INITIALIZING ->
                    "OpenCV native library load in progress"
                OpenCvInitPhase.READY ->
                    "OpenCV is ready"
                OpenCvInitPhase.FAILED ->
                    initState.exceptionSummary
                        ?: OpenCvInitializer.failureExceptionSummary()
            }

        private fun diagnosisFailureReason(
            diagnosis: OpenCvInitializeDiagnosis,
            initState: OpenCvInitState,
            initException: String,
        ): String? =
            when (diagnosis) {
                OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED ->
                    "${OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED.name}: OpenCV initialize() was never invoked"
                OpenCvInitializeDiagnosis.INITIALIZE_FAILED ->
                    initState.exceptionSummary?.takeIf { it.isNotBlank() } ?: initException
                OpenCvInitializeDiagnosis.INITIALIZE_SUCCESS -> null
            }
    }
}
