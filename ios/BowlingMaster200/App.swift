import SwiftUI
import Combine
import UIKit

@main
struct BowlingMaster200App: App {
    @StateObject private var state = AppState()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(state)
                .tint(.blue)
        }
    }
}

/// Shared app state: saved games, the in-progress draft, and the
/// selected tab (so the camera tab can hand a parsed sheet over to
/// the game-input tab for confirmation and correction).
final class AppState: ObservableObject {
    @Published var selectedTab = 0
    @Published var frames: GameFrames = emptyFrames() { didSet { saveDraft() } }
    @Published var location = "" { didSet { saveDraft() } }
    @Published var laneNumber = "" { didSet { saveDraft() } }
    @Published var ballName = "" { didSet { saveDraft() } }
    /// Residual-pin mask per frame (spec 7-4); nil = unknown.
    @Published var pinsLeftMasks: [Int?] = Array(repeating: nil, count: 10) { didSet { saveDraft() } }
    let store = GameStore()
    private var restoring = false

    init() {
        if let draft = DraftStore.load(), draft.frames.count == 10 {
            restoring = true
            frames = Bowling.sanitized(draft.frames)
            location = draft.location
            laneNumber = draft.laneNumber
            ballName = draft.ballName
            if let masks = draft.pinsLeftMasks, masks.count == 10 {
                pinsLeftMasks = masks
            }
            restoring = false
        }
        // GameStore is a nested ObservableObject; forward its changes.
        store.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }.store(in: &cancellables)
    }

    private var cancellables: Set<AnyCancellable> = []

    private func saveDraft() {
        guard !restoring else { return }
        DraftStore.save(Draft(frames: frames, location: location,
                              laneNumber: laneNumber, ballName: ballName,
                              pinsLeftMasks: pinsLeftMasks))
    }

    func newGame() {
        frames = emptyFrames()
        location = ""
        laneNumber = ""
        ballName = ""
        pinsLeftMasks = Array(repeating: nil, count: 10)
    }

    /// OCR is only an assistant (spec 8-1: Phase 1 is one-frame OCR
    /// assist). The confirmed frame lands in the editable draft and
    /// the user reviews/corrects it there; OCR output is never saved
    /// to the game history directly (spec 13-2).
    func applyOCRFrame(frameIndex: Int, cells: [RollEntry?], pinsLeftMask: Int?) {
        guard (0..<10).contains(frameIndex) else { return }
        // Pre-apply check (spec 10-4): impossible combinations
        // (F then X, sum over 10, ...) are never applied.
        guard ScoreSheetParser.invalidReason(cells: cells, frame: frameIndex) == nil else { return }
        var next = frames
        next[frameIndex] = cells
        frames = Bowling.sanitized(next)
        if let pinsLeftMask {
            pinsLeftMasks[frameIndex] = pinsLeftMask
        }
        selectedTab = 1
    }
}

struct ContentView: View {
    @EnvironmentObject var state: AppState

    var body: some View {
        TabView(selection: $state.selectedTab) {
            HomeView()
                .tabItem { Label("ホーム", systemImage: "house.fill") }
                .tag(0)
            GameView()
                .tabItem { Label("ゲーム", systemImage: "list.number") }
                .tag(1)
            CameraView()
                .tabItem { Label("カメラ", systemImage: "camera.fill") }
                .tag(2)
            StatsView()
                .tabItem { Label("統計", systemImage: "chart.bar.fill") }
                .tag(3)
        }
        // Opaque background so tab transitions never show the
        // previous tab bleeding through.
        .background(Color(uiColor: .systemBackground))
    }
}
