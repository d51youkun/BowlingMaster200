package com.example.bowlingmaster200.ocr.preprocess

import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import org.opencv.core.Core
import org.opencv.core.Mat

/**
 * DEBUG: warpedBitmap の OCR 前処理各段階の診断ログ。
 */
object WarpedOcrPreprocessDebugLog {

    private const val TAG = "WarpedOcrPreprocessDebug"

    fun logGray(mat: Mat) {
        logSize("warped_gray", mat)
    }

    fun logBlur(mat: Mat) {
        logSize("warped_blur", mat)
    }

    fun logThreshold(mat: Mat) {
        if (!BuildConfig.DEBUG) return
        Log.d(
            TAG,
            "warped_threshold width=${mat.cols()} height=${mat.rows()} " +
                "nonZero=${countNonZeroSafe(mat)}",
        )
    }

    private fun logSize(stageName: String, mat: Mat) {
        if (!BuildConfig.DEBUG) return
        Log.d(TAG, "$stageName width=${mat.cols()} height=${mat.rows()}")
    }

    private fun countNonZeroSafe(mat: Mat): String =
        try {
            if (mat.empty()) {
                "empty_mat"
            } else if (mat.channels() == 1) {
                Core.countNonZero(mat).toString()
            } else {
                "unsupported_channels=${mat.channels()}"
            }
        } catch (error: Exception) {
            "error=${error.javaClass.simpleName}:${error.message}"
        }
}
