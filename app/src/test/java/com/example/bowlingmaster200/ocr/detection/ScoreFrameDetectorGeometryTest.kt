package com.example.bowlingmaster200.ocr.detection

import org.junit.Assert.assertEquals
import org.junit.Test
import org.opencv.core.Point

class ScoreFrameDetectorGeometryTest {

    @Test
    fun orderQuadPoints_axisAlignedRectangle() {
        val ordered = ScoreFrameDetectorGeometry.orderQuadPoints(
            arrayOf(
                Point(0.0, 0.0),
                Point(100.0, 0.0),
                Point(100.0, 50.0),
                Point(0.0, 50.0),
            ),
        )

        assertEquals(0.0, ordered[0].x, 0.001)
        assertEquals(0.0, ordered[0].y, 0.001)
        assertEquals(100.0, ordered[1].x, 0.001)
        assertEquals(0.0, ordered[1].y, 0.001)
        assertEquals(100.0, ordered[2].x, 0.001)
        assertEquals(50.0, ordered[2].y, 0.001)
        assertEquals(0.0, ordered[3].x, 0.001)
        assertEquals(50.0, ordered[3].y, 0.001)
    }

    @Test
    fun outputSize_axisAlignedRectangle() {
        val ordered = arrayOf(
            Point(0.0, 0.0),
            Point(200.0, 0.0),
            Point(200.0, 100.0),
            Point(0.0, 100.0),
        )

        val (width, height) = ScoreFrameDetectorGeometry.outputSize(ordered)

        assertEquals(200, width)
        assertEquals(100, height)
    }
}
