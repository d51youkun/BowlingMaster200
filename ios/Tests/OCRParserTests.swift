import Foundation

// Unit tests for the pure OCR parsing logic, run in CI with:
//   swiftc -parse-as-library BowlingMaster200/Models.swift \
//     BowlingMaster200/OCRParser.swift Tests/OCRParserTests.swift
// Synthetic tokens only; no real score-sheet images in the repo.

@main
struct OCRParserTests {
    static var failures = 0

    static func check(_ condition: Bool, _ name: String) {
        if condition {
            print("PASS: \(name)")
        } else {
            print("FAIL: \(name)")
            failures += 1
        }
    }

    static func symbols(_ frames: GameFrames, _ f: Int) -> [String?] {
        frames[f].map { $0?.symbol }
    }

    /// Token centered at (cx, cy) in Vision-normalized coordinates.
    static func token(_ text: String, _ cx: Double, _ cy: Double) -> OCRToken {
        OCRToken(text: text, x: cx - 0.01, y: cy - 0.01, width: 0.02, height: 0.02)
    }

    /// Frame-number header 1...10 across the top of the table.
    static func headerTokens(y: Double = 0.86) -> [OCRToken] {
        (1...10).map { token(String($0), 0.11 + Double($0 - 1) * 0.08, y) }
    }

