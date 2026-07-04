package com.example.bowlingmaster200.ocr.detection

import android.graphics.Bitmap
import org.junit.Assert.assertNull
import org.junit.Test

class ScoreFrameDetectorTest {

    @Test
    fun detect_invalidBitmap_returnsEmptyResult() {
        val recycled = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        recycled.recycle()

        val result = ScoreFrameDetector.detect(recycled)

        assertNull(result.contour)
        assertNull(result.polygon)
        assertNull(result.warpedBitmap)
        assertNull(result.debugBitmap)
    }

    @Test
    fun detect_zeroSizeBitmap_returnsEmptyResult() {
        val bitmap = Bitmap.createBitmap(0, 10, Bitmap.Config.ARGB_8888)

        val result = ScoreFrameDetector.detect(bitmap)

        assertNull(result.contour)
        assertNull(result.polygon)
        assertNull(result.warpedBitmap)
        assertNull(result.debugBitmap)
    }
}
