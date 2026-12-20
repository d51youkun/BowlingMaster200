import SwiftUI

// MARK: - Scoreboard (shared by input, history detail, OCR preview)

struct ScoreboardView: View {
    var frames: GameFrames
    var selected: (Int, Int)? = nil
    var onTap: ((Int, Int) -> Void)? = nil

    var body: some View {
        let cumulative = Bowling.cumulative(frames: frames)
        // Spec 12-8: all 10 frames visible at the same time (5 x 2).
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: 5), spacing: 4) {
            ForEach(0..<10, id: \.self) { f in
                VStack(spacing: 0) {
                    Text("\(f + 1)F")
                        .font(.caption.bold())
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 3)
                        .background(Color(red: 0.10, green: 0.15, blue: 0.27))
                    HStack(spacing: 0) {
                        ForEach(0..<frames[f].count, id: \.self) { r in
                            cell(frame: f, roll: r)
                        }
                    }
                    Text(cumulative[f].map(String.init) ?? "")
                        .font(.headline)
                        .frame(height: 26)
                        .frame(maxWidth: .infinity)
                }
                .overlay(Rectangle().stroke(Color.blue.opacity(0.5), lineWidth: 1))
            }
        }
    }

    @ViewBuilder
    private func cell(frame f: Int, roll r: Int) -> some View {
        let active: Bool = Bowling.isCellActive(frames: frames, frame: f, roll: r)
        let isSelected: Bool = selected?.0 == f && selected?.1 == r
        let symbol: String = active ? (frames[f][r]?.symbol ?? "") : ""
        let bg: Color = isSelected ? Color.blue.opacity(0.30)
            : (active ? Color.clear : Color.gray.opacity(0.15))
        let stroke: Color = isSelected ? Color.blue : Color.blue.opacity(0.35)
        let lineWidth: CGFloat = isSelected ? 2 : 0.5
        Text(symbol)
            .font(.title3.bold())
            .frame(maxWidth: .infinity)
            .frame(height: 40)
            .background(bg)
            .overlay(Rectangle().stroke(stroke, lineWidth: lineWidth))
            .contentShape(Rectangle())
            .onTapGesture {
                if active { onTap?(f, r) }
            }
            .accessibilityLabel("\(f + 1)フレーム \(r + 1)投目 \(frames[f][r]?.symbol ?? "未入力")")
    }
}

// MARK: - Home

