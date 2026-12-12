# Changelog

## 0.9.4-beta — Local-first routing, Jev retired

- **Jev is off.** `RouterFlags.USE_JEV = false`: no utterance is sent to the Jev classifier any more. The client
  and `JevRoutePolicy` stay in the tree, so the decision is one constant to reverse rather than a revert.
- **Fuzzy alias matching is now the primary action matcher.** `ActionAliases` resolves ~80 spoken forms across 20
  canonical actions ("go back", "recent apps", "turn on the flashlight", "describe this screen") using a Dice
  coefficient over normalised tokens, with edit distance as the fallback for slurred single words. Threshold 0.74.
  It runs on-device in microseconds and needs no key.
- **DeepSeek is now the secondary brain**, reached only when the alias table cannot decide: compound phrasing
  ("and then", "after that", "while"), more than seven meaningful words, or nothing local matching at all while a
  key exists. Short action phrases never leave the phone.
- **`UiMemory` cuts repeated tap latency.** The accessibility tree walk in `activateBestMatch` is the slow part of
  every tap. A label tapped in the same app within the last 60 s is now remembered as a point and tapped directly;
  if that gesture fails the entry is dropped and the full walk runs, so a stale point costs one wasted tap, not a
  wrong action. Entries are scoped per package and capped at 64.
- Diagnostics now record the routing decision (`Route: alias back (1.00)`, `Route: complex phrase`) so a wrong
  route is visible in the copied log instead of being inferred from behaviour.
- 27 new unit tests: `ActionAliasesTest`, `CommandRouterTest`, `UiMemoryTest`. Suite is 83 tests, all passing.

## 0.7.1 — White beam controls and safe-area polish

- Replaces every theme-tinted framework button with Siz's own white action
  control, preventing Material/OEM accent colours from turning it purple.
- Changes button geometry from full capsules to 18dp rounded rectangles.
- Moves the animated aurora beam from the full outline to a restrained accent
  along the bottom edge of every action button.
- Animates only buttons currently visible on screen and respects Android's
  disabled-animation setting to avoid unnecessary off-screen rendering.
- Uses the phone's regular system sans-serif face for body copy and the native
  medium weight for controls, with reduced button letter spacing.
- Applies status-bar, display-cutout and navigation-bar insets dynamically so
  the header no longer collides with system icons on edge-to-edge devices.

## 0.7.0 — Direct controls, broader registry, and diagnostics

- Adds deterministic active-player commands for play, pause, play/pause, next,
  previous and stop through Android media-key dispatch.
- Adds direct music-volume up/down/mute/unmute commands with the system volume
  surface, without requiring Accessibility navigation.
- Adds API 28+ screenshot and lock-screen commands through Android's documented
  Accessibility global actions.
- Adds safe calendar-event drafting, Android share-sheet text sharing, browser
  search and Google Play app search. Calendar and sharing stop at a user review
  surface rather than silently committing an external action.
- Expands the app registry from 22 to 33 profiles with Google Play, LinkedIn,
  Reddit, Discord, Drive, Photos, Keep, Calendar, Uber, Ola and Rapido.
- Moves provider search behavior into typed per-app URI templates and adds
  explicit search routes for Amazon, Flipkart, X, LinkedIn and Reddit.
- Extends the DeepSeek tool schema for media, volume, web, Play Store, calendar,
  sharing, screenshots and screen locking.
- Adds a bounded, locally stored last-command diagnostic report covering the
  goal, screen observations, planner choices, direct intents and failures.
  Common credential formats are redacted before persistence and copying.
- Adds a one-tap diagnostics copy action and live setup status for overlay,
  Accessibility, system-assistant selection and battery optimization.
- Keeps all setup buttons white capsules and adds an in-app command discovery
  card for the new capabilities.

## 0.6.1 — Outcome-aware media completion

- Resolves YouTube voice queries through YouTube Data API v3 and opens the
  concrete top-ranked video ID instead of stopping on a search-results screen.
- Bundles install-safe API configuration at the user's request; private app
  preferences remain available as per-device overrides after installation.
- Adds a six-hour memory + persistent query cache to reduce repeated YouTube
  API calls and improve repeat-command latency.
- Adds a deterministic Accessibility fallback that selects the first safe,
  query-matching YouTube/YouTube Music/Spotify result when a provider intent
  opens search results instead of playback.
