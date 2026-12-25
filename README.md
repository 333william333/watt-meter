<p align="center">
  <img src="docs/banner.png" alt="Watt Meter: see what your charger gives and what your phone uses, live, in watts">
</p>

<p align="center">
  <a href="https://github.com/333william333/watt-meter/raw/main/release/WattMeter.apk"><b>⬇ Download the APK</b></a>
  &nbsp;·&nbsp; Android 8+ &nbsp;·&nbsp; 34 KB &nbsp;·&nbsp; No ads, no internet access
</p>

## What it does

- **Charger and phone, side by side.** Watts in and watts used while charging, watts used on battery.
- **Home screen widget.** Resizable, light and dark.
- **Status bar.** The watts as an icon, the details in a notification.
- **Your refresh rate.** 0 to 5.0 s. Each value is the average over that time, and 0 is live.
- **Light on battery.** It rests while the screen is off.

<p align="center">
  <img src="docs/screens.png" alt="The app while charging, the app on battery, and the widget on a Home screen">
</p>

<p align="center">
  <img src="docs/widget.png" alt="The widget while charging, on battery and with a weak charger, in light and dark mode">
</p>

<p align="center"><sub>Rendered from the app's own code with sample values.</sub></p>

## Install

1. On your phone, download [`WattMeter.apk`](https://github.com/333william333/watt-meter/raw/main/release/WattMeter.apk).
2. Open the file. Allow installs from your browser if Android asks.
3. Open Watt Meter and tap **Add widget**.
4. Use the phone unplugged for a minute, so the app learns what it uses.

## How it measures

Android tells apps the current into or out of the **battery**, nothing more. The rest follows from that:

| | Charger | Phone |
|---|---|---|
| **On battery** | – | measured |
| **Charging** | battery + phone | last measured use, marked `~` |
| **Charging, on phones that expose charger input** | measured | charger − battery, including losses |

Good to know:

- Phones update their battery sensor at their own pace, so a very short refresh can repeat values.
- Phones report current in different units and signs. The app works out which. If a value is 1,000 times off, set **Unit** by hand.
- If the widget stops, set the app's battery usage to **Unrestricted**.

## Build

On Linux with JDK 17+ and Gradle 8, no Android SDK needed:

```sh
./tools/build.sh
```

This builds, signs and tests the app, and writes `tools/out/WattMeter-1.1.apk`. The tests run on a simulated Android 14.
Set `KEY` and `KEY_PASS` to sign with your own key.

You can also open the folder in Android Studio.
