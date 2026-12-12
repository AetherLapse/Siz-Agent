# Siz for Android

Siz is an Android assistant prototype targeting the arm64 Realme RMX5107. It
offers two activation modes. System Assistant mode registers Siz with Android's
Digital Assistant selector and keeps the microphone closed while idle; use the
phone's assistant gesture to invoke it. Optional hands-free mode runs the local
sherpa-onnx **“Sis”** model on raw PCM audio, which necessarily displays
Android's microphone privacy indicator. Android SpeechRecognizer starts only
after an invocation and is released when the one-shot command completes.

After the local model detects `Sis`, Siz releases the raw-audio microphone and
immediately hands it to Android speech-to-text. This supports a natural `Sis,
open Google` handoff; saying only `Sis` leaves the one-shot session listening
for its command.

## Interface states

The pill uses a native Android Canvas port of the MIT-licensed Libraries.dev
Thinking Orbs equations:

| Siz stage | Orb state |
| --- | --- |
| Listening | `listening` |
| Thinking | `breathing` |
| Finding controls | `searching` |
| Executing | `working` |
| Planning/retry | `connecting` |
| Verifying | `solving` |
| Responding | `composing` |

Tap the persistent bottom pill to expand the text command field. Pause stops
the wake-word microphone, cancels the current command, and leaves the pill in
place; Resume enables the selected wake method again. In hands-free mode the
microphone privacy indicator is visible while the local wake model runs.
The × button dismisses the pill without stopping the foreground service; when
the pill owns focus, Android Back also dismisses it. While Siz executes screen
actions, it releases focus to the app underneath, so Back belongs to that app.
The next “Sis” wake phrase or assistant invocation shows the pill again.

Progress and answers occupy a separate glass card above the pill. Short planner
updates accumulate as a compact action trace; longer answers scroll, with Copy
and Close controls. Both surfaces have a restrained lower beam.

Home, Commands and Settings appear in a bottom tab bar, with Home selected on
launch. Commands shows expandable examples and registered app routes; Settings
holds permission choices and API keys. The supplied monochrome particle logo is
the launcher foreground, header image and Home tab mark.

Setup controls use white 18dp rounded rectangles with the phone's medium system
typeface and a lightweight animated beam along the lower edge. System-bar and
display-cutout insets are applied at runtime, keeping the header clear of status
icons across edge-to-edge Android builds.

## Command routing

- YouTube playback first resolves the spoken query to the top concrete video
  ID through YouTube Data API v3, then opens that exact watch route in the
  YouTube app. Resolutions are cached for six hours across service restarts.
  If lookup, quota, networking, or the app route fails, Siz falls back to the
  provider search and safely selects the first query-matching visible result.
- An intent-first registry handles media playback/search, navigation, calls,
  SMS, WhatsApp, Telegram, Instagram profiles, email, alarms, timers, camera,
  settings, calendar drafts, Android sharing, Google Play discovery, media
  controls, music volume and web links before any screen automation. It
  includes package and web-route metadata for Spotify, YouTube, YouTube Music,
  Maps, WhatsApp,
  Telegram, Instagram, Gmail, Chrome, Netflix, Prime Video, Amazon, Flipkart,
  Zomato, Swiggy, X, Facebook, Messenger, Snapchat, Paytm, PhonePe, GPay,
  Google Play, LinkedIn, Reddit, Discord, Drive, Photos, Keep, Calendar, Uber,
  Ola and Rapido. Search URLs are present only where an explicit route is known.
- Local parsing recognizes direct compound requests such as `open Spotify and
  play Raabta`. Android media intents are attempted first; verified provider
  links and general web routes provide progressively broader fallbacks. App
  profiles without a documented search URI fall back to the planner instead of
  guessing a provider URL.
- Local parsing handles remaining common multi-step screen commands next.
- Jev routes unknown single-command intent first when configured. Incomplete or
  low-confidence routes fall through to the configured planner. Local direct
  commands skip both network model calls.
- Higher-level goals use the configured planner model. Siz sends the goal,
  completed steps, current package, and Accessibility-visible labels, requests
  exactly one next action, executes it, then observes and plans again. The
  planner can call the same direct-action registry and uses Accessibility only
  when no direct route works or the launched destination still needs a choice.
- DeepSeek is prefilled as the planner provider (`deepseek-v4-flash`) and returns
  a short user-facing status for every action. Private model reasoning is never
  displayed in the action trace.
- YouTube and Spotify route acceptance is not proof of playback. Siz requires a
  visible Pause control in the requested app to report completion, otherwise it
  tries screen controls or reports that playback could not be verified.
- Android Accessibility executes taps, long presses, text entry, navigation,
  scrolling, gestures, screenshots and screen locking. Screenshot and lock use
  Android's API 28+ accessibility global actions and require Siz controls.
