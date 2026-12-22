# Siz integration + release checklist

Integration branch: `pepper/integration` = PRs merged in order #3 planner/YouTube, #4 LLM/search/capability, #5 direct-actions, #2 settings/switches, #1 list/weather/calendar, plus in-app "Designed / Developed by Vinayak Raj" credit and capability/WIP updates.

Status: NOT compiled, unit-test-run, or device-verified in Pepper VM (no Java/Android SDK). Do not merge to main or publish a release until the steps below pass on a real build machine/phone.

## Build + test (Claudia/Vinayak)
1. Checkout `pepper/integration`.
2. `./gradlew testDebugUnitTest` — fix any compile/test failures, especially merged files: SizVoiceService.kt, VoiceAccessibilityService.kt, SizAppShell.kt, PlannerClient.kt, ChatPage.kt, SizOverlayView.kt.
3. `./gradlew assembleDebug`, install over current Siz, run device checklist: YouTube play paper rings; planner query not deleted; how-are-you; bitcoin price; paper-rings copy-to-WhatsApp chain stopping before send; toggles/Jev gone/settings; weather/calendar/song list; command bubble; wake word + torch regression.
4. Only after pass: merge integration PR to main (individual PRs #1-#5 then close as superseded), bump versionCode above 77.

## Signed release (one go, after merge)
1. Release signing config reads keystore path/password/alias from env or gitignored `keystore.properties`; never commit keystore/password. Enable R8 minify + shrinkResources; add keep rules for sherpa-onnx JNI / liquidglass if smoke test breaks, and note them.
2. `./gradlew assembleRelease`; report APK size (IzzyOnDroid limit 30MB; if over, list biggest entries, do not silently strip features), `apksigner verify --print-certs` SHA-256 matching Claudia's keystore fingerprint, `aapt dump badging` with no `application-debuggable`, applicationId `com.seekit.siz`.
3. Smoke-test signed APK on phone: wake word, local command, planner, YouTube chain confirmation.
4. Stop before publishing; Vinayak confirms GitHub Release, then IzzyOnDroid/fastlane. Keep off-server keystore+password backup with Vinayak.

## WIP honesty
In integration/preview: direct-action chains + planner receipts (unverified), weather/calendar read, local/LAN model endpoint, local OCR, install-by-voice (Play listing review), YouTube quick-search/play, Liquid Glass UI.
Roadmap only: persistent memory, local speech recognition for commands, selectable voice outputs, further Liquid Glass/device tuning.
