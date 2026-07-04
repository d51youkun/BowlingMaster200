package com.example.bowlingmaster200.ocr.detection

/**
 * OpenCV 初期化の確定マーカー。
 */
object OpenCvInitMarkers {
    const val ON_CREATE_CALLED = "ON_CREATE_CALLED"
    const val INIT_START = "INIT_START"
    const val LOAD_NATIVE_LIB_START = "LOAD_NATIVE_LIB_START"

    fun loadNativeLibResult(success: Boolean): String =
        if (success) "LOAD_NATIVE_LIB_RESULT(success)" else "LOAD_NATIVE_LIB_RESULT(fail)"

    fun initResult(success: Boolean): String =
        if (success) "INIT_RESULT(success)" else "INIT_RESULT(fail)"
}
