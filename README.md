# xDrip Connector for Hammerhead Karoo

Shows your xDrip+ glucose on your Karoo while you ride.

<p>
  <img src="docs/graph.png" width="260" alt="Glucose graph">
  <img src="docs/settings.png" width="260" alt="Settings">
</p>

## Data fields

- **Glucose**: current reading, trend arrow, change and age
- **Glucose (color)**: same thing, colored red, green or amber for low, in range or high
- **Glucose graph**: your whole ride, or at least the last 3 hours

Supports mg/dL and mmol/L.

## Install

You need an Android phone with xDrip+ and the Hammerhead Companion app.

1. In xDrip+, go to **Settings > Inter-app settings** and turn on **xDrip Web Service**.
2. On your phone, go to the [latest release](https://github.com/abowden1/hammerhead-xdrip-connector/releases/latest), long-press the APK link and share it to the Hammerhead Companion app.
3. Tap **Install** on your Karoo.
4. On the Karoo, open **Profiles**, pick a profile, then **Data Pages**. Add a field and choose **xDrip Connector**.

On a Karoo 2, download the APK to a computer and install it over USB with `adb install`.

To set your own low and high limits, open **xDrip Connector** from **Extensions** on the Karoo.

## Troubleshooting

If you see **No phone**, make sure the Companion app is connected and the xDrip+ web service is on.

## Building

Add a GitHub token with `read:packages` to `~/.gradle/gradle.properties`:

```
gpr.user=your-username
gpr.key=your-token
```

Then, with JDK 17 and your Karoo plugged in:

```
./gradlew app:installDebug
```

## Disclaimer

Not a medical device. Don't use it for treatment decisions. Not affiliated with Hammerhead, SRAM or xDrip+.

[Apache 2.0](LICENSE)
