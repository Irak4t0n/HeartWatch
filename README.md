# Heart Watch

> **Personal experiment. Not a medical device, and not for anyone to rely on.**
> It has only been tested on simulated heartbeats. It is not cleared by the FDA or any other regulator, it cannot diagnose or rule out AFib, and it can be wrong in both directions. If you feel unwell, call your doctor. For chest pain, fainting, trouble breathing or stroke signs, call 911.

A Wear OS app for Galaxy Watch4 or later that looks at how evenly the heart beats. The watch does all the work, and data stays on the watch.

- **Background:** beat timing from the light sensor, all day.
- **Check now:** a 30-second reading from the ECG sensor.

Samsung's SDK is not included. Its data is for fitness and wellness only, its developer mode is meant for testing, and distributing an app that uses it needs Samsung's partner approval.

## Setup

1. Download the Samsung Health Sensor SDK from https://developer.samsung.com/health/sensor and read its licence. Copy `samsung-health-sensor-api-*.aar` into `app/libs`.
2. Open this folder in Android Studio and let it sync.
3. Connect the watch over Wi-Fi debugging: https://developer.samsung.com/health/sensor/guide/connect-watch.html
4. Turn on developer mode for the sensor service: https://developer.samsung.com/health/sensor/guide/developer-mode.html
   Without it, or Samsung's partner approval, the app warns "Turn on Health Sensor developer mode".
5. Press Run, or use `./gradlew installDebug` (`gradlew.bat installDebug` on Windows).
6. On the watch, open Heart Watch, press Start, and allow heart rate and notifications, then heart rate "all the time".
7. Press "Test the alert" and check that she can feel and read it.
8. In the watch's battery settings, stop Heart Watch from being put to sleep.

## What it does

- Reads the time between heartbeats and scores each two minutes of clean data.
- Five of the last six stretches must agree, so an answer takes at least 10 to 12 minutes of sitting still.
- **Regular:** quiet status notification, "Regular right now".
- **Uneven:** vibrates with "Maybe AFib", at most once every two hours.
- **No good reading for 3 hours, or sensor blocked:** warns that it is not checking.
- **Watch restarted:** starts again by itself, if heart rate is allowed "all the time". Otherwise it asks her to press Start.

## Check now

Tap **Check now** and rest a finger lightly on the top button for 30 seconds. The watch's ECG sensor times each beat and the app answers Even, Uneven, Not sure or No clear reading. It looks at beat timing only, for those 30 seconds only. The last five traces are kept privately on the watch.

## Use your own picture as the icon

The app comes with a plain heart. To use your own photo or logo on your copy:

1. Make a square picture, 432 x 432 pixels, saved as `icon_photo.png`. The watch crops it to a circle, so keep faces or the logo inside the middle two-thirds.
2. Put it in `app/src/debug/res/drawable-nodpi/` (create the folders).
3. Create `app/src/debug/res/mipmap-anydpi/ic_launcher.xml` with:

   ```xml
   <?xml version="1.0" encoding="utf-8"?>
   <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
       <background android:drawable="@android:color/black" />
       <foreground android:drawable="@drawable/icon_photo" />
   </adaptive-icon>
   ```
4. Build and install again.

Git ignores `app/src/debug/`, so your picture stays on your computer.

## Limits

- Tested on simulated heartbeats only. Real accuracy is unknown.
- It misses short episodes, anything while she is moving, and AFib with fairly even beats. Other rhythms and loose straps can set it off.
- "Regular" does not rule out AFib. It is not a diagnosis and is no reason to change medicine or skip a doctor.

Thresholds are in `Rhythm.kt`. Run the logic tests with `./gradlew test`.

## License

MIT, see `LICENSE`. It covers this code only, not Samsung's SDK, which has its own terms. The MIT license does not make this a medical device or give regulatory or Samsung approval.
