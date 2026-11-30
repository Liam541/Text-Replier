# Separate local call recorder

The recorder has been removed from Text Replier 0.5. This directory is an independent Android project, excluded from the main Gradle settings and APK. Its own optional APK has no messaging code, ML Kit model, or network access. It is kept here for future use; building or probing it does **not** install a second app.

## Build and check without installing

From the workspace in PowerShell:

```powershell
.\call-recorder\scripts\build.ps1
.\call-recorder\scripts\probe.ps1 -Device YOUR_DEVICE_SERIAL
```

The build uses the workspace's Gradle wrapper and the private SDK configuration and signing key under `%LOCALAPPDATA%\TextReplierPrivate`. Output: `%LOCALAPPDATA%\TextReplierPrivate\artifacts\recorder\release\call-recorder.apk`. Pass `-SdkPath PATH` to the build script to choose another SDK. The probe requires an explicit device serial from `adb devices`; no personal device is preconfigured. It temporarily copies that APK to the authorized USB phone, runs its recorder helper with Android's shell identity, prepares and releases the actual `VOICE_CALL` source, and removes the temporary files. It never starts audio capture. No app is installed and no background helper is left running.

## Optional future standalone use

If you later choose to run this as an independent recorder, install its APK, open Call Recorder, allow phone-state and recording notifications, then run `call-recorder/scripts/start-call-recorder.ps1 -Device YOUR_DEVICE_SERIAL`. This starts the helper from this separate APK, not Text Replier. USB can then be unplugged. Activation must be repeated after reboot or an app update.

During an answered cellular call, open the recorder and use **Record current call** after everyone agrees. The foreground notification provides Stop. The app also stops on call end, client death, 60 minutes, or 30 MB. Local AAC audio uses roughly 0.24 MB/minute. Playback, export through Android's document picker, and deletion remain available. No transcription is implemented.

The helper accepts recording commands only from this recorder's installed UID. The exported provider accepts handoff only from USB shell UID 2000, protected additionally by `android.permission.DUMP`. No general shell execution interface is exposed.

## Verification limits

On the Samsung SM-S134DL / Android 13, the integrated predecessor passed ten recorder diagnostics, including Binder access restrictions, source preparation, reconnection, and rejecting recording with no active call. The separate build can repeat source preparation without installing. These checks **do not verify that an actual recorded call contains both voices**, or playback of a real recording. OEM restrictions can affect cellular audio; Bluetooth, Wi-Fi calling and VoIP have not been verified. Keep the first real test short and play it back.

The main Text Replier APK contains none of this project's classes, services, provider, or phone permissions.
