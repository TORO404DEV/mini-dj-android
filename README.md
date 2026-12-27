# Mini DJ for Android

The Android app of [Mini DJ](https://github.com/TORO404DEV/mini-dj): the same DJ and the same page as the desktop app, playing on the phone
itself. Songs only, never mixes; no ads; it keeps playing with the screen off.

## The DJ is not in this repository

What plays, what follows it, the search, the queue, the liked songs and the page are Mini DJ's own `core/` and `public/`. They are taken from
that project, as they are, **every time this app is built**; nothing of them is copied here. A change is made there, once, and this app has it
in its next build, under the same version number.

What is here is only what a phone needs to play it:

| | |
|---|---|
| `Brain.kt` · `assets/dj/bridge.js` | the wire to Mini DJ's brain, which runs inside [QuickJS](https://github.com/dokar3/quickjs-kt), a small JavaScript engine |
| `Yt.kt` | the sound of a song, read with [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) |
| `Songs.kt` | the songs on the device |
| `DjService.kt` | the player (ExoPlayer), as a media service: notification, lock screen, headphones, calls |
| `Http.kt` | the page and what it asks, on `127.0.0.1` only |
| `MainActivity.kt` | the window |

If you are about to write here something about *which* song plays, or a text of the page, it goes in Mini DJ.

## Build it

JDK 17 and the Android SDK (platform 35), with Mini DJ beside this folder (or anywhere else, with its path in `MINIDJ_DIR`):

```sh
git clone https://github.com/TORO404DEV/mini-dj.git
git clone https://github.com/TORO404DEV/mini-dj-android.git
cd mini-dj-android
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The tests need no phone. `ScenesTest` runs Mini DJ's own scenes (what a person does, what must sound) inside the JavaScript engine the app
carries; `WireTest`, everything between the page and the player; `YtLiveTest` reads YouTube itself, so it needs the network: if it finds no
sound, look first for a newer NewPipe Extractor. `DevServer` shows the page in a computer's browser.

## Releases

There is nothing to release here on its own: Mini DJ's version tag builds this app too, from the `main` branch, and signs and publishes it with
the desktop ones. By hand, `./gradlew :app:assembleRelease` signs with the key described in `MINIDJ_KEYSTORE` (a `.properties` file with
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`), or leaves the app unsigned when there is none.

## License

GPL-3.0, because NewPipe Extractor is. Mini DJ's brain and page, which the app carries, are MIT.

Not affiliated with YouTube or Google. For personal listening.
