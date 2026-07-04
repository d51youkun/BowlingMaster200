package com.example.bowlingmaster200.ocr.layout

/**
 * OCR 画像高さに対する Y 帯比率で bbox 中心を領域分類する（Step2）。
 *
 * 比率は [OcrLogger] 調査ログと同一。
 */
object ScoreSheetRegionClassifier {

    /** 投球結果欄の推定 Y 上限（OCR 画像高さに対する比率）。 */
    const val BOWLING_RESULT_Y_MAX_RATIO = 0.55f

    /** 累計スコア欄の推定 Y 下限（OCR 画像高さに対する比率）。 */
    const val CUMULATIVE_SCORE_Y_MIN_RATIO = 0.45f

    fun classify(centerY: Int, ocrHeight: Int): ScoreSheetRegion {
        if (ocrHeight <= 0 || centerY < 0 || centerY > ocrHeight) {
            return ScoreSheetRegion.OUTSIDE_OCR
        }
        val bowlingResultYMaxPx = (ocrHeight * BOWLING_RESULT_Y_MAX_RATIO).toInt()
        val cumulativeScoreYMinPx = (ocrHeight * CUMULATIVE_SCORE_Y_MIN_RATIO).toInt()
        return when {
            centerY <= bowlingResultYMaxPx && centerY >= cumulativeScoreYMinPx ->
                ScoreSheetRegion.OVERLAP_BAND
            centerY <= bowlingResultYMaxPx -> ScoreSheetRegion.BOWLING_RESULT
            centerY >= cumulativeScoreYMinPx -> ScoreSheetRegion.CUMULATIVE_SCORE
            else -> ScoreSheetRegion.OUTSIDE_OCR
        }
    }

    fun classify(cell: OcrBboxCell, ocrHeight: Int): ScoreSheetRegion {
        val centerY = (cell.bbox.top + cell.bbox.bottom) / 2
        return classify(centerY, ocrHeight)
    }
}