struct HomeView: View {
    @EnvironmentObject var state: AppState

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("🎳 BowlingMaster200")
                            .font(.largeTitle.bold())
                        Text("ようこそ！スコア入力・履歴・統計・カメラOCR補助をひとつにまとめたボウリング分析アプリです。")
                            .foregroundStyle(.secondary)
                    }

                    let stats = Bowling.stats(games: state.store.games)
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                        summaryCard(title: "保存済みゲーム", value: "\(stats.games) ゲーム")
                        summaryCard(title: "アベレージ", value: stats.games == 0 ? "—" : String(format: "%.1f", stats.average))
                        summaryCard(title: "ハイスコア", value: stats.games == 0 ? "—" : "\(stats.high)")
                        summaryCard(title: "ストライク率", value: stats.games == 0 ? "—" : String(format: "%.1f%%", stats.strikePercent))
                    }

                    Button {
                        state.selectedTab = 1
                    } label: {
                        Label("ゲームを入力する", systemImage: "pencil.and.list.clipboard")
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)

                    Button {
                        state.selectedTab = 2
                    } label: {
                        Label("スコアシートを撮影して読み取る", systemImage: "camera.fill")
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.large)

                    if !state.store.games.isEmpty {
                        Text("直近のゲーム").font(.title3.bold())
                        ForEach(state.store.games.prefix(5)) { game in
                            gameRow(game)
                        }
                    } else {
                        Text("まだ保存されたゲームがありません。「ゲーム」タブから入力して保存してみましょう。")
                            .foregroundStyle(.secondary)
                    }
                }
                .padding()
            }
            .navigationTitle("ホーム")
        }
    }

    private func summaryCard(title: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            Text(value).font(.title2.bold()).foregroundStyle(.blue)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding()
        .background(Color.blue.opacity(0.08))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

@ViewBuilder
func gameRow(_ game: SavedGame) -> some View {
    HStack {
        VStack(alignment: .leading, spacing: 2) {
            Text(game.playedAt.formatted(date: .abbreviated, time: .shortened))
                .font(.subheadline.bold())
            let meta = [game.location,
                        game.laneNumber.isEmpty ? "" : "レーン \(game.laneNumber)",
                        game.ballName]
                .filter { !$0.isEmpty }
                .joined(separator: " / ")
            if !meta.isEmpty {
                Text(meta).font(.caption).foregroundStyle(.secondary)
            }
        }
        Spacer()
        Text("\(game.totalScore)")
            .font(.title.bold())
            .foregroundStyle(.blue)
    }
    .padding(.vertical, 4)
}

// MARK: - Game input + history

struct GameView: View {
    @EnvironmentObject var state: AppState
    @State private var mode = 0 // 0 = 入力, 1 = 履歴
    @State private var selected: (Int, Int)? = nil
    @State private var showSaved = false
    @State private var saveError: String? = nil
    @State private var showNewConfirm = false

    // Spec 12-3 keypad layout.
    private let keys: [[String]] = [
        ["1", "2", "3"],
        ["4", "5", "6"],
        ["7", "8", "9"],
        ["X", "/", "DEL"],
        ["G", "F", "-"],
    ]

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Picker("", selection: $mode) {
                    Text("入力").tag(0)
                    Text("履歴").tag(1)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                if mode == 0 {
                    inputView
                } else {
                    historyView
                }
            }
            .navigationTitle("ゲーム")
            .alert("保存できません", isPresented: Binding(
                get: { saveError != nil },
                set: { if !$0 { saveError = nil } }
            )) {
                Button("OK", role: .cancel) { saveError = nil }
            } message: {
                Text(saveError ?? "")
            }
            .alert("保存しました", isPresented: $showSaved) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("履歴と統計に反映されました。")
            }
            .confirmationDialog("入力中のスコアを消して新規ゲームにしますか？",
                                isPresented: $showNewConfirm, titleVisibility: .visible) {
                Button("新規ゲーム", role: .destructive) {
                    state.newGame()
                    selected = (0, 0)
                }
                Button("キャンセル", role: .cancel) {}
            }
            .onAppear {
                if selected == nil {
                    selected = Bowling.firstEmptyCell(frames: state.frames) ?? (0, 0)
                }
            }
            .onChange(of: state.frames) { _, newFrames in
                // Keep the cursor on a live cell (e.g. after OCR import).
                if let sel = selected,
                   !Bowling.isCellActive(frames: newFrames, frame: sel.0, roll: sel.1) {
                    selected = Bowling.firstEmptyCell(frames: newFrames)
                }
            }
        }
    }

    private var inputView: some View {
        ScrollView {
            VStack(spacing: 16) {
                ScoreboardView(frames: state.frames, selected: selected) { f, r in
                    selected = (f, r)
                }
                .padding(.horizontal)

                HStack {
                    Text("合計")
                        .font(.headline)
                    Spacer()
                    Text(Bowling.totalScore(frames: state.frames).map(String.init) ?? "—")
                        .font(.largeTitle.bold())
                        .foregroundStyle(.blue)
                }
                .padding(.horizontal)

                // Keypad: large one-hand-friendly buttons, no 0 key.
                VStack(spacing: 10) {
                    ForEach(keys, id: \.self) { row in
                        HStack(spacing: 10) {
                            ForEach(row, id: \.self) { key in
                                keyButton(key)
                            }
                        }
                    }
                }
                .padding(.horizontal)

                VStack(spacing: 10) {
                    TextField("場所（任意）例：〇〇ボウル", text: $state.location)
                    HStack(spacing: 10) {
                        TextField("レーン（任意）", text: $state.laneNumber)
                            .keyboardType(.numberPad)
                        TextField("ボール（任意）", text: $state.ballName)
                    }
                }
                .textFieldStyle(.roundedBorder)
                .padding(.horizontal)

                HStack(spacing: 12) {
                    Button(role: .destructive) {
                        showNewConfirm = true
                    } label: {
                        Label("新規ゲーム", systemImage: "plus.circle")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.large)

                    Button {
                        save()
                    } label: {
                        Label("保存", systemImage: "square.and.arrow.down")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                    .disabled(!Bowling.isComplete(frames: state.frames))
                }
                .padding(.horizontal)

                if !Bowling.isComplete(frames: state.frames) {
                    Text("全フレーム入力すると保存できます。セルをタップすると修正できます。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.vertical)
        }
    }

    @ViewBuilder
    private func keyButton(_ key: String) -> some View {
        let allowed: Bool = {
            guard let sel = selected else { return false }
            if key == "DEL" {
                return state.frames[sel.0][sel.1] != nil
                    || Bowling.previousCell(frames: state.frames, beforeFrame: sel.0, beforeRoll: sel.1) != nil
            }
            return Bowling.allowedSymbols(frames: state.frames, frame: sel.0, roll: sel.1).contains(key)
        }()
        Button {
            tap(key)
        } label: {
            Text(key == "DEL" ? "⌫" : key)
                .font(.title2.bold())
                .frame(maxWidth: .infinity)
                .frame(height: 60)
        }
        .buttonStyle(.bordered)
        .tint(key == "X" ? .orange : (key == "/" ? .blue : .primary))
        .disabled(!allowed)
        .accessibilityLabel(key == "DEL" ? "削除" : key)
    }

    private func tap(_ key: String) {
        guard let sel = selected else { return }
        var frames = state.frames
        if key == "DEL" {
            // Spec 12-6: value present -> delete it; empty -> move to
            // the previous cell and delete that.
            if frames[sel.0][sel.1] != nil {
                frames[sel.0][sel.1] = nil
                state.frames = Bowling.sanitized(frames)
            } else if let prev = Bowling.previousCell(frames: frames, beforeFrame: sel.0, beforeRoll: sel.1) {
                frames[prev.0][prev.1] = nil
                state.frames = Bowling.sanitized(frames)
                selected = prev
            }
            return
        }
        frames[sel.0][sel.1] = RollEntry(symbol: key)
        frames = Bowling.sanitized(frames)
        state.frames = frames
        selected = Bowling.nextEmptyCell(frames: frames, afterFrame: sel.0, afterRoll: sel.1) ?? sel
    }

    private func save() {
        // Spec 10-4 / 13-3: validate before saving; never save
        // incomplete or inconsistent data.
        let errors = Bowling.validate(frames: state.frames)
        guard errors.isEmpty, let total = Bowling.totalScore(frames: state.frames) else {
            saveError = errors.first ?? "スコアを確定できません"
            DebugLog.append("OCR_DEBUG", "save rejected: \(errors.joined(separator: "; "))")
            return
        }
        let now = Date()
        state.store.add(SavedGame(
            playedAt: now,
            location: state.location.trimmingCharacters(in: .whitespaces),
            laneNumber: state.laneNumber.trimmingCharacters(in: .whitespaces),
            ballName: state.ballName.trimmingCharacters(in: .whitespaces),
            totalScore: total,
            createdAt: now,
            frames: state.frames,
            frameRecords: Bowling.frameRecords(frames: state.frames,
                                               pinsLeftMasks: state.pinsLeftMasks)
        ))
        state.newGame()
        selected = (0, 0)
        showSaved = true
    }

    private var historyView: some View {
        Group {
            if state.store.games.isEmpty {
                VStack(spacing: 8) {
                    Image(systemName: "tray")
                        .font(.largeTitle)
                        .foregroundStyle(.secondary)
                    Text("保存されたゲームはまだありません")
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    ForEach(state.store.games) { game in
                        NavigationLink {
                            GameDetailView(game: game)
                        } label: {
                            gameRow(game)
                        }
                    }
                    .onDelete { offsets in
                        for i in offsets {
                            state.store.delete(id: state.store.games[i].id)
                        }
                    }
                }
                .listStyle(.plain)
            }
        }
    }
}

struct GameDetailView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) var dismiss
    var game: SavedGame
    @State private var showDeleteConfirm = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    Text("合計").font(.headline)
                    Spacer()
                    Text("\(game.totalScore)")
                        .font(.largeTitle.bold())
                        .foregroundStyle(.blue)
                }
                ScoreboardView(frames: game.frames)
                VStack(alignment: .leading, spacing: 8) {
                    detailRow("日時", game.playedAt.formatted(date: .long, time: .shortened))
                    if !game.location.isEmpty { detailRow("場所", game.location) }
                    if !game.laneNumber.isEmpty { detailRow("レーン", game.laneNumber) }
                    if !game.ballName.isEmpty { detailRow("ボール", game.ballName) }
                    if let records = game.frameRecords {
                        ForEach(records.filter { $0.pinsLeftMask != nil }, id: \.frameNumber) { rec in
                            detailRow("\(rec.frameNumber)F 残ピン",
                                      pinNames(mask: rec.pinsLeftMask ?? 0)
                                      + (rec.spareSuccess == true ? "（スペア成功）"
                                         : rec.spareSuccess == false ? "（スペア失敗）" : ""))
                        }
                    }
                }
                Button(role: .destructive) {
                    showDeleteConfirm = true
                } label: {
                    Label("このゲームを削除", systemImage: "trash")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
            }
            .padding()
        }
        .navigationTitle("ゲーム詳細")
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("このゲームを削除しますか？",
                            isPresented: $showDeleteConfirm, titleVisibility: .visible) {
            Button("削除", role: .destructive) {
                state.store.delete(id: game.id)
                dismiss()
            }
            Button("キャンセル", role: .cancel) {}
        }
    }

    private func detailRow(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label).foregroundStyle(.secondary)
            Spacer()
            Text(value)
        }
    }
}

