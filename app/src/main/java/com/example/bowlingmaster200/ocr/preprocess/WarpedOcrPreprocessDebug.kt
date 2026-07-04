package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.detection.ScoreFrameFindContoursDebugConfig
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * DEBUG: warpedBitmap に対する OCR 前処理（gray / blur / threshold）の診断実行。
 * threshold 生成後に [WarpedThresholdOcrRecognizer] で ML Kit OCR を実行する。
 */
object WarpedOcrPreprocessDebug {

    private const val TAG = "WarpedOcrPreprocessDebug"
    private const val GAUSSIAN_KERNEL_SIZE = 5

    fun run(warpedBitmap: Bitmap) {
        if (!BuildConfig.DEBUG) return
        if (warpedBitmap.isRecycled || warpedBitmap.width <= 0 || warpedBitmap.height <= 0) {
            Log.d(TAG, "skip: invalid warpedBitmap")
            return
        }

        val srcMat = Mat()
        val gray = Mat()
        val blurred = Mat()
        val threshold = Mat()
        try {
            Utils.bitmapToMat(warpedBitmap, srcMat)
            toGray(srcMat, gray)
            WarpedOcrPreprocessDebugLog.logGray(gray)

            Imgproc.GaussianBlur(
                gray,
                blurred,
                Size(GAUSSIAN_KERNEL_SIZE.toDouble(), GAUSSIAN_KERNEL_SIZE.toDouble()),
                0.0,
            )
            WarpedOcrPreprocessDebugLog.logBlur(blurred)

            Imgproc.adaptiveThreshold(
                blurred,
                threshold,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY,
                ScoreFrameFindContoursDebugConfig.adaptiveBlockSize.value,
                ScoreFrameFindContoursDebugConfig.adaptiveC.value,
            )
            WarpedOcrPreprocessDebugLog.logThreshold(threshold)

            val thresholdBitmap = WarpedThresholdBitmapConverter.fromMat(threshold)
            WarpedOcrPreprocessDebugSnapshot.savePipelineMats(
                gray = gray,
                blur = blurred,
                threshold = threshold,
                thresholdBitmap = thresholdBitmap,
            )
            if (thresholdBitmap == null) {
                Log.w(TAG, "skip OCR: failed to convert threshold mat to bitmap")
            } else {
                WarpedThresholdOcrRecognizer.recognize(thresholdBitmap)
            }
        } catch (error: Exception) {
            Log.w(TAG, "warped preprocess debug failed", error)
        } finally {
            srcMat.release()
            gray.release()
            blurred.release()
            threshold.release()
        }
    }

    private fun toGray(src: Mat, gray: Mat) {
        when (src.channels()) {
            4 -> Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
            3 -> Imgproc.cvtColor(src, gray, Imgproc.COLOR_BGR2GRAY)
            1 -> src.copyTo(gray)
            else -> {
                val converted = Mat()
                try {
                    Imgproc.cvtColor(src, converted, Imgproc.COLOR_BGR2GRAY)
                    converted.copyTo(gray)
                } finally {
                    converted.release()
                }
            }
        }
    }
}
