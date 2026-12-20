import Foundation
import Combine

/// One throw. `symbol` is exactly what the score sheet shows:
/// "X", "/", "G", "F", "-", or a digit "1"..."9" (there is no 0 button,
/// matching the original BowlingMaster200 specification).
struct RollEntry: Codable, Equatable, Hashable {
    var symbol: String
}

/// frames[0...8] have 2 cells, frames[9] has 3 cells. nil = not entered.
typealias GameFrames = [[RollEntry?]]

func emptyFrames() -> GameFrames {
    (0..<10).map { $0 == 9 ? [nil, nil, nil] : [nil, nil] }
}

struct SavedGame: Codable, Identifiable, Equatable {
    var id: UUID = UUID()
    var playedAt: Date
    var location: String
    var laneNumber: String
    var ballName: String
    var totalScore: Int
    var createdAt: Date
    var frames: GameFrames
    var frameRecords: [FrameRecord]? = nil
}

// MARK: - Rules / scoring

enum Bowling {
    /// Pins knocked down by a cell, given the frame context.
    /// Returns nil when the cell is empty.
    static func pins(frames: GameFrames, frame: Int, roll: Int) -> Int? {
        guard let entry = frames[frame][roll] else { return nil }
        switch entry.symbol {
        case "X": return 10
        case "G", "F", "-": return 0
        case "/":
            // Spare: whatever was left standing before this throw.
            if frame < 9 {
                return 10 - (pins(frames: frames, frame: frame, roll: 0) ?? 0)
            }
            if roll == 1 {
                return 10 - (pins(frames: frames, frame: 9, roll: 0) ?? 0)
            }
            // 10th frame, 3rd throw after X + non-strike: rest of that rack.
            return 10 - (pins(frames: frames, frame: 9, roll: 1) ?? 0)
        default:
            return Int(entry.symbol)
        }
    }

    /// Is this cell part of the game at all right now?
    /// (2nd cell of a strike frame 1-9 is skipped; 10th-frame 3rd throw
    /// only exists after a strike or spare. While the deciding throws
    /// are still empty the cell is shown as enterable for the 10th.)
    static func isCellActive(frames: GameFrames, frame: Int, roll: Int) -> Bool {
        if frame < 9 {
            if roll == 0 { return true }
            return frames[frame][0]?.symbol != "X"
        }
        if roll < 2 { return true }
        guard let first = frames[9][0] else { return false }
        if first.symbol == "X" { return true }
        guard frames[9][1] != nil else { return false }
        return frames[9][1]?.symbol == "/"
    }

    /// Symbols that may legally be entered into a cell.
    static func allowedSymbols(frames: GameFrames, frame: Int, roll: Int) -> Set<String> {
        let freshRack: Set<String> = ["1", "2", "3", "4", "5", "6", "7", "8", "9", "X", "G", "F", "-"]
        func remainingRack(standing: Int) -> Set<String> {
            // Clearing a remaining rack is a spare "/", never "X"
            // (e.g. F then 10 pins is F /, not F X).
            var s: Set<String> = ["G", "F", "-", "/"]
            if standing > 1 {
                for d in 1..<(standing) { s.insert(String(d)) }
            }
            return s
        }
        if frame < 9 {
            if roll == 0 { return freshRack }
            guard let first = pins(frames: frames, frame: frame, roll: 0), first < 10 else { return [] }
            return remainingRack(standing: 10 - first)
        }
        // 10th frame
        if roll == 0 { return freshRack }
        guard let firstSymbol = frames[9][0]?.symbol,
              let first = pins(frames: frames, frame: 9, roll: 0) else { return [] }
        if roll == 1 {
            if firstSymbol == "X" { return freshRack }
            return remainingRack(standing: 10 - first)
        }
        // 3rd throw
        guard isCellActive(frames: frames, frame: 9, roll: 2) else { return [] }
        if firstSymbol != "X" { return freshRack } // after a spare
        guard let secondSymbol = frames[9][1]?.symbol,
              let second = pins(frames: frames, frame: 9, roll: 1) else { return [] }
        if secondSymbol == "X" { return freshRack }
        return remainingRack(standing: 10 - second)
    }

