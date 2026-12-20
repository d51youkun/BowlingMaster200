package com.d51youkun.bowlingmaster200

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// BowlingMaster200 Android版（新規実装）
// 統合仕様書 docs/BowlingMaster200_SPEC.md v1.2 に従い、
// iOS版1.0.0と同じ仕様解釈で実装する。記号は X / G F - と 1-9 のみ
// （0ボタンなし、ミスは「-」）。

/** frames[0..8] は2セル、frames[9] は3セル。null = 未入力。 */
typealias GameFrames = List<List<String?>>

fun emptyFrames(): MutableList<MutableList<String?>> =
    (0 until 10).map { if (it == 9) mutableListOf<String?>(null, null, null) else mutableListOf<String?>(null, null) }.toMutableList()

fun GameFrames.deepCopy(): MutableList<MutableList<String?>> =
    map { it.toMutableList() }.toMutableList()

/** 仕様7-3 Frameモデル */
data class FrameRecord(
    val frameNumber: Int,
    val firstThrow: String?,
    val secondThrow: String?,
    val thirdThrow: String?,
    val pinsLeftMask: Int?,
    val spareSuccess: Boolean?,
    val strike: Boolean,
    val displaySymbol: String,
)

data class SavedGame(
    val id: String = UUID.randomUUID().toString(),
    val playedAt: Long,
    val location: String,
    val laneNumber: String,
    val ballName: String,
    val totalScore: Int,
    val createdAt: Long,
    val frames: GameFrames,
    val frameRecords: List<FrameRecord>,
)

object Bowling {

    /** セルの倒ピン数。空セルは null。 */
    fun pins(frames: GameFrames, frame: Int, roll: Int): Int? {
        val symbol = frames[frame][roll] ?: return null
        return when (symbol) {
            "X" -> 10
            "G", "F", "-" -> 0
            "/" -> when {
                frame < 9 -> 10 - (pins(frames, frame, 0) ?: 0)
                roll == 1 -> 10 - (pins(frames, 9, 0) ?: 0)
                else -> 10 - (pins(frames, 9, 1) ?: 0)
            }
            else -> symbol.toIntOrNull()
        }
    }

    /** そのセルが今のゲームに存在するか（1-9Fストライクの2投目は無し、
     *  10F3投目はストライク/スペア時のみ）。 */
    fun isCellActive(frames: GameFrames, frame: Int, roll: Int): Boolean {
        if (frame < 9) {
            if (roll == 0) return true
            return frames[frame][0] != "X"
        }
        if (roll < 2) return true
        val first = frames[9][0] ?: return false
        if (first == "X") return true
        if (frames[9][1] == null) return false
        return frames[9][1] == "/"
    }

