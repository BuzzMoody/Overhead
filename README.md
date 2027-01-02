# ![Overhead](.github/banner.svg)

An Android app that tells you when an aircraft is close enough to see, on your phone and any watch that
shows its notifications.

<p align="center">
  <img src=".github/screenshots/alert.png" width="48%" alt="An alert for a Boeing 737-800 to Perth, which says to look west and shows its course on a map">
  <img src=".github/screenshots/open-fold.png" width="48%" alt="Overhead on an open foldable phone, with a map and list of the aircraft around you on the left, and the settings and past alerts on the right">
</p>
<p align="center">
  <img src=".github/screenshots/phone.png" width="16%" alt="Overhead on a phone, with the map above the latest alerts and the settings">
  <img src=".github/screenshots/phone-photo.png" width="16%" alt="An aircraft picked on the map, with its photo open above it">
  <img src=".github/screenshots/phone-details.png" width="16%" alt="Everything about an Airbus A320: its photo, its route from Perth to Canberra, and how high and fast it is">
  <img src=".github/screenshots/phone-dark.png" width="16%" alt="The first screen in dark mode">
  <img src=".github/screenshots/phone-earlier.png" width="16%" alt="The aircraft that flew over today under the hour they did, with a bar for how busy each day was and buttons for kinds of aircraft">
  <img src=".github/screenshots/phone-quiet.png" width="16%" alt="The first screen in Do Not Disturb, which says that alerts are off until it ends">
</p>
<p align="center">
  <img src=".github/screenshots/half-open-fold.png" width="38%" alt="Overhead on a half-open foldable, with the map above the crease, and the settings and latest alerts below it">
  <img src=".github/screenshots/tablet.png" width="59%" alt="Overhead on a tablet, with the lists of aircraft and past alerts, the map and the settings side by side">
</p>
<p align="center"><sub>Simulated, with made-up aircraft. Maps © OpenMapTiles, data from
<a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>.</sub></p>

## What it does

- **Tells you where to look.** Each alert starts with the direction, how far up and how far away, then says what kind of
  aircraft it is, how high and how fast.
- **Shows it on a map.** You're in the middle, with the aircraft, where it has been and where it's heading around you. The map
  is dark after sunset. If there's a photo of the aircraft, it's in the corner.
- **Has streets or satellite pictures** behind the aircraft, whichever you choose.
- **Says where it's going,** for most airline flights. Small aircraft don't have a published destination.
- **Shows every aircraft near you** on a map in the app, with a list of the ones in range and their registrations. Tap one
  on the map to see its course. The faint ones are too far away to alert for. It checks as soon as you
  open the app, then every 20 seconds while it's open.
- **Tells you everything it can about an aircraft.** Tap one in a list, or the **i** on its card, for its photo, its route and how
  far along it is, how high and fast it's going, the wind and temperature up there, its airline or owner, its engines and how
  old it is. There's a button to open it on ADS-B Exchange too. A route is only where it's from and where it's going: flight plans,
  gates and timetables aren't free.
- **Shows you the aircraft itself.** Tap the arrow on its card to open its photo, if there is one. The map moves to keep you
  in the middle of what's left.
- **Remembers everything that flew over.** Under **Earlier** are all of your alerts since you installed it: what each
  aircraft was, its registration, where it was going, how high it was and when. Tap one to see all of its details, and where
  it is now. You see one day at a time, and a busy day is split into hours that open. Bars show how busy each day was. Tap
  one to go to that day, use the arrows, or choose any day from the calendar. Pick airliners, light planes, helicopters, military
  or police to see only those, or search every day by type, registration or destination.
- **Counts how often each one comes back.** **4×** beside an aircraft means that you've had four alerts for it. Its details
  list the other times it has been over you. Tap one of those to see what it was doing then.
