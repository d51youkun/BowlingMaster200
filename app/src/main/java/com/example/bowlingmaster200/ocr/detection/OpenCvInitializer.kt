package com.example.bowlingmaster200.ocr.detection

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader

/**
 * OpenCV ネイティブライブラリの読み込みと状態管理。
 */
object OpenCvInitializer {

    private const val TAG = "OpenCvInitializer"
    private const val OPENCV_LIBRARY_NAME = "opencv_java4"

    private val initLock = Any()

    @Volatile
    private var state: OpenCvInitState = OpenCvInitState.NOT_INITIALIZED

    @Volatile
    private var applicationOnCreateCalled = false

    @Volatile
    private var lastLoadNativeLibResult: String = OpenCvInitMarkers.loadNativeLibResult(false)

    @Volatile
    private var lastInitResult: String = OpenCvInitMarkers.initResult(false)

    fun currentState(): OpenCvInitState = state

    fun wasApplicationOnCreateCalled(): Boolean = applicationOnCreateCalled

    fun lastLoadNativeLibResult(): String = lastLoadNativeLibResult

    fun lastInitResult(): String = lastInitResult

    fun initLocalReturned(): String = OpenCvInitDiagnosticLog.initLocalReturned()

    fun initDebugReturned(): String = OpenCvInitDiagnosticLog.initDebugReturned()

    fun systemLoadLibraryStatus(): String = OpenCvInitDiagnosticLog.systemLoadLibraryStatus()

    fun abiCheckSummary(): String = OpenCvInitDiagnosticLog.abiCheckSummary()

    fun apkNativeLibCheckSummary(): String = OpenCvInitDiagnosticLog.apkNativeLibCheckSummary()

    fun supportedAbisSummary(): String = OpenCvInitDiagnosticLog.supportedAbisSummary()

    fun wasInitializeInvoked(): Boolean = OpenCvInitDiagnosticLog.wasInitializeInvoked()

    fun lastExceptionSummary(): String = OpenCvInitDiagnosticLog.lastExceptionSummary()

    fun failureExceptionSummary(): String = OpenCvInitDiagnosticLog.failureExceptionSummary()

    fun attemptLog(): String = OpenCvInitDiagnosticLog.attemptLog()

    fun lifecycleLog(): String = OpenCvInitDiagnosticLog.lifecycleLog()

    fun diagnose(): OpenCvInitializeDiagnosis =
        OpenCvInitializeDiagnosis.resolve(
            initializeInvoked = wasInitializeInvoked(),
            phase = state.phase,
        )

    fun isReady(): Boolean = state.phase == OpenCvInitPhase.READY

    fun markApplicationOnCreateCalled() {
        applicationOnCreateCalled = true
    }

    fun initialize(context: Context): OpenCvInitState =
        initializeBlocking(caller = "Application.onCreate", context = context)

    suspend fun initializeAsync(context: Context): OpenCvInitState =
        withContext(Dispatchers.Default) {
            initializeBlocking(caller = "initializeAsync", context = context)
        }

