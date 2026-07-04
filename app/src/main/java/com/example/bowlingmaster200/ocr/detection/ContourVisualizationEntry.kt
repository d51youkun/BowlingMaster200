package com.example.bowlingmaster200.ocr.detection

import org.opencv.core.MatOfPoint
import org.opencv.core.Point

/**
 * debugBitmap 用の輪郭可視化ステージ。
 */
internal data class ContourVisualizationEntry(
    val contour: MatOfPoint,
    val orderedQuad: Array<Point>?,
    val stage: Stage,
) {
    enum class Stage {
        /** findContours のみ（赤） */
        FOUND,
        /** approxPolyDP で 4 点化成功（黄） */
        QUAD_APPROX,
        /** ScoreFrameQuadSelector 通過（緑） */
        SELECTOR_PASSED,
    }
}
