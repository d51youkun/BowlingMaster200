package com.example.bowlingmaster200.ocr.service

import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import com.google.mlkit.vision.text.Text

/**
 * ML Kit [Text] の block / line / element 階層を調査用に Logcat へ出力する。
 * OCR 結果・解析ロジックには使用しない。
 */
internal object MlKitTextStructureLog {

    private const val TAG = "MlKitTextStructure"

    fun log(visionText: Text) {
        if (!BuildConfig.DEBUG) return

        val blocks = visionText.textBlocks
        val blockCount = blocks.size
        var lineCount = 0
        var elementCount = 0
        blocks.forEach { block ->
            lineCount += block.lines.size
            block.lines.forEach { line ->
                elementCount += line.elements.size
            }
        }

        Log.d(
            TAG,
            buildString {
                appendLine("[MlKitTextStructure]")
                appendLine("Blocks = $blockCount")
                appendLine("Lines = $lineCount")
                appendLine("Elements = $elementCount")
            },
        )

        if (blocks.isEmpty()) {
            Log.d(TAG, "[MlKitTextStructure] (no blocks)")
            return
        }

        blocks.forEachIndexed { blockIndex, block ->
            Log.d(
                TAG,
                buildString {
                    appendLine("[MlKitTextStructure] Block [$blockIndex/$blockCount]")
                    appendLine("  boundingBox=${block.boundingBox}")
                    appendLine("  text=\"${block.text}\"")

                    val lines = block.lines
                    lines.forEachIndexed { lineIndex, line ->
                        appendLine("  Line [$lineIndex/${lines.size}]")
                        appendLine("    boundingBox=${line.boundingBox}")
                        appendLine("    text=\"${line.text}\"")

                        val elements = line.elements
                        elements.forEachIndexed { elementIndex, element ->
                            appendLine("    Element [$elementIndex/${elements.size}]")
                            appendLine("      boundingBox=${element.boundingBox}")
                            appendLine("      text=\"${element.text}\"")
                            appendLine("      confidence=${formatElementConfidence(element)}")
                        }
                    }
                },
            )
        }
    }

    private fun formatElementConfidence(element: Text.Element): String {
        val symbols = element.symbols
        if (symbols.isEmpty()) return "n/a"
        val confidences = symbols.mapNotNull { symbol ->
            runCatching { symbol.confidence }.getOrNull()
        }
        if (confidences.isEmpty()) return "n/a"
        return "%.3f".format(confidences.average())
    }
}
