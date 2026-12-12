# LT Media Player

Android WebView project for the LT Media Player HTML interface.

## Features
- Videos and MP3 Music buttons
- Android document picker integration for video/audio selection
- HTML video Zoom / Landscape button connected to native Android orientation
- LT Media Player launcher name and vector icon
- GitHub Actions workflow builds a debug APK

## Build on GitHub
1. Upload the contents of this folder to the root of your repository (not the enclosing folder).
2. Open the **Actions** tab and enable workflows if GitHub asks.
3. Run **Build LT Media Player APK** or push to `main`.
4. Open the successful workflow run and download the `LT-Media-Player-APK` artifact.

Package: `com.lt.mediaplayer`

Note: The project is supplied as source. It has not been compiled or tested on a physical Android device in this session. The Android picker uses the system document picker filtered for audio/video MIME types; the exact screen depends on the device's Android version.
