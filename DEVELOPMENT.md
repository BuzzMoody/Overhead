# Developing Overhead

How the app works inside, and how to build and release it. To use it, see the [README](README.md).

## How it fits together

Everything is in `app/src/main/java/au/buzzmoody/overhead/`.

| File | Role |
| :-- | :-- |
| `WatchService.kt` | Runs in the background and checks for aircraft. Starts again after a restart or an update |
| `Quiet.kt` | Tells whether Do Not Disturb or a mode such as Bedtime is on |
| `PlaneSource.kt` | Gets the aircraft near a position, from adsb.fi |
| `RouteBook.kt`, `Route.kt` | Looks up where an aircraft is going, and checks that it makes sense |
| `FactBook.kt` | Looks up airlines, engines and countries |
| `Photos.kt` | Finds an aircraft's photo |
| `CourseMap.kt` | Draws where aircraft are, where one has been and where it's heading |
| `Maps.kt` | Draws the map that goes behind them: streets or satellite |
| `SavedFiles.kt` | Keeps routes on the phone for a while |
| `Http.kt` | Fetches things from the internet |
| `Plane.kt` | Reads the replies, and tells military, police and commercial aircraft apart |
| `Rules.kt` | The settings, and which aircraft to alert for |
| `Sky.kt` | Distances, directions, and whether the sun is up |
| `AlertText.kt` | The words of an alert |
| `Alerts.kt` | Notifications |
| `PastAlerts.kt` | The database of every alert, and how it's searched |
| `Earlier.kt`, `EarlierList.kt` | What a past alert is, what to search for, and the list of them on the screen |
| `Details.kt`, `DetailsPopup.kt` | What there is to say about one aircraft, and the pop-up that says it |
| `SettingsStore.kt` | Saves the settings |
| `MainActivity.kt` | Starts the screen, and asks for permissions |
| `Layouts.kt` | Lays the screen out for phones, open and half-open Folds, and tablets |
| `Radar.kt` | The map of the aircraft around you, with a card for the one you pick |
| `CardPhoto.kt` | The photo that drops down from that card, and where there's room for it |
| `Controls.kt` | The rest of what's on the screen, such as switches, sliders and lists |
| `Release.kt` | Reads the latest release from GitHub, and tells whether it's newer |
| `Updater.kt`, `UpdateCard.kt` | Downloads and installs a new version, and offers it on the screen |
| `Theme.kt` | Colours and type |

`Plane.kt`, `Rules.kt`, `Sky.kt`, `Route.kt`, `RouteBook.kt`, `AlertText.kt` and `Release.kt` don't use Android, so they can be tested without a phone.

## When it checks

Once a minute, or every 20 seconds while the app is open. Opening it also checks straight away, but never within 15
seconds of the last check. The service can tell that the app is open because the screen follows `currentNearby` only while
it's showing.

If adsb.fi can't be reached, the waits grow from 1 minute to 8. Opening the app tries once more, but doesn't start the
waits again from 1 minute. If no kinds of aircraft are chosen for after dark, it doesn't ask adsb.fi until sunrise, and
only works out whether the sun is up, every 5 minutes or as above while the app is open.

## How far it goes

Low aircraft count within 10 km at most and high ones within 20 km, or 20 km and 40 km with Extended range on. The limits are
at the end of `Settings` in `Rules.kt`. A distance that's past its limit is still saved, including one from before there were
limits, so turning Extended range on brings it back. `lowKm` and `highKm` are always within the limits, so use those.

## When alerts wait

An aircraft in range but less than 2° above the horizon doesn't alert yet. It isn't marked as seen, so each check looks
at it again until it's higher or closer, or gone. That's about 340 ft at 3 km, 1,150 ft at 10 km and 2,300 ft at 20 km.
It still shows in the app. One that doesn't send its altitude alerts straight away. Once an aircraft has alerted, getting
low doesn't clear the alert.

