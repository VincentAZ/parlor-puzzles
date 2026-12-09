# Free edition — October 27, 2026

All existing features are free in debug and release: every bundled puzzle and difficulty, six palettes, custom photo tiles, manual backup/restore, damaged-database recovery, attempt details, demonstrations, and unlimited scored Daily retries.

The app does not initialize an ad, consent, or billing SDK. Their dependencies, Android adapters, ad test build, purchase screens, banner placements, interstitials, rewarded offers, and upgrade navigation are removed. No Play key, product ID, or AdMob configuration is required.

## Existing saves

Keep the application ID and signing identity when updating an installed copy. Room tables and serialized IDs remain compatible. Older fields such as `proVariant`, `DailyEligibility.PRO`, earned credits and ad-history records remain readable so an update does not discard saves or backups. They no longer grant or restrict current feature access. The legacy `PRO` Daily value means an unlimited scored retry in saved data, available to everyone.

Several internal function signatures retain a legacy `pro` argument for existing tests and callers. The current access, theme and Daily policies ignore it: even `false`, an exhausted balance, an expired temporary unlock or a missing Play installation cannot lock a feature. No purchase data is needed to restore progress.

Normal puzzle rules remain: photo storage is bounded, history retains its documented window, and reference solutions and save validation still apply.

## Release readiness

On November 5, 2026, the owner approved the existing 56 puzzles across twelve families for the first free Google Play release and deferred the earlier 556-level plan. Release verification requires 12 Traffic Jam puzzles and four puzzles in each other family, evenly covering all four difficulty tiers. Solution replay, canonical uniqueness, provenance, scoring and frozen Daily-reference checks remain required. Level IDs and revisions are unchanged. Physical-device/accessibility qualification, signing, and the configured crash reporter remain release requirements.

Source changes do not change Google Play pricing or publish an update. Before a store launch, choose free distribution, no ads, and no in-app products; align the listing, privacy policy and Data safety answers with the final signed binary. Run upgrade tests without clearing app data.

### Release signing

The release build reads the Git-ignored root `signing.properties` file with
`storeFile`, `storePassword`, `keyAlias`, and `keyPassword` properties. `storeFile`
may be an absolute path to a privately stored upload keystore. Keep the keystore
and passwords outside version control, restrict access to their files, and back
them up securely. Debug and benchmark builds continue to use debug signing.
Release builds fail when signing configuration is absent; the Android signing
task validates the key and passwords when producing the bundle.

After catalog and Firebase configuration checks pass, build with
`./gradlew :app:bundleRelease`. Upload the signed bundle from
`app/build/outputs/bundle/release/app-release.aab` to the Parlor app in Play Console.
Creating a local upload key does not enroll the app in Play App Signing or publish
a release; those steps still happen in Play Console.

## Verification

Run JVM tests for model/game/progress, both catalog verifiers, app unit tests and debug/release builds. On a device, run the retained instrumentation tests and verify all themes, photos, history, backup/restore, direct Back and Restart controls and scored Daily retries. `FreeAccessTest` covers exhausted legacy allowances and formerly paid tiers; `FreeEditionTest` covers app navigation and absence of billing/advertising permissions.

Earlier documents describing Pro purchases, ad consent or reward limits are historical design records. This file and the root README define the current product behavior.

Local results are recorded in [Free edition validation](FREE_EDITION_VALIDATION.md).

### Version 0.3.0 (December 9, 2026)

0.3.0 replaces the player-facing screens (see [Play feel](MOTION.md) and [Home](HOME.md)). Engines,
scoring, the Room schema and the save and backup formats are unchanged, and the application ID and
signing identity are the same, so it installs as an update.

Checked on the API 36 emulator:

- JVM tests for model, game, progress, data, design and platform: 120 passed.
- Both catalog verifiers: 56 levels.
- Instrumented suite (`:app:connectedDebugAndroidTest`): 148 tests. The full run passed 147; the one
  failure was a test assertion about the pause card, corrected and re-run on its own (3 of 3).
  Every test that drove a screen was rewritten for the touch controls. Tests of things removed on
  purpose (the magnifier and its pan controls, destination button lists, the drag trail, saved
  selection, the onboarding pages, the difficulty jump dialog, the Music slider, the 48 dp minimum
  cell) were ported to their replacement or dropped.
- Eight tests were already failing in 0.2.1 because they still expected paid gating that the free
  edition removed (backup and restore gating, campaign access expiry, Daily practice eligibility).
  They now assert the free behaviour, as do three Wave persistence tests with the same stale
  expectation. The 0.2.1 baseline run stalled after 103 of its 147 tests, so the Tablet, Theme and
  Wave classes have no baseline result.
- The minified, signed release APK installed over a 0.2.0 release install, kept its unfinished
  attempt, and a level was played to its results card.
- `tools/device_smoke.py --reset`: first launch, the lesson, a committed drag, force-stop and resume.
- By eye, in the light Linen room: all twelve boards, their lessons, results, pause, the solution
  viewer, home, level select, daily list, progress and settings. In dark: home and nine of the boards.
  Also a 360 x 640 dp phone with the largest boards, a 320 x 569 dp phone at 200% font, and a
  1280 x 800 dp landscape tablet.

Not checked: any physical device, TalkBack or Switch Access with a person, frame rate on a slow
phone, sound latency, a foldable other than the simulated hinge in `FoldLayoutTest`, and the
`benchmark` module, which compiles against the new flow but was not run.

