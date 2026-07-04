package com.example.bowlingmaster200.ocr.detection

import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint

/**
 * DEBUG: findContours 直前・直後の Mat / 輪郭診断ログ。
 */
object ScoreFrameFindContoursDebugLog {

    private const val TAG = "ScoreFrameFindContoursDebug"

    fun logPipelineNonZero(matName: String, mat: Mat) {
        if (!BuildConfig.DEBUG) return
        Log.d(TAG, "$matName nonZero=${countNonZeroSafe(mat)}")
    }

    fun logPreFindContours(mat: Mat, matName: String) {
        if (!BuildConfig.DEBUG) return
        val nonZero = countNonZeroSafe(mat)
        Log.d(
            TAG,
            "pre-findContours: mat=$matName " +
                "size=${mat.cols()}x${mat.rows()} " +
                "type=${CvType.typeToString(mat.type())} " +
                "channels=${mat.channels()} " +
                "nonZero=$nonZero " +
                "adaptiveBlockSize=${ScoreFrameFindContoursDebugConfig.adaptiveBlockSize.label} " +
                "adaptiveC=${ScoreFrameFindContoursDebugConfig.adaptiveC.label} " +
                "morphEnabled=${ScoreFrameFindContoursDebugConfig.morphCloseEnabled} " +
                "retrieval=${ScoreFrameFindContoursDebugConfig.retrievalMode.label} " +
                "morphClose=${ScoreFrameFindContoursDebugConfig.morphCloseKernelSize.label} " +
                "morphIterations=${ScoreFrameFindContoursDebugConfig.morphCloseIterations.label}",
        )
    }

    fun logPostFindContours(contours: List<MatOfPoint>) {
        if (!BuildConfig.DEBUG) return
        Log.d(TAG, "post-findContours: contourCount=${contours.size}")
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
