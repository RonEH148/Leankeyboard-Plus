# LeanKeyboard Plus – on-screen keyboard for Android TV

LeanKeyboard Plus is my modified build of [LeanKeyboard](https://github.com/yuliskov/LeanKeyboard) by Yurii Liskov, a keyboard designed for TV remotes.

- **Installs next to the original:** own app ID (`com.liskovsoft.leankeyboard.plus`), so it doesn't replace an installed LeanKeyboard
- **Own update channel:** *Check for updates* in the keyboard's settings installs new builds from my releases

**Download:** latest APK on the [Releases page](https://github.com/RonEH148/Player/releases?q=leankey&expanded=true).

## Build
This repository contains the keyboard module (`src/`, `build.gradle`). APKs are built with **GitHub Actions** in my build repository [RonEH148/Player](https://github.com/RonEH148/Player).
Release signing reads `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` from the environment. No keys are stored in this repository.

## Licence
Based on LeanKeyboard © Yurii Liskov – see the [original project](https://github.com/yuliskov/LeanKeyboard) for its licence. Personal, non-commercial modification.
