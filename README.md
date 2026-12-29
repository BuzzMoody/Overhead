# ![Overhead](.github/banner.svg)

An Android app that tells you when a plane is close enough to see, on your phone and your Garmin watch.

## What it does

- **Tells you what's up there.** Each alert says what kind of plane it is, how high and fast it is, how far away it is
  and which way to look.
- **Shows you the plane.** Alerts have a photo, with the plane's course around you in the corner. If there's no photo, the
  course gets the big space.
- **Says where it's going,** for most airline flights. Small planes don't have a published destination.
- **Links to the flight.** Tap an alert to open that plane on [ADS-B Exchange](https://globe.adsbexchange.com/).
- **Lets you choose how close.** Low planes, under 10,000 ft, count within 10 km, and higher ones within 30 km. You can
  change both.
- **Stays quieter at night.** Every plane counts in daylight. After sunset, only the kinds you pick do: low commercial
  planes, military aircraft and police aircraft.

## Get started

You need a phone with Android 15 or later.

1. Download `Overhead.apk` from the [latest release](https://github.com/BuzzMoody/Overhead/releases/latest) and open it.
2. Open Overhead, choose **Allow**, and turn on **Watch for planes**.
3. To have it start by itself after your phone restarts, choose **Allow** again and pick **Allow all the time**.
4. Choose **Send an example alert** to see how alerts look. To get them on a Garmin watch, turn on notifications for
   Overhead in Garmin Connect.

While it's watching, Android shows a quiet notification. You can hide it by turning off **Watching** in the app's
notification settings.

## What's next

- Tuning the distances, repeat alerts and battery use.

## Your location

Overhead sends your position, rounded to about 1 km, to [adsb.fi](https://adsb.fi), which supplies the planes. To
find photos and destinations, it also asks [hexdb.io](https://hexdb.io) about each plane it alerts you to, and GitHub for
that airline's routes. Some photos load from Planespotters.net. Nothing else leaves your phone.

## Help

[Report a problem](https://github.com/BuzzMoody/Overhead/issues/new?template=problem.yml) or
[suggest a feature](https://github.com/BuzzMoody/Overhead/issues/new?template=suggestion.yml).
[Contributing](CONTRIBUTING.md) covers changing the code, and [Security](SECURITY.md) covers security problems.

Overhead is under the [MIT licence](LICENSE).
