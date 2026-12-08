# LeanKeyboard Plus

On-screen keyboard for Android TV, based on [LeanKeyKeyboard](https://github.com/yuliskov/LeanKeyKeyboard), with its own update channel.

## Download
The newest APK is on the **[Releases page](https://github.com/RonEH148/Leankeyboard-Plus/releases/latest)**.
The keyboard can also update itself: **keyboard settings → Check for updates**.

The folder `leankeykeyboard/` holds only the files changed from LeanKeyKeyboard (commit `abe39bd`); the build copies them over the original source.

## How it's built
The APK is built and signed with GitHub Actions in [Gamma-Player](https://github.com/RonEH148/Gamma-Player) (where the signing key is stored) and published here as a release. This repository holds the current source code of the app.
