# Pulse Meter

Native Kotlin and Jetpack Compose Android utility targeting Android 15/16 (API 35/36).

## Build

Use Android Studio with JDK 17+ and Android SDK API 36. Open this directory and run the `app` configuration. GitHub Actions builds on pushes and pull requests and attaches a debug APK to the workflow run. Build locally with the Gradle wrapper using `gradlew.bat assembleDebug` on Windows or `./gradlew assembleDebug` on macOS/Linux.

## Implemented foundation

- Material 3 Compose dashboard, system light/dark theme, app list, and firewall preview.
- Room entities and DAO for local firewall rules and session logs.
- TrafficStats-based foreground speed notification service and background permission helper.
- NetworkStatsManager repository for mobile/Wi-Fi totals and UID foreground/background breakdown.
- Local VPN service scaffold and Quick Settings tile registration.
- GitHub Actions build, unit-test, lint-check, and debug-APK artifact pipeline.

## Limitations

The changing dashboard rates and displayed app totals are illustrative preview data, not device measurements. Connect the UI to the device services before using it as a monitor.

The VPN code is an experimental, local blackhole scaffold, not a finished production firewall. It does not forward packets, correctly identify or count UIDs, enforce quotas, independently block mobile versus Wi-Fi, or support background-only rules. Do not rely on it for network restrictions. A local VPN cannot run alongside another VPN.

Android NetworkStatsManager requires user-granted Usage access. Status-bar icon placement and background-service availability remain under Android and OEM control. The requested floating overlay, complete quota/notification workflow, CSV export, monthly charts, and Glance widgets are not implemented.
