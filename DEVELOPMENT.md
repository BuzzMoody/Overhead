# Developing Overhead

How the app works inside, and how to build and release it. To use it, see the [README](README.md).

## How it fits together

Everything is in `app/src/main/java/au/buzzmoody/overhead/`.

| File | Role |
| :-- | :-- |
| `WatchService.kt` | Runs in the background and checks for planes once a minute. Starts again after a restart or an update |
| `PlaneSource.kt` | Gets the planes near a position, from adsb.fi |
| `Plane.kt` | Reads the replies, and tells military, police and commercial planes apart |
| `Rules.kt` | The settings, and which planes to alert for |
| `Sky.kt` | Distances, directions, and whether the sun is up |
| `AlertText.kt` | The words of an alert |
| `Alerts.kt` | Notifications |
| `SettingsStore.kt` | Saves the settings |
| `MainActivity.kt` | The screen |

`Plane.kt`, `Rules.kt`, `Sky.kt` and `AlertText.kt` don't use Android, so they can be tested without a phone.

## Where planes come from

[adsb.fi's open data](https://github.com/adsbfi/opendata) is free for personal use, up to one request a second, as long
as the app credits it with a link. It's asked about a position rounded to about 1 km, and distances are worked out on
the phone.

Its replies have the same format as ADS-B Exchange's, so another service only needs a new `PlaneSource`. ADS-B Exchange's
own API is US$10 for 10,000 requests a month, which is about one every four minutes.

How planes are told apart, in this order:

- **Police:** a callsign like `POL30`, or an owner with "police" in its name.
- **Military:** marked as military in the data.
- **Commercial:** a callsign like an airline's, with three letters and then a number.

## Build it

You need Java 21 and the Android SDK, with `ANDROID_HOME` set. Android Studio is optional.

- `./gradlew lintDebug testDebugUnitTest` runs the checks.
- `./gradlew installDebug` puts it on a connected phone. It has its own ID, so it doesn't replace the released app.

## Release it

Changes go through pull requests, which are squash merged. Describe each one in plain English under **Release notes**.
To release, run the **Release** workflow and choose a patch, minor or major bump. It runs the checks, builds and signs
`Overhead.apk`, tags the version and builds the release notes from those descriptions.

It needs two repository secrets: `KEYSTORE`, a keystore in base64 with a key called `overhead`, and
`KEYSTORE_PASSWORD`. Keep a copy of both somewhere safe. Android only installs an update signed with the same key.
