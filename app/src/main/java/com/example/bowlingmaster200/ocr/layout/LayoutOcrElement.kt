package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect

/**
 * Layout Analyzer への入力要素（ML Kit 認識単位）。
 */
data class LayoutOcrElement(
    val text: String,
    val boundingBox: Rect,
    val confidence: Float?,
)
