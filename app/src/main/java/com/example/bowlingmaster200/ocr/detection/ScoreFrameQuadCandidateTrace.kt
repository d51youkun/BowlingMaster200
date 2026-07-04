package com.example.bowlingmaster200.ocr.detection

import org.opencv.core.Point
import org.opencv.core.Scalar

/**
 * quad 候補の可視化・診断用トレース（判定基準は [ScoreFrameQuadSelector] に委譲）。
 */
internal data class ScoreFrameQuadCandidateTrace(
    val index: Int,
    val ordered: Array<Point>,
    val areaCoverageRatio: Double,
    val aspectRatio: Double,
    val rejectionReason: ScoreFrameQuadSelector.RejectionReason?,
    val isAdopted: Boolean,
    val score: Double?,
) {
    fun toDiagnosticLine(): String {
        val rejectionLabel = rejectionReason?.name ?: if (isAdopted) "ADOPTED" else "eligible"
        val scoreLabel = score?.let { " score=${"%.3f".format(it)}" } ?: ""
        return "#$index areaRatio=${"%.3f".format(areaCoverageRatio)} " +
            "aspect=${"%.2f".format(aspectRatio)} " +
            "rejection=$rejectionLabel$scoreLabel"
    }

    fun drawColor(paletteIndex: Int): Scalar {
        if (isAdopted) return ADOPTED_COLOR
        if (rejectionReason == ScoreFrameQuadSelector.RejectionReason.FULL_IMAGE_RECTANGLE) {
            return FULL_IMAGE_REJECTED_COLOR
        }
        return CANDIDATE_PALETTE[paletteIndex % CANDIDATE_PALETTE.size]
    }

    companion object {
        private val ADOPTED_COLOR = Scalar(0.0, 255.0, 0.0)
        private val FULL_IMAGE_REJECTED_COLOR = Scalar(0.0, 0.0, 255.0)

        private val CANDIDATE_PALETTE = arrayOf(
            Scalar(255.0, 0.0, 0.0),
            Scalar(255.0, 255.0, 0.0),
            Scalar(255.0, 0.0, 255.0),
            Scalar(0.0, 165.0, 255.0),
            Scalar(0.0, 255.0, 255.0),
            Scalar(203.0, 192.0, 255.0),
            Scalar(147.0, 20.0, 255.0),
            Scalar(0.0, 128.0, 255.0),
        )

        fun toDiagnosticText(traces: List<ScoreFrameQuadCandidateTrace>): String =
            if (traces.isEmpty()) {
                "Quad candidates: none"
            } else {
                buildString {
                    appendLine("Quad candidates (${traces.size}):")
                    var paletteIndex = 0
                    traces.forEach { trace ->
                        appendLine(trace.toDiagnosticLine())
                        if (!trace.isAdopted &&
                            trace.rejectionReason !=
                            ScoreFrameQuadSelector.RejectionReason.FULL_IMAGE_RECTANGLE
                        ) {
                            paletteIndex++
                        }
                    }
                }.trimEnd()
            }
    }
}
