# PrusaLink Widget

An Android home screen widget that shows what your Prusa printer is doing: current print, progress,
expected end time and temperatures. It talks directly to [PrusaLink](https://github.com/prusa3d/Prusa-Link)
on the printer over your local network. No cloud, no account.

![The widget in light and dark mode](docs/widget.png)

Unofficial. Not affiliated with or endorsed by Prusa Research.

## Set up

1. Build and install the app (see below), or take the debug APK from the latest
   [CI run](../../actions/workflows/ci.yml). Needs Android 12 or later.
2. On the printer, open **Settings › Network › PrusaLink** and note the address and API key.
3. Open the app, enter both, and tap **Save and test**.
4. Tap **Add widget to home screen**.

Tap the arrow on the widget to refresh it. Tap anywhere else to open the settings.
You can resize the widget down to 2 × 1 cells for just the state and progress.

## How it updates

- Every 5 minutes while a print is active, and shortly after the expected end.
- Every 15 minutes otherwise, the shortest repeat interval Android allows.
- Android may delay these in battery saver or Doze. If the widget stops updating, exempt the app from
  battery optimization. Some phone makers also need "autostart" turned on.
- When the printer does not answer, the widget says **Offline** and keeps the last known values with their time.

## Security

- The app only sends `GET` requests. It cannot start, stop or change a print.
- The API key is kept in the app's private storage and is excluded from backups.
- PrusaLink uses plain HTTP, so the key is readable by others on the same network. The app only connects over
  Wi-Fi, Ethernet or a VPN, never over plain mobile data. It cannot tell your Wi-Fi from someone else's,
  so on other networks it still tries the configured address.

## Build

Needs JDK 21 and the Android SDK.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Tested in the Android 15 emulator with responses recorded from a CORE One (firmware 9.2.0).
Other printers with the PrusaLink v1 API should work. Reports are welcome.

## License

[MIT](LICENSE)
