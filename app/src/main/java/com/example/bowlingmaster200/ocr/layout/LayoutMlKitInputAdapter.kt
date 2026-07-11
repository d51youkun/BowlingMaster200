package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect
import com.google.mlkit.vision.text.Text

/**
 * ML Kit [Text] から [LayoutOcrElement] 一覧を抽出する。
 *
 * - line に element がある場合は element を採用
 * - element が空の line のみ line を採用
 * - 同一 bbox は 1 件に dedupe
 */
internal object LayoutMlKitInputAdapter {

    fun extract(visionText: Text): List<LayoutOcrElement> {
        val elements = mutableListOf<LayoutOcrElement>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                if (line.elements.isNotEmpty()) {
                    for (element in line.elements) {
                        toElement(element.text, element.boundingBox, elementConfidence(element))
                            ?.let { elements.add(it) }
                    }
                } else {
                    toElement(line.text, line.boundingBox, confidence = null)
                        ?.let { elements.add(it) }
                }
            }
        }
        return dedupeByBbox(elements)
    }

    private fun toElement(
        text: String,
        bbox: Rect?,
        confidence: Float?,
    ): LayoutOcrElement? {
        if (text.isBlank() || bbox == null) return null
        return LayoutOcrElement(
            text = text,
            boundingBox = Rect(bbox),
            confidence = confidence,
        )
    }

    private fun elementConfidence(element: Text.Element): Float? {
        val symbols = element.symbols
        if (symbols.isEmpty()) return null
        val confidences = symbols.mapNotNull { symbol ->
            runCatching { symbol.confidence }.getOrNull()
        }
        if (confidences.isEmpty()) return null
        return confidences.average().toFloat()
    }

    private fun dedupeByBbox(elements: List<LayoutOcrElement>): List<LayoutOcrElement> {
        val seen = linkedSetOf<String>()
        return elements.filter { element ->
            val bbox = element.boundingBox
            val key = "${bbox.left},${bbox.top},${bbox.right},${bbox.bottom}"
            seen.add(key)
        }
    }
}
