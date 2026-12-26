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
- `notify/Watch.kt` notifications and alarms, `notify/Pictures.kt` the park card.

**Build and check**
- `./gradlew :app:testStableDebugUnitTest -Proborazzi.test.record=true` puts screenshots in `app/build/shots`.
- Version is in `VERSION`. Changes go in `CHANGELOG.md`.
- Website: commit, then push the `site/` tree to `gh-pages` with an empty `.nojekyll`.

**Releases.** Claude can't create GitHub releases or change repo settings; Leander does. The build workflow publishes a `v*` tag by itself once the secrets `KEYSTORE_B64` and `KEYSTORE_PASSWORD` exist (key alias `wayback`). Until then the APKs are signed with a temporary key and attached by hand as `WAYBACK.apk` and `WAYBACK-DEV.apk`.

**Left out on purpose.** Sign scanning (the good offline text readers are closed source or many times the size of the app) and a watch app (a separate project).

**Not yet confirmed on a real phone.** Haptic strength, glass light, barometer floors, car Bluetooth, widget.

## Where things stand (22 December 2026)

**Merged first.** [Pull request 1](https://github.com/LeanderDLima/wayback/pull/1) is in `main`. It went out with 2.2.0. The last session's Mac had no Java, so GitHub does the building. Don't merge unless Leander says so.

**On `modern` since then (23 December 2026).** The moon (`core/Moon.kt`, `Sky` decides between sun and moon), a sun that warms and fades, the landing on arrival (`Motion.landed`), softer haptics when unsure (`Touch`, the `haze` argument), the printed ticket (`ui/Printed.kt`). Then a pass over the whole app: `Capture.before` lets Undo restore a retaken position, `settle()` no longer closes pages, `toCar()` drops a place, `Prefs.warned` makes the early parking warning come exactly once, `WatchReceiver` takes "I added 30 min", and `save()` waits before touching the alarm and widget.

**Released.** 2.2.0 (26 December 2026), from `main`, after four betas. To release without breaking the download link: push the tag, create the release with `--prerelease`, wait for the workflow to add the APKs, then `gh release edit <tag> --prerelease=false --latest`.

**Beta.** `v2.2.0-beta.1` to `v2.2.0-beta.4` (24 December 2026) are pre-releases made from `modern`, at Leander's request. The build workflow would publish any tag as the main download, so for a beta create the pre-release right after pushing the tag (`gh release create <tag> --prerelease --verify-tag`); the workflow then only adds the APKs.

**Then (24 December 2026).** Leaving: `WaybackModel.leaving` is true from Done until you have clearly walked off (`Guide.left`, or 30 steps without GPS, or five minutes with the app put away). `Prefs.staying` keeps it. Nobody can arrive while it is true. The ticket (its end has changed since, see below). `ui/MainScreen.kt` draws its number and tear line at the head of the card. After the beta: `dial/Solid.kt` trims the arrow by rubbing out everything *around* its outline (`Dial.kt`, DstOut with an even-odd rectangle; DstIn on a path does nothing outside the path), and `Shape.turns` crowds its 160 points at the tips. `Spot.name` renames a ticket (`serial` is the name or the number, `number` is always WB-000). `Spot.pass` is the photo of the car park's own ticket, `passCode` and `passKind` what `data/PassCode.kt` read from it. A photo for a pass is asked for with the record's id below zero. The database is at version 5. Beta 3 made the ticket a slide of liquid glass that caught a drop. Leander hated it on the phone: do not bring back the liquid, the drop falling, printing line by line or tearing. `ui/Printed.kt` has the ticket (`Printed` when you park, `Flown` when you find the car, started by `WaybackModel.kept`), and `ui/SlideBox.kt` the log as a box you run a finger over. Guide by touch is on by default under a new key, `by_touch`, because the old one was saved as off for everybody. Offered with the beta and not agreed yet: a proper ending for saved places, white as a car colour clashing with places, settings in four doors, fewer names for "point the arrow".

**In that pull request.** Export is a zip with photos, and records keep their garage and car (`data/Archive.kt`, `Store.merge`). Advanced settings (arrow bend, tip, metal glint, how long the lock screen guides). Notifications asked with location. The live notification and everything for the Now Bar removed, at Leander's request: it never showed on their S26 Ultra. Don't bring it back unasked. The parking reminder stays. First-open card as a ticket. Firmer ceramic, calmer car tile, metal that stays silver and mirrors the car's light. The picked parking time stays lit. Night red removed.

**Waiting on Leander.**
- Feedback on the look and feel changes.

**Ideas offered, not built, not yet agreed.** "Dim in the dark" instead of night red. Export that also keeps the reminder and which car is still parked. Marking the way in to a garage. Lock screen guiding that carries on while you get closer. Other languages.

**Note.** The widget stays unless Leander says to remove it. Car Bluetooth can't be tested by Leander.
