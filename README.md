# MusiX

![MusiX](musix-logo.png)

A free music player for Android phones. No ads.

It plays songs from YouTube Music, lossless FLAC from sources you add, and files already on your phone.

## Features

- Search and play songs, albums, playlists, and artists.
- Lossless FLAC when a source has it. YouTube Music is the fallback.
- Synced lyrics, word by word.
- Downloads for offline listening.
- Plays music files on your phone.
- Sign in with Google for your own home feed. No account needed to play.
- Gapless play, crossfade, and Automix.
- Equalizer, reverb, playback speed, and a sleep timer.
- AMOLED black. Made for phones only.

## Download

Get the APK from [Releases](https://github.com/muralidharbv1/MusiX/releases).

| Phone | File |
|---|---|
| Most phones | `MusiX-v1-arm64-v8a.apk` |
| Other phones | `MusiX-v1-universal.apk` |

Turn on "Install unknown apps" for the app you download with.

## Build

```bash
./gradlew :app:assembleProdRelease
```

Copy `keystore.properties.example` to `keystore.properties` and fill it in to sign your build.

## License

GPLv3. See [LICENSE](LICENSE).

Made by [muralidharbv1](https://github.com/muralidharbv1). Not connected to YouTube or Google.
