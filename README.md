<p align="center"><img src="docs/social.png" alt="GingerPipe: a YouTube client for Android 2.3 to 9" width="720"></p>

# GingerPipe

**An ad-free YouTube client for old Android: 2.3 Gingerbread to 9 Pie, on ARMv7, ARM64 and x86. No root, no Google Play Services.**

It looks like the YouTube app did just before Material Design, and works with YouTube as it is today.

| Watch (tablet, 5.0) | Dark theme | Settings |
|---|---|---|
| <img src="docs/watch.png" width="260"> | <img src="docs/dark.png" width="230"> | <img src="docs/settings.png" width="230"> |

<img src="docs/fullscreen.png" alt="Full screen player" width="720">

## Features

- **144p to 1440p60**, in H.264, VP9 or AV1. The quality menu lists what your device can decode.
- **No ads**: they are never requested or shown. SponsorBlock is built in.
- **Sign in like a TV**: enter a short code at google.com/device. Your password never touches the app.
- **Downloads** as video or sound only, joined on the device into ordinary MP4, WebM or M4A files.
- **Audio tracks**, captions, chapters, Shorts, live streams, comments, playback speed and a sleep timer.
- Background play, a mini player, and picture-in-picture on Android 8 and later.
- Layouts for phones, tablets and TVs, with light and dark themes.
- Its own TLS and root certificates, so old devices can still connect.

## Which file do I need?

| Your device | File |
|---|---|
| Most phones and tablets before about 2015 | `armeabi-v7a` |
| 64-bit phones | `arm64-v8a` |
| Intel Atom devices and emulators | `x86` |
| Not sure | `universal` |

Allow **Unknown sources** in Android's settings, then open the APK.

## What to expect

- **Android 2.3 to 4.0** use the system's own player, up to 360p, with no live streams. YouTube now encodes even these files in H.264 Main profile, so a few of the oldest devices will browse but not play. **4.1 and later** get everything.
- 1440p and 60 fps need a hardware decoder that supports them. YouTube has no 1440p in H.264.
- Tested on emulators running Android 2.3.7, 5.0 and 9. On 2.3.7, browsing and the player work, but the emulator can't decode YouTube's own files. Android 3.0 to 4.4, x86, 1440p60 and signed-in features are untested so far. Reports from real devices are very welcome.
- YouTube changes often, and any change can break an unofficial client until it is updated.
- **Signing in is at your own risk.** Google does not endorse unofficial apps, so consider a secondary account. Everything except account features works signed out.

## Privacy

There is no tracking and no server of ours. The app talks to YouTube and Google. SponsorBlock (on by default) gets only a hash prefix of the video ID. Return YouTube Dislike is off by default, and gets the video ID if you turn it on.

## Build

You need JDK 17 or newer and the Android SDK (platform 35).

```sh
./gradlew :app:assembleRelease
```

Without a `keystore.properties` file the APKs are signed with your debug key. The artwork sources are in `art/`; `art/render.py` turns them into PNGs.

## Credits

Created by **[Cidstech](https://github.com/cidstech)** and **Claude Opus 5.6** (Anthropic).

Built on [ExoPlayer](https://github.com/google/ExoPlayer) and [Conscrypt](https://github.com/google/conscrypt), with data from [SponsorBlock](https://sponsor.ajay.app) and [Return YouTube Dislike](https://returnyoutubedislike.com).

## License

[GPL-3.0](LICENSE). GingerPipe is not affiliated with or endorsed by YouTube or Google. YouTube and Android are trademarks of Google LLC. Download only what you have the right to.
