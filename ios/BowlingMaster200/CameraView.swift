import SwiftUI
import PhotosUI
import Vision
import UIKit

// MARK: - OCR parsing (new iOS implementation)
//
// The Android OCR core (OpenCV frame detection + ML Kit) is LOCKED on
// the Android side; iOS cannot reuse it, so this uses Apple Vision
// text recognition plus a symbol-row parser written for iOS. Per the
// integrated spec (8-1), Phase 1 is one-frame OCR assist: estimate
// the active frame, show the candidate, and let the user confirm and
// correct it cell by cell before anything is applied (10章). OCR
// output is never saved without that confirmation (13-2).

struct OCRCandidate {
    var frames: GameFrames
    var rawText: String
    var activeFrameIndex: Int
    var tokenCount: Int
}

enum ScoreSheetParser {
    static func parse(lines: [String]) -> OCRCandidate? {
        let normalized = lines.map(normalize)
        let lineTokens = normalized.map(tokens(in:))
        // Prefer lines that look like a symbol row (contain X or /,
        // or several bowling symbols); this drops frame-number rows
        // and cumulative-total rows, whose digits are not throws.
        let symbolLines = lineTokens.filter { toks in
            toks.contains("X") || toks.contains("/") || toks.count >= 4
        }
        let chosen = symbolLines.isEmpty ? lineTokens : symbolLines
        let allTokens = chosen.flatMap { $0 }
        DebugLog.append("LayoutAnalysis", "lines=\(lines.count) symbolLines=\(symbolLines.count)")
        DebugLog.append("SymbolRowAnalysis", "tokens=\(allTokens.joined(separator: " "))")
        guard !allTokens.isEmpty else { return nil }

        var frames = emptyFrames()
        var cursor = Bowling.firstEmptyCell(frames: frames)
        var placed = 0
        for token in allTokens {
            guard let cell = cursor else { break }
            if Bowling.allowedSymbols(frames: frames, frame: cell.0, roll: cell.1).contains(token) {
                frames[cell.0][cell.1] = RollEntry(symbol: token)
                placed += 1
                cursor = Bowling.nextEmptyCell(frames: frames, afterFrame: cell.0, afterRoll: cell.1)
            }
            // Tokens that cannot legally go in the next cell are
            // skipped (partial failure: the cell stays empty for
            // manual correction, spec 9-2).
        }
        guard placed > 0 else { return nil }
        // activeFrame estimate: first frame that has entries but is
        // not finished; a completed sheet points at the 10th frame.
        var active = 9
        for f in 0..<10 {
            let hasEntry = frames[f].contains { $0 != nil }
            let finished = (0..<frames[f].count).allSatisfy { r in
                !Bowling.isCellActive(frames: frames, frame: f, roll: r) || frames[f][r] != nil
            }
            if hasEntry && !finished { active = f; break }
            if !hasEntry { active = max(0, f - 1); break }
        }
        DebugLog.append("SpareSheetPipeline", "placed=\(placed) activeFrame=\(active + 1)")
        return OCRCandidate(frames: frames,
                            rawText: lines.joined(separator: "\n"),
                            activeFrameIndex: active,
                            tokenCount: placed)
    }

    private static func normalize(_ line: String) -> String {
        var s = line.uppercased()
        let map: [String: String] = [
            "×": "X", "✕": "X", "✗": "X", "Ｘ": "X",
            "／": "/", "Ｇ": "G", "Ｆ": "F",
            "－": "-", "–": "-", "—": "-", "ー": "-",
            "０": "0", "１": "1", "２": "2", "３": "3", "４": "4",
            "５": "5", "６": "6", "７": "7", "８": "8", "９": "9",
        ]
        for (k, v) in map { s = s.replacingOccurrences(of: k, with: v) }
        return s
    }

    /// Bowling symbols in a line. Multi-digit numbers (cumulative
    /// totals, dates) are ignored; a lone "0" reads as a miss "-".
    private static func tokens(in line: String) -> [String] {
        var out: [String] = []
        let chars = Array(line)
        var i = 0
        while i < chars.count {
            let c = chars[i]
            if c.isNumber {
                var j = i
                while j < chars.count && chars[j].isNumber { j += 1 }
                if j - i == 1 {
                    out.append(c == "0" ? "-" : String(c))
                }
                i = j
            } else if "XGF/-".contains(c) {
                out.append(String(c))
                i += 1
            } else {
                i += 1
            }
        }
        return out
    }
}

