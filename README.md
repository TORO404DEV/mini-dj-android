# Mini DJ for Android

The Android app of [Mini DJ](https://github.com/TORO404DEV/mini-dj): the same player page (`app/src/main/assets/public`, from the desktop
app), with the engine of `lib/dj.cjs` ported to Kotlin. Songs only, never mixes; no ads; it keeps playing with the screen off.

- **Audio:** [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) reads YouTube's search, a song's «Mix» and its audio
  streams; the audio is downloaded to the device and played by ExoPlayer in a media service (notification and lock-screen controls).
- **License:** GPL-3.0 (NewPipe Extractor is GPL-3.0). The player page it carries is MIT, from Mini DJ.

Build: JDK 17 and the Android SDK (platform 35), then `gradle :app:assembleRelease` (unsigned without a key) or `:app:assembleDebug`.
`gradle :app:testDebugUnitTest` checks search, Mix and audio against YouTube itself.

Not affiliated with YouTube or Google. For personal listening.
