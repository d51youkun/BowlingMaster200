package com.example.bowlingmaster200.ocr.detection

import android.util.Log

/**
 * OpenCV 初期化の実行有無・各試行・例外を記録する。
 */
internal object OpenCvInitDiagnosticLog {

    private const val TAG = "OpenCvInitDiagnostic"
    internal const val NO_EXCEPTION_RECORDED = "STATE_NO_EXCEPTION_RECORDED"
    internal const val STATE_NOT_INITIALIZED = "STATE_NOT_INITIALIZED"
    internal const val STATE_INITIALIZING = "STATE_INITIALIZING"

    @Volatile
    private var initializeInvoked = false

    @Volatile
    private var lastExceptionSummary: String? = null

    @Volatile
    private var lastLoadLibraryMarker: String = OpenCvInitMarkers.loadNativeLibResult(false)

    @Volatile
    private var supportedAbisSummary: String = STATE_NOT_INITIALIZED

    @Volatile
    private var initLocalReturned: String = STATE_NOT_INITIALIZED

    @Volatile
    private var initDebugReturned: String = STATE_NOT_INITIALIZED

    @Volatile
    private var systemLoadLibraryStatus: String = STATE_NOT_INITIALIZED

    @Volatile
    private var abiCheckSummary: String = STATE_NOT_INITIALIZED

    @Volatile
    private var apkNativeLibCheckSummary: String = STATE_NOT_INITIALIZED

    private val attemptEntries = mutableListOf<String>()
    private val lifecycleEntries = mutableListOf<String>()

    fun wasInitializeInvoked(): Boolean = initializeInvoked

    fun supportedAbisSummary(): String = supportedAbisSummary

    fun initLocalReturned(): String = initLocalReturned

    fun initDebugReturned(): String = initDebugReturned

    fun systemLoadLibraryStatus(): String = systemLoadLibraryStatus

    fun abiCheckSummary(): String = abiCheckSummary

    fun apkNativeLibCheckSummary(): String = apkNativeLibCheckSummary

    fun lastExceptionSummary(): String = lastExceptionSummary ?: NO_EXCEPTION_RECORDED

    fun failureExceptionSummary(): String {
        val errors = synchronized(attemptEntries) {
            attemptEntries.mapNotNull { entry ->
                val errorIndex = entry.indexOf(" error=")
                if (errorIndex >= 0) {
                    entry.substring(errorIndex + " error=".length)
                } else {
                    null
                }
            }
        }
        return when {
            errors.isNotEmpty() -> errors.joinToString(separator = "\n")
            lastExceptionSummary != null -> lastExceptionSummary!!
            else -> NO_EXCEPTION_RECORDED
        }
    }

    fun lastLoadLibraryMarker(): String = lastLoadLibraryMarker

    fun attemptLog(): String =
        synchronized(attemptEntries) {
            if (attemptEntries.isEmpty()) {
                if (!initializeInvoked) {
                    OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED.name
                } else {
                    "${OpenCvInitializeDiagnosis.INITIALIZE_FAILED.name}: no attempt entries"
                }
            } else {
                attemptEntries.joinToString(separator = "\n")
            }
        }

    fun lifecycleLog(): String =
        synchronized(lifecycleEntries) {
            if (lifecycleEntries.isEmpty()) {
                OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED.name
            } else {
                lifecycleEntries.joinToString(separator = "\n")
            }
        }

    fun resetLoadDiagnostics() {
        initLocalReturned = STATE_INITIALIZING
        initDebugReturned = STATE_INITIALIZING
        systemLoadLibraryStatus = STATE_INITIALIZING
        abiCheckSummary = STATE_INITIALIZING
        apkNativeLibCheckSummary = STATE_INITIALIZING
    }

    fun recordSupportedAbis(abis: Array<String>) {
        supportedAbisSummary = abis.joinToString(",")
        val arm64Present = abis.contains("arm64-v8a")
        val arm32Present = abis.contains("armeabi-v7a")
        Log.i(TAG, "Build.SUPPORTED_ABIS=$supportedAbisSummary")
        Log.i(TAG, "Device ABI arm64-v8a present=$arm64Present")
        Log.i(TAG, "Device ABI armeabi-v7a present=$arm32Present")
    }