The altitude is a pressure reading for an average day at sea level. On high ground the angle comes out too big, so fewer
aircraft wait. When the air pressure is high it comes out too small, so very low ones can wait until they're closer.

## When alerts go away

Each check clears the alerts of aircraft that are now more than a fifth past the distance they alert within. The extra
stops one near the edge from vanishing as soon as it's shown. An aircraft that alerted while it was high keeps the longer
distance after it gets low, because it's often on its way in to land and won't alert a second time. An aircraft that
hasn't been seen for 3 minutes counts as gone too, such as after it lands or when there's no connection.
Turning off **Watch for aircraft** clears them all.

Android clears any alert after 30 minutes, in case the app is stopped and can't. That includes an aircraft that is still
circling, which won't alert again until it has been away for half an hour.

## When an alert is tapped

The app opens with that aircraft picked and its photo open, if there is one. **View** does the same. If the app is
already open, whatever was covering the map closes. An aircraft that's beyond the edge of the map still gets its card and
its course.

The alert can be a minute old, or the aircraft may not have sent its position for a while, so it isn't always there. Then
the card says that it's no longer on the map, and links to where it was on ADS-B Exchange. It changes back by itself if the
aircraft is seen again. While the app is still getting the first positions, it waits. An example alert isn't a real aircraft
near you, so its card says that.

## Past alerts

Each alert is added to `alerts.db` as it's sent, with what it said, so the list doesn't ask the internet for anything. It's
in the folder that Android leaves out of backups and out of moves to a new phone. Nothing is ever taken out. 100,000 alerts
are about 20 MB. Example alerts aren't saved.

Up to version 1.1.1, the alerts from the last day were in `alerts.json`. They're copied the first time the database is opened,
and then that file is deleted.

An aircraft that's still in range is left out of **Earlier** for up to half an hour, as the app already lists it. It shows
there once it has gone. Its earlier visits are always there.

**How many times** an aircraft has been over is how many alerts there are with its transponder address or its registration. So
it doesn't count times when there was no alert, such as while paused, in Do Not Disturb or when it was too far away. Addresses
that start with `~` are made up by receivers and used again, so those don't count as the same aircraft.

**A missing registration** is filled in when the app is opened, as versions up to 1.1.1 didn't save them. It comes from another
alert for the same address, or from the address itself if it's Australian, as those are in the same order as the registrations.
The rest are looked up with hexdb.io, once for each aircraft.

The list only ever gets one day, or 50 alerts at a time while searching. So nothing on the screen should ever need all of
them at once. Days start at midnight where the phone is now. A day with more than 12 alerts is split into hours, and the latest
ones are open until there are five aircraft in view.

The position that's saved is the aircraft's, rounded to about 10 km. With the direction and distance, an exact one would
give away where you were. ADS-B Exchange needs it, because its links to the past don't move the map to the aircraft.

`Search` says what to look for, and `PastAlerts` finds it in the database. Each word has to be somewhere in the type,
registration, destination or kind of aircraft, and hyphens and accents don't count. An aircraft can be more than one kind, so a
police helicopter is under both **Helicopters** and **Police**. The search isn't saved, and the latest few on the main screen are never filtered.

## An aircraft's details

A tap in either list opens them, and so does the **i** on the map's card. For an aircraft that's near you they come from the last
check, so they change with it. If it leaves, they stay as they were. One in **In range** is also picked on the map, for when the
pop-up closes.

For an earlier alert, they say what it was doing then, which is saved with the alert, and what it's doing now, which adsb.fi
is asked once. An alert from a version that saved less has gaps. Tapping one of the other times it was over you shows that alert
instead. The line between the airports only has the aircraft on it
if it's still on the same flight.

Each thing is looked up by itself, so one that can't be reached doesn't hold up the rest. Anything unknown is left out. The time
that's left is the straight line to the airport at the speed it's going, to the nearest 5 minutes, so it's only a guess.

