# rzgc-m

Your PC's desktop and files on your phone, over your home network or Tailscale. rzgc-m is a fork of [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android), and it works with [Apollo](https://github.com/ClassicOldSong/Apollo) and [Sunshine](https://github.com/LizardByte/Sunshine).

The version for Windows and Linux is [rzgc](https://github.com/RegplayzOg/rzgc).

![Your PCs, their folders and choosing files](docs/screens/app.png)

## What is different from Moonlight

- **One tap to your desktop.** There is no list of apps in between.
- **A real keyboard.** A small floating button opens live typing, function keys, held keys and your own key combinations.
- **A keyboard and mouse controller for games.** It has a WASD stick, jump, clicks and any key you add. You can press several buttons at once, aim while you hold a key, and save a loadout for each game.
- **Pinch to zoom.** The picture stays where you leave it, so you can zoom in and type.
- **It stays connected.** Switch to another app and come back to the same stream. If the network drops, it reconnects by itself.
- **Home and Tailscale without pairing twice.** Each PC keeps all its addresses, and you can switch between them.
- **Shared clipboard.** Text you copy on one device can be pasted on the other. This needs Apollo.
- **A file browser.** Look through the PC's folders, open pictures and text, and copy files in both directions. This needs a PC server with file support. The normal versions of Apollo and Sunshine don't have it yet.

![The game controller](docs/screens/controller.png)

![Loadouts and controller settings](docs/screens/menu.png)

## Install

Download the APK from the [latest release](https://github.com/RegplayzOg/rzgc-m/releases/latest) and open it on your phone. It needs Android 5.0 or newer. It installs next to the normal Moonlight app and does not replace it.

If you have Moonlight Keys, rzgc-m installs over it and keeps your paired PCs and settings.

## Building

1. Install JDK 21, the Android SDK and the Android NDK.
2. Run `git submodule update --init --recursive`.
3. Create `local.properties` with an `sdk.dir=` line that points to your Android SDK.
4. Run `./gradlew assembleNonRootDebug`.

## Credits and license

rzgc-m is built on [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) by Cameron Gutman, Diego Waxemberg, Aaron Neyer, Andrew Hennessy and the Moonlight contributors, and is not affiliated with it. Like Moonlight, it is free software under the [GNU General Public License v3](LICENSE.txt).
