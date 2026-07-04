package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * warped_threshold Bitmap を ML Kit Text Recognition (V2) に渡し、結果を Logcat に出力する。
 * スコア解析は行わない。
 */
object WarpedThresholdOcrRecognizer {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * [thresholdBitmap] は warped_threshold.png と同一の Bitmap インスタンスを渡すこと。
     * ML Kit 処理完了後に recycle する。
     */
    fun recognize(thresholdBitmap: Bitmap) {
        if (thresholdBitmap.isRecycled) {
            WarpedThresholdOcrLog.logSkipped("bitmap already recycled")
            return
        }
        if (thresholdBitmap.width <= 0 || thresholdBitmap.height <= 0) {
            WarpedThresholdOcrLog.logSkipped("invalid bitmap size")
            return
        }

        val (ocrBitmap, ownsArgbCopy) = WarpedThresholdBitmapConverter.ensureArgb8888(thresholdBitmap)
        val recycleTargets = mutableListOf<Bitmap>()
        if (ownsArgbCopy) {
            recycleTargets += ocrBitmap
        }
        recycleTargets += thresholdBitmap

        WarpedThresholdOcrLog.logInputBitmap(ocrBitmap)

        try {
            val inputImage = InputImage.fromBitmap(ocrBitmap, 0)
            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    WarpedThresholdOcrLog.logSuccess(visionText)
                }
                .addOnFailureListener { error ->
                    WarpedThresholdOcrLog.logFailure(
                        error as? Exception ?: Exception(error),
                    )
                }
                .addOnCompleteListener {
                    recycleTargets.forEach { bitmap ->
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }
                }
        } catch (error: Exception) {
            WarpedThresholdOcrLog.logFailure(error)
            recycleTargets.forEach { bitmap ->
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }
}
