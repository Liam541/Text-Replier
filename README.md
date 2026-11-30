# Text Replier

A small native Android app that automatically replies to selected Google Messages conversations. It checks your saved responses first, then your personal reply memory, then an optional offline suggestion model. No account, server, or API key is required.

**Status:** experimental prototype, version 0.5.0. Android 9 or newer is required. The optimized phone build targets ARM64; a separate x86_64 build supports emulator development. A fresh install starts in **Preview only** mode with no saved contacts or conversations.

## Contents

- [AI disclosure](#ai-disclosure)
- [What it does](#what-it-does)
- [Development on Windows](#development-on-windows)
- [Set up replies](#set-up-replies)
- [How replies are chosen](#how-replies-are-chosen)
- [Privacy and limits](#privacy-and-limits)
- [Tests and size](#tests-and-size)
- [Repository layout](#repository-layout)
- [Separate recorder project](#separate-recorder-project)

## AI disclosure

**Created by GPT Astra through OpenAI Codex, with direction from the project owner.** GPT Astra is credited for the app's implementation, debugging, tests, and documentation. This is an AI-assisted project. The verification results below describe specific checks performed during development; they do not guarantee correct behavior in every conversation or on every device.

**AI inside the app:** Optional suggestions use Google's bundled [ML Kit Smart Reply](https://developers.google.com/ml-kit/language/smart-reply) model on the device. The Android app does not call Codex, ChatGPT, or another cloud AI service. Saved rules use ordinary text matching, and personal reply memory retrieves previous wording; it does not train or fine-tune a model. Suggestions can be unsuitable or miss context. Use the preview before enabling automatic sending.

In this version, personal-memory and model replies carry the label `Auto response"Text here"`. Saved responses have a separate, optional `auto reply: "Text here"` label. These labels identify automation; a personal-memory reply may simply reuse text you supplied.

## What it does

- Replies through Google Messages' notification Reply action, without replacing your SMS app.
- Lets you enable individual contacts, link their conversations, and set reply hours.
- Supports up to 30 saved incoming-message/response pairs per contact, with adjustable wording thresholds.
- Can reuse replies you teach it or suitable exchanges exposed in notifications.
- Offers optional offline model suggestions when no saved or personal reply qualifies.
- Includes a message preview and an Activity log explaining the selected reply or why nothing was sent.
- Prevents duplicate notification replies and skips recognized auto-reply loops. There is no cooldown or daily reply cap.

The UI uses Android framework controls. Reply hours use native time pickers; equal start and end times mean any time, and overnight ranges are supported.

## Development on Windows

No physical phone is needed for development. Open the repository root in VS Code and run the commands below from that directory, alongside `README.md`, `settings.gradle`, and `gradlew.bat`.

### Prerequisites

- JDK **17**, with `java`, `javac`, and `keytool` available.
- Android SDK Platform **35**, Build Tools **36.0.0**, Platform Tools, and NDK **27.0.12077973**.
- For previews: Android Emulator, hardware virtualization, and an **x86_64** Android Virtual Device created in Android Studio Device Manager.
- VS Code and the recommended [Emulator Dock for Android](https://marketplace.visualstudio.com/items?itemName=aaddiiittyaa.emulator-dock) extension to display the emulator beside your code.

The project pins Android Gradle Plugin **8.13.2** and Gradle **8.13**. Command-line builds select an installed JDK 17 through `gradle/gradle-daemon-jvm.properties`. Dependencies need Internet access when first downloaded on the computer; installed-app inference runs offline.

For VS Code imports, set **Java > Import > Gradle > Java: Home** (`java.import.gradle.java.home`) in your **User Settings** to your installed JDK 17 directory. Keep this machine-specific path out of workspace settings. The workspace selects the Gradle wrapper and pins the fallback version to 8.13. If an earlier import used another Gradle or Java version, run **Java: Clean Java Language Server Workspace**, then choose **Restart and delete** to rebuild the editor's cached project configuration.

### Open the repository

Clone with Git, or download and extract the repository ZIP from GitHub:

```powershell
git clone https://github.com/Liam541/Text-Replier.git
cd Text-Replier
```

In VS Code, choose **File → Open Folder** and select the directory containing this README. The included [workspace tasks](.vscode/tasks.json) will then be available.

### First build

Point the build at your SDK. This also creates the local development signing key needed by subsequent preview builds:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/build.ps1 -SdkPath "$env:LOCALAPPDATA\Android\Sdk"
```

Use your actual SDK directory if it differs. The scripts remember it outside the source folder in `%LOCALAPPDATA%\TextReplierPrivate\sdk-path.txt`. The optimized APK is exported to `%LOCALAPPDATA%\TextReplierPrivate\artifacts\app\release\text-replier.apk`; this command does not install it.

The pinned NDK is required for release builds so native debug symbols are stripped. Install it with Android Studio SDK Manager or `sdkmanager "ndk;27.0.12077973"` for the selected SDK.

Builds currently use a generated local development key in `%LOCALAPPDATA%\TextReplierPrivate\prototype.keystore`, with the development password `android`. Keep that key locally to update an existing installation without changing its signing identity. Configure your own release signing before distributing maintained releases.

The supplied build, preview, and test scripts keep signing keys, SDK configuration, generated APKs, caches, test results, and emulator logs under **`%LOCALAPPDATA%\TextReplierPrivate`**, outside this source folder. IDE imports reuse that saved SDK location. Java autobuild is disabled; use the supplied tasks to build and preview.

VS Code's Gradle imports can create ignored `.gradle` caches containing local paths. Before sharing the entire folder outside Git, close VS Code and remove any `.gradle` directories, then review newly generated files. Git excludes these caches through `.gitignore`. Manually exported diagnostics also need review before sharing.

### Open the emulator

1. In VS Code, choose **Terminal → Run Task → Preview Android app (emulator only)**.
2. Press **Ctrl+Shift+P** and run **Android Emulator: Open Emulator Beside Editor**.
3. Edit the Java/UI code and rerun the preview task to rebuild and reopen the app. Settings are retained between normal updates.

If you have several virtual devices, select one explicitly:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/preview.ps1 -Avd YOUR_AVD_NAME
```

The preview script discovers the emulator SDK from environment variables or common install locations; `-EmulatorSdkPath PATH` overrides it. Emulator Dock also detects common SDK locations, or you can set `emulatorDock.sdkPath` in your VS Code user settings.

If the emulator fails to boot because of graphics drivers or a saved snapshot, close it and run `scripts/preview.ps1 -Gpu software -ColdBoot`. This skips loading the snapshot and retains the virtual device's app data.

The preview installs only on emulator serials, using the separate package `com.aphrodite.textreplier.prototype`. Its APK is `%LOCALAPPDATA%\TextReplierPrivate\artifacts\app\prototype\text-replier.apk`. This is a native rebuild workflow. The emulator can exercise controls and offline inference, but does not establish real cellular/RCS delivery.

## Set up replies

1. Open **Settings → Notification access** and allow Text Replier to receive notifications.
2. After a contact sends a Google Messages notification, choose **Add contact → Recent Messages conversation** and select that conversation. A phone contact or typed name still needs a linked conversation before sending.
3. Under **Responses**, add an incoming phrase and a response, such as `Thank you` → `You're welcome`.
4. Use **Preview a message**, then **Save contact**. The tester sends nothing.
5. Use **Smart replies** to control personal memory, learning, and generic suggestions. Use **Options** for reply hours, tone, and saved-response labels.
6. When ready, choose **Contacts → Change mode → Send automatically**. **Preview only** logs eligible incoming replies without sending; **Paused** stops automatic replies.

Switching editor sections keeps unsaved changes. Cancel/Back asks before discarding them. Teaching or deleting reply-memory examples saves immediately, as indicated in the UI.

## How replies are chosen

1. **Saved responses:** wording thresholds range from 70 to 100, with 85 as the default. A score of 100 means normalized exact wording. The matcher accounts for some shorthand and nicknames while checking changes such as negation, numbers, and question form. The score is a wording measure, not an AI confidence percentage.
2. **Personal reply memory:** candidates need a wording score of at least 90 and either an explicitly taught example or two consistent observations. Observed responses also need at least 80% agreement among similarly strong evidence. Conflicts can prevent a reply; unapproved examples older than 180 days expire from selection.
3. **Optional model suggestion:** the bundled model handles casual English conversations using up to 10 recent messages. The app's tone setting applies only to generic suggestions. Saved responses and personal wording are retained as written. See the [model's documented limitations](https://developers.google.com/ml-kit/language/smart-reply#limitations).
4. **No suitable response:** nothing is sent. Activity records the reason.

Turn off **Allow generic offline suggestions** to use only saved rules and personal memory. Turn off **Use smart replies** to use saved responses alone.

## Privacy and limits

The messaging APK has no Internet, SMS, microphone, phone-state, accessibility-service, or full-address-book permission. It requires notification access to read eligible Google Messages notifications and use their Reply action. The contact picker can read the individual contact you select. Google Messages handles outgoing message transport.

Context and reply memory remain in private app storage, with Android backup disabled. Each smart-enabled conversation retains up to **20 recent messages**, capped at **2,000 characters each**, and up to **60 personal exchanges**. Review or delete memory in **Smart replies** and recent context in **Options**. Turning learning off stops new observations; it does not delete existing memory. Saving a contact with smart replies off clears its recent context.

Text Replier cannot read the full Google Messages archive. Learning depends on the incoming and outgoing messages exposed in notifications. An open or muted chat may not produce a usable notification. Groups, summaries, unsupported formats, outgoing messages, and authentication-required Reply actions are skipped. Android battery restrictions and force-stopping the app can interrupt operation.

Only new messages after settings were changed and no more than five minutes old qualify. Existing notifications are observed at startup without replying. Predictions are discarded if settings, conversation state, or the incoming message have changed. Activity's **handed to Messages** means the Reply action was accepted; it does not confirm delivery.

## Tests and size

```powershell
# Matching and reply-policy checks; no Android device required
powershell -ExecutionPolicy Bypass -File scripts/test.ps1

# Android checks on a running emulator
powershell -ExecutionPolicy Bypass -File scripts/emulator-test.ps1

# Inspect the built ARM64 release APK (Python 3)
python scripts/check-apk-size.py "$env:LOCALAPPDATA\TextReplierPrivate\artifacts\app\release\text-replier.apk"
```

VS Code also provides **Test reply rules** and **Test Android app (emulator only)** tasks. For multiple emulators, pass `-Device emulator-PORT`; use `-EmulatorSdkPath PATH` if the test SDK is outside its default location. The emulator tests use isolated preferences, send replies only to a local test receiver, remove the temporary test APK, and reopen the prototype. Results are written to `%LOCALAPPDATA%\TextReplierPrivate\emulator-test-results.txt`.

Verification recorded on **November 28, 2026**:

| Check | Result |
| --- | --- |
| JVM matching/policy assertions | 112 passed |
| Android instrumentation, x86_64 API 37 emulator | 132 passed, including empty contact-list startup |
| Optimized ARM64 release build, APK signature and alignment | Passed |
| Earlier Samsung Galaxy A03s / Android 13 validation | 113 Android assertions and 54 release smoke assertions passed |

These checks cover matching, migration, isolated notification reply dispatch, duplicate protection, offline inference, and editor behavior. They do not establish compatibility with every device or messaging configuration. Tests use placeholder contacts and phone numbers; no contact list or message archive is bundled with the app.

The measured ARM64 APK is approximately **12.11 MB**, including its offline model. Native-symbol stripping and code/resource shrinking reduced the earlier 15.00 MB build by about **19%**. Models and native runtime account for about 90% of the remaining package. APK size differs from installed storage and RAM; the debug emulator build is larger.

## Repository layout

The Android project lives directly at the repository root.

| Path | Purpose |
| --- | --- |
| [`app/`](app/) | Text Replier's Java source, Android manifest, resources, and app build configuration. |
| [`tests/`](tests/) | JVM and Android instrumentation checks. |
| [`scripts/`](scripts/) | Build, preview, test, and APK inspection commands. |
| [`gradle/`](gradle/) | Gradle wrapper files and local workspace configuration. |
| [`gradlew`](gradlew), [`gradlew.bat`](gradlew.bat) | Gradle launchers for Unix and Windows. |
| [`build.gradle`](build.gradle), [`settings.gradle`](settings.gradle), [`gradle.properties`](gradle.properties) | Main project's Gradle configuration. |
| [`.vscode/`](.vscode/) | Editor settings, tasks, and extension recommendations. |
| [`.gitignore`](.gitignore) | Excludes generated output, caches, and private local files from Git. |
| [`call-recorder/`](call-recorder/README.md) | Independent recorder prototype with its own README and build configuration. |

## Separate recorder project

[`call-recorder/`](call-recorder/README.md) preserves an independent call-recorder prototype and its Windows scripts. It is excluded from the main Gradle build and both messaging APKs. Building or previewing Text Replier does not install or activate the recorder. Real two-sided call recording remains unverified; see its own README for its limitations.
