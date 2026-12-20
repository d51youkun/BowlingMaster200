# BowlingMaster200

## テスト実行（Windows / PowerShell）

プロジェクト直下のスクリプトから実行する。いずれも `cd $PSScriptRoot` でプロジェクトルートに移動してから `.\gradlew` を呼ぶ。

| スクリプト | 対象 |
|---|---|
| `.\test-ocr.ps1` | OCR パッケージ（`com.example.bowlingmaster200.ocr.*`） |
| `.\test-domain.ps1` | domain パッケージ（calculator / validator / statistics 含む） |
| `.\test-all.ps1` | 全ユニットテスト |

### OCR テスト

```powershell
.\test-ocr.ps1
```

テストクラスは `app/src/test/java/com/example/bowlingmaster200/ocr/` 配下に配置する。

### domain / calculator テスト

```powershell
.\test-domain.ps1
```

### 全テスト

```powershell
.\test-all.ps1
```

### 方針

- 実行環境は **Windows PowerShell** を前提とする
- Gradle Wrapper（`.\gradlew`）のみ使用する
- パッケージ単位で `--tests` フィルタを指定し、対象を限定して実行する

## iOS版

統合仕様書 `docs/BowlingMaster200_SPEC.md`（v1.2）に従った iOS 移植が
`ios/` にあります（SwiftUI、iPhone/iPad、UI 日本語）。
仕様対応と iOS での差分（Android の OpenCV＋ML Kit OCR コアの代わりに
Apple Vision を使用する等）は [`ios/README.md`](ios/README.md) を参照してください。

- バージョン 1.0.1（build 2）、Bundle ID `com.d51youkun.bowlingmaster200`
- ビルドは GitHub Actions（`.github/workflows/ios-build.yml`）で
  署名なし IPA を作り、Release `ios-v1.0.1` に公開します
- Android 版はこのリポジトリの従来どおりです（iOS 作業では変更していません）
