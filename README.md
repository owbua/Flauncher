# Flauncher

**A calm, ad-free home screen for Fire TV – in the spirit of the Apple TV home screen.**

No ads, no "sponsored" rows, no internet permission, no tracking. Just your apps,
large and beautiful, with a top shelf, smooth focus animations and a Home button
that actually takes you *home*.

![Top shelf](docs/screenshots/home.png)

| Grid | Options | Remote buttons |
|---|---|---|
| ![Grid](docs/screenshots/grid.png) | ![Options](docs/screenshots/menu.png) | ![Remote buttons](docs/screenshots/settings-buttons.png) |

| Folder | Opened folder |
|---|---|
| ![Folder](docs/screenshots/folder-shelf.png) | ![Opened folder](docs/screenshots/folder.png) |

<sub>Screenshots are rendered from the real UI with fictional demo apps.</sub>

> Flauncher is not related to the [FLauncher](https://gitlab.com/flauncher/flauncher)
> project for Android TV. This app was not created or endorsed by Amazon or Apple.

## Features

- **tvOS-style home screen** – app banners in a grid, the focused tile lifts, grows,
  catches a soft highlight and gently tilts. Names appear under the focused app.
- **Top shelf** – the first row shows the focused app large, with how long you used it
  ("Today · 1 h 40 min · this week 6 h"), its version and last update, and "Update available"
  when Obtainium names it in its update notification.
- **Dynamic background** – a slowly drifting colour field taken from the focused app's
  colours, or one of five fixed backgrounds.
- **Home on Fire built in** – the complete Home button redirect of
  [Home on Fire](https://github.com/toolicious/home-on-fire), with Flauncher as the fixed target:
  - ⌂ Home opens Flauncher instead of the Amazon home screen, also after boot and standby.
  - ↩ Back / ◉ OK on the Home icon of the Amazon home screen returns to Flauncher.
  - Escape to Amazon home by holding ⌂ Home or pressing it twice (each can be switched off).
  - Holding ☰ Menu opens Flauncher's settings – from Flauncher and from any Amazon screen.
  - **Remote button mapping**: spare buttons with a key code (colour, number, channel, media)
    open Flauncher, the Amazon home screen or any app instantly. **Branded buttons** (YouTube,
    Netflix, Prime Video, ⊞ Apps, Live TV) are redirected to the app of your choice.
  - Fire OS 7: loading screen that covers the system's 5 s app-switch delay (tunable).
  - Log viewer with optional detailed logging for bug reports.
- **Arrange your apps** – hold OK (or press ☰) on an app: open, move (tiles wiggle, move
  with the D-pad), hide, app info, uninstall.
- **Folders** like on tvOS – "Add to folder…" in the options groups apps under one tile that
  shows up to nine of them. OK opens a folder, Back closes it. Folders can be renamed (common
  names or the on-screen keyboard), moved and dissolved.
- **Status icons next to the clock** (▲ from the first row): VPN (closed lock + green tick when
  connected, open lock + red cross when not;
  opens Tailscale), Wi-Fi with signal bars / Ethernet (opens the network settings) and a
  gear for the Fire TV settings.
- **Obtainium updates**: when [Obtainium](https://github.com/ImranR98/Obtainium) finds app updates
  in the background, a download icon with the number of updates appears next to the status
  icons (opens Obtainium). Read from Obtainium's notification by the Home button service –
  no extra permission. The badge clears when Obtainium is opened and comes back with
  Obtainium's next background check if updates are still pending.
- **Hidden apps**, apps per row (4–6), clock, "always show names", reduce motion.
- **Escape hatch** – open the original Amazon home screen from Flauncher's settings;
  Back brings you straight back.
- English and German UI.

## Remote control

| Button | On the home screen |
|---|---|
| ◉ OK | Open app or folder |
| Hold ◉ OK / ☰ Menu | Options for the app |
| ↩ Back | Close the folder, else back to the first app |
| ⌂ Home | Flauncher (from anywhere) – pressed on Flauncher: back to the first app |
| Hold ⌂ Home | Amazon home screen (or quick settings, if the escape is switched off) |
| ⌂ Home twice | Stay on the Amazon home screen |
| Hold ☰ Menu | Flauncher settings (also from Amazon screens) |

## Installation

Flauncher is sideload-only. Get `flauncher.apk` from the
[releases](../../releases). Use the same trusted signing source for updates.

> **Coming from Yauncher**
>
> Flauncher is the new name of Yauncher. It has a new package name, so Android
> treats it as a different app and does not carry over any settings. Note your
> app order, folders and button mappings, uninstall Yauncher, then install
> Flauncher and grant the permission as shown below. Do not keep both installed:
> each would try to take over the Home button.

```bash
adb connect <fire-tv-ip>:5555
adb install -r flauncher.apk
# once: lets Flauncher switch its own accessibility service on
adb shell pm grant io.github.owbua.flauncher android.permission.WRITE_SECURE_SETTINGS
```

Then open **Flauncher** from the Fire TV app list. With the permission granted, the
Home button redirect switches itself on. Otherwise open **Flauncher → Settings →
Accessibility service** and enable it there (on many Fire OS builds the system
accessibility page is broken – that is what the `adb` grant is for).

> Coming from [Home on Fire](https://github.com/toolicious/home-on-fire)? Uninstall it –
> Flauncher contains its redirect, and two redirects fighting over the Home button is no fun.
> Button mappings have to be set up again in Flauncher (Settings → Home button → Remote buttons).

### ADB on the Fire TV

*Settings → My Fire TV → Developer options → ADB debugging: on.* If developer options
are hidden: *Settings → My Fire TV → About*, click the device name seven times.
The IP address is under *About → Network*.

### Updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) can keep Flauncher itself up to date.
In Obtainium, choose *Add app* and enter `https://github.com/owbua/Flauncher`.
It then installs every new release. Updates keep your settings, because every
release is signed with the same key.

### Verify the APK

Every release is signed with this certificate:

```text
CN=Yauncher Release, O=Yauncher
SHA-256: 7e4f0672399a8b5bdd212c19991cd89eee8f0b8406ec4c5313241a92e1d1ecf8
```

The certificate still carries the app's former name, Yauncher.

Check a downloaded APK with the Android SDK's `apksigner`:

```bash
apksigner verify --print-certs flauncher.apk | grep 'SHA-256'
```

Do not install an APK that shows a different fingerprint.

## How the Home button redirect works

Fire OS swallows the Home key before any app can see it, and sideloaded apps cannot
become the default home screen. Flauncher's accessibility service therefore watches
for the side effect – Amazon's home activity coming to the front – and immediately
brings Flauncher back on top. The Amazon home screen may flash for a split second;
that is the price of not needing root.

The service uses foreground window information, remote button events and the
Amazon launcher's control IDs and focus positions to distinguish Home from
other screens. It does not read focused screen text or content descriptions.
For the update badge it reads Obtainium's update notification. The latest one's
count, time and short text ("Kodi and 2 more apps have updates.") are saved on the
device until Obtainium is opened or has installed the updates. The text is never logged.
For the top shelf it adds up how long each app is in front (foreground changes and
screen off), per app and day. Days older than 14 days are dropped the next time that
app is used.

The redirect service is taken from [Home on Fire](https://github.com/toolicious/home-on-fire)
by toolicious (GPL-3.0) – `app/src/main/java/io/github/owbua/flauncher/home/*.java` – and
adapted so the target is always Flauncher itself. All of its device-tested heuristics
(Apps button, long-press panel, kids profile, Fire OS 7 app-switch lock …) are kept.

### Compatibility

- **Fire OS 8**: primary target.
- **Fire OS 7**: should work, but the system delays any app started by the Home button
  by up to 5 seconds (no workaround without root).
- **Vega OS** (newest Fire TV devices, not Android): not supported – no sideloading.

## Performance

Fire TV sticks have weak GPUs, so Flauncher is built to do as little per frame as possible:
tiles and backgrounds are pre-rendered bitmaps (rounded corners, rim and gradients baked in),
nothing animates while you are not pressing a button, a D-pad press only recomposes the two
tiles involved, and the app ships a baseline profile so its code gets compiled ahead of time.

That compilation needs no action: Flauncher hands the profile to Android on its first start,
and Fire OS compiles it during its next maintenance run in standby – after installs and
updates alike. Until then the app runs a little less smoothly. **Settings → About →
App optimisation** shows whether it has happened. If it still feels slow, try
**Settings → Reduce motion**.

## Building

Requirements: JDK 17+, Android SDK (platform 36).

```bash
./gradlew assembleDebug            # installable development APK, local debug key
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew testDebugUnitTest        # unit + screenshot tests (renders docs/screenshots)
```

Follow the [signing guide](keystore/README.md) to sign and verify a release
locally or configure the GitHub `release` environment. Debug builds use the
Android SDK's local debug key. Release builds have no debug key fallback.

## Privacy

No `INTERNET` permission, no analytics, no ads. `ACCESS_NETWORK_STATE` is only used to
show the Wi-Fi/VPN status icons. Settings, button mappings, "last opened"
times and usage times are stored locally on the device.

Local Android logs can include device and app versions, package names and
redirect decisions. Detailed logging is off by default. It adds window names
and launcher control IDs and positions. Review logs before sharing them.
Flauncher does not log individual key codes, focused text or content descriptions.

## Bug reports

Open an [issue](../../issues/new/choose) with your Fire TV model, Fire OS version and
Flauncher version. **Settings → Home button → Log** shows what the Home button redirect did; read it
before you share it, because it lists the apps you opened.

## Licence

[GPL-3.0-or-later](LICENSE). Bundled font: [Inter](https://rsms.me/inter/) under the
[SIL Open Font License](third_party/Inter-OFL.txt).