    fun recordAbiCheck(summary: String) {
        abiCheckSummary = summary
        Log.i(TAG, "ABI_CHECK $summary")
    }

    fun recordApkNativeLibCheck(summary: String) {
        apkNativeLibCheckSummary = summary
        Log.i(TAG, "APK_NATIVE_LIB_CHECK $summary")
    }

    fun logMarker(marker: String, detail: String = "") {
        if (marker.startsWith("LOAD_NATIVE_LIB_RESULT")) {
            lastLoadLibraryMarker = marker
        }
        val entry = buildString {
            append("${timestamp()} $marker")
            if (detail.isNotEmpty()) {
                append(' ')
                append(detail)
            }
            append(" thread=")
            append(Thread.currentThread().name)
        }
        synchronized(lifecycleEntries) {
            lifecycleEntries.add(entry)
        }
        Log.i(TAG, entry)
    }

    fun logStart(caller: String, currentPhase: OpenCvInitPhase) {
        initializeInvoked = true
        val entry =
            "${timestamp()} initialize() START caller=$caller currentPhase=$currentPhase " +
                "thread=${Thread.currentThread().name}"
        synchronized(lifecycleEntries) {
            lifecycleEntries.add(entry)
        }
        Log.d(TAG, entry)
    }

    fun recordBooleanResult(method: String, result: Boolean, error: Throwable?) {
        val returnedLabel = when {
            error != null ->
                "EXCEPTION: ${formatThrowable(error, includeStackTrace = true) ?: "UNKNOWN_ERROR"}"
            else -> "returned=$result"
        }
        when (method) {
            "OpenCVLoader.initLocal()" -> initLocalReturned = returnedLabel
            "OpenCVLoader.initDebug()" -> initDebugReturned = returnedLabel
        }
        Log.i(TAG, "$method $returnedLabel")
        recordAttempt(method, result, error)
    }

    fun recordSystemLoadLibrary(success: Boolean, error: Throwable?) {
        systemLoadLibraryStatus = when {
            success -> "SUCCESS"
            else -> "FAILED: ${formatThrowable(error, includeStackTrace = true) ?: "UNKNOWN_ERROR"}"
        }
        Log.i(
            TAG,
            "System.loadLibrary(opencv_java4) $systemLoadLibraryStatus",
        )
        recordAttempt(
            method = "System.loadLibrary(opencv_java4)",
            success = success,
            error = error,
        )
    }

    fun recordAttempt(method: String, success: Boolean, error: Throwable?) {
        val errorText = formatThrowable(error, includeStackTrace = true)
        if (error != null) {
            lastExceptionSummary = "$method: $errorText"
        }
        val entry =
            "${timestamp()} $method success=$success returned=${if (method.contains("OpenCVLoader")) success else "EXECUTED"}${errorText?.let { " error=$it" } ?: ""} " +
                "thread=${Thread.currentThread().name}"
        synchronized(attemptEntries) {
            attemptEntries.add(entry)
        }
        if (error != null) {
            Log.e(TAG, "INIT_ATTEMPT_FAILED $method", error)
        } else {
            Log.d(TAG, "INIT_ATTEMPT $method success=$success")
        }
    }

    fun recordRuntimeError(stage: String, error: Throwable) {
        val errorText = formatThrowable(error, includeStackTrace = true)
        lastExceptionSummary = "$stage: $errorText"
        val entry =
            "${timestamp()} RUNTIME_ERROR stage=$stage error=$errorText " +
                "thread=${Thread.currentThread().name}"
        synchronized(attemptEntries) {
            attemptEntries.add(entry)
        }
        Log.e(TAG, "RUNTIME_ERROR stage=$stage", error)
    }

    private fun formatThrowable(error: Throwable?, includeStackTrace: Boolean = false): String? {
        if (error == null) {
            return null
        }
        if (includeStackTrace) {
            return Log.getStackTraceString(error).trim()
        }
        val message = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        return "${error.javaClass.name}: $message"
    }

    private fun timestamp(): String = System.currentTimeMillis().toString()
}
