import Foundation

// MARK: - Score-sheet OCR parsing (pure logic, unit-tested in CI)
//
// Phase 1 is one-frame OCR assist (integrated spec 8-1): estimate a
// candidate, show it on the confirmation screen, and let the user
// correct it cell by cell. Nothing here saves anything (13-2).
//
// Lessons from the 1.0.0 device test on a real printed sheet
// (3 games stacked vertically, spare = black right-pointing triangle
// in the 2nd-throw box, strike = bow-tie of two black triangles):
//  - Header text ("Fax", phone numbers, dates) must never become
//    throw symbols. Only exact single-symbol tokens inside the
//    score-table grid are candidates.
//  - Impossible combinations (F then X, sum over 10, X then /) are
//    rejected per cell; the cell stays empty for manual correction
//    (spec 9-2 partial-failure fallback) instead of being invented.
//  - The black triangles are not text, so Vision cannot read them.
//    They are detected from black-pixel density inside each cell of
//    the estimated grid (see `applyTriangles`).

/// One recognized text fragment. Coordinates are Vision-normalized
/// (0...1, origin at bottom-left, y grows upward).
struct OCRToken: Equatable {
    var text: String
    var x: Double
    var y: Double
    var width: Double
    var height: Double
    var centerX: Double { x + width / 2 }
    var centerY: Double { y + height / 2 }
}

/// Estimated score-table geometry, in Vision-normalized coordinates.
struct OCRGrid: Equatable {
    var columnCenters: [Double]   // 10 frame-number centers
    var columnBoundaries: [Double] // 11 boundaries
    var rowTop: Double             // symbol-row top (larger y)
    var rowBottom: Double          // symbol-row bottom (smaller y)

    /// Sub-cell x-ranges for a frame. Frames 1-9: the 1st-throw box
    /// is the left ~40%, the 2nd-throw (triangle) box is the rest.
    /// The 10th frame has three roughly equal boxes.
    func subCellRanges(frame: Int) -> [(Double, Double)] {
        let left = columnBoundaries[frame]
        let right = columnBoundaries[frame + 1]
        let w = right - left
        if frame == 9 {
            let third: Double = w / 3
            return [(left, left + third),
                    (left + third, left + third * 2),
                    (left + third * 2, right)]
        }
        return [(left, left + w * 0.40), (left + w * 0.40, right)]
    }
}

struct ParsedSheet {
    var frames: GameFrames
    var activeFrameIndex: Int
    var grid: OCRGrid?
    var placedCount: Int
    var debugSummary: String
}

enum ScoreSheetParser {

    // MARK: Entry point

    /// `densities` (optional) holds black-pixel density per frame /
    /// sub-cell, sampled by the caller once the grid is known. The
    /// two-pass flow is: parse(tokens) -> sample densities with the
    /// returned grid -> parse(tokens, densities:) again. The second
    /// pass is deterministic and cheap.
    static func parse(tokens rawTokens: [OCRToken],
                      densities: [[Double]]? = nil) -> ParsedSheet? {
        let tokens = expand(rawTokens)
        if let gridParse = parseWithGrid(tokens: tokens) {
            var frames = gridParse.frames
            if let densities {
                frames = applyTriangles(frames: frames, densities: densities)
            }
            frames = validated(frames)
            let placed = frames.flatMap { $0 }.compactMap { $0 }.count
            guard placed > 0 else { return nil }
            return ParsedSheet(frames: frames,
                               activeFrameIndex: firstEnteredFrame(frames),
                               grid: gridParse.grid,
                               placedCount: placed,
                               debugSummary: gridParse.debugSummary)
        }
        // No frame-number header found: fall back to the symbol row
        // with the most exact-symbol tokens. Header words are still
        // excluded because only exact symbols are considered.
        guard var frames = parseFallbackRow(tokens: tokens) else { return nil }
        if let densities {
            frames = applyTriangles(frames: frames, densities: densities)
        }
        frames = validated(frames)
        let placed = frames.flatMap { $0 }.compactMap { $0 }.count
        guard placed > 0 else { return nil }
        return ParsedSheet(frames: frames,
                           activeFrameIndex: firstEnteredFrame(frames),
                           grid: nil,
                           placedCount: placed,
                           debugSummary: "fallback row, placed=\(placed)")
    }

