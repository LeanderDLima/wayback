<p align="center"><a href="https://leanderdlima.github.io/wayback/"><img src="docs/banner.png" alt="WAYBACK. Your car is down there." width="100%"></a></p>

**A parking finder for Android that works with no internet at all.** Press Park when you leave the car.
Follow one arrow when you come back.

**[Website](https://leanderdlima.github.io/wayback/)** · [What's new](CHANGELOG.md) · [Report a bug](../../issues)

**[Download WAYBACK.apk](https://github.com/LeanderDLima/wayback/releases/latest/download/WAYBACK.apk)**, or see [every release](https://github.com/LeanderDLima/wayback/releases).

<p align="center">
  <img src="docs/return.png" width="24%" alt="Way back: 124 metres, 28 degrees right, a white arrow lit red by the car, and the parking record">
  <img src="docs/arrived.png" width="24%" alt="Arrived: the ring closes around the car and the garage sign takes over">
  <img src="docs/lost.png" width="24%" alt="No signal: the arrow is blurred and level B2 takes the big number's place">
  <img src="docs/dial.png" width="24%" alt="Your dial: colour, arrow, glow and motion, with a live preview">
</p>

## How to read it

- **The red light is your car.** It stands on the ring where the car is, and it really lights the arrow.
- **Blurry means not sure.** The less WAYBACK knows, the further the arrow goes out of focus.
- **The big number is what helps most.** Metres outside. Your level when GPS is gone.
- **The card is your parking record.** Level, zone, row, pillar and slot, read like the sign on the wall.

## What it does

**Before you park**
- It's a compass. The arrow points north and the big number is the way you're facing.
- The light is white and stands where the sun really is, so you can check the compass against the sky.
- Hold course keeps a direction for you, and tells you the way back from it.

**Not only the car**
- Save places, like a hotel, a tent or a gate, and point the arrow at them. White light instead of red, and the car stays on record.
- The sun on the compass in white or yellow, or no sun at all. Every sensor reading has its own small gauge.
- Show a place as a QR code. A friend's camera picks it up with no signal at all.

**When you park**
- One press, from the app, the widget, a Quick Settings tile or a long press on the icon.
- Saved at once, then sharpened for up to 15 seconds. It stops when you walk off.
- Level, zone, row, pillar, slot, entrance, notes and a photo. All optional.
- Link your car's Bluetooth and it asks "Parked here?" when you switch the car off. It only asks.
- Remembers the garages you use, and warns you when your car is too tall for one.
- Price per hour, once per garage, for a running total. And where you parked there last time.
- A live notification with your level or the time left. A Live Update on Android 16, so it shows in Samsung's Now Bar.
- Set when your parking ends and you're told while there's still time to walk back.

**When you come back**
- The gyroscope moves the arrow, and magnetic north keeps correcting it. Steel nearby is noticed and ignored.
- Counts your steps when GPS drops out, says so, and gives up before it turns into guessing.
- With a barometer, says how far above or below you the car is, for about 40 minutes after parking.
- Guide by touch: ticks quicken as you turn towards the car, so you can keep your eyes up.
- A torch button that appears when it gets dark, and a dim red screen if you want one.
- Your photo of the pillar, big, once you arrive.
- Nearly out of battery? Your level and slot fill the screen.
- If you switch it on, distance and level on the lock screen until you arrive.

**The rest**
- Nine colours, three kinds of arrow, and a dial that can stay completely still.
- A parking log you can export and import. Plus Codes to share a spot, and a park card to post.
- Landscape, large type and TalkBack.
- Up to four live readings under the number: height, pressure, satellites, sun, sunset and more.
- Tap the dial to see every reading behind the arrow.

## What it will not do

- **Know your floor.** It can tell you're about 6 m above the car. It can't know that's B2. You type the level.
- **Guide you turn by turn.** The distance is a straight line, not a walking route.
- **Work miracles underground.** With no signal you get your notes and an honest message.

## Privacy

There is no internet permission, so Android won't let it connect to anything. No accounts, no ads, no
tracking. [The build fails](.github/workflows/build.yml) if an internet, Wi-Fi or background location
permission ever appears.

| It asks for | Why |
| --- | --- |
| Location | To save your spot and point back to it. Only while the app is open, or while a guiding notification you switched on is showing. |
| Notifications | Optional. Reminder, parked notification, "Parked here?" and lock screen guidance. |
| Nearby devices | Optional. To notice when a car you linked disconnects. Nothing is scanned for. |
| Vibration | For touch feedback. Android grants it by itself. |
| Run at startup | To put your reminder back after a restart. |

Photos are taken by your phone's own camera app and kept in WAYBACK's private folder, so there is no camera
permission either.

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

To publish: set the version in `VERSION`, then push a tag such as `v1.0.0`. That needs the
`KEYSTORE_B64` and `KEYSTORE_PASSWORD` secrets (key alias `wayback`). Things to check on a real phone
first are in [docs/TESTING.md](docs/TESTING.md).

| Where | What |
| --- | --- |
| `core/` | Navigation maths, filters, Plus Codes, step tracking. No Android code, all tested. |
| `dial/` | The arrow, the dial, the light and the glass. |
| `sensor/` | GPS, compass, barometer, torch, light. |
| `notify/` | Notifications, widget, tile, car Bluetooth, lock screen guidance. |
| `ui/` | Screens. |
| `site/` | The website. |
| `Voice.kt` | Every line the app says. |

## Licence

GPL-3.0, see [LICENSE](LICENSE). QR codes are drawn with [ZXing](https://github.com/zxing/zxing) (Apache 2.0). Fonts under the SIL Open Font License, see [licenses/](licenses):
Inter Tight, Departure Mono. Plus Codes follow Google's open
[Open Location Code](https://github.com/google/open-location-code) specification. Its test data, in
`app/src/test/resources`, is Apache-2.0.
