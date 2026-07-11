package com.example.bowlingmaster200.ocr.preprocess

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.BuildConfig

/**
 * DEBUG: warpedBitmap を上下 2 領域に分割し、各領域で OCR 前処理と ML Kit OCR を実行する。
 */
object WarpedOcrPreprocessDebug {

    private const val TAG = "WarpedOcrPreprocessDebug"

    /** 10 フレーム分のスコア列（左の枠番号・右の統計欄を除外）。 */
    private const val ROI_LEFT_RATIO = 0.10f
    private const val ROI_RIGHT_RATIO = 0.85f

    /** 上段: 投球記号が並ぶ帯。 */
    private const val UPPER_ROI_TOP_RATIO = 0.0f
    private const val UPPER_ROI_BOTTOM_RATIO = 0.95f

    /** 下段: 累計スコア行のみ（統計テキスト行を除外）。 */
    private const val LOWER_ROI_TOP_RATIO = 0.0f
    private const val LOWER_ROI_BOTTOM_RATIO = 0.35f

    fun run(context: Context, warpedBitmap: Bitmap) {
        if (!BuildConfig.DEBUG) return
        if (warpedBitmap.isRecycled || warpedBitmap.width <= 0 || warpedBitmap.height <= 0) {
            Log.d(TAG, "skip: invalid warpedBitmap")
            return
        }

        val split = WarpedBitmapSplitter.splitVertically(warpedBitmap)
        if (split == null) {
            Log.d(TAG, "skip: failed to split warpedBitmap")
            return
        }
        val (upperBitmap, lowerBitmap) = split
        try {
            processRegion(
                context = context,
                regionBitmap = upperBitmap,
                regionPrefix = "upper",
                recognitionLogKey = "upperRecognitionText",
            )
            processRegion(
                context = context,
                regionBitmap = lowerBitmap,
                regionPrefix = "lower",
                recognitionLogKey = "lowerRecognitionText",
            )
        } catch (error: Exception) {
            Log.w(TAG, "warped preprocess debug failed", error)
        } finally {
            recycleIfNeeded(upperBitmap)
            recycleIfNeeded(lowerBitmap)
        }
    }

    private fun processRegion(
        context: Context,
        regionBitmap: Bitmap,
        regionPrefix: String,
        recognitionLogKey: String,
    ) {
        val roiBitmap = cropScoreBandRoi(regionBitmap, regionPrefix) ?: run {
            Log.w(TAG, "skip $regionPrefix: ROI crop failed")
            return
        }
        val ownsRoiBitmap = roiBitmap !== regionBitmap
        try {
            WarpedOcrPreprocessDebugSnapshot.saveOcrRoi(
                regionPrefix = regionPrefix,
                roiBitmap = roiBitmap,
                context = context,
            )
            val preprocess = WarpedOcrPreprocess.fromBitmap(roiBitmap) ?: run {
                Log.w(TAG, "skip $regionPrefix: preprocess failed")
                return
            }
            try {
                WarpedOcrPreprocessDebugLog.logGray(preprocess.gray, regionPrefix)
                WarpedOcrPreprocessDebugLog.logThreshold(preprocess.threshold, regionPrefix)

                val thresholdBitmap = WarpedThresholdBitmapConverter.fromMat(preprocess.threshold)
                WarpedOcrPreprocessDebugSnapshot.saveRegionMats(
                    regionPrefix = regionPrefix,
                    gray = preprocess.gray,
                    threshold = preprocess.threshold,
                    thresholdBitmap = thresholdBitmap,
                    context = context,
                )
                if (thresholdBitmap == null) {
                    Log.w(TAG, "skip $regionPrefix OCR: failed to convert threshold mat to bitmap")
                } else {
                    WarpedThresholdOcrRecognizer.recognize(
                        thresholdBitmap = thresholdBitmap,
                        recognitionLogKey = recognitionLogKey,
                    )
                }
            } catch (error: Exception) {
                Log.w(TAG, "$regionPrefix preprocess debug failed", error)
            } finally {
                preprocess.release()
            }
        } finally {
            if (ownsRoiBitmap) {
                recycleIfNeeded(roiBitmap)
            }
        }
    }

    private fun cropScoreBandRoi(source: Bitmap, regionPrefix: String): Bitmap? {
        val (topRatio, bottomRatio) = when (regionPrefix) {
            "upper" -> UPPER_ROI_TOP_RATIO to UPPER_ROI_BOTTOM_RATIO
            "lower" -> LOWER_ROI_TOP_RATIO to LOWER_ROI_BOTTOM_RATIO
            else -> 0f to 1f
        }

        val left = (source.width * ROI_LEFT_RATIO).toInt().coerceIn(0, source.width - 1)
        val right = (source.width * ROI_RIGHT_RATIO).toInt().coerceIn(left + 1, source.width)
        val top = (source.height * topRatio).toInt().coerceIn(0, source.height - 1)
        val bottom = (source.height * bottomRatio).toInt().coerceIn(top + 1, source.height)
        val width = right - left
        val height = bottom - top
        if (width <= 0 || height <= 0) {
            return null
        }

        Log.d(
            TAG,
            "$regionPrefix ROI rect=($left,$top,$right,$bottom) " +
                "size=${width}x$height source=${source.width}x${source.height}",
        )
        return Bitmap.createBitmap(source, left, top, width, height)
    }

    private fun recycleIfNeeded(bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