    static func isComplete(frames: GameFrames) -> Bool {
        for f in 0..<10 {
            for r in 0..<frames[f].count where isCellActive(frames: frames, frame: f, roll: r) {
                if frames[f][r] == nil { return false }
            }
        }
        // 10th frame must actually be decided (3rd throw earned or not).
        if frames[9][0] == nil || frames[9][1] == nil { return false }
        return true
    }

    /// Flat list of entered throws (pins) in bowling order, skipping
    /// inactive cells. Used for strike/spare bonus lookahead.
    static func flatPins(frames: GameFrames) -> [Int] {
        var out: [Int] = []
        for f in 0..<10 {
            for r in 0..<frames[f].count where isCellActive(frames: frames, frame: f, roll: r) {
                if let p = pins(frames: frames, frame: f, roll: r) { out.append(p) }
            }
        }
        return out
    }

    /// Cumulative score per frame; nil from the first frame whose
    /// score is not yet determined.
    static func cumulative(frames: GameFrames) -> [Int?] {
        // Ordered active cells (nil = not entered yet). Bonus throws
        // must be the immediately following cells, so gaps matter:
        // entering frame 3 before frame 2 must not complete frame 1.
        var cells: [Int?] = []
        var cellIndex: [String: Int] = [:]
        for f in 0..<10 {
            for r in 0..<frames[f].count where isCellActive(frames: frames, frame: f, roll: r) {
                cellIndex["\(f)-\(r)"] = cells.count
                cells.append(pins(frames: frames, frame: f, roll: r))
            }
        }
        func bonus(after f: Int, count: Int) -> Int? {
            guard let i = cellIndex["\(f)-0"] else { return nil }
            var sum = 0
            for k in 1...count {
                guard i + k < cells.count, let p = cells[i + k] else { return nil }
                sum += p
            }
            return sum
        }
        var result: [Int?] = []
        var total = 0
        var determined = true
        for f in 0..<9 {
            guard determined, let first = pins(frames: frames, frame: f, roll: 0) else {
                determined = false; result.append(nil); continue
            }
            if first == 10 {
                if let b = bonus(after: f, count: 2) {
                    total += 10 + b; result.append(total)
                } else { determined = false; result.append(nil) }
            } else if let second = pins(frames: frames, frame: f, roll: 1) {
                if first + second == 10 {
                    if let b = bonus(after: f, count: 2), let next = cells[(cellIndex["\(f)-0"] ?? 0) + 2] {
                        _ = b; total += 10 + next; result.append(total)
                    } else { determined = false; result.append(nil) }
                } else {
                    total += first + second; result.append(total)
                }
            } else {
                determined = false; result.append(nil)
            }
        }
        if determined && isComplete(frames: frames) {
            var sum = 0
            for r in 0..<3 where isCellActive(frames: frames, frame: 9, roll: r) {
                sum += pins(frames: frames, frame: 9, roll: r) ?? 0
            }
            total += sum
            result.append(total)
        } else {
            result.append(nil)
        }
        return result
    }

    static func totalScore(frames: GameFrames) -> Int? {
        cumulative(frames: frames).last ?? nil
    }

    /// Next cell to enter after (frame, roll): the next active empty
    /// cell in order, wrapping to the first empty cell if needed.
    static func nextEmptyCell(frames: GameFrames, afterFrame: Int, afterRoll: Int) -> (Int, Int)? {
        let cells: [(Int, Int)] = (0..<10).flatMap { f in
            (0..<frames[f].count).map { (f, $0) }
        }
        guard let start = cells.firstIndex(where: { $0.0 == afterFrame && $0.1 == afterRoll }) else { return nil }
        for offset in 1...cells.count {
            let c = cells[(start + offset) % cells.count]
            if isCellActive(frames: frames, frame: c.0, roll: c.1), frames[c.0][c.1] == nil {
                return c
            }
        }
        return nil
    }

