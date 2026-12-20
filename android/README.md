# BowlingMaster200 Android版

統合仕様書 [`docs/BowlingMaster200_SPEC.md`](../docs/BowlingMaster200_SPEC.md)
（v1.2 正式版・凍結版）に従った Android 新規実装。統合元の
`docs/SpareMaster_SPEC.md` / `docs/Trainer180_SPEC.md` と矛盾する場合は
統合仕様を優先する（Session 不採用、Trainer180 の DB 移植なし、
Google Drive バックアップ対象外、レーン分析・汎用 AI 分析対象外）。
iOS版 1.0.0 と同じ仕様解釈で揃えている。

- Kotlin / Jetpack Compose / minSdk 26（Android 8.0+、ARM端末向け arm64-v8a / armeabi-v7a）/ UI は日本語
- package: `com.d51youkun.bowlingmaster200`、表示名 BowlingMaster200
- バージョン 1.0.0（versionCode 1）
- タブ: ホーム / ゲーム / カメラ / 統計
- アイコンは iOS版と同じもの

## 仕様対応

- 入力（12章）: セル選択＋キーパッド（123 / 456 / 789 / X・/・DEL / G・F・-、
  0 ボタンなし、ミスは「-」）、全 10 フレーム同時表示、自動カーソル移動、
  DEL は「値あり→削除、空→前セルへ移動して削除」、入力バリデーション
  （9 の後に 8 禁止、7 の後に / 許可、X の後に / 禁止など）、
  10F はスペア／ストライク時のみ 3 投目（2・3 投目の X も入力可）。
- データ（7章）: Game → Frame。Frame は first/second/thirdThrow、
  pinsLeftMask（10bit、null=未入力・0=全倒し）、spareSuccess、strike、
  displaySymbol を保持する。保存は端末内 JSON（更新で消えない）。
  入力途中のドラフトも保持する。
- 保存前チェック（10-4 / 13-3）: 未完成・不正記号・10F ルール違反は保存禁止。
- OCR（8〜10章）: Phase1 は「1 フレーム OCR 補助」。撮影／写真選択 →
  ML Kit 文字認識 → 確認画面（対象フレーム・OCR 判定結果・残ピン情報を表示）→
  セル単位で手修正（修正後は次セルへ自動移動）→ ゲーム入力へ反映。
  OCR 結果を無条件保存しない。部分失敗は該当セル空欄で手修正可、
  完全失敗は手入力へ誘導し、クラッシュしない。
- デバッグログ（14章）: LayoutAnalysis / SymbolRowAnalysis /
  SpareSheetPipeline / OCR_DEBUG 相当のログを端末内に保持し、
  カメラタブから表示・共有できる。
- 統計: ゲーム数 / AVG / High / Low / Strike% / Spare% / Open%。

## 仕様との差分（Android）

- 元プロジェクト（`app/` 配下、OpenCV 枠検出・透視変換＋ML Kit の
  OCR コア LOCKED）は使わず、ML Kit 文字認識＋記号行パーサーで
  新規実装した。枠検出・透視変換・AutoShutter は未実装。
- ヘッダー/フッター（Tel/Fax・電話番号・住所・日付等）はOCR候補から除外し、
  不正な組み合わせ（例: Fの次にX）は候補として出さず空欄＋手修正にする。
  黒三角形グリフ（スペア=右向き▲、ストライク=蝶ネクタイ型）をOCRが
  返した場合だけ記号として読み替える（画像検出は未実装、誤記号は捏造しない）。
- 残ピンは文字認識では特定できないため、確認画面でピン図を
  タップして確認する形（iOS版と同じ）。未確認のまま反映もできる
  （pinsLeftMask は null のまま保存される）。
- OCR 解析記号（◎ ○ ・）は内部専用とし、UI には出していない。
- 履歴の削除は行の「削除」ボタンと詳細画面から（iOS版はスワイプ＋詳細）。

## 署名

固定デバッグ署名（`keystore/debug.p12`、パスワードは標準の `android`）。
CI で毎回同じ署名になるため、新しい APK を上書きインストールして
データを保持したまま更新できる。正式な配布用署名ではない
（鍵はリポジトリに公開されている）。

## ビルド

GitHub Actions（`.github/workflows/android-build.yml`、ubuntu）で
`android/` だけをビルドし、APK を Release `android-v1.0.0` に上げる。
元プロジェクト（`app/`）は CI でもビルドしない。