    fun initializeBlocking(caller: String = "unknown", context: Context? = null): OpenCvInitState {
        Log.i(TAG, OpenCvInitMarkers.INIT_START)
        OpenCvInitDiagnosticLog.logMarker(OpenCvInitMarkers.INIT_START, "caller=$caller")
        OpenCvInitDiagnosticLog.logStart(caller, state.phase)
        var loadAttempted = false
        try {
            synchronized(initLock) {
                when (state.phase) {
                    OpenCvInitPhase.READY -> Unit
                    OpenCvInitPhase.FAILED -> Unit
                    OpenCvInitPhase.NOT_INITIALIZED, OpenCvInitPhase.INITIALIZING -> {
                        loadAttempted = true
                        OpenCvInitDiagnosticLog.resetLoadDiagnostics()
                        transitionTo(
                            OpenCvInitState.initializing(),
                            "initializeBlocking started caller=$caller",
                        )
                        Log.i(TAG, OpenCvInitMarkers.LOAD_NATIVE_LIB_START)
                        OpenCvInitDiagnosticLog.logMarker(
                            OpenCvInitMarkers.LOAD_NATIVE_LIB_START,
                            "library=$OPENCV_LIBRARY_NAME caller=$caller",
                        )
                        val libraryLoaded = loadOpenCvNativeLibrary(caller, context)
                        lastLoadNativeLibResult = OpenCvInitMarkers.loadNativeLibResult(libraryLoaded)
                        Log.i(TAG, lastLoadNativeLibResult)
                        OpenCvInitDiagnosticLog.logMarker(lastLoadNativeLibResult, "caller=$caller")
                    }
                }
            }
        } catch (error: Throwable) {
            OpenCvInitDiagnosticLog.recordRuntimeError("initializeBlocking", error)
            synchronized(initLock) {
                transitionTo(
                    OpenCvInitState.failed(
                        method = "initializeBlocking",
                        detail = error.message ?: error.javaClass.simpleName,
                        exceptionSummary = OpenCvInitDiagnosticLog.failureExceptionSummary(),
                    ),
                    "runtime error caller=$caller",
                )
                lastLoadNativeLibResult = OpenCvInitMarkers.loadNativeLibResult(false)
            }
        } finally {
            if (loadAttempted && state.phase != OpenCvInitPhase.READY && state.phase != OpenCvInitPhase.FAILED) {
                synchronized(initLock) {
                    if (state.phase != OpenCvInitPhase.READY && state.phase != OpenCvInitPhase.FAILED) {
                        transitionTo(
                            OpenCvInitState.failed(
                                method = "initializeBlocking",
                                detail = "initialization ended without READY or FAILED",
                                exceptionSummary = OpenCvInitDiagnosticLog.failureExceptionSummary(),
                            ),
                            "forced FAILED caller=$caller",
                        )
                    }
                }
            }
            val success = state.phase == OpenCvInitPhase.READY
            lastInitResult = OpenCvInitMarkers.initResult(success)
            Log.i(TAG, lastInitResult)
            OpenCvInitDiagnosticLog.logMarker(lastInitResult, "phase=${state.phase} caller=$caller")
        }
        return state
    }

    private fun loadOpenCvNativeLibrary(caller: String, context: Context?): Boolean {
        val supportedAbis = Build.SUPPORTED_ABIS
        Log.i(
            TAG,
            "Device ABI arm64-v8a=${supportedAbis.contains("arm64-v8a")} " +
                "armeabi-v7a=${supportedAbis.contains("armeabi-v7a")}",
        )
        OpenCvInitDiagnosticLog.recordSupportedAbis(supportedAbis)

        if (context != null) {
            val apkCheck = OpenCvAbiChecker.apkNativeLibCheckSummary(context)
            OpenCvInitDiagnosticLog.recordApkNativeLibCheck(apkCheck)
            OpenCvInitDiagnosticLog.recordAbiCheck(OpenCvAbiChecker.diagnose(context))
        } else {
            OpenCvInitDiagnosticLog.recordApkNativeLibCheck("STATE_CONTEXT_UNAVAILABLE")
            OpenCvInitDiagnosticLog.recordAbiCheck("STATE_CONTEXT_UNAVAILABLE: context unavailable")
        }

        val initLocalResult = runInitLocal()
        val systemLoadResult = probeSystemLoadLibrary()
        val initDebugResult = runInitDebug()

        when {
            initLocalResult -> {
                transitionToReady(
                    method = "initLocal",
                    detail = "initLocal() returned true",
                    cause = "initLocal() returned true caller=$caller",
                )
                return true
            }
            systemLoadResult -> {
                transitionToReady(
                    method = "System.loadLibrary",
                    detail = "System.loadLibrary(opencv_java4) succeeded (initLocal returned false)",
                    cause = "System.loadLibrary succeeded caller=$caller",
                )
                return true
            }
            initDebugResult -> {
                transitionToReady(
                    method = "initDebug",
                    detail = "initDebug() returned true (initLocal and System.loadLibrary returned false)",
                    cause = "initDebug() returned true caller=$caller",
                )
                return true
            }
        }

        val method = "initLocal,System.loadLibrary,initDebug"
        val detail = buildLoadFailureDetail()
        transitionTo(
            OpenCvInitState.failed(
                method = method,
                detail = detail,
                exceptionSummary = buildLoadFailureExceptionSummary(),
            ),
            "all init methods returned false caller=$caller",
        )
        return false
    }

