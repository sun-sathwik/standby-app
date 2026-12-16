# StandBy for Android

An iPhone-style StandBy screen for Android, built for the Motorola Edge 70 Pro.

## What it does

- **Widgets page:** two widget stacks side by side. Swipe up or down on either one to change it.
  - Left: analog clock, Timer/Stopwatch, digital clock, world clock, battery
  - Right: Google Calendar (month + that day's events), Up next, Timer/Stopwatch, battery, world clock
- **Clocks page** (swipe left): full-screen Analog, Digital, Solar and Float faces. Swipe up or down to change.
- **Night mode:** when the room is dark (light sensor), everything turns dim red.
- **Screen saver:** starts by itself while charging (see below).
- **Timer:** set it with iPhone-style wheels (hours, minutes, seconds). It rings with your alarm sound and vibrates. **Stopwatch** has laps.
- Burn-in protection: the screen shifts by a few pixels each minute.

Long-press anywhere for settings.

## Install

1. Open the latest release on this repo (**Releases → StandBy build N**) on your phone.
2. Download **StandBy.apk** and open it. Allow "Install unknown apps" for your browser when asked.
3. Open StandBy and allow calendar access.

## Updates

StandBy checks this repo for a new build every few hours and offers to install it. You can also
long-press → *Check for updates*. The first time, Android asks you to allow StandBy to install apps.

## Start automatically while charging

Phone **Settings → Display → Screen saver** (or long-press in the app → *Start automatically while charging*):
choose **StandBy**, and set **When to start** to **While charging**.

## Build

Every push to `main` builds the APK on GitHub Actions and publishes it as a release.
