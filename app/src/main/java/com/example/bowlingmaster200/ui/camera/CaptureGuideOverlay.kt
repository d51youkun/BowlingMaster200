package com.example.bowlingmaster200.ui.camera

import android.graphics.RectF
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.CoordinateTransform
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.image.CaptureGuideFrame

/**
 * カメラプレビュー上の1ゲーム撮影ガイド。
 *
 * DEBUG: ImageAnalysis → PreviewView の [CoordinateTransform] で、
 * OCR パイプラインと同じ oriented 座標系の guideRect / ocrRect を重ねる。
 */
@Composable
fun CaptureGuideOverlay(
    frameReady: Boolean,
    previewView: PreviewView,
    overlayUpdate: OcrPreviewOverlayUpdate?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val mappedRects = if (BuildConfig.DEBUG && overlayUpdate != null) {
                val targetTransform = previewView.outputTransform
                if (targetTransform != null) {
                    val coordinateTransform = CoordinateTransform(
                        overlayUpdate.sourceTransform,
                        targetTransform,
                    )
                    MappedOverlayRects(
                        guideRect = mapRectToCompose(overlayUpdate.guideRect, coordinateTransform),
                        ocrRect = mapRectToCompose(overlayUpdate.ocrRect, coordinateTransform),
                    )
                } else {
                    null
                }
            } else {
                null
            }

            if (mappedRects != null) {
                val guideRect = mappedRects.guideRect
                val ocrRect = mappedRects.ocrRect
                val overlayPath = Path().apply {
                    addRect(Rect(Offset.Zero, size))
                    addRect(guideRect)
                    fillType = PathFillType.EvenOdd
                }
                drawPath(overlayPath, Color.Black.copy(alpha = 0.62f))

                drawRect(
                    color = Color(0xFF00E5FF).copy(alpha = 0.12f),
                    topLeft = ocrRect.topLeft,
                    size = Size(ocrRect.width, ocrRect.height),
                )
                drawRect(
                    color = Color(0xFF00E5FF),
                    topLeft = ocrRect.topLeft,
                    size = Size(ocrRect.width, ocrRect.height),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                    ),
                )

                val borderColor = if (frameReady) Color(0xFF4CAF50) else Color.Red
                drawRect(
                    color = borderColor,
                    topLeft = guideRect.topLeft,
                    size = Size(guideRect.width, guideRect.height),
                    style = Stroke(width = 3.dp.toPx()),
                )
            } else {
                val guideRect = CaptureGuideFrame.toComposeRect(size.width, size.height)
                val overlayPath = Path().apply {
                    addRect(Rect(Offset.Zero, size))
                    addRect(guideRect)
                    fillType = PathFillType.EvenOdd
                }
                drawPath(overlayPath, Color.Black.copy(alpha = 0.62f))
                val borderColor = if (frameReady) Color(0xFF4CAF50) else Color.Red
                drawRect(
                    color = borderColor,
                    topLeft = guideRect.topLeft,
                    size = Size(guideRect.width, guideRect.height),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }

        if (BuildConfig.DEBUG) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "guideRect (緑/赤・OCR同一座標)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF4CAF50),
                )
                Text(
                    text = "ocrRect (水色破線・実切り出し)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF00E5FF),
                )
                if (overlayUpdate != null) {
                    Text(
                        text = "oriented=${overlayUpdate.orientedWidth}x${overlayUpdate.orientedHeight}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

private data class MappedOverlayRects(
    val guideRect: Rect,
    val ocrRect: Rect,
)

private fun mapRectToCompose(
    rect: android.graphics.Rect,
    coordinateTransform: CoordinateTransform,
): Rect {
    val mapped = RectF(
        rect.left.toFloat(),
        rect.top.toFloat(),
        rect.right.toFloat(),
        rect.bottom.toFloat(),
    )
    coordinateTransform.mapRect(mapped)
    return Rect(mapped.left, mapped.top, mapped.right, mapped.bottom)
}
