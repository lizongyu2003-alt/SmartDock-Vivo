<div align="center">

<h1 align="center">Smart Dock Vivo</h1>

<p align="center">
  <b>An iQOO / vivo (OriginOS) fork of Smart Dock</b><br/>
  Native vivo small windows, pinned-only dock, accessibility keep-alive,<br/>
standard Android widgets and a desktop edit mode.
</p>

<p align="center">
  <a href="https://github.com/lizongyu2003-alt/SmartDock-Vivo/releases"><img src="https://img.shields.io/github/v/release/lizongyu2003-alt/SmartDock-Vivo?style=for-the-badge&color=2ea44f" alt="Latest release"/></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/lizongyu2003-alt/SmartDock-Vivo?style=for-the-badge" alt="License"/></a>
  <img src="https://img.shields.io/badge/Android-11%2B-green?style=for-the-badge&logo=android" alt="Android 11+"/>
  <img src="https://img.shields.io/badge/Target-iQOO%20%7C%20vivo%20OriginOS-blue?style=for-the-badge" alt="iQOO / vivo OriginOS"/>
</p>

</div>

---

## What is this?

**Smart Dock Vivo** is a public iQOO / vivo special-edition fork of
[Smart Dock](https://github.com/axel358/smartdock). It keeps the Smart Dock desktop
overlay and adds the pieces that are needed to make it behave like a real desktop
launcher on vivo OriginOS:

- apps open in **vivo native small windows** (`mode=vivofreeform`) instead of
  falling back to fullscreen;
- the dock starts in a **clean pinned-only state** instead of filling up with
  recent-app icons;
- the accessibility service **keeps itself alive** after reboots and process
  restarts without requiring Shizuku to stay running;
- standard Android **AppWidgets** can be added to the desktop;
- widgets and pinned desktop app icons can be moved and resized in a dedicated
  **edit mode**.

The fork uses a separate application id (`cu.axel.smartdock.vivo`) so it can be
installed next to upstream Smart Dock and does not share its data or host ids.

The repository presentation and public project settings follow
[YoukiDex](https://github.com/mrYouki/YoukiDex-Android-Desktop), another
desktop-experience project built on top of the Smart Dock idea.

---

## Features

### 1. vivo native small windows

- Launches apps through vivo's native freeform path: `windowingMode=106` plus a
  `vivoFreeformStartInfo` activity option (via `HiddenApiBypass`). This is the
  same small-window path used by vivo's own sidebar, not AOSP freeform.
- Works without enabling the global AOSP freeform developer flags.
- Long-press an app in the app menu or dock → **打开方式…** → **小窗** or
  **全屏**. The choice is remembered per app.
- Legacy saved modes (`standard`, `maximized`, `portrait`) from older Smart Dock
  versions are normalized to vivo small-window mode on vivo devices.
- Bluetooth settings, Wi-Fi settings, date/Alt+P, display settings and the
  Smart Dock settings gear open in vivo small windows as well.

### 2. Clean dock by default

- Upstream Smart Dock appended "running/recent apps" to the dock. Those icons
  were not pinned, so long-press only offered "pin" and there was no way to
  unpin them.
- Smart Dock Vivo defaults `max_running_apps` and
  `max_running_apps_landscape` to `50` (migration `vivo_running_tasks_v2`), and
  refreshes running/recent task icons every 1.5 seconds plus on window changes.
  Pinned icons can be added with **长按应用 → 添加到… → Dock**; long-press a
  running app icon to unpin/move or **结束运行**.
- After hiding the dock (pin button / swipe down), swipe up from the bottom
  activation strip to bring it back. With `auto_pin` enabled (default) it is
  pinned again; otherwise it is shown in the unpinned state.
  The touch strip is kept at least 32dp tall even if a smaller value was saved,
  a slow drag upwards works as well as a fling, and a simple tap on the strip
  also brings the dock back.
- On screen off / lock screen, the dock, handle, app menu and quick settings
  overlays are hidden; they return automatically after unlock according to the
  pinned/handle/swipe state.
- Existing installations are migrated once via the `vivo_clean_dock_v1`
  preference.

### 3. Keep-alive for accessibility and overlays

- `WRITE_SECURE_SETTINGS` is used to restore the accessibility service component
  after the system clears it.
- A one-shot `AlarmManager` watchdog re-arms itself every 60 seconds, and a
  boot / package-replaced receiver restarts the chain after a reboot or app
  update.
- `am force-stop` clears the service; when the default HOME app is launched again
  its `onCreate` restores the service and all overlay windows.
- The notification center needs Notification Listener access. Grant it once via
  `adb shell cmd notification allow_listener
  cu.axel.smartdock.vivo/cu.axel.smartdock.services.NotificationService` or
  Settings → Notification access → Smart Dock Vivo; the center then mirrors active
  system notifications and supports dismiss / clear all.
- Does **not** require Shizuku or root at runtime.

### 4. Dock stays visible over Settings

Android 12+ Settings calls `Window.setHideOverlayWindows(true)`, which hides
ordinary `TYPE_APPLICATION_OVERLAY` windows. Smart Dock Vivo attaches its
overlays from the `AccessibilityService` as `TYPE_ACCESSIBILITY_OVERLAY`, so the
dock remains visible while Settings / Bluetooth settings are open.

### 5. Standard Android AppWidgets

- Real `AppWidgetHost` (host id `0x5D0C01`) inside `LauncherActivity`.
- Custom widget picker lists all installed providers and shows app name,
  widget label and icon.
- First widget binding uses the system "allow widget binding" dialog
  ("始终允许" + "创建"); configuration activities are supported.
- Widget ids and geometry are persisted in
  `shared_prefs/launcher_widgets.xml` and `launcher_geometry.xml`.
- Normal mode still forwards taps and swipes to the real widget (weather, media
  controls and hotspot widgets stay interactive).
- Quick settings brightness: dragging the slider switches to manual brightness
  (0–255). Tapping the sun icon enables automatic brightness, swaps to an amber
  sun-with-A icon and plays a rotate/pulse animation.
- Quick settings volume: tapping the music-note icon opens a secondary volume
  panel with four independent vertical sliders — Media, Ringtone, Alarm and
  Call — mapped to `STREAM_MUSIC`, `STREAM_RING`, `STREAM_ALARM` and
  `STREAM_VOICE_CALL`. Tap outside, the close button, or reopen quick settings
  to dismiss it. The panel is also hidden automatically when the screen locks.

### 6. Desktop edit mode

- **Long-press a widget or a pinned desktop app icon** (~500 ms) to enter edit
  mode.
- In edit mode:
  - drag a widget or icon to move it inside its desktop canvas;
  - drag the `◢` handle at the bottom-right to resize a widget or scale an app
    icon (icons: 0.6×–1.8×);
  - tap `✕` to remove the widget or unpin the app;
  - tap **完成** at the top center to leave edit mode.
- The **完成** button is a custom-drawn view (`Canvas.drawText` with font-metrics
  centering), so the label stays centered on OriginOS.
- Desktop app labels are limited to two clean lines with end ellipsis, avoiding
  clipped text fragments under icons.
- All positions and sizes survive process restarts.

### 7. Other fixes

- Own-package Settings activity is launched into a separate vivo small-window
  task (`newInstance=true`), so it no longer gets swallowed by the HOME task.
- `getRecentTasks(max=0)` returns an empty list instead of one accidental task.
- Bluetooth / Wi-Fi / Settings quick actions use the vivo path even when they
  are system intents with a `null` package name.

---

## What this fork does *not* do

- Launches from notifications, other apps' deep links or the system Recents view
  do not pass through Smart Dock's `launchApp`; those may still open fullscreen.
- Widgets live in the right-hand desktop canvas and icons in the left-hand
  canvas. There is no grid snapping or automatic push-aside; overlap is allowed.
- Adding a widget with its own configuration screen is supported; re-opening
  that configuration screen for an existing widget is not.
- **结束运行** works like the system Force Stop button in App info. Without
  Shizuku it opens `ACTION_APPLICATION_DETAILS_SETTINGS` for the package, lets the
  accessibility service click **强行停止 / Force stop**, then confirms
  **确定 / OK** and returns Home; this also stops visible vivo freeform windows.
  With Shizuku it removes the task directly. If the system page never exposes the
  button within 8 seconds, a failure toast asks you to stop it manually.
  Shizuku is optional: after a reboot when Shizuku is no longer running, the
  Shizuku path fails its liveness check and the App-info accessibility automation
  is used instead.
- Tested on an **iQOO Pad5e (OriginOS / Android 16, 2800×1968)**. Other
  vivo/iQOO models may need per-device adjustments.
- The checked-in build is debug-signed; there is no Play Store or release
  signing key in this fork.

---

## Requirements

- Android 11+ (`minSdk 30`), compiled/targeted against SDK 36
- JDK 17
- Android SDK Platform 36 and Build-Tools 36.0.0
- A vivo/iQOO device running OriginOS for the native small-window features
- ADB for one-time permission grants

---

## Build

```powershell
# Windows PowerShell example
$env:ANDROID_HOME = "C:\path\to\android-sdk"
$env:JAVA_HOME    = "C:\path\to\jdk-17"
.\gradlew.bat assembleDebug --no-daemon --console=plain
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install/update it with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Setup on the device

After installing the APK, grant the restricted pieces once over ADB:

```bash
# Used by the accessibility keep-alive watchdog
adb shell pm grant cu.axel.smartdock.vivo android.permission.WRITE_SECURE_SETTINGS

# Recent/usage information used by Smart Dock's app menu
adb shell appops set cu.axel.smartdock.vivo GET_USAGE_STATS allow

# Required for changing screen brightness from the quick settings panel
adb shell appops set cu.axel.smartdock.vivo android:write_settings allow

# Accessibility service (or enable it manually in Settings → Accessibility)
adb shell settings put secure enabled_accessibility_services cu.axel.smartdock.vivo/cu.axel.smartdock.services.DockService
adb shell settings put secure accessibility_enabled 1

# Notification listener access (or enable in Settings → Notification access)
adb shell cmd notification allow_listener cu.axel.smartdock.vivo/cu.axel.smartdock.services.NotificationService

# Set as the default HOME app (optional but recommended; or pick it in Settings)
adb shell cmd role add-role-holder --user 0 android.app.role.HOME cu.axel.smartdock.vivo
```

Grant "Display over other apps" when prompted. Battery optimization exemption
for the app is recommended so the keep-alive watchdog can run reliably.

The first time a widget is added, the system asks whether Smart Dock Vivo may
bind widgets. Check **始终允许** and tap **创建**.

---

## Usage

| Action | How |
|---|---|
| Open app in vivo small window | Normal tap in app menu / dock (default on vivo) |
| Force fullscreen for one app | Long-press app → **打开方式…** → **全屏** |
| Pin an app to the dock | Long-press app → **添加到…** → **Dock** |
| Unpin / move a dock app | Long-press a pinned icon in the dock |
| Add a widget | Long-press empty desktop → **添加小组件** → choose a provider |
| Enter desktop edit mode | Long-press a widget or a pinned desktop app icon (~0.5 s) |
| Move a widget or icon | In edit mode, drag it |
| Resize a widget | In edit mode, drag its bottom-right `◢` handle |
| Scale an app icon | In edit mode, drag its bottom-right `◢` handle |
| Remove widget / unpin app | In edit mode, tap its top-right `✕` |
| Leave edit mode | Tap **完成** at the top center |
| End a running app | Long-press its icon in the dock → **结束运行** |

---

## Permissions and why they are needed

| Permission | Purpose |
|---|---|
| Accessibility Service | Dock overlays, app menu, desktop interaction |
| `SYSTEM_ALERT_WINDOW` | Overlay windows for dock, app menu, quick panel |
| `WRITE_SECURE_SETTINGS` | Restore accessibility component in keep-alive |
| `PACKAGE_USAGE_STATS` | Running/recent apps list in app menu |
| `QUERY_ALL_PACKAGES` | List installed apps and widget providers |
| `BIND_APPWIDGET` declaration | Standard Android widget binding flow |
| `RECEIVE_BOOT_COMPLETED` | Restart keep-alive chain after reboot |
| Notification / storage / shortcut permissions | Original Smart Dock features |

---

## Project layout (fork additions)

| File | Role |
|---|---|
| `app/src/main/java/cu/axel/smartdock/utils/VivoFreeformUtils.kt` | vivo `windowingMode=106` + `setVivoFreeformStartInfo` launch path |
| `app/src/main/java/cu/axel/smartdock/utils/KeepAlive.kt` | AlarmManager watchdog + broadcast receiver |
| `app/src/main/java/cu/axel/smartdock/utils/LauncherWidgets.kt` | Widget host id and persisted widget id list |
| `app/src/main/java/cu/axel/smartdock/activities/WidgetPickerActivity.kt` | Custom AppWidget provider picker / bind / configure flow |
| `app/src/main/java/cu/axel/smartdock/activities/LauncherActivity.kt` | Widget host, desktop canvases, drag/resize edit mode, custom Done button |
| `app/src/main/java/cu/axel/smartdock/services/DockService.kt` | Launch mode normalization, vivo launch routing, overlay handling |
| `app/src/main/java/cu/axel/smartdock/utils/AppUtils.kt` | Pinned/recent app list fixes |
| `app/src/main/java/cu/axel/smartdock/utils/Utils.kt` | `TYPE_ACCESSIBILITY_OVERLAY` for DockService windows |
| `app/src/main/res/layout/activity_launcher.xml` | Landscape desktop canvases |
| `app/src/main/res/layout-port/activity_launcher.xml` | Portrait desktop canvases |

---

## Credits and references

- **Upstream:** [axel358/smartdock](https://github.com/axel358/smartdock) — the
  original Smart Dock project (GPL-3.0).
- **Presentation / project reference:**
  [mrYouki/YoukiDex-Android-Desktop](https://github.com/mrYouki/YoukiDex-Android-Desktop)
  — README style, feature-oriented description and public repository layout.
- **AppWidget flow references:** AOSP Launcher3 `Launcher.java`,
  [Kvaesitso](https://github.com/MM2-0/Kvaesitso) widget picker / bind helper,
  and TBLauncher's custom widget picker commit.
- **vivo freeform launch technique:** adapted from Smart Edge's sidebar
  small-window extras and `ActivityOptions.setVivoFreeformStartInfo`.

---

## License

GPL-3.0, same as upstream Smart Dock. See [LICENSE](LICENSE).