    /** そのセルに合法的に入力できる記号。 */
    fun allowedSymbols(frames: GameFrames, frame: Int, roll: Int): Set<String> {
        val freshRack = setOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "X", "G", "F", "-")
        fun remainingRack(standing: Int, allowStrike: Boolean = false): Set<String> {
            val s = mutableSetOf("G", "F", "-", "/")
            // 残り全部倒しは通常スペア「/」。X が合法なのは
            // 10Fでストライク後の3投目（新しいラック扱い）だけ。
            if (standing == 10 && allowStrike) s.add("X")
            if (standing > 1) for (d in 1 until standing) s.add(d.toString())
            return s
        }
        if (frame < 9) {
            if (roll == 0) return freshRack
            val first = pins(frames, frame, 0) ?: return emptySet()
            if (first >= 10) return emptySet()
            return remainingRack(10 - first)
        }
        if (roll == 0) return freshRack
        val firstSymbol = frames[9][0] ?: return emptySet()
        val first = pins(frames, 9, 0) ?: return emptySet()
        if (roll == 1) {
            return if (firstSymbol == "X") freshRack else remainingRack(10 - first)
        }
        if (!isCellActive(frames, 9, 2)) return emptySet()
        if (firstSymbol != "X") return freshRack // スペア後の3投目
        val secondSymbol = frames[9][1] ?: return emptySet()
        val second = pins(frames, 9, 1) ?: return emptySet()
        return if (secondSymbol == "X") freshRack else remainingRack(10 - second, allowStrike = true)
    }

    fun isComplete(frames: GameFrames): Boolean {
        for (f in 0 until 10) {
            for (r in frames[f].indices) {
                if (isCellActive(frames, f, r) && frames[f][r] == null) return false
            }
        }
        return frames[9][0] != null && frames[9][1] != null
    }

    /** フレームごとの累計。未確定フレーム以降は null。 */
    fun cumulative(frames: GameFrames): List<Int?> {
        val cells = mutableListOf<Int?>()
        val cellIndex = mutableMapOf<String, Int>()
        for (f in 0 until 10) {
            for (r in frames[f].indices) {
                if (isCellActive(frames, f, r)) {
                    cellIndex["$f-$r"] = cells.size
                    cells.add(pins(frames, f, r))
                }
            }
        }
        fun bonus(afterFrame: Int, count: Int): Int? {
            val i = cellIndex["$afterFrame-0"] ?: return null
            var sum = 0
            for (k in 1..count) {
                if (i + k >= cells.size) return null
                sum += cells[i + k] ?: return null
            }
            return sum
        }
        val result = mutableListOf<Int?>()
        var total = 0
        var determined = true
        for (f in 0 until 9) {
            val first = if (determined) pins(frames, f, 0) else null
            if (!determined || first == null) {
                determined = false; result.add(null); continue
            }
            if (first == 10) {
                val b = bonus(f, 2)
                if (b != null) { total += 10 + b; result.add(total) }
                else { determined = false; result.add(null) }
            } else {
                val second = pins(frames, f, 1)
                when {
                    second == null -> { determined = false; result.add(null) }
                    first + second == 10 -> {
                        val idx = cellIndex["$f-0"] ?: 0
                        val next = if (idx + 2 < cells.size) cells[idx + 2] else null
                        if (next != null) { total += 10 + next; result.add(total) }
                        else { determined = false; result.add(null) }
                    }
                    else -> { total += first + second; result.add(total) }
                }
            }
        }
        if (determined && isComplete(frames)) {
            var sum = 0
            for (r in 0 until 3) {
                if (isCellActive(frames, 9, r)) sum += pins(frames, 9, r) ?: 0
            }
            total += sum
            result.add(total)
        } else {
            result.add(null)
        }
        return result
    }

    fun totalScore(frames: GameFrames): Int? = cumulative(frames).lastOrNull()

    private fun allCells(frames: GameFrames): List<Pair<Int, Int>> =
        (0 until 10).flatMap { f -> frames[f].indices.map { f to it } }

    /** 次の空き有効セル（自動カーソル移動、仕様12-5）。 */
    fun nextEmptyCell(frames: GameFrames, afterFrame: Int, afterRoll: Int): Pair<Int, Int>? {
        val cells = allCells(frames)
        val start = cells.indexOfFirst { it.first == afterFrame && it.second == afterRoll }
        if (start < 0) return null
        for (offset in 1..cells.size) {
            val c = cells[(start + offset) % cells.size]
            if (isCellActive(frames, c.first, c.second) && frames[c.first][c.second] == null) return c
        }
        return null
    }

    fun firstEmptyCell(frames: GameFrames): Pair<Int, Int>? {
        for (f in 0 until 10) for (r in frames[f].indices) {
            if (isCellActive(frames, f, r) && frames[f][r] == null) return f to r
        }
        return null
    }

    /** 前の有効セル（仕様12-6 DEL）。 */
    fun previousCell(frames: GameFrames, beforeFrame: Int, beforeRoll: Int): Pair<Int, Int>? {
        val cells = allCells(frames)
        val start = cells.indexOfFirst { it.first == beforeFrame && it.second == beforeRoll }
        if (start < 0) return null
        for (i in start - 1 downTo 0) {
            val c = cells[i]
            if (isCellActive(frames, c.first, c.second)) return c
        }
        return null
    }

    /** 編集で違法になった同フレーム内セルを消す。 */
    fun sanitized(input: GameFrames): MutableList<MutableList<String?>> {
        val frames = input.deepCopy()
        for (f in 0 until 10) {
            for (r in frames[f].indices) {
                val entry = frames[f][r] ?: continue
                if (!isCellActive(frames, f, r) || entry !in allowedSymbols(frames, f, r)) {
                    frames[f][r] = null
                }
            }
        }
        return frames
    }

    /** 保存前チェック（仕様10-4 / 13-3）。空 = 正常。 */
    fun validate(frames: GameFrames): List<String> {
        if (frames.size != 10) return listOf("フレーム数が不正です")
        val errors = mutableListOf<String>()
        for (f in 0 until 10) {
            val expected = if (f == 9) 3 else 2
            if (frames[f].size != expected) {
                errors.add("${f + 1}フレームのセル数が不正です"); continue
            }
            for (r in frames[f].indices) {
                val active = isCellActive(frames, f, r)
                if (active && frames[f][r] == null) errors.add("${f + 1}フレーム${r + 1}投目が未入力です")
                if (!active && frames[f][r] != null) errors.add("${f + 1}フレーム${r + 1}投目は入力できません")
                val entry = frames[f][r]
                if (entry != null && entry !in allowedSymbols(frames, f, r)) {
                    errors.add("${f + 1}フレーム${r + 1}投目の記号「$entry」が不正です")
                }
            }
        }
        if (errors.isEmpty() && totalScore(frames) == null) errors.add("スコアを確定できません")
        return errors
    }

    fun frameRecords(frames: GameFrames, pinsLeftMasks: List<Int?>): List<FrameRecord> =
        (0 until 10).map { f ->
            val symbols = frames[f]
            val isStrike = symbols.firstOrNull() == "X"
            val spare: Boolean? = when {
                isStrike -> null
                symbols.size > 1 && symbols[1] != null -> symbols[1] == "/"
                else -> null
            }
            FrameRecord(
                frameNumber = f + 1,
                firstThrow = symbols.getOrNull(0),
                secondThrow = symbols.getOrNull(1),
                thirdThrow = symbols.getOrNull(2),
                pinsLeftMask = pinsLeftMasks.getOrNull(f),
                spareSuccess = spare,
                strike = isStrike,
                displaySymbol = symbols.filterNotNull().joinToString(" "),
            )
        }

    data class Stats(
        val games: Int = 0,
        val average: Double = 0.0,
        val high: Int = 0,
        val low: Int = 0,
        val strikePercent: Double = 0.0,
        val sparePercent: Double = 0.0,
        val openPercent: Double = 0.0,
    )

    fun stats(games: List<SavedGame>): Stats {
        if (games.isEmpty()) return Stats()
        var strikes = 0; var spares = 0; var opens = 0
        for (game in games) {
            for (f in 0 until 10) {
                when {
                    game.frames[f].getOrNull(0) == "X" -> strikes++
                    game.frames[f].getOrNull(1) == "/" -> spares++
                    else -> opens++
                }
            }
        }
        val totalFrames = (games.size * 10).toDouble()
        return Stats(
            games = games.size,
            average = games.sumOf { it.totalScore }.toDouble() / games.size,
            high = games.maxOf { it.totalScore },
            low = games.minOf { it.totalScore },
            strikePercent = strikes / totalFrames * 100,
            sparePercent = spares / totalFrames * 100,
            openPercent = opens / totalFrames * 100,
        )
    }
}

