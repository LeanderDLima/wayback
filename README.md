<p align="center"><img src="docs/banner.png" alt="WAYBACK: park, walk off, follow the arrow back" width="100%"></p>

**An offline parking compass for Android.** Press Park, go about your day, follow the arrow back.
No account. No internet permission. Nothing uploaded. Open source.

[Download the APK](../../releases/latest) · [Report a bug](../../issues)

---

## What it looks like

<p align="center">
  <img src="docs/empty.png" width="24%" alt="Before parking: GPS error, an empty bay, your Plus Code and the Park key">
  <img src="docs/return.png" width="24%" alt="Way back: 124 metres, 28 degrees right, a solid red arrow and level B2">
  <img src="docs/weak.png" width="24%" alt="Weak signal: the arrow is worn and the distance is rounded">
  <img src="docs/lost.png" width="24%" alt="No signal: the arrow is almost gone and level B2 takes the big number's place">
</p>
<p align="center"><img src="docs/landscape.png" width="97%" alt="Landscape: the compass runs around a wide panel"></p>

## How to read it

**The edge of the screen is the compass.** Each mark sits exactly where that direction leaves the
glass. The red bay sliding along the edge is in the direction of your car.

**The arrow is painted on the floor, and paint wears.** Solid means a good fix and a calm compass. The
less certain they are, the less paint is left. Dashes along the edge show how wide the doubt is.

**The big number is the most useful thing known right now.** GPS error before you park. Straight-line
distance on the way back. Your level when GPS is gone.

**Plus Codes dissolve.** Characters your GPS can vouch for are in clean type. The ones finer than the
GPS error are in pixels. Twelve characters look precise, but that does not make the position precise.

## What it does

- **Parks in one press.** The record is on disk immediately. More readings sharpen it for up to 15
  seconds, outliers are dropped, and it stops the moment you walk off.
- **Garage details.** Level, zone, row, pillar, slot, entrance, notes. All optional.
- **Garages you use a lot.** Save their levels, entrances and height limit, and WAYBACK recognises them.
- **Cars.** Give a car its height and it warns you when a garage is tight.
- **Plus Codes.** Copy, share, or type one in and be pointed there. Worked out on the phone.
- **Moves the point by hand** on a metre grid, and keeps what GPS first said.
- **Counts steps** when GPS drops out, says so, and gives up before it becomes guesswork.
- **Reminder and parked notification**, both optional. Nothing runs in the background for them.
- **Parking log** with export and import as a plain file.
- **Dark, day and night displays**, landscape, large type, TalkBack, and a compass that stays still.

## What it will not do

- Guess your floor. GPS height cannot tell B2 from B3, so the level is only ever what you typed.
- Guide you turn by turn. The distance is a straight line, not a walking route.
- Work miracles underground. With no signal you get your notes and an honest message.

## Permissions

| Permission | Why |
| --- | --- |
| Location | To save your spot and point back to it. Only while the app is on screen. |
| Notifications | Only if you turn on the reminder or the parked notification. |
| Start after restart | To put those two back after the phone reboots. |

There is no internet permission, and the build fails if one ever appears.

## WAYBACK DEV

A second app that installs beside the real one with its own data and a test bench. Simulate GPS and walk
it with your real steps, weaken or lose the signal, put steel next to the compass, hide a car and look
for it, travel in time, read every live value. The bench is not compiled into WAYBACK itself.

## Build it

JDK 21 and the Android SDK (platform 36).

```
./gradlew :app:assembleStableRelease    # WAYBACK
./gradlew :app:assembleDevRelease       # WAYBACK DEV
./gradlew :app:testStableDebugUnitTest  # tests, with screenshots in app/build/shots if you add -Proborazzi.test.record=true
```

To publish: set the version in `VERSION`, then push a tag such as `v0.1.0`. That needs the
`KEYSTORE_B64` and `KEYSTORE_PASSWORD` secrets (key alias `wayback`). Things to check on a real phone
first are in [docs/TESTING.md](docs/TESTING.md).

| Where | What |
| --- | --- |
| `core/` | Navigation maths, filters, Plus Codes, step tracking. No Android code, all tested. |
| `pixel/` | The pixel engine and the instrument. |
| `sensor/` | GPS and compass. |
| `ui/` | Screens. |
| `Voice.kt` | Every line the app says. |

## Licence

GPL-3.0, see [LICENSE](LICENSE). Fonts under the SIL Open Font License, see [licenses/](licenses):
Inter Tight, Geist Mono, Departure Mono. Plus Codes follow Google's open
[Open Location Code](https://github.com/google/open-location-code) specification. Its test data, in
`app/src/test/resources`, is Apache-2.0.
