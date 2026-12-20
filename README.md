# Step Ring

A step counter for Android that counts only the steps your phone feels. There's no "add steps" screen and no place to edit steps. This is **Phase 1** of the plan (Dec 18, 2026): a ring that counts all day and survives a reboot.

## Build and install

1. Install [Android Studio](https://developer.android.com/studio) on a computer.
2. Unzip this folder and choose **File › Open** on the `StepRing` folder. Wait for Gradle sync to finish. The first sync downloads the dependencies.
3. On your phone, turn on **Developer options › USB debugging** and connect the phone. (Wireless debugging also works.)
4. Click **Run ▶**. Android Studio builds the app and installs it on the phone.

If Android Studio offers to upgrade the Android Gradle Plugin, you can accept or skip. The project uses AGP 8.13, Kotlin 2.1.21 and Gradle 8.14.3.

To build from the command line, run `./gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/`. To run the unit tests, use `./gradlew test`.

## What Phase 1 contains

| Plan item | Where it lives |
| --- | --- |
| Phone check, run on every launch, picks the counting path | `check/PhoneCheck.kt` |
| Health Connect phone steps, filtered to this phone's own data origin (`"android"` plus the device's own source from `getCurrentDeviceDataSource()`, never hardcoded) | `steps/StepSources.kt` → `HealthConnectSource` |
| Recording API fallback (Play services, 10-day store copied out) | `RecordingApiSource` |
| Last resort: the app's own `health` foreground service with the sensor; a reboot starts a new segment | `steps/StepCounterService.kt`, `OwnServiceSource` |
| Live ring while the app is open (`TYPE_STEP_COUNTER`), re-anchored to the source each minute | `ui/StepViewModel.kt` |
| Welcome form: welcome, your phone (only if action needed), about you, daily goal, permissions | `ui/WelcomeScreen.kt`, `ui/ProfileForm.kt`, `ui/Permissions.kt` |
| Main screen: ring with a second lap past 100%, goal, distance, calories, read-only day switcher | `ui/MainScreen.kt`, `ui/Ring.kt` |
| Settings and "About this phone" | `ui/SettingsScreens.kt` |
| Room daily totals filled by a WorkManager job every 15 minutes; totals never go down | `data/Database.kt`, `work/Background.kt` |
| Home screen widgets (Phase 2, Jetpack Glance): a 2x2 ring with today's steps and goal, and a 4x1 strip with steps, distance and calories. They read only today's saved total and the settings, and are refreshed by the sync job and, at most once a minute, by the open app. Tapping opens the app. | `widget/StepWidgets.kt`, `res/xml/widget_*_info.xml` |
| Settings in DataStore, everything stored on the phone | `data/Settings.kt` |

How the core rule is enforced in code:
- The app requests `READ_STEPS` only, never `WRITE_STEPS`.
- No code path writes a step count from user input. The only things you can type are your height, weight, stride and goal.
- Distance is steps × stride. Your stride is the one you measured; if you didn't measure it, the app uses height × 0.415, and with no height it uses 0.75 m. Calories are km × kg × 0.5 and stay hidden until you add your weight.

## Test checklist (plan step 7)

- Close the app and go for a walk, then open it. The ring should include the walk.
- Restart the phone partway through the day. Today's total should stay the same or go up, and never reset or go negative.
- Leave the app open across midnight. The ring should start the new day from zero, and yesterday's total should appear in the day switcher.
- If you can, test on one Android 14+ phone (the Health Connect path) and one older phone (the Recording API path). "Settings › About this phone" shows which path each phone uses.

## Not in Phase 1

The plan puts these in later phases: hourly bars, active time and pace, the goal nudge, walk sessions, weekly view and streaks, and dark theme. The goal nudge can use the same background job as the widget.