/** "7・10" 形式の残ピン表示。 */
fun pinNames(mask: Int): String {
    if (mask == 0) return "なし"
    return (1..10).filter { mask and (1 shl (it - 1)) != 0 }.joinToString("・")
}

// MARK: - OCR候補パーサー（新規実装。ML Kitの行テキストから記号行を読む）

data class OcrCandidate(
    val frames: GameFrames,
    val rawText: String,
    val activeFrameIndex: Int,
    val tokenCount: Int,
)

object ScoreSheetParser {
    fun parse(lines: List<String>, log: (String, String) -> Unit): OcrCandidate? {
        // ヘッダー/フッター（Tel/Fax・電話番号・住所・日付等）は候補から除外。
        // 実機で「Tel/Fax」の文字を拾って 1F: F X という不正候補になった対策。
        val bodyLines = lines.filterNot { isHeaderFooter(it) }
        log("LayoutAnalysis", "headerFooterExcluded=${lines.size - bodyLines.size}")
        val lineTokens = bodyLines.map { tokens(normalize(it)) }
        val symbolLines = lineTokens.filter { it.contains("X") || it.contains("/") || it.size >= 4 }
        val chosen = if (symbolLines.isEmpty()) lineTokens else symbolLines
        val allTokens = chosen.flatten()
        log("LayoutAnalysis", "lines=${lines.size} symbolLines=${symbolLines.size}")
        log("SymbolRowAnalysis", "tokens=${allTokens.joinToString(" ")}")
        if (allTokens.isEmpty()) return null

        var frames = emptyFrames()
        var cursor = Bowling.firstEmptyCell(frames)
        var placed = 0
        for (token in allTokens) {
            val cell = cursor ?: break
            if (token in Bowling.allowedSymbols(frames, cell.first, cell.second)) {
                frames[cell.first][cell.second] = token
                placed++
                frames = Bowling.sanitized(frames)
                cursor = Bowling.nextEmptyCell(frames, cell.first, cell.second)
            }
            // 合法に入らないトークンは飛ばす（部分失敗＝空欄で手修正、仕様9-2）
        }
        if (placed == 0) return null
        var active = 9
        for (f in 0 until 10) {
            val hasEntry = frames[f].any { it != null }
            val finished = frames[f].indices.all { r ->
                !Bowling.isCellActive(frames, f, r) || frames[f][r] != null
            }
            if (hasEntry && !finished) { active = f; break }
            if (!hasEntry) { active = maxOf(0, f - 1); break }
        }
        log("SpareSheetPipeline", "placed=$placed activeFrame=${active + 1}")
        return OcrCandidate(frames, bodyLines.joinToString("\n"), active, placed)
    }

