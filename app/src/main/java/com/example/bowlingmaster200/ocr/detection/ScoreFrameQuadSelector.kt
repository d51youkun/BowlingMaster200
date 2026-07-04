package com.example.bowlingmaster200.ocr.detection

import android.util.Log
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * スコア表らしい quad 候補のフィルタと評価。
 */
internal object ScoreFrameQuadSelector {

    private const val TAG = "ScoreFrameQuadSelector"

    private const val MAX_AREA_COVERAGE_RATIO = 0.95
    private const val FULL_IMAGE_DIMENSION_RATIO = 0.98
    private const val EDGE_MARGIN_RATIO = 0.02
    private const val MIN_HORIZONTAL_ASPECT_RATIO = 2.5
    private const val MAX_HORIZONTAL_ASPECT_RATIO = 20.0

    enum class RejectionReason {
        FULL_IMAGE_RECTANGLE,
        AREA_TOO_LARGE,
        NOT_HORIZONTAL,
        ASPECT_TOO_EXTREME,
    }

    fun areaCoverageRatio(
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
    ): Double = quadAreaCoverage(ordered, imageWidth, imageHeight)

    fun aspectRatio(ordered: Array<Point>): Double {
        val (width, height) = ScoreFrameDetectorGeometry.outputSize(ordered)
        return width.toDouble() / max(height, 1)
    }

    fun rejectionReason(
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
    ): RejectionReason? {
        if (isFullImageRectangle(ordered, imageWidth, imageHeight)) {
            return RejectionReason.FULL_IMAGE_RECTANGLE
        }
        if (quadAreaCoverage(ordered, imageWidth, imageHeight) >= MAX_AREA_COVERAGE_RATIO) {
            return RejectionReason.AREA_TOO_LARGE
        }
        val (width, height) = ScoreFrameDetectorGeometry.outputSize(ordered)
        val aspectRatio = width.toDouble() / max(height, 1)
        if (aspectRatio < MIN_HORIZONTAL_ASPECT_RATIO) {
            return RejectionReason.NOT_HORIZONTAL
        }
        if (aspectRatio > MAX_HORIZONTAL_ASPECT_RATIO) {
            return RejectionReason.ASPECT_TOO_EXTREME
        }
        return null
    }

    fun boundingRectFillRatio(contourArea: Double, contour: MatOfPoint): Double {
        val rect = Imgproc.boundingRect(contour)
        val rectArea = rect.width.toDouble() * rect.height
        if (rectArea <= 0.0) return 0.0
        return contourArea / rectArea
    }

    fun logCandidateEvaluation(
        candidateIndex: Int,
        contourArea: Double,
        contour: MatOfPoint,
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
        rejection: RejectionReason?,
        normalizedArea: Double?,
        finalScore: Double?,
    ) {
        val aspect = aspectRatio(ordered)
        val rectFill = boundingRectFillRatio(contourArea, contour)
        val normalizedAreaLabel = normalizedArea?.let { "%.3f".format(it) } ?: "n/a"
        val finalScoreLabel = finalScore?.let { "%.3f".format(it) } ?: "n/a"
        val rejectLabel = rejection?.name ?: "none"
        Log.d(
            TAG,
            "candidate#$candidateIndex candidateArea=${contourArea.toLong()} " +
                "aspect=${"%.2f".format(aspect)} " +
                "rectFill=${"%.2f".format(rectFill)} " +
                "normalizedArea=$normalizedAreaLabel " +
                "finalScore=$finalScoreLabel " +
                "reject=$rejectLabel",
        )
    }

    fun score(
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
        normalizedArea: Double,
    ): Double {
        val (width, height) = ScoreFrameDetectorGeometry.outputSize(ordered)
        val aspectRatio = width.toDouble() / max(height, 1)
        val coverage = quadAreaCoverage(ordered, imageWidth, imageHeight)
        val margin = min(imageWidth, imageHeight) * EDGE_MARGIN_RATIO
        val edgeTouches = countEdgeTouches(ordered, imageWidth, imageHeight, margin)

        val aspectScore = when {
            aspectRatio in 3.0..8.0 -> 1.0
            aspectRatio in MIN_HORIZONTAL_ASPECT_RATIO..10.0 -> 0.75
            else -> 0.4
        }

        val areaScore = when {
            coverage in 0.08..0.55 -> 1.0 - abs(coverage - 0.25) / 0.30
            coverage in 0.05..0.70 -> 0.45
            else -> 0.15
        }

        val edgeScore = (1.0 - edgeTouches * 0.25).coerceAtLeast(0.0)

        return normalizedArea * 0.55 + aspectScore * 0.20 + areaScore * 0.15 + edgeScore * 0.10
    }

    private fun isFullImageRectangle(
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
    ): Boolean {
        val margin = min(imageWidth, imageHeight) * EDGE_MARGIN_RATIO
        val minX = ordered.minOf { it.x }
        val maxX = ordered.maxOf { it.x }
        val minY = ordered.minOf { it.y }
        val maxY = ordered.maxOf { it.y }

        val widthCoverage = (maxX - minX) / max(imageWidth - 1, 1)
        val heightCoverage = (maxY - minY) / max(imageHeight - 1, 1)

        if (widthCoverage >= FULL_IMAGE_DIMENSION_RATIO &&
            heightCoverage >= FULL_IMAGE_DIMENSION_RATIO
        ) {
            return true
        }

        val touchesLeft = minX <= margin
        val touchesRight = maxX >= imageWidth - 1 - margin
        val touchesTop = minY <= margin
        val touchesBottom = maxY >= imageHeight - 1 - margin
        val edgeTouchCount = listOf(touchesLeft, touchesRight, touchesTop, touchesBottom).count { it }

        if (edgeTouchCount == 4) {
            return true
        }

        if (widthCoverage >= FULL_IMAGE_DIMENSION_RATIO && edgeTouchCount >= 3) {
            return true
        }

        val imageCorners = arrayOf(
            Point(0.0, 0.0),
            Point((imageWidth - 1).toDouble(), 0.0),
            Point((imageWidth - 1).toDouble(), (imageHeight - 1).toDouble()),
            Point(0.0, (imageHeight - 1).toDouble()),
        )
        val orderedCorners = ScoreFrameDetectorGeometry.orderQuadPoints(imageCorners)
        val maxCornerDistance = ordered.indices.maxOf { index ->
            distance(ordered[index], orderedCorners[index])
        }
        return maxCornerDistance <= margin
    }

    private fun quadAreaCoverage(
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
    ): Double {
        val imageArea = imageWidth.toDouble() * imageHeight
        if (imageArea <= 0.0) return 0.0
        return shoelaceArea(ordered) / imageArea
    }

    private fun countEdgeTouches(
        ordered: Array<Point>,
        imageWidth: Int,
        imageHeight: Int,
        margin: Double,
    ): Int {
        val minX = ordered.minOf { it.x }
        val maxX = ordered.maxOf { it.x }
        val minY = ordered.minOf { it.y }
        val maxY = ordered.maxOf { it.y }
        return listOf(
            minX <= margin,
            maxX >= imageWidth - 1 - margin,
            minY <= margin,
            maxY >= imageHeight - 1 - margin,
        ).count { it }
    }

    private fun shoelaceArea(points: Array<Point>): Double {
        var sum = 0.0
        for (index in points.indices) {
            val next = points[(index + 1) % points.size]
            sum += points[index].x * next.y - next.x * points[index].y
        }
        return abs(sum) / 2.0
    }

    private fun distance(a: Point, b: Point): Double =
        kotlin.math.hypot(a.x - b.x, a.y - b.y)
}
