package com.example.bowlingmaster200.ocr.layout

/**
 * BoundingBox 中心座標による行・列クラスタリング結果。
 */
data class LayoutAnalysisResult(
    val rows: List<LayoutRow>,
    val ocrWidth: Int,
    val ocrHeight: Int,
) {
    val elementCount: Int
        get() = rows.sumOf { it.elements.size }

    val flatElements: List<LayoutPositionedElement>
        get() = rows.flatMap { it.elements }
}