    static func firstEmptyCell(frames: GameFrames) -> (Int, Int)? {
        for f in 0..<10 {
            for r in 0..<frames[f].count
            where isCellActive(frames: frames, frame: f, roll: r) && frames[f][r] == nil {
                return (f, r)
            }
        }
        return nil
    }

    /// After an edit, clear any later cell in the same frame that the
    /// edit made illegal (e.g. first throw raised above the second).
    static func sanitized(_ input: GameFrames) -> GameFrames {
        var frames = input
        for f in 0..<10 {
            for r in 0..<frames[f].count {
                guard let entry = frames[f][r] else { continue }
                if !isCellActive(frames: frames, frame: f, roll: r)
                    || !allowedSymbols(frames: frames, frame: f, roll: r).contains(entry.symbol) {
                    frames[f][r] = nil
                }
            }
        }
        return frames
    }

    // MARK: Statistics

    struct Stats {
        var games = 0
        var average = 0.0
        var high = 0
        var low = 0
        var strikePercent = 0.0
        var sparePercent = 0.0
        var openPercent = 0.0
    }

    static func stats(games: [SavedGame]) -> Stats {
        guard !games.isEmpty else { return Stats() }
        var s = Stats()
        s.games = games.count
        s.average = Double(games.map(\.totalScore).reduce(0, +)) / Double(games.count)
        s.high = games.map(\.totalScore).max() ?? 0
        s.low = games.map(\.totalScore).min() ?? 0
        var strikes = 0, spares = 0, opens = 0
        for game in games {
            for f in 0..<10 {
                if game.frames[f][0]?.symbol == "X" {
                    strikes += 1
                } else if game.frames[f][1]?.symbol == "/" {
                    spares += 1
                } else {
                    opens += 1
                }
            }
        }
        let totalFrames = Double(games.count * 10)
        s.strikePercent = Double(strikes) / totalFrames * 100
        s.sparePercent = Double(spares) / totalFrames * 100
        s.openPercent = Double(opens) / totalFrames * 100
        return s
    }
}

// MARK: - Persistence (Codable JSON in Documents; survives updates)

final class GameStore: ObservableObject {
    @Published private(set) var games: [SavedGame] = []

    private var fileURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("games.json")
    }

    init() { load() }

    func load() {
        guard let data = try? Data(contentsOf: fileURL),
              let decoded = try? JSONDecoder().decode([SavedGame].self, from: data) else {
            games = []
            return
        }
        games = decoded.sorted { $0.playedAt > $1.playedAt }
    }

    private func persist() {
        guard let data = try? JSONEncoder().encode(games) else { return }
        try? data.write(to: fileURL, options: [.atomic])
    }

    func add(_ game: SavedGame) {
        games.insert(game, at: 0)
        games.sort { $0.playedAt > $1.playedAt }
        persist()
    }

    func delete(id: UUID) {
        games.removeAll { $0.id == id }
        persist()
    }
}

/// In-progress game draft, kept across launches so an accidental
/// close mid-game does not lose the score sheet.
struct Draft: Codable {
    var frames: GameFrames
    var location: String
    var laneNumber: String
    var ballName: String
    var pinsLeftMasks: [Int?]? = nil
}

enum DraftStore {
    private static var fileURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("draft.json")
    }
    static func load() -> Draft? {
        guard let data = try? Data(contentsOf: fileURL) else { return nil }
        return try? JSONDecoder().decode(Draft.self, from: data)
    }
    static func save(_ draft: Draft) {
        guard let data = try? JSONEncoder().encode(draft) else { return }
        try? data.write(to: fileURL, options: [.atomic])
    }
    static func clear() {
        try? FileManager.default.removeItem(at: fileURL)
    }
}

// MARK: - Spec 7-3 Frame record (Game -> Frame)