- Replaces the one-strike duplicate-action failure with an outcome-aware loop
  guard: repeated no-progress actions are blocked and re-planned before a
  bounded final stop.
- Separates the 12-action safety budget from a 20-turn planning budget, so
  diagnostic receipts and fallback instructions cannot prematurely end a goal.
- Treats Android intent dispatch as `accepted; outcome unverified`, preventing
  DeepSeek from confusing successful delivery with a completed user goal.
- Enriches Accessibility snapshots with `[tap]` hints, removes noisy class
  names, lowers stale-cache latency, and avoids a second UI-tree traversal.
- Preserves Unicode letters and numbers in control matching, improving Hindi
  and other non-Latin song titles and UI labels.
- Teaches the planner to switch from provider search to visible results and to
  keep internal retry mechanics out of user-facing responses.
- Retries interrupted planner requests twice with short bounded backoff without
  repeating any phone-side action.
- Adds Android package/signing-certificate headers for restricted Google API
  keys and adds regression coverage for media loops and playback evidence.
- Enables modern native-library packaging and removes redundant dependency
  metadata from APK packaging.
- Protects the exported speech-recognition bridge with Android's required bind
  permission.

## 0.6.0 — Android system assistant experiment

- Registers Siz as a selectable `VoiceInteractionService` with the required
  interaction-session and recognition-service metadata.
- Adds System Assistant activation mode: Android keeps the lightweight service
  bound, while Siz keeps its microphone closed until the system invokes it.
- Bridges assistant invocations into the existing one-shot command pipeline.
- Explicitly targets the phone's external speech recognizer so selecting Siz as
  assistant cannot recursively route STT back into Siz's recognition service.
- Adds setup controls for switching between indicator-free system invocation
  and the hands-free local “Sis” listener.
- Retains wake-word mode as a fallback because custom DSP hotword enrollment is
  not available to an ordinary API 35 APK and depends on OEM hardware support.

## 0.5.3 — One-shot voice sessions

- Stops Android SpeechRecognizer as soon as a command completes instead of
  automatically reopening STT and disturbing music playback.
- Returns immediately to silent local `Sis` wake-word detection for the next
  command.
- Keeps the final response visible briefly, then removes the awake-only pill.
- Clears the previous response when a new wake session begins.

## 0.5.2 — Spotify fallback repair

- Accepts the app name in either `target` or `app` when DeepSeek returns an
  `open_app` tool call, preventing the incomplete-step failure seen after a
  direct Spotify attempt.
- Adds the provider's ordinary launcher intent as the final media fallback.
  When direct playback and provider deep links are rejected, Siz now opens the
  requested app and lets the planner continue through Accessibility.
- Reworded media progress as “Opening” so a launched route is not presented as
  confirmed playback before observation.
- Added a regression test for DeepSeek's `open_app` + `app` response shape.

## 0.5.1 — Notification settings hotfix

- Replaced the nonexistent `Settings.ACTION_NOTIFICATION_SETTINGS` symbol with
  `ACTION_ALL_APPS_NOTIFICATION_SETTINGS` and a generic Settings fallback.
- Added a preflight regression scan that rejects the invalid SDK symbol before
  Gradle packaging.

## 0.5.0 — Intent-first action registry

- Added a typed direct-action registry and router for media, app search,
  navigation, dialling, SMS, WhatsApp, Telegram, Instagram profiles, email,
  alarms, timers, camera, settings and links.
- Added package and web-route profiles for 22 popular global and Indian apps.
- Added deterministic parsing for compound requests such as `open Spotify and
  play Raabta`, so the provider launch and media request are no longer split
  into a timing-sensitive pair of screen actions.
- Extended the DeepSeek planner schema with direct tools. Direct intents are
  now preferred; failed routes are recorded and handed back to the planner for
  an Accessibility fallback.
- Preserved observation after media/search launches so the planner can finish
  a provider-specific result selection instead of declaring success early.
- Added minimum screen-settle windows, revision-cached Accessibility snapshots,
  and a 30-minute installed-app cache to reduce repeated UI-tree/package scans.
- Added the Android alarm intent permission and parser/planner regression tests.
- Kept the refreshed setup UI's white capsule buttons and aurora pill surfaces.

