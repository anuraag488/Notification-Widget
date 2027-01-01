# Anu Dashboard Widget

A customizable Android home-screen dashboard widget combining live interactive notifications, weather, and upcoming calendar events with per-widget profiles and rule automation.

## Features

* **Live Notification Feed:** Standard, `MessagingStyle` chat bubbles (with inline photo/video previews, sender avatars, and expand/collapse), `BigPictureStyle`, `MediaStyle` transport controls & progress, `CallStyle` actions, Android 16+ `ProgressStyle` bars, live chronometers, direct reply (`RemoteInput`), custom `RemoteViews`, and per-app stacking.
* **Notification Rules & History:** Filter by app, title/body (`Contains`, `Starts with`, `Regex`), ongoing/media flags, category, and time window. Automate pin, highlight, force-show, hide, OTP clipboard copy, action auto-tap, snooze, dismiss, and history exclusion. Includes searchable history with offline icon caching for uninstalled apps.
* **Weather & Calendar:** Open-Meteo (free), Google Weather, or OpenWeatherMap with GPS or manual city geocoding, alongside upcoming calendar agenda events and event-boundary scheduling.
* **Per-Widget Customization & Backup:** Independent Dark/Light color schemes, AMOLED mode, typography, icon/padding controls, per-widget section/theme/package filters, and versioned JSON backup/restore.

## Architecture

```text
NotificationListenerService (DashboardNotificationListenerService)
  ├── NotificationContentExtractor / NotificationBitmapLoader / NotificationContentViews
  ├── NotificationMediaSessionManager
  ├── NotificationRuleEngine ──► NotificationHistoryStore / NotificationSnoozeStore
  └── NotificationHub (in-memory StateFlow + per-widget batch cache)
           │
           ▼
DashboardWidgetUpdater (SerializedIoQueue + ScreenStateMonitor + JobScheduler)
  ├── WeatherRepository / CalendarRepository ──► DashboardSnapshotStore
  ├── DashboardWidgetProvider (AppWidgetProvider + Binder fallback)
  ├── DashboardWidgetService / NotificationRowBinder / NotificationChatBubbleBinder
  └── WeatherCalendarBinder / DashboardWidgetPreviewBuilder (API 35+ live picker preview)
```

## Permissions

* **Notification Access** (`BIND_NOTIFICATION_LISTENER_SERVICE`): Required for reading, dismissing, snoozing, and replying to notifications.
* **Calendar (`READ_CALENDAR`)**: Optional; displays upcoming calendar events.
* **Location (`ACCESS_COARSE_LOCATION`)**: Optional; auto-detects city for weather (manual city works without location permission).
* **Internet / Network / Boot (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`)**: Weather updates and post-reboot widget/job rescheduling.

## Building & Testing

* **Unit tests:** `gradle testDebugUnitTest`
* **Debug APK:** `gradle assembleDebug`
* **Release APK:** `gradle assembleRelease`

Release signing reads `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` from environment variables (falling back to debug signing locally when unset).
