# Changelog

## v1.1 — 2026-10-30

Complete rewrite as pure upload-and-search (versionCode 2):

- Live camera preview that is never stopped by a search (CameraX Preview + ImageAnalysis, latest frame always cached in memory)
- Capture by volume up / volume down press (consumed by the app, no volume UI) or the on-screen search button
- Captured photo shown instantly with an "Uploading image…" status
- Upload to Google Lens (`lens.google.com/upload`) with Google `searchbyimage` as automatic fallback; results load in a panel over the live camera
- No API key, no account needed
- Every failure is visible with a reason, plus a Retry button that re-uploads the same captured photo; offline and camera-warming-up states are reported plainly
- New presses cancel in-flight uploads (latest-only, never queued)
- Permissions reduced to CAMERA + INTERNET only
- APK size: 3.5 MB (down from 85 MB)

Known issue: tapping the on-screen search button was reported to send the app to the home screen on the test phone (2026-10-30, cause unconfirmed). The volume-press path is primary and unaffected.

## v1.0 — 2026-10-30 (superseded)

First build: ML Kit on-device object labeling (85 MB APK). Rejected — on-device labels were not the goal, and the size was unjustified. Replaced the same day by v1.1's pure upload-and-search design.