// MARK: - Statistics

struct StatsView: View {
    @EnvironmentObject var state: AppState

    var body: some View {
        NavigationStack {
            Group {
                if state.store.games.isEmpty {
                    VStack(spacing: 8) {
                        Image(systemName: "chart.bar")
                            .font(.largeTitle)
                            .foregroundStyle(.secondary)
                        Text("データがありません")
                            .font(.headline)
                        Text("ゲームを保存すると、ここにアベレージやストライク率などが表示されます。")
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                    }
                    .padding()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    let s = Bowling.stats(games: state.store.games)
                    List {
                        Section("スコア") {
                            row("ゲーム数", "\(s.games) ゲーム")
                            row("アベレージ", String(format: "%.1f", s.average))
                            row("ハイスコア", "\(s.high)")
                            row("ロースコア", "\(s.low)")
                        }
                        Section("フレーム内訳") {
                            row("ストライク率", String(format: "%.1f%%", s.strikePercent))
                            row("スペア率", String(format: "%.1f%%", s.sparePercent))
                            row("オープン率", String(format: "%.1f%%", s.openPercent))
                        }
                    }
                }
            }
            .navigationTitle("統計")
        }
    }

    private func row(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label)
            Spacer()
            Text(value).bold().foregroundStyle(.blue)
        }
    }
}


/// "7・10" style pin list from a 10-bit residual-pin mask.
func pinNames(mask: Int) -> String {
    if mask == 0 { return "なし" }
    return (1...10).filter { mask & (1 << ($0 - 1)) != 0 }
        .map(String.init).joined(separator: "・")
}