enum VisionOCR {
    static func recognize(image: UIImage, completion: @escaping ([String]) -> Void) {
        guard let cgImage = image.cgImage else {
            completion([])
            return
        }
        let orientation = CGImagePropertyOrientation(image.imageOrientation)
        let request = VNRecognizeTextRequest { req, _ in
            let observations = (req.results as? [VNRecognizedTextObservation]) ?? []
            // Reading order: top to bottom, then left to right.
            let sorted = observations.sorted {
                if abs($0.boundingBox.origin.y - $1.boundingBox.origin.y) > 0.02 {
                    return $0.boundingBox.origin.y > $1.boundingBox.origin.y
                }
                return $0.boundingBox.origin.x < $1.boundingBox.origin.x
            }
            let lines = sorted.compactMap { $0.topCandidates(1).first?.string }
            DispatchQueue.main.async { completion(lines) }
        }
        request.recognitionLevel = .accurate
        request.recognitionLanguages = ["ja-JP", "en-US"]
        request.usesLanguageCorrection = false
        let handler = VNImageRequestHandler(cgImage: cgImage, orientation: orientation, options: [:])
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                try handler.perform([request])
            } catch {
                DebugLog.append("OCR_DEBUG", "Vision error: \(error.localizedDescription)")
                DispatchQueue.main.async { completion([]) }
            }
        }
    }
}

extension CGImagePropertyOrientation {
    init(_ orientation: UIImage.Orientation) {
        switch orientation {
        case .up: self = .up
        case .down: self = .down
        case .left: self = .left
        case .right: self = .right
        case .upMirrored: self = .upMirrored
        case .downMirrored: self = .downMirrored
        case .leftMirrored: self = .leftMirrored
        case .rightMirrored: self = .rightMirrored
        @unknown default: self = .up
        }
    }
}

// MARK: - Camera / photo picking

struct CameraPicker: UIViewControllerRepresentable {
    var onPick: (UIImage?) -> Void
    @Environment(\.dismiss) var dismiss

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ vc: UIImagePickerController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(self) }

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let parent: CameraPicker
        init(_ parent: CameraPicker) { self.parent = parent }
        func imagePickerController(_ picker: UIImagePickerController,
                                   didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            parent.onPick(info[.originalImage] as? UIImage)
            parent.dismiss()
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            parent.onPick(nil)
            parent.dismiss()
        }
    }
}

// MARK: - Camera tab with confirmation screen (spec 10)

struct CameraView: View {
    @EnvironmentObject var state: AppState
    @State private var photoItem: PhotosPickerItem? = nil
    @State private var showCamera = false
    @State private var image: UIImage? = nil
    @State private var isReading = false
    @State private var status: String? = nil
    @State private var candidate: OCRCandidate? = nil
    @State private var activeFrame = 0 // 0-based
    @State private var editCells: [RollEntry?] = [nil, nil]
    @State private var selectedRoll = 0
    @State private var pinsLeftMask: Int? = nil
    @State private var showLog = false

