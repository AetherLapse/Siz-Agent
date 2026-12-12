# Siz 0.9.3-beta · source verification

This is an Android source project, not an APK. VersionCode 22. The visible
version badge and copied diagnostics now read the installed package version.

0.9.3-beta insets the original particle logo within all adaptive icon
foregrounds to retain its black space inside the launcher mask. Check the
launcher on the target Realme device, including a round-mask launcher and
themed icon setting; device appearance is unverified in this workspace.

0.9.2-beta adds a rounded translucent pill, a visible dismiss button, and
Back dismissal when the overlay owns focus. While Siz is executing a screen
action, the overlay releases focus so the target app remains usable. Closing
the pill cancels the command and leaves the selected activation mode ready;
the next wake phrase or assistant gesture brings it back. Jev can execute
simple UI commands only when the words and confidence support its category;
otherwise Siz asks the planner. Android device behavior is not yet verified.

The 0.9.1-beta routing fix handles “turn up volume”, “turn the volume up”,
“raise the volume”, and matching down variants before Jev or DeepSeek can
misclassify them as Quick Settings. These use Android's existing music stream
volume action. `DirectCommandParserTest` covers the variants and guards against
accidentally treating brightness or alarm requests as media volume.

`./preflight.sh --source-only` checks source, XML, manifest, and resource
colors. `./gradlew assembleDebug testDebugUnitTest --offline` cannot start:
Gradle 8.10 is not cached and this host cannot reach `services.gradle.org`.
Therefore **Kotlin compilation, unit tests, installation, and real-device
behavior are unverified**. Build on a machine with Android SDK 35 and JDK 17:

```bash
./preflight.sh
```

The following device cases require testing:

| Scenario | Expected result |
| --- | --- |
| Call Mom: one saved number, two numbers, no contact, permission denied | Confirm only an exact unique target; ambiguity/denial stops; Android may choose SIM. |
| Incoming or outgoing call with phone-state permission, then hang up | Siz pill remains; wake listener stops during call and resumes afterward. |
| Reply to a unique notification, duplicate titles, expired notification, no reply action | Only unique and still-current notification offers Confirm; app receives RemoteInput only on Confirm. |
| Read/summarize notifications while locked, and an OTP notification | Lock blocks; sensitive-looking notifications excluded; cloud summary requires confirmation. |
| Describe screen on Android 11, 13, 14, a protected window, and without network | Explicit consent; overlay excluded where possible; capture restrictions/network errors shown clearly. |
| Brightness, rotation, torch without and with permissions | Changes only after confirmation and required Android permission. |
| Commands tree with 1.3x font and assorted app profiles | Categories expand; unsupported provider routes state their requirements. |

Bundled API configuration is included at the user's request; it is extractable
from a distributed source archive or APK. No screenshot or notification summary
is transmitted until that specific operation is confirmed.