    private fun buildLoadFailureDetail(): String {
        val supportedAbis = OpenCvInitDiagnosticLog.supportedAbisSummary()
        val initLocal = OpenCvInitDiagnosticLog.initLocalReturned()
        val initDebug = OpenCvInitDiagnosticLog.initDebugReturned()
        val systemLoad = OpenCvInitDiagnosticLog.systemLoadLibraryStatus()
        val abi = OpenCvInitDiagnosticLog.abiCheckSummary()
        val apkNativeLib = OpenCvInitDiagnosticLog.apkNativeLibCheckSummary()
        return "supportedAbis=$supportedAbis; initLocal()=$initLocal; initDebug()=$initDebug; systemLoad=$systemLoad; abi=$abi; apkNativeLib=$apkNativeLib"
    }

    private fun buildLoadFailureExceptionSummary(): String {
        val failureExceptions = OpenCvInitDiagnosticLog.failureExceptionSummary()
        if (failureExceptions != OpenCvInitDiagnosticLog.NO_EXCEPTION_RECORDED) {
            return failureExceptions
        }
        val abiSummary = OpenCvInitDiagnosticLog.abiCheckSummary()
        if (abiSummary.contains("ABI_MISMATCH")) {
            return abiSummary
        }
        return buildLoadFailureDetail()
    }

    private fun transitionToReady(method: String, detail: String, cause: String) {
        transitionTo(
            OpenCvInitState.ready(method = method, detail = detail),
            cause,
        )
    }

    private fun probeSystemLoadLibrary(): Boolean {
        return try {
            System.loadLibrary(OPENCV_LIBRARY_NAME)
            OpenCvInitDiagnosticLog.recordSystemLoadLibrary(success = true, error = null)
            true
        } catch (error: Throwable) {
            Log.e(TAG, "System.loadLibrary($OPENCV_LIBRARY_NAME) FAILED", error)
            OpenCvInitDiagnosticLog.recordSystemLoadLibrary(success = false, error = error)
            false
        }
    }

    private fun transitionTo(newState: OpenCvInitState, cause: String) {
        state = newState
        Log.d(TAG, "state updated phase=${newState.phase} detail=${newState.detail}")
    }

    private fun runInitLocal(): Boolean =
        try {
            val result = OpenCVLoader.initLocal()
            OpenCvInitDiagnosticLog.recordBooleanResult("OpenCVLoader.initLocal()", result, error = null)
            result
        } catch (error: Throwable) {
            Log.e(TAG, "OpenCVLoader.initLocal() FAILED", error)
            OpenCvInitDiagnosticLog.recordBooleanResult("OpenCVLoader.initLocal()", false, error)
            false
        }

    private fun runInitDebug(): Boolean =
        try {
            val result = OpenCVLoader.initDebug()
            OpenCvInitDiagnosticLog.recordBooleanResult("OpenCVLoader.initDebug()", result, error = null)
            result
        } catch (error: Throwable) {
            Log.e(TAG, "OpenCVLoader.initDebug() FAILED", error)
            OpenCvInitDiagnosticLog.recordBooleanResult("OpenCVLoader.initDebug()", false, error)
            false
        }
}
