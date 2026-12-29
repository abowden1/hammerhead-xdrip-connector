# xDrip Connector for Hammerhead Karoo

See your glucose from [xDrip+](https://github.com/NightscoutFoundation/xDrip) on your Karoo while you ride.

The Karoo gets readings from your Android phone over Bluetooth, through the Hammerhead Companion app you already have. You don't need a hotspot, cell signal, a cloud account or another app on your phone.

> **This is not a medical device.** Don't use it for treatment decisions. Check your phone, CGM app or meter for those.

<p>
  <img src="docs/graph.png" width="260" alt="Glucose graph with the current reading at the top">
  &nbsp;&nbsp;
  <img src="docs/settings.png" width="260" alt="Settings screen with low and high limits">
</p>

*The graph in the Karoo's page editor (made-up readings), and the settings screen.*

## What you get

There are three data fields:

- **Glucose**: the number, trend arrow, change and how old the reading is.
- **Glucose (color)**: the same, but red when you're low, green in range and amber when you're high.
- **Glucose graph**: your ride so far, or the last 3 hours if that's longer. Give this one a full page. Missed readings show up as gaps.

Readings that are 10 minutes old or more turn grey, so you don't mistake an old number for a current one. It shows mg/dL or mmol/L to match xDrip+.

There are no alerts, so keep the ones on your phone turned on.

## What you need

- A Karoo. I've only tested the current model (2024). The Karoo 2 might work, but I haven't tried it.
- An Android phone running xDrip+, paired with the Karoo through the Hammerhead Companion app. iPhones won't work, because xDrip+ is Android only.

## Install

### 1. Turn on the xDrip+ web service

On your phone, open xDrip+ and go to **Settings > Inter-app settings**, then turn on **xDrip Web Service**. Leave **Open Web Service** off. That's for sharing readings with other devices on your network, and this doesn't need it.

To check it's working, open `http://127.0.0.1:17580/sgv.json` in your phone's browser. You should see a page of text with your recent readings in it.

### 2. Put the extension on your Karoo

**There's no download yet.** Until the first release, you'll need to [build it yourself](#build-it-yourself). After that, the APK will be on the [releases page](https://github.com/abowden1/hammerhead-xdrip-connector/releases).

**Current Karoo**

1. On your phone, open the releases page and find the `.apk` file.
2. Long-press the link and share it to the Hammerhead Companion app.
3. Tap **Install** on the Karoo when it asks.

Hammerhead has [its own guide](https://support.hammerhead.io/hc/en-us/articles/31576497036827-Companion-App-Sideloading) if you get stuck.

**Karoo 2**

Sharing from the phone doesn't work on the Karoo 2, so you'll need a computer, a USB cable and `adb`. DC Rainmaker has a [good walkthrough](https://dcrainmaker.com/2021/02/how-to-sideload-android-apps-on-your-hammerhead-karoo-1-karoo-2.html). Once the Karoo is connected, run this with the name of the file you downloaded:

```
adb install the-file-you-downloaded.apk
```

### 3. Add it to a ride page

1. On the Karoo, open **Profiles**, pick a profile and go to **Data Pages**.
2. Open a page, or add a new one, and add a field.
3. Scroll down to **xDrip Connector** and pick the field you want.

The page editor always shows made-up numbers. Your real readings appear when you open the ride screen. You don't have to start recording.

If xDrip Connector isn't in the list, restart the Karoo.

## Change the color range

The default range is 90 to 200 mg/dL. To change it, go to **Extensions** on the Karoo, open **xDrip Connector** and use the + and − buttons. The color field and the graph both use it.

## If it isn't working

| You see | What to do |
|---|---|
| **Connecting…** | Give it a few seconds. The first reading takes a moment. |
| **Can't reach phone** or **No phone** | Check that your phone is nearby, the Companion app is connected to the Karoo, and the xDrip+ web service is on. |
| **Wi-Fi on** | The Karoo is using Wi-Fi instead of your phone. It normally turns Wi-Fi off by itself on the ride screen, so wait a few seconds. If it stays, turn Wi-Fi off. |
| **No data yet** | xDrip+ answered but has no readings. Check that your sensor is running. |
| **xDrip error** | Something answered, but not with xDrip+ readings. Try the browser check in step 1. |

## Still to be tested

It has worked well on a ride of a little over an hour. These haven't been properly tested yet:

- rides of several hours, including battery use
- reconnecting after your phone has been out of range
- a phone that's been locked and sitting still for a long time

If you try any of these, or something breaks, please [open an issue](https://github.com/abowden1/hammerhead-xdrip-connector/issues). Crop or blur your readings if you'd rather not share them.

## Build it yourself

You'll need JDK 17, the Android SDK and a GitHub account. Hammerhead's library is on GitHub Packages, which asks for a token even though the library is public.

1. Create a [classic GitHub token](https://github.com/settings/tokens) with the `read:packages` scope.
2. Add it to `~/.gradle/gradle.properties` in your home folder, not the one in this project, so you don't commit it by accident:

   ```
   gpr.user=your-github-username
   gpr.key=your-token
   ```

3. Turn on USB debugging on the Karoo, plug it in and run:

   ```
   ./gradlew app:installDebug
   ```

If you change anything under `res/` and get odd "Duplicate resources" errors, run `./gradlew app:clean` and build again.

## How it works

xDrip+ has a small web server that only your phone can reach. The Karoo asks the Companion app to fetch `http://127.0.0.1:17580/sgv.json`, and since the app runs on your phone, xDrip+ answers. It asks for new readings about every 5 minutes, and only while one of the fields is in use.

Your readings go straight from the phone to the Karoo. The extension doesn't send them anywhere else.

## License

[Apache 2.0](LICENSE). Built from Hammerhead's [extension template](https://github.com/hammerheadnav/karoo-ext-template).

This project isn't affiliated with Hammerhead, SRAM or xDrip+.