    private fun isHeaderFooter(line: String): Boolean {
        val s = line.uppercase()
        val keywords = listOf(
            "TEL", "FAX", "HTTP", "WWW", "@", "電話", "住所", "日付",
            "〒", "株式会社", "ボウル", "BOWL", "LANE", "レーン",
            "NAME", "名前", "DATE", "TIME", "時刻", "TOTAL", "合計",
        )
        if (keywords.any { s.contains(it) }) return true
        // 電話番号・日付らしい並び（数字と - / の長い列）
        if (Regex("""\d{2,4}[-/]\d{2,4}[-/]\d{2,4}""").containsMatchIn(s)) return true
        if (Regex("""0\d{1,4}-\d{2,4}-\d{3,4}""").containsMatchIn(s)) return true
        // 記号以外の英字が多い行は見出し・注釈とみなす
        val letters = s.count { it in 'A'..'Z' && it !in "XGF" }
        if (letters >= 3) return true
        return false
    }

    private fun normalize(line: String): String {
        var s = line.uppercase()
        // 実物シートの黒三角形: スペア=2投目欄の右向き三角形、
        // ストライク=左右2つの三角形（蝶ネクタイ型）。
        // OCRがグリフとして返した場合だけ読み替える（捏造しない）。
        s = s.replace("◀▶", " X ").replace("▶◀", " X ")
            .replace("><", " X ").replace("<>", " X ").replace("⋈", " X ")
            .replace("▲", " / ").replace("△", " / ").replace("▶", " / ")
        val map = mapOf(
            "×" to "X", "✕" to "X", "✗" to "X", "Ｘ" to "X",
            "／" to "/", "Ｇ" to "G", "Ｆ" to "F",
            "－" to "-", "–" to "-", "—" to "-", "ー" to "-",
            "０" to "0", "１" to "1", "２" to "2", "３" to "3", "４" to "4",
            "５" to "5", "６" to "6", "７" to "7", "８" to "8", "９" to "9",
        )
        for ((k, v) in map) s = s.replace(k, v)
        return s
    }

