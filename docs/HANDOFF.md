# Handoff

For picking WAYBACK up in a new chat. Read this first, then only the files the task needs.

**What it is.** Offline Android parking finder. Kotlin, Jetpack Compose, flavors `stable` and `dev` (WAYBACK DEV, with a test bench). Repo `LeanderDLima/wayback`, work on branch `modern`, then push to `main`. The website is `site/`, served from the `gh-pages` branch.

**Rules that don't change**
- Never add internet, Wi-Fi, network or background location permission. CI fails if one appears.
- Never pretend to know more than the sensors do. Doubt is shown as blur. No floor number from GPS altitude.
- True black, white and one accent. Red light means the car. White light means a saved place. The sun is white, yellow (#FFC145) or off, and wears rays.
- WAY in Inter Tight, BACK in Departure Mono. Short, dry, plain wording. All app text is in `Voice.kt` where possible.
- Landscape, large text, TalkBack and still mode have to keep working. Haptics strong by default.
- Test lightly. Never ask for the signing key or its password.

**Where things are**
- `WaybackModel.kt` state. `ui/MainScreen.kt` the one screen (modes EMPTY = compass, RECORDING, RETURN, PLACE). `ui/Pages.kt`, `ui/Places.kt` the sheets. `ui/Gauge.kt` a small picture for each sensor reading.
- `dial/` drawing: `Motion` (movement), `Solid` (3D arrow and tile), `CarShape` (car), `Light` and `Glass` (shaders).
- `notify/Watch.kt` notifications and alarms, `notify/Pictures.kt` notification images and the park card.

**Build and check**
- `./gradlew :app:testStableDebugUnitTest -Proborazzi.test.record=true` puts screenshots in `app/build/shots`. Add `-Plive --tests '*LiveTest*'` for the Android 16 notification.
- Version is in `VERSION`. Changes go in `CHANGELOG.md`.
- Website: commit, then push the `site/` tree to `gh-pages` with an empty `.nojekyll`.

**Releases.** Claude can't create GitHub releases or change repo settings; Leander does. The build workflow publishes a `v*` tag by itself once the secrets `KEYSTORE_B64` and `KEYSTORE_PASSWORD` exist (key alias `wayback`). Until then the APKs are signed with a temporary key and attached by hand as `WAYBACK.apk` and `WAYBACK-DEV.apk`.

**Left out on purpose.** Sign scanning (the good offline text readers are closed source or many times the size of the app) and a watch app (a separate project).

**Not yet confirmed on a real phone.** Live Update in the Now Bar, haptic strength, glass light, barometer floors, car Bluetooth, widget.

## Where things stand (22 December 2026)

**In progress.** [Pull request 1](https://github.com/LeanderDLima/wayback/pull/1), `modern` into `main`. `main` is still 2.1.0. The build had not finished when this was written, and none of it has been tried on a phone. The last session's Mac had no Java, so GitHub does the building. Don't merge unless Leander says so.

**In the pull request.** Advanced settings (arrow bend, tip, metal glint, how long the lock screen guides). Notifications asked with location. Parking settings says what blocks the live notification. A Samsung flag for the Now Bar. First-open card as a ticket. Firmer ceramic, calmer car tile, silver metal when facing the car. The picked parking time stays lit. Night red removed.

**Waiting on Leander.**
- Live notification does not show on an S26 Ultra, with the developer option on. Ask whether there is none at all, or one that stays out of the Now Bar.
- Feedback on the look and feel changes.

**Ideas offered, not built, not yet agreed.** A softer sun that warms near the horizon, and the real moon at night. "Dim in the dark" instead of night red. Export that keeps photos, the car and garage of each record, the reminder and the parked car. The arrow settling into the tile on arrival. Marking the way in to a garage. Lock screen guiding that carries on while you get closer. Other languages.

**Note.** The widget stays unless Leander says to remove it. Car Bluetooth can't be tested by Leander.