- Accessibility matching indexes visible nodes once per attempt and examines
  text, descriptions, hints, tooltips, resource IDs, state, class, children,
  siblings and clickable ancestors. Coordinate gestures are the final fallback.
- An explicitly confirmed screen-description request uses Android screenshot
  capture and DeepSeek Flash vision; routine planner steps still use visible
  Accessibility labels to avoid unnecessary uploads.

The planner is capped independently at 12 phone-side actions and 20 planning
turns, so diagnostic receipts and safe re-plans no longer consume the action
budget. A duplicate action against an unchanged screen is fed back for a
different route instead of immediately failing; only a persistent bounded
no-progress loop stops the goal. It does not take screenshots and plans only
from Accessibility-visible UI state.

Siz does not rely on fixed sleeps between steps. It polls Accessibility every
250 ms and continues after the changed screen is usable and stable. App launches
can wait up to eight seconds, media providers up to twelve seconds, and ordinary
screen actions up to 3.5 seconds.
Accessibility snapshots are revision-cached briefly and installed-app discovery
is cached for 30 minutes to avoid repeatedly traversing the same data.

The setup screen now reports live overlay, Accessibility, Digital Assistant and
battery-optimization status. **Copy last command diagnostics** exports the most
recent goal, planner choices, direct-action outcomes and visible UI labels so a
mid-task stop can be reproduced. Common API-key/token patterns are redacted,
but the report can contain the spoken command and on-screen text and should be
reviewed before sharing.

`app/src/main/assets/siz_config.json` holds reinstall-safe defaults at the
user's request. The setup fields write private per-device overrides. Because a
key bundled in any APK can be extracted, production keys must be restricted to
their required API plus Android package `com.seekit.siz` and the signing
certificate. Never reuse these keys for another service.

## Activation modes

- **System Assistant:** Tap **Use system assistant**, select Siz in Android's
  Digital Assistant settings, tap **Start Siz**, then use the device's assistant
  gesture or long-press-power mapping. No microphone is held while idle.
- **“Sis” wake word:** Fully local hands-free detection remains available, but
  Android 12+ displays its microphone privacy indicator because the app must
  continuously capture PCM audio.

The public API 35 SDK does not expose custom DSP hotword enrollment to an
ordinary third-party APK. The system-assistant experiment therefore uses the
system invocation gesture, not an indicator-free custom “Sis” hotword.

## Build

Requirements: Android Studio with SDK 35 and JDK 17.

```bash
./preflight.sh
```

The preflight scans Android colour literals and the recurring Kotlin Elvis/if
hazard, then runs `assembleDebug` and `testDebugUnitTest`. Do not package a
release candidate unless it passes.

`./preflight.sh --source-only` runs the configuration, XML, manifest, colour,
and recurring-source checks without downloading or invoking Gradle.

The repository includes Gradle Wrapper 8.10, the English 3.3M GigaSpeech KWS
model, and an arm64-only sherpa-onnx 1.13.8 AAR. Java and Kotlin both target JVM
17. `local.properties` is intentionally excluded.

## Install and test

1. Install the debug APK on the RMX5107.
2. Open Siz and grant microphone and notification access.
3. Tap **Allow awake status pill** and enable display over other apps.
4. Enable **Siz controls** in Android Accessibility settings.
5. On phones with aggressive background management, open **Review battery
   optimization** and allow Siz to run unrestricted.
6. Tap **Start Siz**.
7. In System Assistant mode, invoke the configured assistant gesture. In wake
   word mode, say `Sis`, or try `Sis, open Google` without pausing.
8. Verify that the bottom pill remains after completion and music continues
   without Android STT reclaiming audio focus.
9. Invoke the selected activation method again and run another command.
10. Tap Pause and check that microphone use stops; tap Resume and say “Sis” again.

To disable Siz completely, tap **Turn off Siz** in the app or **Turn off** on
its foreground notification. This stops wake-word recognition and removes the
notification until **Start Siz** is tapped again.

Text answers remain on screen by default. Optional text to speech remains
disabled unless a future settings option explicitly enables it. The service is
sticky and recreates the Android recognizer after
client/busy failures, but only while a one-shot command session is active.

In 0.9 beta, a confirmed direct contact call uses `ACTION_CALL` and exact
contact matching. Android can still show SIM selection. The notification
listener reads current previews on request and uses the notification's own
`RemoteInput` action for confirmed replies; handoff does not prove delivery.
Screen vision requires Android 11+, screen controls, an unlocked phone, and
explicit confirmation to upload the screen image to DeepSeek. On Android
11–13 the pill briefly hides during capture. Apps that prohibit capture can
still block it. The Commands tab lists 100+ action recipes; individual app
search routes depend on the installed provider. The planner receives at most
eight relevant recipes per request. Live web summaries and weather cards are
outside this beta. Android message/email composer intents still require the
user to send from the destination app.

See `THIRD_PARTY_NOTICES.md` for Thinking Orbs, sherpa-onnx, and model
attribution and license details.
