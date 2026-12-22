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

**Not yet confirmed on a real phone.** Live Update in the Now Bar, haptic strength, glass light, barometer floors, car Bluetooth, widget, night red brightness.
