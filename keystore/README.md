# Debug keystore

`debug.keystore` is a **public** signing key (password `android`, alias
`androiddebugkey`). It is committed on purpose so that every build – local,
CI, any machine – carries the same signature and can update an installed
Yauncher with `adb install -r`.

It provides no security. Do not use it for store releases.
