package com.example.bowlingmaster200.ui.camera

import android.graphics.Rect
import androidx.camera.view.transform.OutputTransform

/**
 * ImageAnalysis フレームから算出した OCR 領域（oriented 座標系）と Preview への変換情報。
 * DEBUG オーバーレイ専用。OCR パイプラインには使用しない。
 */
data class OcrPreviewOverlayUpdate(
    val sourceTransform: OutputTransform,
    val orientedWidth: Int,
    val orientedHeight: Int,
    val guideRect: Rect,
    val ocrRect: Rect,
)
