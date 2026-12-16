<p align="center"><img src="docs/banner.png" alt="WAYBACK: park, walk off, follow the arrow back" width="100%"></p>

**An offline parking compass for Android.** Press Park, go about your day, follow the arrow back.
No account. No internet permission. Nothing uploaded. Open source.

[Download the APK](../../releases/latest) · [Report a bug](../../issues)

---

## What it looks like

<p align="center">
  <img src="docs/arrived.png" width="24%" alt="Arrived: the ring closes around the car and the garage sign takes over">
  <img src="docs/return.png" width="24%" alt="Way back: 124 metres, 28 degrees right, a white arrow lit red by the car, and the parking record">
  <img src="docs/weak.png" width="24%" alt="Weak signal: the arrow is soft and the distance is rounded">
  <img src="docs/lost.png" width="24%" alt="No signal: the arrow is blurred and level B2 takes the big number's place">
</p>
<p align="center"><img src="docs/landscape.png" width="97%" alt="Landscape: number, dial and details side by side"></p>

## How to read it

**Your car is a light.** It stands on the ring in the direction of the car, and everything else is lit by
it: the arrow, the glass, the marks on the dial. Turn until the light is at the top, then walk.

**The arrow is a solid object.** It has faces and weight. It banks when you turn, nods when you step, and
the room's white lamps stay fixed to the world, so reflections slide over it as you move. As you get close
it fills out, and at the car it becomes the car.

**Out of focus means not sure.** A weak signal softens the arrow. A lost one blurs it. In a Plus Code, the
characters finer than your GPS error are blurred too.

**The big number is the most useful thing known right now.** GPS error before you park. Straight-line
distance on the way back. Your level when GPS is gone.

## How the arrow stays steady

The gyroscope moves it, so small turns show at once. Magnetic north only corrects it slowly, and is
ignored while steel is pulling it around. Between GPS readings, your steps keep the distance moving.

## What it does

- **Parks in one press**, from the app, a Quick Settings tile, or a long press on the icon. The record is on
  disk immediately, then sharpened for up to 15 seconds, and it stops the moment you walk off.
- **Garage details.** Level, zone, row, pillar, slot, entrance, notes, and a photo of the pillar. All optional.
- **Garages you use a lot.** Save their levels, entrances and height limit, and WAYBACK recognises them.
- **Cars.** Give a car its height and it warns you when a garage is tight.
- **Asks when you park.** Link your car's Bluetooth and it asks "Parked here?" when the car switches off. It never saves by itself, and location is still only used while the app is open.
- **Your dial.** Colour, arrow finish, glow, motion and how much is written on it.
- **Torch** for dark garages. The button shows up when it gets dark.
- **Widget** with your level, bay and time parked.
- **Lock screen guidance**, if you switch it on: distance and level in a notification until you arrive.
- **Above or below.** With a barometer, it says how many metres up or down the car is, for about 40 minutes after parking.
- **Instruments.** GPS error, compass error, tilt and heading sit around the dial. Tap it for every reading behind the arrow.
- **Plus Codes.** Copy, share, or type one in and be pointed there. Worked out on the phone.
- **Guide by touch.** Ticks that quicken as you turn towards the car, so you can keep your eyes up.
- **Moves the point by hand** on a metre grid, and keeps what GPS first said.
- **Counts steps** when GPS drops out, says so, and gives up before it becomes guesswork.
- **Reminder and parked notification**, both optional. Nothing runs in the background for them.
- **Parking log** with export and import as a plain file.
- **Any accent colour**, landscape, large type, TalkBack, and a compass that stays still.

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

There is no internet permission, and the build fails if one ever appears. There is no camera permission
either: photos are taken by your phone's own camera app and kept in WAYBACK's private folder.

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
| `dial/` | The arrow, the dial, the light and the glass. |
| `sensor/` | GPS and compass. |
| `ui/` | Screens. |
| `Voice.kt` | Every line the app says. |

## Licence

GPL-3.0, see [LICENSE](LICENSE). Fonts under the SIL Open Font License, see [licenses/](licenses):
Inter Tight, Departure Mono. Plus Codes follow Google's open
[Open Location Code](https://github.com/google/open-location-code) specification. Its test data, in
`app/src/test/resources`, is Apache-2.0.
