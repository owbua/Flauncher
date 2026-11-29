# Yauncher

**A calm, ad-free home screen for Fire TV – in the spirit of the Apple TV home screen.**

No ads, no "sponsored" rows, no internet permission, no tracking. Just your apps,
large and beautiful, with a top shelf, smooth focus animations and a Home button
that actually takes you *home*.

![Top shelf](docs/screenshots/home.png)

| Grid | Options | Settings |
|---|---|---|
| ![Grid](docs/screenshots/grid.png) | ![Options](docs/screenshots/menu.png) | ![Settings](docs/screenshots/settings.png) |

<sub>Screenshots are rendered from the real UI with fictional demo apps.</sub>

## Features

- **tvOS-style home screen** – app banners in a grid, the focused tile lifts, grows,
  catches a soft highlight and gently tilts. Names appear under the focused app.
- **Top shelf** – the first row shows the focused app large, with "last opened" info.
- **Dynamic background** – a slowly drifting colour field taken from the focused app's
  colours, or one of five fixed backgrounds.
- **Home button integration (built in)** – the remote's ⌂ Home button opens Yauncher
  instead of the Amazon home screen. Also after boot and after standby.
  No separate helper app needed.
- **Arrange your apps** – hold OK (or press ☰) on an app: open, move (tiles wiggle, move
  with the D-pad), hide, app info, uninstall.
- **Hidden apps**, apps per row (4–6), clock, "always show names", reduce motion.
- **Escape hatch** – open the original Amazon home screen from Yauncher's settings;
  Back brings you straight back.
- English and German UI.

## Remote control

| Button | On the home screen |
|---|---|
| ◉ OK | Open app |
| Hold ◉ OK / ☰ Menu | Options for the app |
| ↩ Back | Back to the first app |
| ⌂ Home | Yauncher (from anywhere) – pressed on Yauncher: back to the first app |
| Hold ⌂ Home | Fire TV quick settings (unchanged) |

## Installation

Yauncher is sideload-only. Get `yauncher.apk` from the
[releases](../../releases) (or the `yauncher-apk` artifact of the latest CI build).

```bash
adb connect <fire-tv-ip>:5555
adb install -r yauncher.apk
# once: lets Yauncher switch its own accessibility service on
adb shell pm grant io.github.owbua.yauncher android.permission.WRITE_SECURE_SETTINGS
```

Then open **Yauncher** from the Fire TV app list. With the permission granted, the
Home button redirect switches itself on. Otherwise open **Yauncher → Settings →
Accessibility service** and enable it there (on many Fire OS builds the system
accessibility page is broken – that is what the `adb` grant is for).

> Coming from [Home on Fire](https://github.com/toolicious/home-on-fire)? Disable or
> uninstall it first – two redirects fighting over the Home button is no fun.

### ADB on the Fire TV

*Settings → My Fire TV → Developer options → ADB debugging: on.* If developer options
are hidden: *Settings → My Fire TV → About*, click the device name seven times.
The IP address is under *About → Network*.

## How the Home button redirect works

Fire OS swallows the Home key before any app can see it, and sideloaded apps cannot
become the default home screen. Yauncher's accessibility service therefore watches
for the side effect – Amazon's home activity coming to the front – and immediately
brings Yauncher back on top. The Amazon home screen may flash for a split second;
that is the price of not needing root.

The service only looks at *which* app window is in front. It reads no screen
content, stores nothing and sends nothing anywhere (the app has no internet permission).

The approach was pioneered by [Home on Fire](https://github.com/toolicious/home-on-fire)
by toolicious (GPL-3.0). Yauncher contains a much smaller variant of it, since the
target is always Yauncher itself.

### Compatibility

- **Fire OS 8**: primary target.
- **Fire OS 7**: should work, but the system delays any app started by the Home button
  by up to 5 seconds (no workaround without root).
- **Vega OS** (newest Fire TV devices, not Android): not supported – no sideloading.

## Building

Requirements: JDK 17+, Android SDK (platform 36).

```bash
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest        # unit + screenshot tests (renders docs/screenshots)
```

Builds are signed with the public key in [`keystore/`](keystore/README.md) so that any
build can update any other via `adb install -r`.

## Privacy

No `INTERNET` permission, no analytics, no ads. Settings and the "last opened" times
are stored locally on the device only.

## Licence

[GPL-3.0-or-later](LICENSE). Bundled font: [Inter](https://rsms.me/inter/) under the
[SIL Open Font License](third_party/Inter-OFL.txt).