    /** 複数桁数字（累計・日付）は無視。単独の0はミス「-」。 */
    private fun tokens(line: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c.isDigit()) {
                var j = i
                while (j < line.length && line[j].isDigit()) j++
                if (j - i == 1) out.add(if (c == '0') "-" else c.toString())
                i = j
            } else if (c in "XGF/-") {
                out.add(c.toString()); i++
            } else i++
        }
        return out
    }
}

// MARK: - 永続化（端末内JSON。更新で消えない）

class Storage(context: Context) {
    private val dir: File = context.filesDir
    private val gamesFile get() = File(dir, "games.json")
    private val draftFile get() = File(dir, "draft.json")
    private val logFile get() = File(dir, "debug.log")

    fun loadGames(): List<SavedGame> = try {
        if (!gamesFile.exists()) emptyList()
        else {
            val arr = JSONArray(gamesFile.readText())
            (0 until arr.length()).map { decodeGame(arr.getJSONObject(it)) }
                .sortedByDescending { it.playedAt }
        }
    } catch (e: Exception) {
        appendLog("OCR_DEBUG", "loadGames failed: ${e.message}")
        emptyList()
    }

    fun saveGames(games: List<SavedGame>) {
        try {
            val arr = JSONArray()
            games.forEach { arr.put(encodeGame(it)) }
            writeAtomic(gamesFile, arr.toString())
        } catch (e: Exception) {
            appendLog("OCR_DEBUG", "saveGames failed: ${e.message}")
        }
    }

    data class Draft(
        val frames: GameFrames,
        val location: String,
        val laneNumber: String,
        val ballName: String,
        val pinsLeftMasks: List<Int?>,
    )

    fun loadDraft(): Draft? = try {
        if (!draftFile.exists()) null
        else {
            val o = JSONObject(draftFile.readText())
            Draft(
                frames = decodeFrames(o.getJSONArray("frames")),
                location = o.optString("location"),
                laneNumber = o.optString("laneNumber"),
                ballName = o.optString("ballName"),
                pinsLeftMasks = decodeMasks(o.optJSONArray("pinsLeftMasks")),
            )
        }
    } catch (e: Exception) { null }

    fun saveDraft(draft: Draft) {
        try {
            val o = JSONObject()
                .put("frames", encodeFrames(draft.frames))
                .put("location", draft.location)
                .put("laneNumber", draft.laneNumber)
                .put("ballName", draft.ballName)
                .put("pinsLeftMasks", encodeMasks(draft.pinsLeftMasks))
            writeAtomic(draftFile, o.toString())
        } catch (e: Exception) { /* ドラフト保存失敗で落とさない（仕様13-4） */ }
    }

    fun clearDraft() { try { draftFile.delete() } catch (e: Exception) {} }

