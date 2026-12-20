# BowlingMaster200 iOS版

統合仕様書 [`docs/BowlingMaster200_SPEC.md`](../docs/BowlingMaster200_SPEC.md)
（v1.2 正式版・凍結版）に従った iOS 移植。統合元の
`docs/SpareMaster_SPEC.md` / `docs/Trainer180_SPEC.md` と矛盾する場合は
統合仕様を優先する（Session 不採用、Trainer180 の DB 移植なし、
Google Drive バックアップ対象外、レーン分析・汎用 AI 分析対象外）。

- SwiftUI / iOS 17+ / iPhone・iPad 両対応 / UI は日本語
- Bundle ID: `com.d51youkun.bowlingmaster200`、表示名 BowlingMaster200
- バージョン 1.0.1（build 2）
- タブ: ホーム / ゲーム / カメラ / 統計

## 仕様対応

- 入力（12章）: セル選択＋キーパッド（123 / 456 / 789 / X・/・DEL / G・F・-、
  0 ボタンなし、ミスは「-」）、全 10 フレーム同時表示、自動カーソル移動、
  DEL は「値あり→削除、空→前セルへ移動して削除」、入力バリデーション
  （9 の後に 8 禁止、7 の後に / 許可、X の後に / 禁止など）、
  10F はスペア／ストライク時のみ 3 投目。
- データ（7章）: Game → Frame。Frame は first/second/thirdThrow、
  pinsLeftMask（10bit、nil=未入力・0=全倒し）、spareSuccess、strike、
  displaySymbol を保持する。保存は端末内 JSON（更新で消えない）。
- 保存前チェック（10-4 / 13-3）: 未完成・不正記号・10F ルール違反は保存禁止。
- OCR（8〜10章）: Phase1 は「1 フレーム OCR 補助」。撮影／写真選択 →
  解析 → 確認画面（対象フレーム・OCR 判定結果・残ピン情報を表示）→
  セル単位で手修正（修正後は次セルへ自動移動）→ ゲーム入力へ反映。
  OCR 結果を無条件保存しない。部分失敗は該当セル空欄で手修正可、
  完全失敗は手入力へ誘導し、クラッシュしない。
- デバッグログ（14章）: LayoutAnalysis / SymbolRowAnalysis /
  SpareSheetPipeline / OCR_DEBUG 相当のログを端末内に保持し、
  カメラタブから表示・共有できる。
- 統計: ゲーム数 / AVG / High / Low / Strike% / Spare% / Open%。

## 仕様との差分（iOS）

- Android の OCR コア（OpenCV のスコア枠検出・透視変換＋ML Kit）は
  LOCKED で iOS では使えないため、Apple Vision
  （VNRecognizeTextRequest）＋記号行パーサーで代替した新規実装。
  枠検出・透視変換・AutoShutter は未実装。
- 1.0.1: 実シート撮影でヘッダーの「Fax」等を拾って「F X」という
  不正な候補が出た問題を修正。フレーム番号行からスコア表の格子を
  推定して表の中の記号だけを候補にし、不正な組み合わせ
  （F の次に X、合計 10 超、X の次に / など）は空欄にして手修正に
  回す。スペアの黒三角形・ストライクの蝶ネクタイはセルの黒画素
  密度で判定する（格子推定に失敗したら数字だけの部分候補）。
  複数ゲームが縦に並ぶシートでは最初のゲーム行を読む。
- 残ピンは Vision の文字認識では特定できないため、確認画面で
  ピン図をタップして確認する形（SpareMaster のピン UI 並び）。
  未確認のまま反映もできる（pinsLeftMask は nil のまま保存される）。
- OCR 解析記号（◎ ○ ・）は内部専用とし、UI には出していない。

## ビルド

GitHub Actions（`.github/workflows/ios-build.yml`、macOS）で
`ios/build_ipa.sh` を実行し、署名なし IPA を Release `ios-v1.0.1` に上げる。
Android（Gradle）は CI でもビルドしない。
