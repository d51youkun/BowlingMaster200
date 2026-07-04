package com.example.bowlingmaster200.ocr.detection

/**
 * OpenCV ネイティブライブラリの初期化結果。
 */
data class OpenCvInitState(
    val phase: OpenCvInitPhase,
    val method: String?,
    val detail: String?,
    val exceptionSummary: String? = null,
) {
    val isReady: Boolean
        get() = phase == OpenCvInitPhase.READY

    fun displayStatus(): String = phase.name

    fun diagnose(initializeInvoked: Boolean): OpenCvInitializeDiagnosis =
        OpenCvInitializeDiagnosis.resolve(initializeInvoked, phase)

    companion object {
        val NOT_INITIALIZED = OpenCvInitState(
            phase = OpenCvInitPhase.NOT_INITIALIZED,
            method = null,
            detail = "OpenCV initialize() has not been called",
        )

        fun initializing(): OpenCvInitState =
            OpenCvInitState(
                phase = OpenCvInitPhase.INITIALIZING,
                method = null,
                detail = "OpenCV native library load in progress",
            )

        fun ready(method: String, detail: String): OpenCvInitState =
            OpenCvInitState(
                phase = OpenCvInitPhase.READY,
                method = method,
                detail = detail,
            )

        fun failed(
            method: String,
            detail: String,
            exceptionSummary: String? = null,
        ): OpenCvInitState =
            OpenCvInitState(
                phase = OpenCvInitPhase.FAILED,
                method = method,
                detail = detail,
                exceptionSummary = exceptionSummary,
            )
    }
}

enum class OpenCvInitPhase {
    NOT_INITIALIZED,
    INITIALIZING,
    READY,
    FAILED,
}
