package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap

/**
 * warpedBitmap を上下 2 領域に分割する。
 *
 * [UPPER_HEIGHT_RATIO] より上を投球記号欄、下を累積スコア欄として扱う。
 */
internal object WarpedBitmapSplitter {

    const val UPPER_HEIGHT_RATIO = 0.42f

    fun splitVertically(source: Bitmap): Pair<Bitmap, Bitmap>? {
        if (source.isRecycled || source.width <= 0 || source.height <= 1) {
            return null
        }
        val upperHeight = (source.height * UPPER_HEIGHT_RATIO).toInt().coerceIn(1, source.height - 1)
        val lowerHeight = source.height - upperHeight
        if (lowerHeight <= 0) {
            return null
        }
        val upperBitmap = Bitmap.createBitmap(source, 0, 0, source.width, upperHeight)
        val lowerBitmap = Bitmap.createBitmap(source, 0, upperHeight, source.width, lowerHeight)
        return upperBitmap to lowerBitmap
    }
}