/// Stored form of one frame, per integrated spec 7-3. `pinsLeftMask`
/// is a 10-bit mask (pin n = bit n-1, SpareMaster spec 10-2);
/// nil = not entered/unknown, 0 = all pins down.
struct FrameRecord: Codable, Equatable {
    var frameNumber: Int
    var firstThrow: String?
    var secondThrow: String?
    var thirdThrow: String?
    var pinsLeftMask: Int?
    var spareSuccess: Bool?
    var strike: Bool
    var displaySymbol: String
}

extension Bowling {
    static func frameRecords(frames: GameFrames, pinsLeftMasks: [Int?]) -> [FrameRecord] {
        (0..<10).map { f in
            let symbols = frames[f].map { $0?.symbol }
            let isStrike = symbols.first == "X"
            let spare: Bool? = {
                if isStrike { return nil }
                guard symbols.count > 1, symbols[1] != nil else { return nil }
                return symbols[1] == "/"
            }()
            return FrameRecord(
                frameNumber: f + 1,
                firstThrow: symbols.indices.contains(0) ? symbols[0] : nil,
                secondThrow: symbols.indices.contains(1) ? symbols[1] : nil,
                thirdThrow: symbols.indices.contains(2) ? symbols[2] : nil,
                pinsLeftMask: pinsLeftMasks.indices.contains(f) ? pinsLeftMasks[f] : nil,
                spareSuccess: spare,
                strike: isStrike,
                displaySymbol: symbols.compactMap { $0 }.joined(separator: " ")
            )
        }
    }

    /// Spec 10-4 / 13-3: pre-save integrity check. Empty = valid.
    static func validate(frames: GameFrames) -> [String] {
        var errors: [String] = []
        if frames.count != 10 { return ["フレーム数が不正です"] }
        for f in 0..<10 {
            let expectedCells = f == 9 ? 3 : 2
            if frames[f].count != expectedCells {
                errors.append("\(f + 1)フレームのセル数が不正です")
                continue
            }
            for r in 0..<frames[f].count {
                let active = isCellActive(frames: frames, frame: f, roll: r)
                if active, frames[f][r] == nil {
                    errors.append("\(f + 1)フレーム\(r + 1)投目が未入力です")
                }
                if !active, frames[f][r] != nil {
                    errors.append("\(f + 1)フレーム\(r + 1)投目は入力できません")
                }
                if let entry = frames[f][r],
                   !allowedSymbols(frames: frames, frame: f, roll: r).contains(entry.symbol) {
                    errors.append("\(f + 1)フレーム\(r + 1)投目の記号「\(entry.symbol)」が不正です")
                }
            }
        }
        if errors.isEmpty, totalScore(frames: frames) == nil {
            errors.append("スコアを確定できません")
        }
        return errors
    }

    /// Previous active cell (for spec 12-6 DEL behaviour).
    static func previousCell(frames: GameFrames, beforeFrame: Int, beforeRoll: Int) -> (Int, Int)? {
        let cells: [(Int, Int)] = (0..<10).flatMap { f in
            (0..<frames[f].count).map { (f, $0) }
        }
        guard let start = cells.firstIndex(where: { $0.0 == beforeFrame && $0.1 == beforeRoll }) else { return nil }
        for i in stride(from: start - 1, through: 0, by: -1) {
            let c = cells[i]
            if isCellActive(frames: frames, frame: c.0, roll: c.1) { return c }
        }
        return nil
    }
}

// MARK: - Debug log (spec 14: kept in production, never blocks play)

enum DebugLog {
    private static var fileURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("debug.log")
    }
    static func append(_ category: String, _ message: String) {
        let line = "\(Date().formatted(.iso8601)) [\(category)] \(message)\n"
        if let handle = try? FileHandle(forWritingTo: fileURL) {
            defer { try? handle.close() }
            _ = try? handle.seekToEnd()
            try? handle.write(contentsOf: Data(line.utf8))
        } else {
            try? Data(line.utf8).write(to: fileURL, options: [.atomic])
        }
    }
    static func read() -> String {
        (try? String(contentsOf: fileURL, encoding: .utf8)) ?? "（ログはまだありません）"
    }
    static var url: URL { fileURL }
}
