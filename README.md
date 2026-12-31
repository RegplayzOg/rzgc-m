![rzgc-m: your PC on your phone](docs/pictures/hero.png)

# rzgc-m

Your PC's desktop and files on your phone, over your home network or Tailscale. rzgc-m is a fork of [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android), and it works with [Apollo](https://github.com/ClassicOldSong/Apollo), [Sunshine](https://github.com/LizardByte/Sunshine) and [rzgs](https://github.com/RegplayzOg/rzgs).

**[Download for Android](https://github.com/RegplayzOg/rzgc-m/releases/latest/download/rzgc-m.apk)** · **[Windows and Linux](https://github.com/RegplayzOg/rzgc)**

## Play with keys and a mouse on the screen

![The game controller over a PC game](docs/pictures/controller.png)

There is a WASD stick, jump, clicks and any key you add. You can press several buttons at once, and aim while you hold a key.

![Loadouts and controller settings](docs/pictures/loadouts.png)

Save a loadout for each game and switch between them in the menu.

## Your PC's files on your phone

![The first page of your PC's files, a folder with videos and what you can do with one](docs/pictures/files.png)

Look through the PC's folders and tap a file to open it. Nothing has to be downloaded first.

- **Videos** start right away. Double tap to jump 10 seconds, swipe to change the volume or brightness, and pick subtitles or another sound track. The app remembers where you stopped, and the video can shrink to a small window.
- **Music** keeps playing while you look at other files, use another app or turn the screen off.
- **PDFs, text and pictures** open in the app too, with zoom, search and swiping to the next picture.
- **Copy files in both directions.** Large files come over several connections at once, and a stopped download goes on where it was.
- **Pin folders** you use often, and find the last files you opened on the first page.

![The video player](docs/pictures/player.png)

This needs [rzgs](https://github.com/RegplayzOg/rzgs) on a Windows PC. The normal versions of Apollo and Sunshine can't do it. If your phone can't play a file, you can open it in another app, open it on the PC or download it.

## What else is different from Moonlight

- **One tap to your desktop.** There is no list of apps in between.
- **A real keyboard.** A small floating button opens live typing, function keys, held keys and your own key combinations.
- **Pinch to zoom.** The picture stays where you leave it, so you can zoom in and type.
- **It stays connected.** Switch to another app and come back to the same stream. If the network drops, it reconnects by itself.
- **Home and Tailscale without pairing twice.** Each PC keeps all its addresses, and you can switch between them.
- **Shared clipboard.** Text you copy on one device can be pasted on the other. This needs rzgs or Apollo.

<sub>The game in the pictures is [Carbon Agency](https://github.com/RegplayzOg/carbon-agency), a PS1-style horror game I made. The pictures are put together from the app's own screens, with sample names.</sub>

## Install

Download the APK from the [latest release](https://github.com/RegplayzOg/rzgc-m/releases/latest) and open it on your phone. It needs Android 5.0 or newer. It installs next to the normal Moonlight app and does not replace it.

To update, download the APK again and open it. Your paired PCs and settings stay.

If you have Moonlight Keys, rzgc-m installs over it and keeps your paired PCs and settings.

## Building

1. Install JDK 21, the Android SDK and the Android NDK.
2. Run `git submodule update --init --recursive`.
3. Create `local.properties` with an `sdk.dir=` line that points to your Android SDK.
4. Run `./gradlew assembleNonRootDebug`.

## Credits and license

rzgc-m is built on [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) by Cameron Gutman, Diego Waxemberg, Aaron Neyer, Andrew Hennessy and the Moonlight contributors, and is not affiliated with it. Like Moonlight, it is free software under the [GNU General Public License v3](LICENSE.txt).
