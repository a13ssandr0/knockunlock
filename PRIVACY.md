# Knock Unlock privacy policy

Knock Unlock does not collect any data. The developer receives nothing: the app has no account, no
analytics, no advertising, no crash reporting and no server of its own.

## What stays on your phone

- The controllers you add (name, address, door names) and the tile and widget assignments.
- Each controller's username and password, encrypted with a key in the Android Keystore that can be used only
  right after you confirm your identity with fingerprint, face or screen lock.

Android cloud backup is disabled for the app. Uninstalling it deletes this data.

## What leaves your phone

- Your username (and a hash derived from your password) and the door commands, sent only to the controller
  address you entered. The controller protocol (DHIP) **is not encrypted**: use it on a network you trust or
  through a VPN.
- A backup file, only if you choose "Export devices". It contains your credentials, encrypted with your
  passphrase, and is written where you choose.

## Permissions

- Internet and network state: to reach your controller.
- Biometrics: to protect the credentials.
- Notifications: only so the result of an opening can be shown after you leave the app. No notification is posted.
- Wake lock, run at startup, foreground service: required by the Android library that draws the widgets.

## Contact

Open an issue at https://github.com/a13ssandr0/knockunlock/issues
