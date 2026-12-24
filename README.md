# Knock Unlock

Unofficial Android door opener for Dahua access controllers (tested with ASC2204B-S), over the local network
or a VPN.

- Doors are discovered from the controller.
- Home screen widgets and quick settings tiles.
- Credentials encrypted on the phone and protected by fingerprint or screen lock.
- Encrypted export and import of your controllers; a `.dctl` backup can also be opened or shared to the app.
- English, Italian, French, Spanish, German, Simplified Chinese.

**Try it without hardware:** add a device with address `demo` (any username and password). Its four doors
"open" without any network traffic.

> Knock Unlock is an independent project. It is not affiliated with, endorsed by or supported by Zhejiang Dahua Technology Co., Ltd. "Dahua" is a trademark of its owner and is used only to describe compatibility.

Only use it with controllers you are authorised to operate. The controller protocol is not encrypted: see
[PRIVACY.md](PRIVACY.md).

## Build

Needs JDK 21 and the Android SDK (platform 36).

```
./gradlew testDebugUnitTest lintDebug assembleRelease bundleRelease
```

The release is signed only if `keystore.properties` exists in the project root (never commit it):

```
storeFile=/path/to/app-signing.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## Release

Build from a clean checkout of the commit to be tagged.

- APK (GitHub and F-Droid), signed with the app signing key: `./gradlew assembleRelease`
- Bundle (Google Play), signed with the separate upload key described in `upload-keystore.properties`:
  `./gradlew bundleRelease -PkeystoreProperties=upload-keystore.properties`

## License

Copyright (C) 2026 Alessandro Campolo

GPL-3.0-or-later, see [LICENSE](LICENSE).

Some icons come from or are based on [Material Symbols and Material Icons](https://github.com/google/material-design-icons)
by Google, under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