    static func main() {
        // --- Header exclusion ---
        check(ScoreSheetParser.isHeaderToken("Fax"), "Fax is header")
        check(ScoreSheetParser.isHeaderToken("Tel"), "Tel is header")
        check(ScoreSheetParser.isHeaderToken("0470-22-1234"), "phone is header")
        check(ScoreSheetParser.isHeaderToken("2026"), "year is header")
        check(ScoreSheetParser.isHeaderToken("10:54"), "time is header")
        check(ScoreSheetParser.isHeaderToken("HDCP"), "HDCP is header")
        check(ScoreSheetParser.throwSymbol("Fax") == nil, "Fax yields no symbol")
        check(ScoreSheetParser.throwSymbol("F") == "F", "lone F is a symbol")

        // --- Validity rules ---
        func cells(_ a: String?, _ b: String?, _ c: String? = nil) -> [RollEntry?] {
            [a.map { RollEntry(symbol: $0) },
             b.map { RollEntry(symbol: $0) },
             c.map { RollEntry(symbol: $0) }]
        }
        check(ScoreSheetParser.invalidReason(cells: Array(cells("F", "X").prefix(2)), frame: 0) != nil,
              "F then X is invalid")
        check(ScoreSheetParser.invalidReason(cells: Array(cells("6", "/").prefix(2)), frame: 0) == nil,
              "6 / is valid")
        check(ScoreSheetParser.invalidReason(cells: Array(cells("6", "8").prefix(2)), frame: 0) != nil,
              "6 then 8 (sum > 10) is invalid")
        check(ScoreSheetParser.invalidReason(cells: Array(cells("X", "/").prefix(2)), frame: 0) != nil,
              "X then / is invalid")
        check(ScoreSheetParser.invalidReason(cells: cells("9", "/", "6"), frame: 9) == nil,
              "10F 9 / 6 is valid")
        check(ScoreSheetParser.invalidReason(cells: cells("X", "X", "X"), frame: 9) == nil,
              "10F X X X is valid")
        check(ScoreSheetParser.invalidReason(cells: cells("X", "-", "X"), frame: 9) != nil,
              "10F X - X is invalid (spare is /)")
        check(ScoreSheetParser.invalidReason(cells: cells("8", "1", "5"), frame: 9) != nil,
              "10F open frame has no 3rd throw")

        // Manual-input rules agree: after "-", X is not offered.
        var manual = emptyFrames()
        manual[0][0] = RollEntry(symbol: "-")
        let allowed = Bowling.allowedSymbols(frames: manual, frame: 0, roll: 1)
        check(!allowed.contains("X") && allowed.contains("/"),
              "after miss, / is offered and X is not")

        // --- Grid parse of a printed sheet (synthetic) ---
        // Game row: 6▲ 4 1 9▲ X 9- 8▲ X 9▲ 6 2 9▲6
        // (▲ = black spare triangle, X = bow-tie; digits only here,
        // triangles come from densities below.)
        let rowY = 0.80
        func digit(_ text: String, frame: Int, sub: Int) -> OCRToken {
            // Column boundaries: centers 0.11 + f*0.08, width 0.08.
            let left = 0.07 + Double(frame) * 0.08
            let cx: Double
            if frame == 9 {
                cx = left + 0.115 * (Double(sub) + 0.5) / 3
            } else {
                cx = sub == 0 ? left + 0.016 : left + 0.056
            }
            return token(text, cx, rowY)
        }
        var tokens = headerTokens()
        // Header/footer noise above and below the table.
        tokens += [
            token("Fax", 0.30, 0.95), token("Tel", 0.15, 0.95),
            token("2026", 0.55, 0.93), token("10:54", 0.70, 0.90),
            token("HDCP", 0.80, 0.93), token("147", 0.88, 0.76),
        ]
        tokens += [
            digit("6", frame: 0, sub: 0),
            digit("4", frame: 1, sub: 0), digit("1", frame: 1, sub: 1),
            digit("9", frame: 2, sub: 0),
            digit("9", frame: 4, sub: 0), digit("-", frame: 4, sub: 1),
            digit("8", frame: 5, sub: 0),
            digit("9", frame: 7, sub: 0),
            digit("6", frame: 8, sub: 0), digit("2", frame: 8, sub: 1),
            digit("9", frame: 9, sub: 0), digit("6", frame: 9, sub: 2),
        ]
        // Densities measured on a real sheet photo (spare triangle
        // ~0.34-0.52, open digit ~0.21, strike left triangle ~0.52).
        let densities: [[Double]] = [
            [0.17, 0.34], [0.22, 0.21], [0.21, 0.41], [0.52, 0.21],
            [0.20, 0.22], [0.28, 0.52], [0.52, 0.22], [0.29, 0.42],
            [0.29, 0.23], [0.26, 0.37, 0.29],
        ]
        let parsed = ScoreSheetParser.parse(tokens: tokens, densities: densities)
        check(parsed != nil, "grid parse succeeds")
        if let parsed {
            check(parsed.activeFrameIndex == 0, "active frame is 1F")
            check(symbols(parsed.frames, 0) == ["6", "/"], "1F is 6 / (not F X)")
            check(symbols(parsed.frames, 1) == ["4", "1"], "2F is 4 1")
            check(symbols(parsed.frames, 2) == ["9", "/"], "3F is 9 /")
            check(symbols(parsed.frames, 3) == ["X", nil], "4F is X")
            check(symbols(parsed.frames, 4) == ["9", "-"], "5F is 9 -")
            check(symbols(parsed.frames, 5) == ["8", "/"], "6F is 8 /")
            check(symbols(parsed.frames, 6) == ["X", nil], "7F is X")
            check(symbols(parsed.frames, 7) == ["9", "/"], "8F is 9 /")
            check(symbols(parsed.frames, 8) == ["6", "2"], "9F is 6 2")
            check(symbols(parsed.frames, 9) == ["9", "/", "6"], "10F is 9 / 6")
            check(Bowling.totalScore(frames: parsed.frames) == 147,
                  "total score is 147")
        }

        // Without densities, triangles stay empty (partial failure)
        // instead of being invented; digits still parse.
        let digitsOnly = ScoreSheetParser.parse(tokens: tokens)
        check(digitsOnly != nil && symbols(digitsOnly!.frames, 0) == ["6", nil],
              "no densities: 1F is 6 + empty")

        // --- Impossible candidates are cleared, not shown ---
        var badTokens = headerTokens()
        badTokens += [
            digit("F", frame: 0, sub: 0), digit("X", frame: 0, sub: 1),
            digit("6", frame: 1, sub: 0), digit("8", frame: 1, sub: 1),
        ]
        let bad = ScoreSheetParser.parse(tokens: badTokens)
        check(bad != nil && symbols(bad!.frames, 0) == ["F", nil],
              "F X candidate becomes F + empty")
        check(bad != nil && symbols(bad!.frames, 1) == ["6", nil],
              "6 8 candidate becomes 6 + empty")

        // --- Fallback row (no header): header words excluded ---
        let fallbackTokens = [
            token("Fax", 0.10, 0.95), token("Tel", 0.20, 0.95),
            token("6", 0.10, 0.50), token("/", 0.16, 0.50),
            token("9", 0.24, 0.50), token("-", 0.30, 0.50),
        ]
        let fallback = ScoreSheetParser.parse(tokens: fallbackTokens)
        check(fallback != nil && symbols(fallback!.frames, 0) == ["6", "/"],
              "fallback row parses 6 / without Fax")

        // --- Triangle classification, synthetic densities ---
        var tri = emptyFrames()
        tri[0][0] = RollEntry(symbol: "6")
        tri = ScoreSheetParser.applyTriangles(
            frames: tri,
            densities: [[0.17, 0.45]] + Array(repeating: [0.0, 0.0], count: 8) + [[0, 0, 0]])
        check(symbols(tri, 0) == ["6", "/"], "dense 2nd box becomes spare")
        var tri2 = emptyFrames()
        tri2 = ScoreSheetParser.applyTriangles(
            frames: tri2,
            densities: [[0.52, 0.21]] + Array(repeating: [0.0, 0.0], count: 8) + [[0, 0, 0]])
        check(symbols(tri2, 0) == ["X", nil], "bow-tie densities become strike")
        var tri3 = emptyFrames()
        tri3[0][0] = RollEntry(symbol: "6")
        tri3 = ScoreSheetParser.applyTriangles(
            frames: tri3,
            densities: [[0.17, 0.20]] + Array(repeating: [0.0, 0.0], count: 8) + [[0, 0, 0]])
        check(symbols(tri3, 0) == ["6", nil], "ambiguous density invents nothing")

        if failures > 0 {
            print("\(failures) test(s) failed")
            exit(1)
        }
        print("All OCR parser tests passed")
    }
}
