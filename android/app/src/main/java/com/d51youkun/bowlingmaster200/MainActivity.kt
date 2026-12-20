package com.d51youkun.bowlingmaster200

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Navy = Color(0xFF1A2645)
private val AccentBlue = Color(0xFF1565C0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = Storage(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = AccentBlue,
                    onPrimary = Color.White,
                    secondary = Navy,
                    background = Color(0xFFF7F9FC),
                    surface = Color.White,
                )
            ) {
                val state = remember { AppState(storage) }
                AppRoot(state)
            }
        }
    }
}

/** 共有状態: 保存済みゲーム、入力中ドラフト、選択タブ（カメラ→入力への引き継ぎ用） */
class AppState(val storage: Storage) {
    var selectedTab by mutableIntStateOf(0)
    var games by mutableStateOf<List<SavedGame>>(emptyList())
        private set
    var frames by mutableStateOf<GameFrames>(emptyFrames())
    var location by mutableStateOf("")
    var laneNumber by mutableStateOf("")
    var ballName by mutableStateOf("")
    var pinsLeftMasks by mutableStateOf<List<Int?>>(List(10) { null })

    init {
        games = storage.loadGames()
        storage.loadDraft()?.let { draft ->
            if (draft.frames.size == 10) {
                frames = Bowling.sanitized(draft.frames)
                location = draft.location
                laneNumber = draft.laneNumber
                ballName = draft.ballName
                if (draft.pinsLeftMasks.size == 10) pinsLeftMasks = draft.pinsLeftMasks
            }
        }
    }

    fun persistDraft() {
        storage.saveDraft(Storage.Draft(frames, location, laneNumber, ballName, pinsLeftMasks))
    }

    fun updateFrames(next: GameFrames) {
        frames = Bowling.sanitized(next)
        persistDraft()
    }

    fun newGame() {
        frames = emptyFrames()
        location = ""; laneNumber = ""; ballName = ""
        pinsLeftMasks = List(10) { null }
        storage.clearDraft()
        persistDraft()
    }

    fun addGame(game: SavedGame) {
        games = (listOf(game) + games).sortedByDescending { it.playedAt }
        storage.saveGames(games)
    }

    fun deleteGame(id: String) {
        games = games.filterNot { it.id == id }
        storage.saveGames(games)
    }

    /** OCRは補助（仕様8-1: Phase1は1フレーム補助）。確認済みフレームを
     *  編集可能なドラフトへ入れ、履歴へ直接保存はしない（仕様13-2）。 */
    fun applyOcrFrame(frameIndex: Int, cells: List<String?>, pinsLeftMask: Int?) {
        if (frameIndex !in 0 until 10) return
        val next = frames.deepCopy()
        next[frameIndex] = cells.toMutableList()
        frames = Bowling.sanitized(next)
        if (pinsLeftMask != null) {
            pinsLeftMasks = pinsLeftMasks.toMutableList().also { it[frameIndex] = pinsLeftMask }
        }
        persistDraft()
        selectedTab = 1
    }
}

@Composable
fun AppRoot(state: AppState) {
    val tabs = listOf("🏠" to "ホーム", "🎳" to "ゲーム", "📷" to "カメラ", "📊" to "統計")
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, (icon, label) ->
                    NavigationBarItem(
                        selected = state.selectedTab == index,
                        onClick = { state.selectedTab = index },
                        icon = { Text(icon, fontSize = 20.sp) },
                        label = { Text(label) },
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.selectedTab) {
                0 -> HomeScreen(state)
                1 -> GameScreen(state)
                2 -> CameraScreen(state)
                else -> StatsScreen(state)
            }
        }
    }
}

// MARK: - スコアボード（入力・詳細で共用）