    private let keys: [[String]] = [
        ["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"],
        ["X", "/", "DEL"], ["G", "F", "-"],
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("スコアシートを撮影すると、対象フレームの候補を読み取ります。OCRは補助です。確認・修正してから入力へ反映してください。")
                        .foregroundStyle(.secondary)
                    Text("撮影のコツ：シート全体が入るよう真上から、明るい場所で撮ってください。")
                        .font(.caption)
                        .foregroundStyle(.secondary)

                    HStack(spacing: 12) {
                        Button {
                            if UIImagePickerController.isSourceTypeAvailable(.camera) {
                                showCamera = true
                            } else {
                                status = "この端末ではカメラを使えません。写真から選んでください。"
                            }
                        } label: {
                            Label("撮影する", systemImage: "camera.fill")
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)

                        PhotosPicker(selection: $photoItem, matching: .images) {
                            Label("写真から選ぶ", systemImage: "photo.on.rectangle")
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.large)
                    }

                    if isReading {
                        HStack(spacing: 10) {
                            ProgressView()
                            Text("読み取り中…")
                        }
                    }
                    if let status {
                        Text(status)
                            .foregroundStyle(.orange)
                    }
                    if let image {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFit()
                            .frame(maxHeight: 320)
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                    }

                    if candidate != nil {
                        confirmationView
                    } else if image != nil && !isReading {
                        // Complete failure fallback (spec 9-3).
                        Button {
                            state.selectedTab = 1
                        } label: {
                            Label("手入力する", systemImage: "pencil.and.list.clipboard")
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                    }

                    Button {
                        showLog = true
                    } label: {
                        Label("デバッグログを表示", systemImage: "doc.text.magnifyingglass")
                    }
                    .font(.caption)
                }
                .padding()
            }
            .navigationTitle("カメラ")
            .sheet(isPresented: $showCamera) {
                CameraPicker { picked in
                    if let picked { startOCR(picked) }
                }
                .ignoresSafeArea()
            }
            .sheet(isPresented: $showLog) {
                NavigationStack {
                    ScrollView {
                        Text(DebugLog.read())
                            .font(.caption.monospaced())
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding()
                    }
                    .navigationTitle("デバッグログ")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .topBarTrailing) {
                            ShareLink(item: DebugLog.url) {
                                Label("共有", systemImage: "square.and.arrow.up")
                            }
                        }
                        ToolbarItem(placement: .topBarLeading) {
                            Button("閉じる") { showLog = false }
                        }
                    }
                }
            }
            .onChange(of: photoItem) { _, item in
                guard let item else { return }
                Task {
                    if let data = try? await item.loadTransferable(type: Data.self),
                       let picked = UIImage(data: data) {
                        startOCR(picked)
                    } else {
                        status = "写真を読み込めませんでした。手入力してください。"
                    }
                }
            }
        }
    }

    // Confirmation screen: activeFrame / OCR result / residual pins
    // are all shown (spec 10-1); correction is per-cell (10-3).
    // Split into subviews so the type checker stays fast.
    private var confirmationView: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("OCR確認").font(.title3.bold())
            framePicker
            ocrResultView
            editCellsView
            correctionKeypad
            residualPinsView
            confirmationActions
            rawTextView
        }
        .padding()
        .background(Color.blue.opacity(0.05))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private var framePicker: some View {
        HStack {
            Text("対象フレーム")
            Spacer()
            Picker("対象フレーム", selection: $activeFrame) {
                ForEach(0..<10, id: \.self) { f in
                    Text("\(f + 1)F").tag(f)
                }
            }
            .pickerStyle(.menu)
            .onChange(of: activeFrame) { _, f in loadFrame(f) }
        }
    }

    private var ocrResultView: some View {
        let shown = editCells.map { $0?.symbol ?? "□" }.joined(separator: " ")
        let isEmpty = editCells.allSatisfy { $0 == nil }
        return VStack(alignment: .leading, spacing: 4) {
            Text("OCR判定結果（\(activeFrame + 1)F）")
                .font(.headline)
            Text(isEmpty ? "読み取れませんでした（空欄から手修正できます）" : shown)
                .font(.title2.bold())
                .foregroundStyle(.blue)
            Text("セルをタップして、下のキーで修正できます。修正後は次セルへ自動で移動します。")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }

    private var editCellsView: some View {
        HStack(spacing: 8) {
            ForEach(0..<editCells.count, id: \.self) { r in
                editCell(r)
            }
        }
    }

    @ViewBuilder
    private func editCell(_ r: Int) -> some View {
        let active: Bool = cellActive(r)
        let symbol: String = active ? (editCells[r]?.symbol ?? "") : ""
        let isSelected: Bool = selectedRoll == r
        let bg: Color = isSelected ? Color.blue.opacity(0.30)
            : (active ? Color.blue.opacity(0.06) : Color.gray.opacity(0.15))
        let stroke: Color = isSelected ? Color.blue : Color.blue.opacity(0.4)
        let lineWidth: CGFloat = isSelected ? 2 : 1
        Text(symbol)
            .font(.largeTitle.bold())
            .frame(maxWidth: .infinity)
            .frame(height: 64)
            .background(bg)
            .overlay(Rectangle().stroke(stroke, lineWidth: lineWidth))
            .contentShape(Rectangle())
            .onTapGesture { if active { selectedRoll = r } }
            .accessibilityLabel("\(activeFrame + 1)フレーム \(r + 1)投目")
    }

    private var correctionKeypad: some View {
        VStack(spacing: 8) {
            ForEach(keys, id: \.self) { row in
                HStack(spacing: 8) {
                    ForEach(row, id: \.self) { key in
                        Button { tapKey(key) } label: {
                            Text(key == "DEL" ? "⌫" : key)
                                .font(.title3.bold())
                                .frame(maxWidth: .infinity)
                                .frame(height: 52)
                        }
                        .buttonStyle(.bordered)
                        .tint(key == "X" ? .orange : .primary)
                        .disabled(!keyAllowed(key))
                    }
                }
            }
        }
    }

    private var residualPinsView: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("残ピン情報").font(.headline)
            Text(pinsLeftMask == nil
                 ? "OCRでは残ピンを特定できませんでした。残っているピンをタップして確認してください（任意）。"
                 : "残ピン：\(pinNames(mask: pinsLeftMask ?? 0))")
                .font(.caption)
                .foregroundStyle(.secondary)
            pinDiagram
            HStack(spacing: 12) {
                Button("残ピンなし") { pinsLeftMask = 0 }
                Button("未確認に戻す") { pinsLeftMask = nil }
            }
            .font(.caption)
        }
    }

    private var confirmationActions: some View {
        VStack(spacing: 10) {
            Button {
                state.applyOCRFrame(frameIndex: activeFrame,
                                    cells: editCells,
                                    pinsLeftMask: pinsLeftMask)
                DebugLog.append("SpareSheetPipeline",
                                "applied frame=\(activeFrame + 1) cells=\(editCells.map { $0?.symbol ?? "-" }.joined(separator: ",")) mask=\(pinsLeftMask.map(String.init) ?? "nil")")
                status = "\(activeFrame + 1)Fをゲーム入力へ反映しました。内容を確認してください。"
            } label: {
                Label("このフレームをゲーム入力へ反映", systemImage: "checkmark.circle.fill")
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)

            Button {
                state.selectedTab = 1
            } label: {
                Label("反映せず手入力する", systemImage: "pencil")
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.bordered)
            .controlSize(.large)
        }
    }

    @ViewBuilder
    private var rawTextView: some View {
        if let candidate {
            DisclosureGroup("OCR生テキスト（デバッグ用）") {
                Text(candidate.rawText.isEmpty ? "（なし）" : candidate.rawText)
                    .font(.caption.monospaced())
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .font(.caption)
        }
    }

    private var pinDiagram: some View {
        let rows: [[Int]] = [[7, 8, 9, 10], [4, 5, 6], [2, 3], [1]]
        return VStack(spacing: 8) {
            ForEach(rows, id: \.self) { row in
                HStack(spacing: 8) {
                    ForEach(row, id: \.self) { pin in
                        let on = (pinsLeftMask ?? 0) & (1 << (pin - 1)) != 0
                        Button {
                            var mask = pinsLeftMask ?? 0
                            mask ^= (1 << (pin - 1))
                            pinsLeftMask = mask
                        } label: {
                            Text("\(pin)")
                                .font(.headline.bold())
                                .frame(width: 52, height: 52)
                                .background(on ? Color.blue : Color.gray.opacity(0.15))
                                .foregroundStyle(on ? .white : .primary)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("\(pin)番ピン\(on ? "残り" : "")")
                    }
                }
            }
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: Editing helpers (validation shared with manual input)

    private func tempFrames() -> GameFrames {
        var frames = emptyFrames()
        frames[activeFrame] = editCells
        return frames
    }

    private func cellActive(_ roll: Int) -> Bool {
        Bowling.isCellActive(frames: tempFrames(), frame: activeFrame, roll: roll)
    }

    private func keyAllowed(_ key: String) -> Bool {
        guard editCells.indices.contains(selectedRoll) else { return false }
        if key == "DEL" {
            return editCells[selectedRoll] != nil || selectedRoll > 0
        }
        return Bowling.allowedSymbols(frames: tempFrames(), frame: activeFrame, roll: selectedRoll)
            .contains(key)
    }

    private func tapKey(_ key: String) {
        var cells = editCells
        if key == "DEL" {
            if cells[selectedRoll] != nil {
                cells[selectedRoll] = nil
            } else if selectedRoll > 0 {
                selectedRoll -= 1
                cells[selectedRoll] = nil
            }
        } else {
            cells[selectedRoll] = RollEntry(symbol: key)
        }
        var frames = emptyFrames()
        frames[activeFrame] = cells
        editCells = Bowling.sanitized(frames)[activeFrame]
        if key != "DEL" {
            // Auto-advance to the next empty active cell (spec 12-5).
            let next = (0..<editCells.count).first {
                $0 > selectedRoll && cellActive($0) && editCells[$0] == nil
            }
            if let next { selectedRoll = next }
        }
    }

    private func loadFrame(_ f: Int) {
        guard let candidate else { return }
        editCells = candidate.frames[f]
        pinsLeftMask = nil
        selectedRoll = (0..<editCells.count).first {
            Bowling.isCellActive(frames: candidate.frames, frame: f, roll: $0) && editCells[$0] == nil
        } ?? 0
    }

    private func startOCR(_ picked: UIImage) {
        image = picked
        isReading = true
        status = nil
        candidate = nil
        VisionOCR.recognize(image: picked) { lines in
            isReading = false
            DebugLog.append("OCR_DEBUG", "lines=\(lines.count) text=\(lines.joined(separator: " | "))")
            if let parsed = ScoreSheetParser.parse(lines: lines) {
                candidate = parsed
                activeFrame = parsed.activeFrameIndex
                loadFrame(parsed.activeFrameIndex)
                status = "候補を読み取りました。確認・修正してから反映してください。"
            } else {
                status = "読み取れませんでした。撮り直すか、手入力してください。"
            }
        }
    }
}