## 0.4.2 — Screen-aware execution

- Replaced fixed 1.1-second app-launch and 650 ms action delays with Accessibility
  polling every 250 ms. Siz now waits for a changed, usable screen to remain
  stable before planning the next action.
- Added an 8-second launch ceiling and 3.5-second action ceiling; timeouts proceed
  with the freshest available screen instead of deadlocking the session.
- Routes every locally-unparsed command through DeepSeek when configured, so
  trailing fragments such as `Raabta` cannot fall back to low-confidence Jev.
- Increased speech endpoint silence windows to preserve natural pauses inside
  commands such as `open Spotify and play Raabta`.
- Changed setup-screen buttons to white capsule surfaces while retaining the
  moving aurora beam on primary actions.
- Fixed the recurring Kotlin Elvis/if compilation blocker, added the JVM
  `org.json` test dependency, and corrected the malformed status-chip colour.
- Added `preflight.sh` to scan resources and Kotlin hazards before running the
  debug build and unit tests.

## 0.4.1 — Pill-native responses and visual refresh

- Added an aurora response surface that expands upward from the existing Siz
  pill for progress updates, answers, completion messages, and recoverable errors.
- Added scrollable long responses plus Copy and Close controls.
- Added concise user-facing planner status text for every DeepSeek action without
  exposing private reasoning.
- Added deterministic live descriptions for locally parsed action sequences.
- Replaced answer Toasts with the response surface while retaining Toast fallback
  when the overlay is unavailable.
- Rebuilt the setup UI around the Libraries.dev references: near-black floating
  surfaces, large capsules, aurora edge bloom, and animated beam buttons.
- Added DeepSeek defaults and disabled thinking mode for faster one-step planning.
- Corrected the common `type hi` → `typhoid` recognition error when a text field
  is visible.

## 0.4.0 — Iterative action planner

- Added a goal-driven planner that observes the current Android app and visible
  Accessibility labels before choosing one action at a time.
- Re-plans after every action instead of predicting a brittle fixed sequence.
- Added planner actions for launching apps, tapping, typing, submitting,
  navigation, scrolling and swiping.
- Added a 12-step ceiling and unchanged-screen repetition guard to prevent
  runaway action loops.
- Kept explicit commands and locally parsed sequences fast and offline; the
  configured chat-completions model is used only for higher-level tasks.
- Fixed partial execution: a mixed sequence with an unknown clause now goes to
  the planner instead of silently executing only the understood first clause.

## 0.3.1 — Silent wake word

- Replaced the dormant Android SpeechRecognizer loop with offline sherpa-onnx
  keyword spotting for “Sis,” removing repeated OEM recognition tones.
- Bundled the compact English GigaSpeech KWS model and an arm64-only native
  runtime for the target Realme RMX5107.
- Android speech-to-text now starts only after the wake word and stops fully
  when the session sleeps or Siz is turned off.
- Preserved immediate wake-to-command handoff, continuous awake listening,
  spoken sleep commands, and both manual Turn off controls.

## 0.3.0 hotfix

- Fixed conversational target cleanup by matching `on the` / `at the` before
  their shorter alternatives, preventing targets such as `the search`.
- Added plain `stop`, `Sis stop`, and `Siz stop` as session-ending phrases.
- Added manual **Turn off Siz** controls in both the app and foreground
  notification; these fully stop the microphone service and wake listener.

## 0.3.0 — Siz

- Renamed VoicePilot to Siz (`com.seekit.siz`).
- Added always-ready wake recognition for “Sis”.
- Added same-utterance wake command stripping.
- Added continuous awake sessions with spoken sleep phrases.
- Replaced the permanent floating bubble with an awake-only bottom pill.
- Added expandable beam-style text command mode.
- Ported all requested Libraries.dev Thinking Orbs states to Android Canvas.
- Removed delayed partial app launching.
- Paused recognition during spoken responses and resumed it afterward.
- Expanded and bounded Accessibility control indexing.
- Cached installed-app discovery for ten minutes.
- Added recognizer recreation and sticky foreground-service recovery.
- Added JVM 17 configuration and Gradle Wrapper 8.10.
- Optimized launcher artwork from 789 KB to roughly 45 KB.
- Added wake/sleep phrase tests and updated documentation.
