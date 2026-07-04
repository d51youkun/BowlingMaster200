package com.example.bowlingmaster200.ocr.detection

import org.opencv.core.Point
import kotlin.math.hypot
import kotlin.math.max

internal object ScoreFrameDetectorGeometry {

    fun orderQuadPoints(points: Array<Point>): Array<Point> {
        require(points.size == 4) { "Expected 4 points, got ${points.size}" }

        val sortedBySum = points.sortedBy { it.x + it.y }
        val topLeft = sortedBySum[0]
        val bottomRight = sortedBySum[3]

        val remaining = points.filter { it !== topLeft && it !== bottomRight }
        val topRight = remaining.minBy { it.y - it.x }
        val bottomLeft = remaining.maxBy { it.y - it.x }

        return arrayOf(topLeft, topRight, bottomRight, bottomLeft)
    }

    fun outputSize(ordered: Array<Point>): Pair<Int, Int> {
        val widthTop = distance(ordered[0], ordered[1])
        val widthBottom = distance(ordered[3], ordered[2])
        val maxWidth = max(widthTop, widthBottom).toInt().coerceAtLeast(1)

        val heightLeft = distance(ordered[0], ordered[3])
        val heightRight = distance(ordered[1], ordered[2])
        val maxHeight = max(heightLeft, heightRight).toInt().coerceAtLeast(1)

        return maxWidth to maxHeight
    }

    private fun distance(a: Point, b: Point): Double =
        hypot(a.x - b.x, a.y - b.y)
}
