package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect

/**
 * 行・列インデックス付きのレイアウト要素。
 * OCR 文字列は変更しない。
 */
data class LayoutPositionedElement(
    val text: String,
    val boundingBox: Rect,
    val centerX: Float,
    val centerY: Float,
    val confidence: Float?,
    val rowIndex: Int,
    val columnIndex: Int,
)
