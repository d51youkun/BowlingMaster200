package com.example.bowlingmaster200.ocr.detection

/**
 * OpenCV 初期化の3分岐診断。必ずいずれか1つに確定する。
 */
enum class OpenCvInitializeDiagnosis {
    INITIALIZE_NOT_CALLED,
    INITIALIZE_FAILED,
    INITIALIZE_SUCCESS,
    ;

    companion object {
        fun resolve(
            initializeInvoked: Boolean,
            phase: OpenCvInitPhase,
        ): OpenCvInitializeDiagnosis =
            when {
                !initializeInvoked -> INITIALIZE_NOT_CALLED
                phase == OpenCvInitPhase.READY -> INITIALIZE_SUCCESS
                else -> INITIALIZE_FAILED
            }
    }
}