- **Fits your screen,** whether that's a phone, a foldable that's open or standing half open on a table, or a tablet.
- **Takes you to the aircraft.** Tap an alert, or **View** on it, to see that aircraft's photo and where it is on the app's map. Tap
  **ADSB Exchange** to open it on [that website](https://globe.adsbexchange.com/) instead.
- **Lets you choose how close.** Low aircraft, under 10,000 ft, count within 10 km, and higher ones within 20 km. You can
  bring both closer, or turn the higher ones off. Turn on **Extended range** to go as far as 20 km and 40 km.
- **Waits until you can see it.** An aircraft less than 2° above the horizon is probably behind a house or a tree, so its
  alert waits until it's higher or closer.
- **Sounds calm.** Alerts have their own short, soft sound: Glass or Cabin Chime. Or choose a quick vibration
  with no sound.
- **Stays quieter at night.** Every aircraft counts in daylight. After sunset, only the kinds you pick do: low commercial,
  military and police aircraft.
- **Obeys Do Not Disturb and Bedtime.** While either is on, there are no alerts and it stops looking for aircraft, which
  saves battery and data. It starts again by itself as soon as the mode ends. The map still works whenever you open the app.
- **Keeps itself up to date.** When there's a new version, tap **Update** and the app does the rest.
- **Pauses when you want.** Tap **Pause** on its quiet notification and everything stops, to save your battery. Tap
  **Resume** to start again.
- **Clears up after itself.** An alert goes away once its aircraft is out of range, or after 30 minutes at most.

## Get started

You need a phone with Android 15 or later.

1. Download `Overhead.apk` from the [latest release](https://github.com/BuzzMoody/Overhead/releases/latest) and open it.
2. Open Overhead, choose **Allow**, and turn on **Watch for aircraft**.
3. To have it start by itself after your phone restarts, choose **Allow** again and pick **Allow all the time**.
4. Choose **Send an example alert** to see how alerts look. To get them on a watch too, turn on notifications for
   Overhead in your watch's phone app.

While it's watching, there's a quiet notification with a **Pause** button. Pausing stops the location, the checks for
aircraft and new versions, and the alerts. It stays paused, even if your phone restarts, until you tap **Resume** or turn on
**Watch for aircraft** in the app.

In Do Not Disturb or Bedtime, the notification says **Quiet for now** instead. Any other mode that limits notifications
counts too, such as one for driving. So does letting some notifications through: Overhead still stays quiet. If your
Bedtime only changes how the screen looks, Overhead can't tell that it's on, so it keeps watching.

You can hide the notification by turning off **Watching** in the app's notification settings.

To use a sound of your own for alerts, or turn off both sound and vibration, choose **Aircraft** in the same settings.

### Updates

Overhead looks for a new version when you open it, and once a day while it's watching. When there is one, you get a
notification, and an **Update** button at the top of the app. The first time, Android opens its settings: turn on the switch
for Overhead, then go back. After that, it's one tap. The app closes when it's done, so open it again.

## What's next

- Tuning the distances, repeat alerts and battery use.

## Your location

Overhead sends your position, rounded to about 1 km, to [adsb.fi](https://adsb.fi), which supplies the aircraft. To
find photos and destinations, it also asks [hexdb.io](https://hexdb.io) about each aircraft it alerts you to or you pick
in the app, and GitHub for lists of routes, airlines, engines and countries. When you open an earlier alert, it asks adsb.fi where
that aircraft is now. It asks GitHub for new versions of the app as well. Some photos load from
Planespotters.net. Maps come from [OpenFreeMap](https://openfreemap.org), and satellite pictures from [EOX](https://cloudless.eox.at).
They can tell roughly which area you're in from the parts of the map that are fetched. Nothing else leaves your phone.

All of your alerts are kept, but only on your phone. They say roughly where you were and when, so they're left out of its
backups, and don't move to a new phone. To delete them, clear Overhead's storage in Android's settings, or uninstall it.

## Help

[Report a problem](https://github.com/BuzzMoody/Overhead/issues/new?template=problem.yml) or
[suggest a feature](https://github.com/BuzzMoody/Overhead/issues/new?template=suggestion.yml).
[Contributing](CONTRIBUTING.md) covers changing the code, and [Security](SECURITY.md) covers security problems.

Overhead is under the [MIT licence](LICENSE). Its typefaces, B612 and Google Sans Flex, are under the
[SIL Open Font License](app/src/main/assets/licences).
