# Pool Coach 2.0 — experimental Android practice assistant

- Uses Android MediaProjection after explicit user approval; choose **Entire screen**. Frames are analyzed locally and not saved or transmitted.
- Open a landscape practice table, move the floating controls outside the table, press TABLE, then touch top-left and bottom-right inside cushion corners.
- Select ANY, SOLID, STRIPE or 8. CUE can correct cue ball detection; + and − adjust assumed ball radius. HIDE/SHOW controls the overlay. × ends screen capture.
- White line: suggested cue-to-ghost contact; green: object ball direct or bank path; dashed blue: estimated cue-ball tangent and up to three rail segments.
- No touch injection or automated shot execution. Screen capture is visible to Android; games may block capture/overlay or disallow assistance. Use only in authorized practice.
- Detection, stripe classification and shot feasibility are heuristic. Spin, power, rolling resistance, pocket jaws and game-specific physics are not modeled. Some balls and line artifacts can be misidentified. Not verified on a real Android device.
- GitHub workflow builds without Gradle using Android SDK 35 build tools. It signs a debug APK with a newly generated key each run; uninstall a previous differently signed build before installing (this removes local app data).
