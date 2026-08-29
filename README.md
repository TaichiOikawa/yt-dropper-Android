# yt-dropper Android

[yt-dlp](https://github.com/yt-dlp/yt-dlp) を端末上でそのまま実行する Android 版の
YouTube ダウンローダーです。UI とダウンロードのフローは
[AmanoSpica/yt-dropper](https://github.com/AmanoSpica/yt-dropper) を参考にしています。

サーバーを介さず、[youtubedl-android](https://github.com/yausername/youtubedl-android)
が同梱する Python ランタイム上で yt-dlp / ffmpeg / aria2c を直接実行します。

## 機能

### ホーム画面

- 複数行の URL 入力 (最大 2000 文字・文字数カウンタつき)
- `list=` を含むプレイリスト URL の自動展開
- MP4 / MP3 の切り替え
- 動画ごとにサムネイル・タイトル・投稿者・推定サイズ・再生時間を表示
- MP4 は画質 (720p / 1080p …) をチップで選択
- ダウンロードの進捗表示・中断・再試行、完了後はワンタップで再生
- 2 件以上取得したときは DOWNLOAD ALL でまとめてダウンロード
- 同じ内容の yt-dlp コマンドをクリップボードへコピー
- 他アプリの共有シートから URL を受け取れます

### 履歴

- ダウンロード履歴を Room に保存し、新しい順に一覧表示
- すべて / 進行中 / 完了 / 失敗 で絞り込み
- 開く・共有・再ダウンロード・中断・削除

### 設定

- 既定フォーマット、同時ダウンロード数 (1〜5)
- 保存先 (`Movies` / `Music` または `Download`) とフォルダ名
- cookies.txt の登録 (ファイル選択・クリップボードから貼り付け)
- サムネイル埋め込み、字幕埋め込み、追加の yt-dlp 引数

### 自動更新

2 系統の更新に対応しています。

| 対象        | 仕組み                                                                     | 設定                                                          |
| ----------- | -------------------------------------------------------------------------- | ------------------------------------------------------------- |
| yt-dlp 本体 | youtubedl-android の更新 API で最新の yt-dlp を取得                        | 自動更新の ON/OFF、更新チャンネル (安定版 / Nightly / Master) |
| アプリ本体  | GitHub Releases の最新リリースを確認し、APK をダウンロードしてインストール | 自動確認の ON/OFF、バージョンのスキップ                       |

- 起動時に 1 回、さらに WorkManager で 1 日 1 回チェックします (最短間隔 24 時間)
- 設定画面からいつでも手動で更新・確認できます
- 新しいアプリのリリースが見つかると通知とダイアログでお知らせします
- アプリの更新には「提供元不明のアプリのインストール」の許可が必要です

> アプリの自動更新は、GitHub Releases に APK が添付されている場合にのみ動作します。
> 更新としてインストールするには、既にインストール済みの APK と同じ鍵で署名されている必要があります。

## 保存先

| フォーマット | 保存先 (既定)                |
| ------------ | ---------------------------- |
| MP4          | `Movies/yt-dropper Android/` |
| MP3          | `Music/yt-dropper Android/`  |

Android 10 (API 29) 以降は MediaStore へ直接書き込み、それ以前は公開ディレクトリへ
コピーしてからメディアスキャンを行います。

## ビルド

必要環境: JDK 17 / Android SDK (compileSdk 35) / Android Studio Ladybug 以降

```bash
./gradlew assembleDebug        # デバッグ APK
./gradlew testDebugUnitTest    # ユニットテスト
./gradlew assembleRelease      # リリース APK
```

リリース署名は `keystore.properties` (リポジトリにはコミットしない) か環境変数で指定します。

```properties
storeFile=release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

環境変数を使う場合は `RELEASE_STORE_FILE` / `RELEASE_STORE_PASSWORD` /
`RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD` を設定します。
どちらも無い場合は debug 鍵にフォールバックします。

## リリース手順

1. リポジトリの Secrets に署名鍵を登録します。
   - `SIGNING_KEYSTORE_BASE64` (`base64 -w0 release.keystore` の出力)
   - `SIGNING_STORE_PASSWORD` / `SIGNING_KEY_ALIAS` / `SIGNING_KEY_PASSWORD`
2. `git tag v1.0.1 && git push origin v1.0.1` でタグを打ちます。
3. `Release` ワークフローがタグからバージョンを決めて APK をビルドし、
   GitHub Releases に添付して公開します。
4. 利用者のアプリが次回の更新確認でその APK を検出します。

## 構成

```
app/src/main/java/com/taichioikawa/ytdropperandroid/
├── core/          yt-dlp の実行エンジン (初期化・情報取得・プレイリスト展開)
├── data/          Room によるジョブ永続化と DataStore による設定
├── download/      ダウンロードキュー・フォアグラウンドサービス・端末への保存
├── update/        yt-dlp とアプリ本体の自動更新
├── ui/            Compose の画面 (home / history / settings / update)
└── util/          フォーマッタ・URL / 引数 / cookies のユーティリティ
```

## ライセンス

本アプリは GPL-3.0 で配布します。依存している
[youtubedl-android](https://github.com/yausername/youtubedl-android) が
GPL-3.0 であるためです。詳細は [LICENSE](LICENSE) を参照してください。

## 開発ステータス

- [x] フェーズ1: プロジェクト基盤
- [x] フェーズ2: 端末内 yt-dlp 実行エンジン
- [x] フェーズ3: ダウンロード基盤 (キュー・保存・通知)
- [x] フェーズ4: ホーム画面 (URL 入力・FETCH・ダウンロード)
- [x] フェーズ5: ダウンロード履歴画面
- [x] フェーズ6: 設定画面 (cookies.txt・保存先・同時実行数など)
- [x] フェーズ7: 自動更新 (yt-dlp 本体 / アプリ本体)
- [x] フェーズ8: リリースワークフローとドキュメント