@Composable
fun Scoreboard(
    frames: GameFrames,
    selected: Pair<Int, Int>? = null,
    onTap: ((Int, Int) -> Unit)? = null,
) {
    val cumulative = Bowling.cumulative(frames)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // 仕様12-8: 全10フレーム同時表示（5×2）
        for (rowStart in listOf(0, 5)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (f in rowStart until rowStart + 5) {
                    Column(
                        Modifier.weight(1f).border(1.dp, AccentBlue.copy(alpha = 0.5f))
                    ) {
                        Text(
                            "${f + 1}F",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().background(Navy).padding(vertical = 3.dp),
                        )
                        Row {
                            for (r in frames[f].indices) {
                                val active = Bowling.isCellActive(frames, f, r)
                                val isSelected = selected?.first == f && selected.second == r
                                Box(
                                    Modifier.weight(1f).height(40.dp)
                                        .background(
                                            when {
                                                isSelected -> AccentBlue.copy(alpha = 0.30f)
                                                active -> Color.Transparent
                                                else -> Color.Gray.copy(alpha = 0.15f)
                                            }
                                        )
                                        .border(
                                            if (isSelected) 2.dp else 0.5.dp,
                                            if (isSelected) AccentBlue else AccentBlue.copy(alpha = 0.35f),
                                        )
                                        .clickable(enabled = active && onTap != null) { onTap?.invoke(f, r) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (active) frames[f][r] ?: "" else "",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Text(
                            cumulative[f]?.toString() ?: "",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().height(26.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatDate(millis: Long): String =
    SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date(millis))

@Composable
fun GameRow(game: SavedGame) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(formatDate(game.playedAt), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            val meta = listOf(
                game.location,
                if (game.laneNumber.isEmpty()) "" else "レーン ${game.laneNumber}",
                game.ballName,
            ).filter { it.isNotEmpty() }.joinToString(" / ")
            if (meta.isNotEmpty()) Text(meta, fontSize = 12.sp, color = Color.Gray)
        }
        Text("${game.totalScore}", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = AccentBlue)
    }
}

// MARK: - ホーム

@Composable
fun HomeScreen(state: AppState) {
    val stats = Bowling.stats(state.games)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("🎳 BowlingMaster200", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "ようこそ！スコア入力・履歴・統計・カメラOCR補助をひとつにまとめたボウリング分析アプリです。",
            color = Color.Gray,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard("保存済みゲーム", "${stats.games} ゲーム", Modifier.weight(1f))
            SummaryCard("アベレージ", if (stats.games == 0) "—" else "%.1f".format(stats.average), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard("ハイスコア", if (stats.games == 0) "—" else "${stats.high}", Modifier.weight(1f))
            SummaryCard("ストライク率", if (stats.games == 0) "—" else "%.1f%%".format(stats.strikePercent), Modifier.weight(1f))
        }
        Button(onClick = { state.selectedTab = 1 }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("ゲームを入力する", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(onClick = { state.selectedTab = 2 }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("スコアシートを撮影して読み取る", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        if (state.games.isNotEmpty()) {
            Text("直近のゲーム", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            state.games.take(5).forEach { GameRow(it) }
        } else {
            Text("まだ保存されたゲームがありません。「ゲーム」タブから入力して保存してみましょう。", color = Color.Gray)
        }
    }
}

@Composable
fun SummaryCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = AccentBlue.copy(alpha = 0.08f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 12.sp, color = Color.Gray)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AccentBlue)
        }
    }
}

// MARK: - ゲーム入力・履歴

private val KEYPAD = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf("X", "/", "DEL"),
    listOf("G", "F", "-"),
)

@Composable
fun Keypad(
    isAllowed: (String) -> Boolean,
    onKey: (String) -> Unit,
    keyHeight: Int = 60,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KEYPAD.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { key ->
                    OutlinedButton(
                        onClick = { onKey(key) },
                        enabled = isAllowed(key),
                        modifier = Modifier.weight(1f).height(keyHeight.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            if (key == "DEL") "⌫" else key,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = when (key) {
                                "X" -> Color(0xFFEF6C00)
                                "/" -> AccentBlue
                                else -> Color.Unspecified
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(state: AppState) {
    var mode by remember { mutableIntStateOf(0) } // 0=入力 1=履歴
    var detailId by remember { mutableStateOf<String?>(null) }
    val detail = state.games.firstOrNull { it.id == detailId }
    if (detail != null) {
        GameDetailScreen(state, detail) { detailId = null }
        return
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ゲーム", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = mode == 0,
                onClick = { mode = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text("入力") }
            SegmentedButton(
                selected = mode == 1,
                onClick = { mode = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text("履歴") }
        }
        if (mode == 0) GameInput(state) else GameHistory(state) { detailId = it }
    }
}

@Composable
fun GameInput(state: AppState) {
    var selected by remember {
        mutableStateOf(Bowling.firstEmptyCell(state.frames) ?: (0 to 0))
    }
    // OCR反映などで選択セルが無効になったら空きセルへ
    if (!Bowling.isCellActive(state.frames, selected.first, selected.second)) {
        Bowling.firstEmptyCell(state.frames)?.let { selected = it }
    }
    var showSaved by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var showNewConfirm by remember { mutableStateOf(false) }

    fun tap(key: String) {
        val sel = selected
        val frames = state.frames.deepCopy()
        if (key == "DEL") {
            // 仕様12-6
            if (frames[sel.first][sel.second] != null) {
                frames[sel.first][sel.second] = null
                state.updateFrames(frames)
            } else {
                Bowling.previousCell(frames, sel.first, sel.second)?.let { prev ->
                    frames[prev.first][prev.second] = null
                    state.updateFrames(frames)
                    selected = prev
                }
            }
            return
        }
        frames[sel.first][sel.second] = key
        val sanitized = Bowling.sanitized(frames)
        state.updateFrames(sanitized)
        selected = Bowling.nextEmptyCell(sanitized, sel.first, sel.second) ?: sel
    }

    fun save() {
        val errors = Bowling.validate(state.frames)
        val total = Bowling.totalScore(state.frames)
        if (errors.isNotEmpty() || total == null) {
            saveError = errors.firstOrNull() ?: "スコアを確定できません"
            state.storage.appendLog("OCR_DEBUG", "save rejected: ${errors.joinToString("; ")}")
            return
        }
        val now = System.currentTimeMillis()
        state.addGame(
            SavedGame(
                playedAt = now,
                location = state.location.trim(),
                laneNumber = state.laneNumber.trim(),
                ballName = state.ballName.trim(),
                totalScore = total,
                createdAt = now,
                frames = state.frames,
                frameRecords = Bowling.frameRecords(state.frames, state.pinsLeftMasks),
            )
        )
        state.newGame()
        selected = 0 to 0
        showSaved = true
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Scoreboard(state.frames, selected) { f, r -> selected = f to r }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("合計", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                Bowling.totalScore(state.frames)?.toString() ?: "—",
                fontSize = 36.sp, fontWeight = FontWeight.Bold, color = AccentBlue,
            )
        }
        Keypad(
            isAllowed = { key ->
                if (key == "DEL") {
                    state.frames[selected.first][selected.second] != null ||
                        Bowling.previousCell(state.frames, selected.first, selected.second) != null
                } else {
                    key in Bowling.allowedSymbols(state.frames, selected.first, selected.second)
                }
            },
            onKey = ::tap,
        )
        OutlinedTextField(
            value = state.location,
            onValueChange = { state.location = it; state.persistDraft() },
            label = { Text("場所（任意）例：〇〇ボウル") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = state.laneNumber,
                onValueChange = { state.laneNumber = it; state.persistDraft() },
                label = { Text("レーン（任意）") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = state.ballName,
                onValueChange = { state.ballName = it; state.persistDraft() },
                label = { Text("ボール（任意）") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { showNewConfirm = true },
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("新規ゲーム", fontSize = 16.sp) }
            Button(
                onClick = ::save,
                enabled = Bowling.isComplete(state.frames),
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("保存", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
        if (!Bowling.isComplete(state.frames)) {
            Text("全フレーム入力すると保存できます。セルをタップすると修正できます。", fontSize = 12.sp, color = Color.Gray)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showSaved) {
        AlertDialog(
            onDismissRequest = { showSaved = false },
            title = { Text("保存しました") },
            text = { Text("履歴と統計に反映されました。") },
            confirmButton = { TextButton(onClick = { showSaved = false }) { Text("OK") } },
        )
    }
    saveError?.let { error ->
        AlertDialog(
            onDismissRequest = { saveError = null },
            title = { Text("保存できません") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = { saveError = null }) { Text("OK") } },
        )
    }
    if (showNewConfirm) {
        AlertDialog(
            onDismissRequest = { showNewConfirm = false },
            title = { Text("新規ゲーム") },
            text = { Text("入力中のスコアを消して新規ゲームにしますか？") },
            confirmButton = {
                TextButton(onClick = {
                    state.newGame(); selected = 0 to 0; showNewConfirm = false
                }) { Text("新規ゲーム", color = Color.Red) }
            },
            dismissButton = { TextButton(onClick = { showNewConfirm = false }) { Text("キャンセル") } },
        )
    }
}

@Composable
fun GameHistory(state: AppState, onOpen: (String) -> Unit) {
    if (state.games.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("保存されたゲームはまだありません", color = Color.Gray)
        }
        return
    }
    var deleteTarget by remember { mutableStateOf<SavedGame?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        state.games.forEach { game ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clickable { onOpen(game.id) }) { GameRow(game) }
                TextButton(onClick = { deleteTarget = game }) { Text("削除", color = Color.Red) }
            }
        }
    }
    deleteTarget?.let { game ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("削除") },
            text = { Text("${formatDate(game.playedAt)} のゲーム（${game.totalScore}）を削除しますか？") },
            confirmButton = {
                TextButton(onClick = { state.deleteGame(game.id); deleteTarget = null }) {
                    Text("削除", color = Color.Red)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("キャンセル") } },
        )
    }
}

@Composable
fun GameDetailScreen(state: AppState, game: SavedGame, onBack: () -> Unit) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← 戻る", fontSize = 16.sp) }
            Spacer(Modifier.weight(1f))
            Text("ゲーム詳細", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(64.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("合計", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("${game.totalScore}", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = AccentBlue)
        }
        Scoreboard(game.frames)
        DetailRow("日時", formatDate(game.playedAt))
        if (game.location.isNotEmpty()) DetailRow("場所", game.location)
        if (game.laneNumber.isNotEmpty()) DetailRow("レーン", game.laneNumber)
        if (game.ballName.isNotEmpty()) DetailRow("ボール", game.ballName)
        game.frameRecords.filter { it.pinsLeftMask != null }.forEach { rec ->
            val suffix = when (rec.spareSuccess) {
                true -> "（スペア成功）"
                false -> "（スペア失敗）"
                null -> ""
            }
            DetailRow("${rec.frameNumber}F 残ピン", pinNames(rec.pinsLeftMask ?: 0) + suffix)
        }
        OutlinedButton(
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("このゲームを削除", color = Color.Red, fontSize = 16.sp) }
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("削除") },
            text = { Text("このゲームを削除しますか？") },
            confirmButton = {
                TextButton(onClick = {
                    state.deleteGame(game.id); showDeleteConfirm = false; onBack()
                }) { Text("削除", color = Color.Red) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("キャンセル") } },
        )
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Color.Gray)
        Spacer(Modifier.weight(1f))
        Text(value)
    }
}

// MARK: - 統計

@Composable
fun StatsScreen(state: AppState) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("統計", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (state.games.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📊", fontSize = 40.sp)
                    Text("データがありません", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "ゲームを保存すると、ここにアベレージやストライク率などが表示されます。",
                        color = Color.Gray, textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            val s = Bowling.stats(state.games)
            Text("スコア", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
            DetailRow("ゲーム数", "${s.games} ゲーム")
            DetailRow("アベレージ", "%.1f".format(s.average))
            DetailRow("ハイスコア", "${s.high}")
            DetailRow("ロースコア", "${s.low}")
            Spacer(Modifier.height(8.dp))
            Text("フレーム内訳", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
            DetailRow("ストライク率", "%.1f%%".format(s.strikePercent))
            DetailRow("スペア率", "%.1f%%".format(s.sparePercent))
            DetailRow("オープン率", "%.1f%%".format(s.openPercent))
        }
    }
}

// MARK: - カメラOCR（仕様8〜10章: Phase1は1フレームOCR補助）

@Composable
fun CameraScreen(state: AppState) {
    val context = LocalContext.current
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var isReading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<OcrCandidate?>(null) }
    var activeFrame by remember { mutableIntStateOf(0) }
    var editCells by remember { mutableStateOf<List<String?>>(listOf(null, null)) }
    var selectedRoll by remember { mutableIntStateOf(0) }
    var pinsLeftMask by remember { mutableStateOf<Int?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var showFramePicker by remember { mutableStateOf(false) }

    fun loadFrame(cand: OcrCandidate, f: Int) {
        activeFrame = f
        editCells = cand.frames[f]
        pinsLeftMask = null
        selectedRoll = cand.frames[f].indices.firstOrNull { r ->
            Bowling.isCellActive(cand.frames, f, r) && cand.frames[f][r] == null
        } ?: 0
    }

    fun startOcr(bitmap: Bitmap) {
        image = bitmap
        isReading = true
        status = null
        candidate = null
        try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    isReading = false
                    val lines = result.textBlocks
                        .flatMap { it.lines }
                        .sortedWith(compareBy({ it.boundingBox?.top ?: 0 }, { it.boundingBox?.left ?: 0 }))
                        .map { it.text }
                    state.storage.appendLog(
                        "OCR_DEBUG",
                        "lines=${lines.size} text=${lines.joinToString(" | ")}"
                    )
                    val parsed = ScoreSheetParser.parse(lines) { cat, msg ->
                        state.storage.appendLog(cat, msg)
                    }
                    if (parsed != null) {
                        candidate = parsed
                        loadFrame(parsed, parsed.activeFrameIndex)
                        status = "候補を読み取りました。確認・修正してから反映してください。"
                    } else {
                        status = "読み取れませんでした。撮り直すか、手入力してください。"
                    }
                }
                .addOnFailureListener { e ->
                    isReading = false
                    state.storage.appendLog("OCR_DEBUG", "ML Kit error: ${e.message}")
                    status = "読み取れませんでした。撮り直すか、手入力してください。"
                }
        } catch (e: Exception) {
            isReading = false
            state.storage.appendLog("OCR_DEBUG", "OCR start failed: ${e.message}")
            status = "読み取れませんでした。撮り直すか、手入力してください。"
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) startOcr(bitmap)
    }
    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bitmap = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
                if (bitmap != null) startOcr(bitmap)
                else status = "写真を読み込めませんでした。手入力してください。"
            } catch (e: Exception) {
                status = "写真を読み込めませんでした。手入力してください。"
            }
        }
    }

    fun tempFrames(): GameFrames {
        val frames = emptyFrames()
        frames[activeFrame] = editCells.toMutableList()
        return frames
    }

    fun cellActive(roll: Int): Boolean = Bowling.isCellActive(tempFrames(), activeFrame, roll)

    fun tapKey(key: String) {
        val cells = editCells.toMutableList()
        if (key == "DEL") {
            if (cells[selectedRoll] != null) {
                cells[selectedRoll] = null
            } else if (selectedRoll > 0) {
                selectedRoll -= 1
                cells[selectedRoll] = null
            }
        } else {
            cells[selectedRoll] = key
        }
        val frames = emptyFrames()
        frames[activeFrame] = cells
        editCells = Bowling.sanitized(frames)[activeFrame]
        if (key != "DEL") {
            // 修正後は次セルへ自動移動（仕様12-5 / 12-10）
            val next = editCells.indices.firstOrNull { r ->
                r > selectedRoll && cellActive(r) && editCells[r] == null
            }
            if (next != null) selectedRoll = next
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("カメラ", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "スコアシートを撮影すると、対象フレームの候補を読み取ります。OCRは補助です。確認・修正してから入力へ反映してください。",
            color = Color.Gray,
        )
        Text("撮影のコツ：シート全体が入るよう真上から、明るい場所で撮ってください。", fontSize = 12.sp, color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { cameraLauncher.launch(null) },
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("📷 撮影する", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            OutlinedButton(
                onClick = { photoLauncher.launch("image/*") },
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("🖼 写真から選ぶ", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
        if (isReading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text("読み取り中…")
            }
        }
        status?.let { Text(it, color = Color(0xFFEF6C00)) }
        image?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "スコアシート写真",
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Fit,
            )
        }

        val cand = candidate
        if (cand != null) {
            // 確認画面（仕様10-1: 対象フレーム・OCR判定結果・残ピン情報を表示）
            Card(
                colors = CardDefaults.cardColors(containerColor = AccentBlue.copy(alpha = 0.05f)),
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("OCR確認", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("対象フレーム")
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(onClick = { showFramePicker = true }) {
                            Text("${activeFrame + 1}F ▾", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text("OCR判定結果（${activeFrame + 1}F）", fontWeight = FontWeight.Bold)
                    val shown = editCells.joinToString(" ") { it ?: "□" }
                    Text(
                        if (editCells.all { it == null }) "読み取れませんでした（空欄から手修正できます）" else shown,
                        fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AccentBlue,
                    )
                    Text(
                        "セルをタップして、下のキーで修正できます。修正後は次セルへ自動で移動します。",
                        fontSize = 12.sp, color = Color.Gray,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        editCells.indices.forEach { r ->
                            val active = cellActive(r)
                            Box(
                                Modifier.weight(1f).height(64.dp)
                                    .background(
                                        when {
                                            selectedRoll == r -> AccentBlue.copy(alpha = 0.30f)
                                            active -> AccentBlue.copy(alpha = 0.06f)
                                            else -> Color.Gray.copy(alpha = 0.15f)
                                        }
                                    )
                                    .border(
                                        if (selectedRoll == r) 2.dp else 1.dp,
                                        if (selectedRoll == r) AccentBlue else AccentBlue.copy(alpha = 0.4f),
                                    )
                                    .clickable(enabled = active) { selectedRoll = r },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (active) editCells[r] ?: "" else "",
                                    fontSize = 30.sp, fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    Keypad(
                        isAllowed = { key ->
                            if (key == "DEL") {
                                editCells.getOrNull(selectedRoll) != null || selectedRoll > 0
                            } else {
                                key in Bowling.allowedSymbols(tempFrames(), activeFrame, selectedRoll)
                            }
                        },
                        onKey = ::tapKey,
                        keyHeight = 52,
                    )
                    Text("残ピン情報", fontWeight = FontWeight.Bold)
                    Text(
                        if (pinsLeftMask == null)
                            "OCRでは残ピンを特定できませんでした。残っているピンをタップして確認してください（任意）。"
                        else "残ピン：${pinNames(pinsLeftMask ?: 0)}",
                        fontSize = 12.sp, color = Color.Gray,
                    )
                    PinDiagram(pinsLeftMask) { pin ->
                        var mask = pinsLeftMask ?: 0
                        mask = mask xor (1 shl (pin - 1))
                        pinsLeftMask = mask
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { pinsLeftMask = 0 }) { Text("残ピンなし") }
                        TextButton(onClick = { pinsLeftMask = null }) { Text("未確認に戻す") }
                    }
                    Button(
                        onClick = {
                            state.applyOcrFrame(activeFrame, editCells, pinsLeftMask)
                            state.storage.appendLog(
                                "SpareSheetPipeline",
                                "applied frame=${activeFrame + 1} cells=" +
                                    editCells.joinToString(",") { it ?: "-" } +
                                    " mask=${pinsLeftMask?.toString() ?: "nil"}"
                            )
                            status = "${activeFrame + 1}Fをゲーム入力へ反映しました。内容を確認してください。"
                        },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("このフレームをゲーム入力へ反映", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { state.selectedTab = 1 },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("反映せず手入力する", fontSize = 16.sp) }
                    var showRaw by remember { mutableStateOf(false) }
                    TextButton(onClick = { showRaw = !showRaw }) {
                        Text(if (showRaw) "OCR生テキストを隠す" else "OCR生テキスト（デバッグ用）")
                    }
                    if (showRaw) {
                        Text(
                            cand.rawText.ifEmpty { "（なし）" },
                            fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        } else if (image != null && !isReading) {
            // 完全失敗フォールバック（仕様9-3）
            Button(
                onClick = { state.selectedTab = 1 },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("手入力する", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }

        TextButton(onClick = { showLog = true }) { Text("デバッグログを表示", fontSize = 12.sp) }
        Spacer(Modifier.height(8.dp))
    }

    if (showFramePicker) {
        AlertDialog(
            onDismissRequest = { showFramePicker = false },
            title = { Text("対象フレーム") },
            text = {
                Column {
                    (0 until 10).forEach { f ->
                        TextButton(
                            onClick = {
                                candidate?.let { loadFrame(it, f) }
                                showFramePicker = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "${f + 1}F" + if (f == activeFrame) " ✓" else "",
                                fontSize = 18.sp,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showFramePicker = false }) { Text("閉じる") } },
        )
    }

    if (showLog) {
        val logText = remember { state.storage.readLog() }
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("デバッグログ") },
            text = {
                Box(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(logText, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "BowlingMaster200 デバッグログ")
                        putExtra(Intent.EXTRA_TEXT, logText)
                    }
                    context.startActivity(Intent.createChooser(intent, "デバッグログを共有"))
                }) { Text("共有") }
            },
            dismissButton = { TextButton(onClick = { showLog = false }) { Text("閉じる") } },
        )
    }
}

@Composable
fun PinDiagram(mask: Int?, onToggle: (Int) -> Unit) {
    val rows = listOf(listOf(7, 8, 9, 10), listOf(4, 5, 6), listOf(2, 3), listOf(1))
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { pin ->
                    val on = (mask ?: 0) and (1 shl (pin - 1)) != 0
                    Box(
                        Modifier.size(52.dp)
                            .clip(CircleShape)
                            .background(if (on) AccentBlue else Color.Gray.copy(alpha = 0.15f))
                            .clickable { onToggle(pin) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$pin",
                            fontWeight = FontWeight.Bold,
                            color = if (on) Color.White else Color.Unspecified,
                        )
                    }
                }
            }
        }
    }
}
