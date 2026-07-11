package com.example.bowlingmaster200.ocr.layout

/**
 * 1 行分のレイアウト要素（列は centerX 昇順）。
 */
data class LayoutRow(
    val rowIndex: Int,
    val elements: List<LayoutPositionedElement>,
)
