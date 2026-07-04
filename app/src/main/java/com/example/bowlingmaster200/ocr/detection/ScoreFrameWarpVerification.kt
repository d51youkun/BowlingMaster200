package com.example.bowlingmaster200.ocr.detection

import android.graphics.Bitmap
import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * warpedBitmap が入力画像とほぼ同じに見える場合の原因調査（射影変換ロジックは変更しない）。
 */
internal object ScoreFrameWarpVerification {

    private const val CORNER_EPSILON_RATIO = 0.03
    private const val AREA_COVERAGE_THRESHOLD = 0.90
    private const val SIZE_MATCH_RATIO_THRESHOLD = 0.98
    private const val PIXEL_SAMPLE_GRID = 8
    private const val PIXEL_MATCH_THRESHOLD = 12.0

    data class Report(
        val inputSizeLabel: String,
        val warpedSizeLabel: String,
        val outputSizeLabel: String,
        val adoptedQuadLabel: String,
        val likelySameAsInput: Boolean,
        val causes: List<String>,
    ) {
        fun toLogString(): String = buildString {
            append("warp verify input=$inputSizeLabel warped=$warpedSizeLabel ")
            append("output=$outputSizeLabel quad=$adoptedQuadLabel ")
            append("likelySameAsInput=$likelySameAsInput")
            if (causes.isNotEmpty()) {
                append(" causes=[${causes.joinToString("; ")}]")
            }
        }

        fun toDisplayText(): String = buildString {
            appendLine("Input size: $inputSizeLabel")
            appendLine("Warped size: $warpedSizeLabel")
            appendLine("Output size (from quad): $outputSizeLabel")
            appendLine("Adopted quad: $adoptedQuadLabel")
            appendLine("Likely same as input: $likelySameAsInput")
            if (causes.isEmpty()) {
                append("Warp verification: perspective correction appears applied")
            } else {
                append("Possible causes: ${causes.joinToString("; ")}")
            }
        }
    }

    fun analyze(
        inputWidth: Int,
        inputHeight: Int,
        adoptedQuad: Array<Point>,
        warpedBitmap: Bitmap?,
        inputBitmap: Bitmap,
    ): Report {
        val (outputWidth, outputHeight) = ScoreFrameDetectorGeometry.outputSize(adoptedQuad)
        val inputSizeLabel = "${inputWidth}x${inputHeight}"
        val warpedSizeLabel = warpedBitmap?.let { "${it.width}x${it.height}" } ?: "null"
        val outputSizeLabel = "${outputWidth}x${outputHeight}"
        val adoptedQuadLabel = adoptedQuad.joinToString(prefix = "[", postfix = "]") {
            "(${it.x.toInt()},${it.y.toInt()})"
        }

        val causes = mutableListOf<String>()
        val epsilon = min(inputWidth, inputHeight) * CORNER_EPSILON_RATIO

        val imageCorners = arrayOf(
            Point(0.0, 0.0),
            Point((inputWidth - 1).toDouble(), 0.0),
            Point((inputWidth - 1).toDouble(), (inputHeight - 1).toDouble()),
            Point(0.0, (inputHeight - 1).toDouble()),
        )
        val orderedCorners = ScoreFrameDetectorGeometry.orderQuadPoints(imageCorners)
        val maxCornerDistance = adoptedQuad.indices.maxOf { index ->
            distance(adoptedQuad[index], orderedCorners[index])
        }
        if (maxCornerDistance <= epsilon) {
            causes.add("adopted quad corners align with image corners (maxDist=${maxCornerDistance.toInt()}px)")
        }

        val quadArea = shoelaceArea(adoptedQuad)
        val imageArea = inputWidth.toDouble() * inputHeight
        val areaCoverage = quadArea / imageArea
        if (areaCoverage >= AREA_COVERAGE_THRESHOLD) {
            causes.add(
                "adopted quad covers ${(areaCoverage * 100).toInt()}% of image area",
            )
        }

        val widthRatio = outputWidth.toDouble() / inputWidth
        val heightRatio = outputHeight.toDouble() / inputHeight
        if (widthRatio >= SIZE_MATCH_RATIO_THRESHOLD && heightRatio >= SIZE_MATCH_RATIO_THRESHOLD) {
            causes.add(
                "output size (${outputWidth}x${outputHeight}) nearly matches input ($inputSizeLabel)",
            )
        }

        warpedBitmap?.let { warped ->
            if (warped.width == inputWidth && warped.height == inputHeight) {
                causes.add("warped bitmap dimensions equal input dimensions")
                val meanDiff = sampleMeanAbsoluteDifference(inputBitmap, warped)
                if (meanDiff <= PIXEL_MATCH_THRESHOLD) {
                    causes.add(
                        "sampled pixels nearly identical (meanAbsDiff=${"%.1f".format(meanDiff)})",
                    )
                }
            }
        }

        val likelySameAsInput = causes.isNotEmpty()

        return Report(
            inputSizeLabel = inputSizeLabel,
            warpedSizeLabel = warpedSizeLabel,
            outputSizeLabel = outputSizeLabel,
            adoptedQuadLabel = adoptedQuadLabel,
            likelySameAsInput = likelySameAsInput,
            causes = causes,
        )
    }

    fun empty(inputWidth: Int, inputHeight: Int): Report =
        Report(
            inputSizeLabel = "${inputWidth}x${inputHeight}",
            warpedSizeLabel = "null",
            outputSizeLabel = "n/a",
            adoptedQuadLabel = "n/a",
            likelySameAsInput = false,
            causes = emptyList(),
        )

    private fun distance(a: Point, b: Point): Double =
        hypot(a.x - b.x, a.y - b.y)

    private fun shoelaceArea(points: Array<Point>): Double {
        var sum = 0.0
        for (index in points.indices) {
            val next = points[(index + 1) % points.size]
            sum += points[index].x * next.y - next.x * points[index].y
        }
        return abs(sum) / 2.0
    }

    private fun sampleMeanAbsoluteDifference(a: Bitmap, b: Bitmap): Double {
        val width = min(a.width, b.width)
        val height = min(a.height, b.height)
        if (width <= 0 || height <= 0) return Double.MAX_VALUE

        var total = 0.0
        var count = 0
        for (row in 0 until PIXEL_SAMPLE_GRID) {
            for (col in 0 until PIXEL_SAMPLE_GRID) {
                val x = (col * max(width - 1, 0)) / max(PIXEL_SAMPLE_GRID - 1, 1)
                val y = (row * max(height - 1, 0)) / max(PIXEL_SAMPLE_GRID - 1, 1)
                val pixelA = a.getPixel(x, y)
                val pixelB = b.getPixel(x, y)
                total += abs((pixelA shr 16 and 0xFF) - (pixelB shr 16 and 0xFF))
                total += abs((pixelA shr 8 and 0xFF) - (pixelB shr 8 and 0xFF))
                total += abs((pixelA and 0xFF) - (pixelB and 0xFF))
                count += 3
            }
        }
        return if (count == 0) Double.MAX_VALUE else total / count
    }
}
