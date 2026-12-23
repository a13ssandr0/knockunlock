# Knock Unlock

Unofficial Android door opener for Dahua access controllers (tested with ASC2204B-S), over the local network
or a VPN.

- Doors are discovered from the controller.
- Home screen widgets and quick settings tiles.
- Credentials encrypted on the phone and protected by fingerprint or screen lock.
- Encrypted export and import of your controllers.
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
storeFile=/path/to/upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

## License

GPL-3.0-or-later, see [LICENSE](LICENSE).