The route is just the two airports. What the pilots filed, the gates and the timetable come from airlines and air traffic
control, and only paid services have them.

## Pausing

**Pause** cancels everything the service is doing and releases the wake lock, so there's no location and no checks. The
service itself stays, idle, only to hold the notification with **Resume**. Bedtime mode and Do Not Disturb can hide ordinary
notifications from the shade, but leave a running service's there. While paused its type is `specialUse`, not `location`.

`Settings.paused` brings that notification back after a restart. `Settings.on` is what decides whether to watch, and it's
false while paused.

Android hides a notification's buttons until it's opened out, so `constant.xml` puts one beside the words. Keep the
**Watching** channel's importance at low: at the minimum, Android only shows one line without the button.

## Do Not Disturb and Bedtime

Android has one setting for what may interrupt you, and modes such as Bedtime change it too. Any value but "all" counts as
quiet. Reading it, and hearing when it changes, needs no permission, but Android doesn't say which mode is on. A mode that
leaves notifications alone and only changes the screen can't be seen.

Going quiet stops the same things as pausing: the checks, the wake lock, the alerts that are showing and the daily look for
an update. Opening the app starts the checks again for its map, without alerts, until it closes. When the quiet ends, the
service checks at once and alerts as if it had just started.

The service stays, as it has to be running to hear the change, and Android doesn't let an app start one that uses the
location from the background. It keeps the type `location` for the same reason: going back to it from `specialUse` in the
background is refused unless the location is allowed "all the time".

Overhead never asks to be let through Do Not Disturb. It also doesn't post alerts and leave them to be silenced, as a watch
can still buzz for them.

## Alert sounds

The sounds in `res/raw` were made for Overhead, so they're under the same licence as the code. They last a second at most,
start softly and have no harsh high notes, because they can play many times a day.

Android keeps a notification channel's sound for as long as the channel exists, and remembers the sound by its file name. So
choosing another sound replaces the channel, which also clears any alerts that are showing. Replacing a file changes the
sound for everyone who uses it, but don't rename one: phones that use it would have no sound.

**Vibrate** is a channel with no sound and one buzz. Whether it does anything is still up to the phone: Android doesn't
vibrate if vibration is turned off, or for alerts that Do Not Disturb or Bedtime mode holds back.

## How it updates itself

It asks GitHub for the latest release when it's opened, at most once an hour, and once a day between 9 am and 8 pm while
it's watching. `Overhead.apk` has to be attached to the release. The app has no key, so this only works while the repository
is public.

Android checks that an update is Overhead and is signed with the same key, and refuses anything else. It doesn't ask for
confirmation when an app updates itself, once the app is allowed to install and
[the update targets a recent enough Android](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int)).
That minimum goes up with each Android version, so keep `targetSdk` current. If Android does ask, the app shows its question.

Updating closes the app. A notification says when it's done, because without the location "all the time" it can't start
watching again until it's opened.

Debug builds don't look for updates, as a release can't replace them.

## Where aircraft come from

