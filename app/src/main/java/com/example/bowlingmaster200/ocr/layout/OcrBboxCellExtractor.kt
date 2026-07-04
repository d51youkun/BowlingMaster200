package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect
import com.google.mlkit.vision.text.Text

/**
 * ML Kit block / line / element 階層を flatten し [OcrBboxCell] リストを返す（Step1 データ取得）。
 *
 * - line に element がある場合は element を採用
 * - element が空の line のみ line を採用
 * - 同一 bbox は 1 件に dedupe
 */
object OcrBboxCellExtractor {

    fun extract(
        visionText: Text,
        ocrWidth: Int,
        ocrHeight: Int,
    ): List<OcrBboxCell> {
        if (ocrWidth <= 0 || ocrHeight <= 0) return emptyList()

        val cells = mutableListOf<OcrBboxCell>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                if (line.elements.isNotEmpty()) {
                    for (element in line.elements) {
                        toCell(
                            text = element.text,
                            bbox = element.boundingBox,
                            ocrWidth = ocrWidth,
                            ocrHeight = ocrHeight,
                            source = OcrBboxCell.Source.ELEMENT,
                        )?.let { cells.add(it) }
                    }
                } else {
                    toCell(
                        text = line.text,
                        bbox = line.boundingBox,
                        ocrWidth = ocrWidth,
                        ocrHeight = ocrHeight,
                        source = OcrBboxCell.Source.LINE,
                    )?.let { cells.add(it) }
                }
            }
        }

        return dedupeByBbox(cells)
            .sortedWith(
                compareBy(
                    { it.bbox.top },
                    { it.bbox.left },
                ),
            )
            .map { cell ->
                cell.copy(region = ScoreSheetRegionClassifier.classify(cell, ocrHeight))
            }
    }

    private fun toCell(
        text: String,
        bbox: Rect?,
        ocrWidth: Int,
        ocrHeight: Int,
        source: OcrBboxCell.Source,
    ): OcrBboxCell? {
        if (text.isBlank() || bbox == null) return null
        val cx = (bbox.left + bbox.right) / 2f
        val cy = (bbox.top + bbox.bottom) / 2f
        return OcrBboxCell(
            text = text.trim(),
            bbox = Rect(bbox),
            normCenterX = cx / ocrWidth,
            normCenterY = cy / ocrHeight,
            source = source,
            region = ScoreSheetRegion.OUTSIDE_OCR,
        )
    }

    private fun dedupeByBbox(cells: List<OcrBboxCell>): List<OcrBboxCell> {
        val seen = linkedSetOf<String>()
        return cells.filter { cell ->
            val key = "${cell.bbox.left},${cell.bbox.top},${cell.bbox.right},${cell.bbox.bottom}"
            seen.add(key)
        }
    }
}
