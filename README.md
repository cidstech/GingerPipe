# <img src="art/icon-512.png" width="40" align="top" alt=""> GingerPipe

YouTube client for Android 2.3 to 9. No root or Google Play Services needed.

[Download](https://github.com/cidstech/GingerPipe/releases/latest)

<img src="docs/watch.png" height="400" alt="Watch page"> <img src="docs/menu.png" height="400" alt="Guide"> <img src="docs/dark.png" height="400" alt="Dark theme"> <img src="docs/tablet.png" height="400" alt="Tablet layout">

## Features

- No ads, with SponsorBlock built in
- 144p to 1440p60, depending on what the device can decode
- Downloads (MP4, WebM or audio only)
- Sign-in with a TV code from google.com/device
- Audio tracks, captions, chapters, live streams and comments
- Background playback, mini player, and picture-in-picture on Android 8+
- Phone, tablet and TV layouts

## Installing

Get `armeabi-v7a` for most devices made before 2015, `arm64-v8a` for 64-bit phones, or `x86` for Intel devices. `universal` works on all of them. You need to allow installs from unknown sources.

## Known limits

- Android 2.3 to 4.0 can only use the system player: 360p at most and no live streams. YouTube now encodes in H.264 Main profile, which some 2.3 devices can't decode.
- 1440p needs a VP9 or AV1 decoder.
- Tested on emulators with 2.3.7, 5.0 and 9. If something is broken on your device, open an issue with the model and Android version.
- Signing in to an unofficial client may put your account at risk. Use a secondary one if that worries you.

## Building

JDK 17+ and Android SDK 35:

    ./gradlew :app:assembleRelease

Without a `keystore.properties` file, the APKs are signed with the debug key.

## Credits

By [Cidstech](https://github.com/cidstech) and Claude Opus 5.6.

Uses [ExoPlayer](https://github.com/google/ExoPlayer), [Conscrypt](https://github.com/google/conscrypt), [Material icons](https://github.com/google/material-design-icons), [SponsorBlock](https://sponsor.ajay.app) and [Return YouTube Dislike](https://returnyoutubedislike.com).

Licensed under the [GPL-3.0](LICENSE). Not affiliated with YouTube or Google.
