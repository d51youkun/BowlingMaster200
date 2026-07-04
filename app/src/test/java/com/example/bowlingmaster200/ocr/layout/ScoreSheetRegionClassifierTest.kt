package com.example.bowlingmaster200.ocr.layout

import org.junit.Assert.assertEquals
import org.junit.Test

class ScoreSheetRegionClassifierTest {

    private val ocrHeight = 400

    @Test
    fun classify_bowlingResultRegion() {
        assertEquals(
            ScoreSheetRegion.BOWLING_RESULT,
            ScoreSheetRegionClassifier.classify(centerY = 84, ocrHeight = ocrHeight),
        )
    }

    @Test
    fun classify_cumulativeScoreRegion() {
        assertEquals(
            ScoreSheetRegion.CUMULATIVE_SCORE,
            ScoreSheetRegionClassifier.classify(centerY = 322, ocrHeight = ocrHeight),
        )
    }

    @Test
    fun classify_overlapBand() {
        val overlapCenterY =
            ((ocrHeight * ScoreSheetRegionClassifier.CUMULATIVE_SCORE_Y_MIN_RATIO).toInt() +
                (ocrHeight * ScoreSheetRegionClassifier.BOWLING_RESULT_Y_MAX_RATIO).toInt()) / 2
        assertEquals(
            ScoreSheetRegion.OVERLAP_BAND,
            ScoreSheetRegionClassifier.classify(centerY = overlapCenterY, ocrHeight = ocrHeight),
        )
    }

    @Test
    fun classify_outsideOcr_negativeY() {
        assertEquals(
            ScoreSheetRegion.OUTSIDE_OCR,
            ScoreSheetRegionClassifier.classify(centerY = -1, ocrHeight = ocrHeight),
        )
    }

    @Test
    fun classify_outsideOcr_beyondHeight() {
        assertEquals(
            ScoreSheetRegion.OUTSIDE_OCR,
            ScoreSheetRegionClassifier.classify(centerY = ocrHeight + 1, ocrHeight = ocrHeight),
        )
    }

    @Test
    fun classify_outsideOcr_invalidHeight() {
        assertEquals(
            ScoreSheetRegion.OUTSIDE_OCR,
            ScoreSheetRegionClassifier.classify(centerY = 100, ocrHeight = 0),
        )
    }

    @Test
    fun classify_boundary_bowlingResultUpperEdge() {
        val bowlingResultYMaxPx =
            (ocrHeight * ScoreSheetRegionClassifier.BOWLING_RESULT_Y_MAX_RATIO).toInt()
        assertEquals(
            ScoreSheetRegion.BOWLING_RESULT,
            ScoreSheetRegionClassifier.classify(centerY = bowlingResultYMaxPx, ocrHeight = ocrHeight),
        )
    }

    @Test
    fun classify_boundary_cumulativeScoreLowerEdge() {
        val cumulativeScoreYMinPx =
            (ocrHeight * ScoreSheetRegionClassifier.CUMULATIVE_SCORE_Y_MIN_RATIO).toInt()
        assertEquals(
            ScoreSheetRegion.CUMULATIVE_SCORE,
            ScoreSheetRegionClassifier.classify(centerY = cumulativeScoreYMinPx, ocrHeight = ocrHeight),
        )
    }
}
