# LeanKeyboard Plus

On-screen keyboard for Android TV, based on [LeanKeyKeyboard](https://github.com/yuliskov/LeanKeyKeyboard), with its own update channel.

## Download
The newest APK is on the **[Releases page](https://github.com/RonEH148/Leankeyboard-Plus/releases/latest)**.
The keyboard can also update itself: **keyboard settings → Check for updates**.

The folder `leankeykeyboard/` holds only the files changed from LeanKeyKeyboard (commit `abe39bd`); the build copies them over the original source.

## Clipboard manager
Press the clipboard key and the keys turn into a clipboard manager:
- 200 clips plus up to 100 pinned clips; pinned clips are never pushed out
- Tabs: **All**, **Pinned**, **Typed** (texts you confirmed with Go/Search)
- **OK** pastes · **hold OK** or **Menu**: paste, paste and keep open, pin/unpin, copy to clipboard, delete · **Back** closes
- **Keep open** to paste several clips in a row; **Clear history** keeps pinned clips
- Everything copied anywhere on the TV is added automatically. Nothing leaves the device.

## Easier remote navigation
- Left/Right from the first or last key of any row jumps straight to the Search/Go/Done button; Left/Right from the button goes back to that row
- Wrap-around navigation is on by default (Down from the bottom row goes to the number row, and so on); it can be turned off in the settings

## How it's built
Every change in `leankeykeyboard/` is built, signed and released by this repository's own GitHub Actions workflow (`.github/workflows/build.yml`). It needs the repository secrets `SIGNING_KEYSTORE_B64` and `SIGNING_PASSWORD`.