    /** デバッグログ（仕様14: 本番でも保持、操作を妨げない） */
    fun appendLog(category: String, message: String) {
        try {
            val ts = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.JAPAN).format(Date())
            logFile.appendText("$ts [$category] $message\n")
        } catch (e: Exception) { }
    }

    fun readLog(): String = try {
        if (logFile.exists()) logFile.readText().ifBlank { "（ログはまだありません）" }
        else "（ログはまだありません）"
    } catch (e: Exception) { "（ログを読めませんでした）" }

    fun logFile(): File = logFile

    private fun writeAtomic(file: File, text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    private fun encodeFrames(frames: GameFrames): JSONArray {
        val arr = JSONArray()
        for (frame in frames) {
            val fa = JSONArray()
            for (cell in frame) fa.put(cell ?: JSONObject.NULL)
            arr.put(fa)
        }
        return arr
    }

    private fun decodeFrames(arr: JSONArray): GameFrames =
        (0 until arr.length()).map { f ->
            val fa = arr.getJSONArray(f)
            (0 until fa.length()).map { r -> if (fa.isNull(r)) null else fa.optString(r).ifEmpty { null } }
        }

    private fun encodeMasks(masks: List<Int?>): JSONArray {
        val arr = JSONArray()
        masks.forEach { arr.put(it ?: JSONObject.NULL) }
        return arr
    }

    private fun decodeMasks(arr: JSONArray?): List<Int?> {
        if (arr == null) return List(10) { null }
        return (0 until arr.length()).map { if (arr.isNull(it)) null else arr.optInt(it) }
    }

    private fun encodeGame(g: SavedGame): JSONObject {
        val records = JSONArray()
        g.frameRecords.forEach { r ->
            records.put(
                JSONObject()
                    .put("frameNumber", r.frameNumber)
                    .put("firstThrow", r.firstThrow ?: JSONObject.NULL)
                    .put("secondThrow", r.secondThrow ?: JSONObject.NULL)
                    .put("thirdThrow", r.thirdThrow ?: JSONObject.NULL)
                    .put("pinsLeftMask", r.pinsLeftMask ?: JSONObject.NULL)
                    .put("spareSuccess", r.spareSuccess ?: JSONObject.NULL)
                    .put("strike", r.strike)
                    .put("displaySymbol", r.displaySymbol)
            )
        }
        return JSONObject()
            .put("id", g.id)
            .put("playedAt", g.playedAt)
            .put("location", g.location)
            .put("laneNumber", g.laneNumber)
            .put("ballName", g.ballName)
            .put("totalScore", g.totalScore)
            .put("createdAt", g.createdAt)
            .put("frames", encodeFrames(g.frames))
            .put("frameRecords", records)
    }

    private fun decodeGame(o: JSONObject): SavedGame {
        val frames = decodeFrames(o.getJSONArray("frames"))
        val recordsArr = o.optJSONArray("frameRecords")
        val records = if (recordsArr == null) {
            Bowling.frameRecords(frames, List(10) { null })
        } else {
            (0 until recordsArr.length()).map { i ->
                val r = recordsArr.getJSONObject(i)
                FrameRecord(
                    frameNumber = r.optInt("frameNumber", i + 1),
                    firstThrow = if (r.isNull("firstThrow")) null else r.optString("firstThrow"),
                    secondThrow = if (r.isNull("secondThrow")) null else r.optString("secondThrow"),
                    thirdThrow = if (r.isNull("thirdThrow")) null else r.optString("thirdThrow"),
                    pinsLeftMask = if (r.isNull("pinsLeftMask")) null else r.optInt("pinsLeftMask"),
                    spareSuccess = if (r.isNull("spareSuccess")) null else r.optBoolean("spareSuccess"),
                    strike = r.optBoolean("strike"),
                    displaySymbol = r.optString("displaySymbol"),
                )
            }
        }
        return SavedGame(
            id = o.optString("id", UUID.randomUUID().toString()),
            playedAt = o.optLong("playedAt"),
            location = o.optString("location"),
            laneNumber = o.optString("laneNumber"),
            ballName = o.optString("ballName"),
            totalScore = o.optInt("totalScore"),
            createdAt = o.optLong("createdAt"),
            frames = frames,
            frameRecords = records,
        )
    }
}
