# Baleno Companion v2

A minimal, animated car home screen for an Android head unit (1024×600), plus **Baleno Phone Link**,
a small phone app that shows your phone's notifications on the car screen over Bluetooth.

- `app/`: head-unit app (Standard and Full editions). Installs as an update over v0.1.x and keeps
  trips, fuel log, service history and settings.
- `phone/`: Baleno Phone Link for Android phones. iPhones connect without an app through Apple's
  notification service (ANCS) when the head unit supports Bluetooth LE.

Download: https://kaiwalyamuley.github.io/baleno-companion/

Signed release builds are produced by the "Build v2" workflow in the
[baleno-companion](https://github.com/kaiwalyamuley/baleno-companion) repository, which holds the
signing key. This repository's own workflow only compiles.

A personal project, not made by or affiliated with Maruti Suzuki, Jio or Apple.
