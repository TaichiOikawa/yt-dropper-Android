# CLAUDE.md

このリポジトリで作業する際のガイドです。

## 概要

`yt-dropper Android` は、端末内で yt-dlp を実行する単体の Android アプリです。
サーバーコンポーネントはありません。UI とダウンロードのフローは
[AmanoSpica/yt-dropper](https://github.com/AmanoSpica/yt-dropper) を参考にしています。

## 技術スタック

- Kotlin 2.0 / Jetpack Compose (Material3) / minSdk 24 / compileSdk 35
- `io.github.junkfood02.youtubedl-android` (Python + yt-dlp + ffmpeg + aria2c を同梱)
- Room (ダウンロード履歴)、DataStore Preferences (設定)、WorkManager (自動更新)
- DI ライブラリは使わず、`di/AppContainer` で手動配線

## よく使うコマンド

```bash
./gradlew assembleDebug        # デバッグ APK
./gradlew testDebugUnitTest    # ユニットテスト (JVM)
./gradlew lintDebug            # Lint
./gradlew assembleRelease      # リリース APK
```

## アーキテクチャ

| パッケージ | 役割                                                                                                                                  |
| ---------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| `core`     | `YoutubeDlEngine` が yt-dlp の初期化・動画情報の取得・プレイリスト展開を担当。yt-dlp を呼ぶ処理はここに集約する                       |
| `data`     | `DownloadRepository` (Room) と `SettingsRepository` (DataStore)                                                                       |
| `download` | `DownloadCoordinator` がキューと同時実行数を管理し、`DownloadService` がフォアグラウンド通知を維持。`MediaStoreExporter` が端末へ保存 |
| `update`   | `UpdateManager` が yt-dlp とアプリ本体の更新を統括。`UpdateWorker` が 1 日 1 回実行                                                   |
| `ui`       | Compose の画面と ViewModel。ViewModel は `viewModelFactory` + `AppContainer` で生成                                                   |
| `util`     | フォーマッタ、URL / 引数 / cookies のユーティリティ (ユニットテスト対象)                                                              |

## 実装上の注意

- `youtubedl-android` は APK 内の `.so` を展開して使うため、
  `packaging { jniLibs { useLegacyPackaging = true } }` と
  `android:extractNativeLibs="true"` を外さないこと。
- `YoutubeDL.execute()` は `--js-runtimes` と `--ffmpeg-location` を自動で付与するため、
  こちらから指定しない。
- ffmpeg パッケージの libwebp 系 5 つ (`libsharpyuv` / `libwebp` / `libwebpdecoder` /
  `libwebpdemux` / `libwebpmux`) だけが 4 KB ページ前提でビルドされていて、
  16 KB ページの端末ではリンカが弾く。ffmpeg が起動できず yt-dlp が
  `Postprocessing: ffprobe and ffmpeg not found` で失敗する。
  同じバージョン (libwebp 1.6.0-rc1) を 16 KB 境界でビルドし直したものを
  `app/src/main/jniLibs/<abi>/` に置き、`FFmpegPageAlignment` が展開後に差し替える。
  `youtubedl-android` を上げたときは 4 KB 境界のライブラリが増えていないか確認すること。
  `android:pageSizeCompat` は自プロセス限定で、ffmpeg の子プロセスには効かない。
- ダウンロードの中断は `YoutubeDL.destroyProcessById(jobId)` で行う。
  コルーチンのキャンセルだけではブロッキング中のプロセスは止まらない。
- 進捗は 2 系統ある。UI は `DownloadCoordinator.liveProgress` を見て、
  Room への書き込みは通知と再起動時の復元用に 1 秒間隔へ間引く。
  `liveProgress` も表示が変わるとき (整数 % か工程が動くとき) だけ流す。
  1 行ごとに流すと一覧全体の再コンポーズを毎回引き起こす。
- 進捗の割合は `DownloadProgressTracker` が組み立てる。yt-dlp の生の値は映像/音声ごとに 0 へ戻り、
  合計サイズが推定値のときは同じストリーム内でも前後するので、そのまま画面に出さないこと。
- 表示する割合は工程ごとに帯を分ける。ダウンロードが 0..`DOWNLOAD_SHARE` (95%)、
  変換が `PROCESSING_PROGRESS` (97%)、端末への保存が `MAX_ACTIVE_PROGRESS` (99%)。
  100% は全工程が終わってからだけ出す。
- 画面には `DownloadStep` (DOWNLOAD / CONVERT / SAVE) の 3 本のバーを出す
  (`ui/components/DownloadSteps.kt`)。`DownloadStage` がどのステップに属するかは
  `DownloadStage.step` が持ち、ステップ内の進み具合は `DownloadProgress.stepProgress` に入る。
  変換だけは ffmpeg から割合が取れないので `-1` (不定のバー) にする。
- 保存ステップの割合は `MediaStoreExporter.export(onProgress = ...)` のコピー済みバイト数から出す。
- 工程 (`DownloadStage`) は後戻りさせない。変換のあとにサムネイル取得で `[download]` 行が
  出ることがあり、そのたびに表示が巻き戻ってしまうため。
- yt-dlp の一時出力は `cacheDir/downloads/<jobId>/media.%(ext)s` に固定し、
  完了後に `MediaStoreExporter` でタイトル名にリネームして保存する。
- 画質は yt-dropper と同じく、選んだフォーマット ID をそのまま `-f {id}+bestaudio/best` に渡す。
  そのため `toVideoItem` は画質ごとの候補として映像のみのフォーマットを優先する
  (音声入りの progressive を選ぶと音声トラックが二重になる)。
- 予想ファイルサイズは `filesize` → `filesize_approx` → `tbr` (無ければ `abr`) × 再生時間 の順で求める。
  YouTube の映像のみフォーマットは前 2 つが両方欠けることがあり、そのままだと MP4 の表示が N/A になる。
- 新しい設定を足すときは `AppSettings` / `Keys` / `settings` マッピング /
  setter の 4 箇所を更新する。

## テスト

JVM ユニットテストは Android 依存のない `util` / `update` のロジックのみを対象にしています。
`app/src/test/java/...` に追加してください。

## CI

- `.github/workflows/build.yml`: すべてのブランチでデバッグ APK のビルドとユニットテスト
- `.github/workflows/release.yml`: `v*` タグでリリース APK をビルドし GitHub Releases へ公開