    static func firstEnteredFrame(_ frames: GameFrames) -> Int {
        for f in 0..<10 where frames[f].contains(where: { $0 != nil }) {
            return f
        }
        return 0
    }

    // MARK: Token cleanup / header exclusion

    static func normalize(_ text: String) -> String {
        var s = text.uppercased()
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

    /// Split multi-word observations ("4 1", "GAME 1") into sub-tokens
    /// with x positions interpolated by character offset.
    static func expand(_ tokens: [OCRToken]) -> [OCRToken] {
        var out: [OCRToken] = []
        for token in tokens {
            let text = normalize(token.text)
            let parts = text.split(separator: " ").map(String.init)
            if parts.count <= 1 {
                out.append(OCRToken(text: text, x: token.x, y: token.y,
                                    width: token.width, height: token.height))
                continue
            }
            let total = Double(text.count)
            var offset = 0
            for part in parts {
                let start = Double(offset) / total
                let frac = Double(part.count) / total
                out.append(OCRToken(text: part,
                                    x: token.x + token.width * start,
                                    y: token.y,
                                    width: token.width * frac,
                                    height: token.height))
                offset += part.count + 1
            }
        }
        return out
    }

    /// Header/footer material that must never become a throw:
    /// shop name, Tel/Fax, phone numbers, dates, times, HDCP,
    /// TOTAL, player name, lane, cumulative totals, and any word.
    static func isHeaderToken(_ text: String) -> Bool {
        let t = normalize(text).trimmingCharacters(in: .whitespaces)
        if t.isEmpty { return true }
        // Japanese / kana / kanji text (shop name, date, player name).
        if t.unicodeScalars.contains(where: { $0.value > 0x2FFF }) { return true }
        // Times and dates.
        if t.contains(":") { return true }
        // Phone numbers and hyphenated digit strings.
        if t.contains("-"), t.count >= 5,
           t.allSatisfy({ $0.isNumber || $0 == "-" }) { return true }
        // Words: anything alphabetic longer than one letter, except
        // the GAME anchor. This drops TEL / FAX / HDCP / TOTAL.
        if t.count > 1, t.contains(where: { $0.isLetter }) { return t != "GAME" }
        // Multi-digit numbers are cumulative totals / dates / phone
        // fragments. "10" is kept only as a frame-number anchor and
        // is filtered out of throw candidates separately.
        if t.count > 1, t.allSatisfy({ $0.isNumber }), t != "10" { return true }
        return false
    }

    /// Exact throw symbol for a token, or nil. A lone "0" reads as a
    /// miss "-"; it is only used inside the score grid, so header
    /// zeros (HDCP 0) cannot leak in through the grid path.
    static func throwSymbol(_ text: String) -> String? {
        let t = normalize(text).trimmingCharacters(in: .whitespaces)
        guard t.count == 1, let c = t.first else { return nil }
        if c == "0" { return "-" }
        if ("1"..."9").contains(c) { return String(c) }
        if "XGF/-".contains(c) { return String(c) }
        return nil
    }

    // MARK: Grid estimation from the frame-number header

    static func findFrameHeader(tokens: [OCRToken]) -> (centers: [Double], y: Double, height: Double)? {
        // Numeric tokens 1...10, clustered by row (centerY).
        let numeric: [(value: Int, token: OCRToken)] = tokens.compactMap { token in
            guard !isHeaderToken(token.text),
                  let v = Int(normalize(token.text)), (1...10).contains(v) else { return nil }
            return (v, token)
        }
        var clusters: [[(value: Int, token: OCRToken)]] = []
        for item in numeric.sorted(by: { $0.token.centerY > $1.token.centerY }) {
            if let i = clusters.firstIndex(where: {
                abs(($0.first?.token.centerY ?? 0) - item.token.centerY) < 0.02
            }) {
                clusters[i].append(item)
            } else {
                clusters.append([item])
            }
        }
        var best: (centers: [Double], y: Double, height: Double, score: Int)? = nil
        for cluster in clusters {
            // One token per frame number, x increasing with value.
            var byValue: [Int: OCRToken] = [:]
            for item in cluster where byValue[item.value] == nil {
                byValue[item.value] = item.token
            }
            let values = byValue.keys.sorted()
            guard values.count >= 6 else { continue }
            let xs = values.map { byValue[$0]!.centerX }
            guard zip(xs, xs.dropFirst()).allSatisfy({ pair in pair.0 < pair.1 }) else { continue }
            guard let first = xs.first, let last = xs.last, last - first > 0.25 else { continue }
            // Linear fit x = a + b*(frame-1) to fill missing numbers
            // (a strike triangle can hide a header digit, etc.).
            let n = Double(values.count)
            let mx = values.map { Double($0 - 1) }.reduce(0, +) / n
            let my = xs.reduce(0, +) / n
            var num = 0.0, den = 0.0
            for (v, x) in zip(values, xs) {
                num += (Double(v - 1) - mx) * (x - my)
                den += pow(Double(v - 1) - mx, 2)
            }
            guard den > 0 else { continue }
            let b = num / den
            let a = my - b * mx
            guard b > 0.02, b < 0.2 else { continue }
            // Reject fits that disagree with the observed numbers.
            let maxError = zip(values, xs).map { abs(a + b * Double($0 - 1) - $1) }.max() ?? 1
            guard maxError < b * 0.45 else { continue }
            let centers = (0..<10).map { a + b * Double($0) }
            let y = cluster.map { $0.token.centerY }.reduce(0, +) / Double(cluster.count)
            let height = cluster.map { $0.token.height }.reduce(0, +) / Double(cluster.count)
            if best == nil || values.count > best!.score {
                best = (centers, y, height, values.count)
            }
        }
        guard let best else { return nil }
        return (best.centers, best.y, best.height)
    }

    private static func parseWithGrid(tokens: [OCRToken])
        -> (frames: GameFrames, grid: OCRGrid, debugSummary: String)? {
        guard let header = findFrameHeader(tokens: tokens) else { return nil }
        let centers = header.centers
        let spacing = (centers[9] - centers[0]) / 9
        var boundaries: [Double] = [centers[0] - spacing / 2]
        for f in 0..<9 { boundaries.append((centers[f] + centers[f + 1]) / 2) }
        // The 10th frame column is wider (three boxes).
        boundaries.append(centers[9] + spacing * 0.75)

        // Symbol tokens strictly below the header row, inside the
        // grid horizontally. Header/footer rows are excluded by
        // position as well as by token shape.
        let symbols: [(symbol: String, token: OCRToken)] = tokens.compactMap { token in
            guard !isHeaderToken(token.text),
                  let symbol = throwSymbol(token.text),
                  token.centerY < header.y - 0.005,
                  token.centerX > boundaries[0] - spacing * 0.2,
                  token.centerX < boundaries[10] + spacing * 0.2 else { return nil }
            return (symbol, token)
        }
        guard !symbols.isEmpty else { return nil }

        // Cluster into rows; the first game row below the header is
        // the target (multi-game sheets stack GAME 1/2/3; Phase 1
        // reads one frame from the first game row).
        var rows: [[(symbol: String, token: OCRToken)]] = []
        for item in symbols.sorted(by: { $0.token.centerY > $1.token.centerY }) {
            if let i = rows.firstIndex(where: {
                abs(($0.first?.token.centerY ?? 0) - item.token.centerY) < 0.02
            }) {
                rows[i].append(item)
            } else {
                rows.append([item])
            }
        }
        guard let row = rows.first(where: { $0.count >= 2 }) ?? rows.first else { return nil }
        let rowY = row.map { $0.token.centerY }.reduce(0, +) / Double(row.count)
        // Row height ≈ distance from header row to symbol row.
        let halfRow = min(0.06, max(0.01, (header.y - rowY) / 2))
        let grid = OCRGrid(columnCenters: centers,
                           columnBoundaries: boundaries,
                           rowTop: rowY + halfRow,
                           rowBottom: rowY - halfRow)

        var frames = emptyFrames()
        for item in row {
            let x = item.token.centerX
            guard let f = (0..<10).first(where: { x >= boundaries[$0] && x < boundaries[$0 + 1] })
            else { continue }
            let ranges = grid.subCellRanges(frame: f)
            guard let r = ranges.firstIndex(where: { x >= $0.0 && x < $0.1 }) else { continue }
            if frames[f][r] == nil {
                frames[f][r] = RollEntry(symbol: item.symbol)
            }
        }
        let summary = "grid headerY=\(String(format: "%.3f", header.y)) "
            + "rowY=\(String(format: "%.3f", rowY)) rowTokens=\(row.count) "
            + "symbols=\(row.sorted { $0.token.centerX < $1.token.centerX }.map { $0.symbol }.joined(separator: " "))"
        return (frames, grid, summary)
    }

    private static func parseFallbackRow(tokens: [OCRToken]) -> GameFrames? {
        let symbols: [(symbol: String, token: OCRToken)] = tokens.compactMap { token in
            guard !isHeaderToken(token.text),
                  let symbol = throwSymbol(token.text) else { return nil }
            return (symbol, token)
        }
        guard !symbols.isEmpty else { return nil }
        var rows: [[(symbol: String, token: OCRToken)]] = []
        for item in symbols.sorted(by: { $0.token.centerY > $1.token.centerY }) {
            if let i = rows.firstIndex(where: {
                abs(($0.first?.token.centerY ?? 0) - item.token.centerY) < 0.02
            }) {
                rows[i].append(item)
            } else {
                rows.append([item])
            }
        }
        // Widest/most-populated row wins; ties go to the topmost.
        guard let row = rows.max(by: { $0.count < $1.count }) else { return nil }
        let ordered = row.sorted { $0.token.centerX < $1.token.centerX }.map { $0.symbol }
        var frames = emptyFrames()
        var cursor = Bowling.firstEmptyCell(frames: frames)
        var placed = 0
        for symbol in ordered {
            guard let cell = cursor else { break }
            var trial = frames
            trial[cell.0][cell.1] = RollEntry(symbol: symbol)
            if isLegalCell(frames: trial, frame: cell.0, roll: cell.1) {
                frames = trial
                placed += 1
                cursor = Bowling.nextEmptyCell(frames: frames, afterFrame: cell.0, afterRoll: cell.1)
            }
            // Illegal tokens are skipped, never forced into a cell.
        }
        return placed > 0 ? frames : nil
    }

    // MARK: Black-triangle detection (density thresholds)
    //
    // Calibrated on a real printed sheet photo: a spare triangle
    // fills roughly 0.34-0.52 of the 2nd-throw box, an open digit
    // roughly 0.21-0.23, a strike's left triangle ~0.52 of the
    // 1st-throw box vs ~0.17-0.29 for a digit. Thresholds sit
    // between those bands; anything ambiguous stays empty.

    static let spareDensityThreshold = 0.30
    static let strikeDensityThreshold = 0.40
    static let tenthStrikeDensityThreshold = 0.35

    static func applyTriangles(frames input: GameFrames,
                               densities: [[Double]]) -> GameFrames {
        var frames = input
        func density(_ f: Int, _ r: Int) -> Double {
            guard densities.indices.contains(f), densities[f].indices.contains(r) else { return 0 }
            return densities[f][r]
        }
        for f in 0..<9 {
            let first = frames[f][0]?.symbol
            let second = frames[f][1]?.symbol
            if first == nil, second == nil,
               density(f, 0) >= strikeDensityThreshold,
               density(f, 1) >= 0.15 {
                frames[f][0] = RollEntry(symbol: "X")
            } else if let first, first != "X", second == nil,
                      density(f, 1) >= spareDensityThreshold {
                frames[f][1] = RollEntry(symbol: "/")
            }
        }
        // 10th frame: three boxes.
        let f = 9
        if frames[f][0] == nil, density(f, 0) >= tenthStrikeDensityThreshold {
            frames[f][0] = RollEntry(symbol: "X")
        }
        if frames[f][1] == nil {
            if let first = frames[f][0]?.symbol, first != "X",
               density(f, 1) >= spareDensityThreshold {
                frames[f][1] = RollEntry(symbol: "/")
            } else if frames[f][0]?.symbol == "X",
                      density(f, 1) >= tenthStrikeDensityThreshold {
                frames[f][1] = RollEntry(symbol: "X")
            }
        }
        if frames[f][2] == nil {
            let second = frames[f][1]?.symbol
            if let second, second != "X", second != "/",
               density(f, 2) >= spareDensityThreshold,
               frames[f][0]?.symbol == "X" {
                frames[f][2] = RollEntry(symbol: "/")
            } else if second == "X" || second == "/",
                      density(f, 2) >= tenthStrikeDensityThreshold {
                frames[f][2] = RollEntry(symbol: "X")
            }
        }
        return frames
    }

    // MARK: Validity (spec 9-2 / 10-4)
    //
    // A cell is legal in context. Partial OCR is allowed: a lone
    // 2nd-throw digit with the 1st throw unread stays as a
    // candidate, but "/" without a 1st throw and "X" on a
    // remaining rack (e.g. F then X; clearing the rack is "/")
    // are impossible and are cleared.

    static func isLegalCell(frames: GameFrames, frame: Int, roll: Int) -> Bool {
        guard frames[frame][roll] != nil else { return true }
        return invalidReason(cells: frames[frame], frame: frame) == nil
            || legalPrefix(cells: frames[frame], frame: frame, through: roll)
    }

    private static func legalPrefix(cells: [RollEntry?], frame: Int, through roll: Int) -> Bool {
        var prefix = cells
        for r in (roll + 1)..<prefix.count { prefix[r] = nil }
        return invalidReason(cells: prefix, frame: frame) == nil
    }

    /// Why a frame's cells cannot be applied, or nil if they can.
    /// Empty cells are fine (partial candidate / manual correction);
    /// impossible combinations are not.
    static func invalidReason(cells: [RollEntry?], frame: Int) -> String? {
        func sym(_ r: Int) -> String? {
            cells.indices.contains(r) ? cells[r]?.symbol : nil
        }
        func pins(_ s: String?) -> Int? {
            guard let s else { return nil }
            if s == "X" { return 10 }
            if ["G", "F", "-"].contains(s) { return 0 }
            return Int(s)
        }
        let first = sym(0), second = sym(1), third = sym(2)
        if first == "/" { return "1投目に「/」は入力できません" }
        if frame < 9 {
            if first == "X", second != nil {
                return "ストライクのフレームに2投目は入力できません"
            }
            if second == "X" {
                return "2投目で全倒しは「X」ではなく「/」です"
            }
            if second == "/", first == nil {
                return "1投目が空欄のまま「/」は入力できません"
            }
            if let a = pins(first), let b = pins(second), a + b > 10 {
                return "1投目と2投目の合計が10を超えています"
            }
            return nil
        }
        // 10th frame
        if second == "/", first == nil || first == "X" {
            return "この位置に「/」は入力できません"
        }
        if second == "X", first != "X" {
            return "2投目で全倒しは「X」ではなく「/」です"
        }
        if let a = pins(first), first != "X",
           let b = pins(second), a + b > 10 {
            return "1投目と2投目の合計が10を超えています"
        }
        if third != nil {
            let earned = first == "X" || second == "/"
            if !earned {
                return "10フレームの3投目はストライクかスペアの時だけです"
            }
            if third == "/" {
                // Only X + digit + / clears a remaining rack.
                guard first == "X", let b = pins(second), b > 0, b < 10 else {
                    return "この位置に「/」は入力できません"
                }
            }
            if third == "X", first == "X",
               let b = pins(second), b < 10, second != nil {
                return "3投目で全倒しは「X」ではなく「/」です"
            }
        }
        return nil
    }

    /// Clear every cell that makes its frame impossible, keeping
    /// legal partial candidates. Applied to every OCR result.
    static func validated(_ input: GameFrames) -> GameFrames {
        var frames = input
        for f in 0..<10 {
            // Drop cells from the right until the frame is legal;
            // the 1st throw (most reliably read) is kept longest.
            while invalidReason(cells: frames[f], frame: f) != nil {
                if let last = frames[f].lastIndex(where: { $0 != nil }) {
                    frames[f][last] = nil
                } else {
                    break
                }
            }
        }
        return frames
    }
}
