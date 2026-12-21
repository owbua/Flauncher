# Release signing

Keep the private release key outside the checkout. Back it up securely with its
passwords. Android checks the signing identity on updates. Losing this key can
force users to reinstall and lose their settings. The old public debug key is
still in Git history and must never be used for new releases.

## First-time setup

Use an existing private release key if you have one. Otherwise, create one once
on a trusted machine with the JDK's interactive keytool.

```bash
umask 077
keytool -genkeypair -keystore "$HOME/yauncher-release.p12" -storetype PKCS12 \
  -alias yauncher -keyalg RSA -keysize 3072 -validity 10000
```

## Local release

Build first, then sign in a separate process. The script uses Android SDK
Build Tools 35.0.0 under `ANDROID_HOME`. Set `APKSIGNER` to an absolute path
to use another version. The password prompt below is for Bash.

```bash
./gradlew assembleRelease
(
  export YAUNCHER_KEYSTORE="$HOME/yauncher-release.p12"
  export YAUNCHER_KEY_ALIAS=yauncher
  read -rsp 'Keystore password: ' YAUNCHER_STORE_PASSWORD
  export YAUNCHER_STORE_PASSWORD
  ./scripts/sign-release.sh
)
```

If the key has a different password, also export `YAUNCHER_KEY_PASSWORD`
in the subshell. The script verifies the signature and prints the certificate
fingerprint before writing `dist/yauncher.apk`. Check the SHA-256 fingerprint
against the release certificate in the main [README](../README.md#verify-the-apk)
before distribution.

## GitHub Actions

Create a GitHub environment named `release`. Restrict it to trusted release
tags and enable review before deployment where available. Add these environment
secrets using GitHub's encrypted secret settings.

| Secret | Value |
|---|---|
| `YAUNCHER_KEYSTORE_BASE64` | Entire private keystore encoded as base64. Treat this value like the private key. |
| `YAUNCHER_KEY_ALIAS` | Signing alias, e.g. `yauncher` |
| `YAUNCHER_STORE_PASSWORD` | Keystore password |
| `YAUNCHER_KEY_PASSWORD` | Optional separate key password |

The build job runs tests and produces a debug APK and an unsigned release APK.
Only a pushed `v*` tag, a published release or a push to `main` starts the
separate publishing job; pull requests and other branches never do. That job
signs the tested artifact. For a release or tag it attaches it as
`yauncher.apk`; for a push to `main` it uploads it as the run artifact
`yauncher-signed`. If `versionName` in `app/build.gradle.kts` has no release
yet, the same job also creates tag and release `v<versionName>` with the signed
APK; notes come from `docs/releases/v<versionName>.md` when that file exists.
So a release is published by raising the version and merging to `main`.
Missing credentials or failed verification stop the job.

If the `release` environment limits its deployment branches, allow `main`
there as well as the `v*` tags.
