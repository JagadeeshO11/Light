# Light 🔦

A launcher-visible Android app for double-chop flashlight gesture control.

## Use
1. Install Light from the APK.
2. Open the **Light** app from your home screen or app drawer.
3. Grant Camera permission (and Notifications when requested).
4. Background gesture detection starts automatically. Leave the app or lock the screen.
5. Make two deliberate, quick opposite chopping movements to toggle the rear flashlight.
6. Use the **Chop mode** tile in Quick Settings to enable or disable gesture detection at any time.

The app has a normal launcher icon and a small home screen with Start/Stop controls. Motion detection runs in a foreground service, so Android displays an ongoing notification while it is active. Add the **Chop mode** Quick Settings tile to turn double-chop detection ON or OFF without opening the app. When OFF, motion sensors are unregistered and the sensor wake lock is released. Use the phone’s regular Flashlight tile for manual torch control.

## Gesture detection
- Uses the linear-acceleration sensor when available; otherwise uses a gravity-filtered accelerometer.
- Requires two opposite-direction peaks with a short release between them.
- Rejects pocket movement using the proximity sensor when available.
- Uses a cooldown to prevent repeated toggles.
- Sensor readings stay in memory and are not uploaded.

## Permissions and background behavior
Camera permission is used only for Android's torch API. The foreground service keeps sensor detection active when the app is not on screen. Android and some device battery managers can still restrict background services; allow Light to run unrestricted in battery settings if detection stops after a while. Android does not allow an app to hide its ongoing foreground-service notification.

## Build
GitHub Actions builds the standalone APK named light.apk on every push to main. Download it from the workflow run's Artifacts section.