[adsb.fi's open data](https://github.com/adsbfi/opendata) is free for personal use, up to one request a second, as long
as the app credits it with a link. It's asked about a position rounded to about 1 km, and distances are worked out on
the phone.

Its replies have the same format as ADS-B Exchange's, so another service only needs a new `PlaneSource`. ADS-B Exchange's
own API is US$10 for 10,000 requests a month, which is about one every four minutes.

**Destinations** come from [Virtual Radar Server's standing data](https://github.com/vradarserver/standing-data), which is
in the public domain (CC0). It lists the airports for each airline callsign, in one small file per airline. Aircraft don't
send where they're going, and the lists can be out of date, so a destination is only shown if the aircraft is roughly on the
way there. Small aircraft aren't listed. The airlines' names, each type's engines and each country's range of addresses come from
the same place, and are kept for a month.

**Photos** are found with [hexdb.io](https://hexdb.io), which is free without a key for a project only you use. An app that
other people can use needs a paid plan. Some photos are from Planespotters.net. Show them as they are, credit the
photographer, link to the photo's page and never save them. The credit isn't on the alert, but on the card over the
app's map once the alert is tapped. Photos that hexdb.io has itself don't come with a name, so they're credited to hexdb.io.

The card looks for a photo each time you pick an aircraft, and has no arrow if there isn't one. It gets the large version,
which is about 50 to 300 KB. Only the last one stays in memory, so that it's still there after the phone unfolds.

**Maps** are drawn on the phone by [MapLibre](https://maplibre.org), so streets and names are as sharp as the screen. It
only fetches what's in the picture, and keeps it for as long as the source says. Neither source needs a key:

- **Streets** are OpenStreetMap's shapes from [OpenFreeMap](https://openfreemap.org). Its [terms](https://openfreemap.org/tos/)
  ask for a credit and don't allow collecting maps in bulk.
- **Satellite** is [EOxCloudless](https://cloudless.eox.at), put together from Sentinel-2 pictures. It's only free if you
  don't make money from it ([CC BY-NC-SA 4.0](https://cloudless.eox.at/license-non-commercial)). A pixel is about 10 m, so
  it's soft when the distances are only a few kilometres. `satellite.json` puts OpenFreeMap's names on top.

The credits have to stay on each map. Without a connection, the course is drawn on plain yellow, or black after sunset.

MapLibre is most of the app's size. To keep that down, it's only included for 64-bit ARM phones, so maps don't work on
an emulator without adding `x86_64` to `abiFilters`.

An alert waits up to 6 seconds for the destination, map and photo, then goes without whatever is missing.

**The course** is drawn from the positions seen in the last 15 minutes. The app looks 30 km further than it alerts, so that
there's usually some to show.

How aircraft are told apart, in this order:

- **Police:** a callsign like `POL30`, or an owner with "police" in its name.
- **Military:** marked as military in the data.
- **Commercial:** a callsign like an airline's, with three letters and then a number.

## Keeping it smooth

A phone that draws 120 times a second has 8 ms for each frame. Building a screenful of rows takes longer than that, so how
it's built matters more than how long the list is:

- **It's ready before it opens.** `listed` follows today's alerts while the main screen is open, so that the list is never empty
  first and filled in while the sheet is moving. The sheet is always as tall as it can be, so it never changes size either.
- **It's built a little at a time.** `framesSince` counts frames, for two rows in each until there's a screenful, and then
  the buttons.
- **A row only gets what it shows,** and not the whole `Screen`, which is a new one each time anything changes. So a row
  isn't built again just because there was a check.
- **Single drawings** do for things that are small and repeated, such as the bars.
- **Ready-made code:** `baseline-prof.txt` tells Android to compile the app ahead of time. It does that the night after an
  install, so for a fair comparison do it yourself: `adb shell cmd package compile -m speed-profile -f au.buzzmoody.overhead.debug`.

Debug builds are several times slower than releases. Don't judge how smooth something is, or measure it, with one. `./gradlew
installTrial` puts a build on the phone that's as fast as a release. It takes the place of a debug build, and keeps what's
saved in it.

To measure something, clear the counts, do it a few times, and read them:

```
adb shell dumpsys gfxinfo au.buzzmoody.overhead.debug reset
adb shell dumpsys gfxinfo au.buzzmoody.overhead.debug
```

The 99th percentile should be under 8 ms, and no frame over 16 ms. `dumpsys meminfo` and `dumpsys batterystats` do the same for
memory and battery.

## How it looks

Yellow and ink, like the signs at an airport, with aircraft as the shapes you'd see from below.

- **Yellow** (`#FFCC00`) means that something's on, or marks an aircraft. Don't use it for anything else in light mode. In
  dark mode it's also the colour of buttons and sliders, and the heading over the map is dark so that it doesn't glare.
- **Ink** (`#161616`) is for writing and buttons. Everything else is a plain grey.
- **B612**, made for Airbus cockpit screens, is for titles and figures. **Google Sans Flex** is for the rest.
- **Shapes:** airliner, light plane, helicopter and military. They point north, and turn to face the way they're flying.
- **Maps** have you in the middle and north at the top. A solid line is where an aircraft has been and dots are where it's
  heading. In the app, tap an aircraft on it to see its course. The faint ones are too far away to alert for.
- **Photos in the app** open across the whole card, and you move to the middle of the map that's left. A phone's map gets
  taller to make room. On a wide map, the photo is on the left instead. The distances on the map stay the same size.
- **Alerts:** the map is always the big picture. The aircraft's photo is in the corner, or nothing if there isn't one.
  Android only shows the first two lines of the words, so where to look comes first, then height and speed. Before it's
  opened out there's only room for one short line, such as "SW, 20° up, 12 km. 14,325 ft".
- **Screens** use Material 3 components, and `arranged` in `Layouts.kt` picks how they're laid out. A phone has one column.
  An open Fold has the map and the closest aircraft on the left and the settings on the right, with the gap on the crease.
  Half open on a table, it has the map above the crease and the settings below. Tablets get the lists, map and settings
  side by side if they're wide enough. Otherwise the lists and settings share a side, or go under the map in portrait. The
  latest few alerts go wherever there's room, and **Show all** opens the rest.

## Build it

You need Java 21 and the Android SDK, with `ANDROID_HOME` set. Android Studio is optional.

- `./gradlew lintDebug testDebugUnitTest` runs the checks.
- `./gradlew installDebug` puts it on a connected phone. It has its own ID, so it doesn't replace the released app.
- `./gradlew installTrial` does the same with a build that's as fast as a release, for trying it out.

## Screenshots

The README's screenshots always have to match the app. If a change makes anything look different, draw them again and
commit them with it:

```
./gradlew testDebugUnitTest --tests '*ScreenshotTest' -PupdateScreenshots
```

`ScreenshotTest.kt` draws the real screen and a real alert on your computer, so no phone is needed. Without
`-PupdateScreenshots` it compares them with the ones in `.github/screenshots`, and fails if they're different. That's part
of the usual checks, so an out-of-date one can't be merged unnoticed. Updating Compose can change them slightly too.

If you add a screen or a kind of alert that people should know about, add a screenshot of it.

The aircraft and alerts are made up, the place is the middle of Melbourne and the time is always the same. Don't use
your own location, airlines' logos or aircraft photos: the one in the app's card is a drawing. The maps can't be drawn there, so they're pictures in
`app/src/test/resources/maps`, in OpenFreeMap's style. Replace those if the app's map style changes. If the map changes
size, the test says which picture it needs.

## Release it

Changes go through pull requests, which are squash merged. Describe each one in plain English under **Release notes**.
To release, run the **Release** workflow and choose a patch, minor or major bump. It runs the checks, builds and signs
`Overhead.apk`, tags the version and builds the release notes from those descriptions.

The label on a pull request decides which heading its notes go under: `enhancement` is **What's new**, `bug` is **Fixes**
and anything else is **Improvements**. Whatever you type as the summary goes at the top.

To write the notes yourself, save them beforehand as a draft release. Its tag can be anything, such as `next`. The
workflow copies its notes to the new release, then deletes it. `vNEXT` in them becomes the new version. The first line
has to give the full hash of the newest commit on `main`, so that the notes can't miss a change:

```
<!-- Covers everything up to b2a635f3fee4c42811d6d2b0a6e964383242da60 -->
```

It needs two repository secrets: `KEYSTORE`, a keystore in base64 with a key called `overhead`, and
`KEYSTORE_PASSWORD`. Keep a copy of both somewhere safe. Android only installs an update signed with the same key.
