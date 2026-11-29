# FRAMEFORGE — Verified Development Checkpoint

- **Application:** FRAMEFORGE (`com.frameforge.app`)
- **Repository:** https://github.com/shashidev731/FRAMEFORGE
- **Branch:** `main`
- **Last fully CI-verified code checkpoint:** [run #264](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46230836660), commit `8f2746c87ed57dd40268c6d22c48b9ff8e18702a`, success.
- **Current work in this commit:** export request/output path allowlisting before worker reads or deletes files. CI is pending.
- **Completion:** Not 100% complete. Code, CI, artifact and physical-device verification are tracked separately.

## 1. Latest CI and artifacts

| Run | Commit | Result | Verified steps |
|---|---|---|---|
| [#262](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46228803033) | `a1bcb90fec902c922bde4bf6dd19dfa715a371e4` | Success | Debug build, lint, all unit tests, release build, APK validation, debug/release uploads |
| [#263](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46229169159) | `a35b4cb188b551acae10f8c72b3e49c5af509bc0` | Success | Debug build, lint, all unit tests, release build, APK validation, debug/release uploads |
| [#264](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46230836660) | `8f2746c87ed57dd40268c6d22c48b9ff8e18702a` | Success | Debug build, lint, all unit tests, release build, APK validation, debug/release uploads |

Run #262 verified atomic duplication of project timeline clips across primary, audio and overlay tracks, with fresh clip IDs and preserved edit state. Run #263 verified copying source-scoped photo edit snapshots into duplicated projects, including independent operation IDs/sequences and preservation of applied/redo state. Run #264 verified per-clip visual sequences, same-track cross-dissolve layout, compositor alpha handling, preview/export composition construction and the associated tests compile and pass in CI.

Run #264 artifacts are listed and unexpired (expiry: 2027-02-27):
- Debug APK artifact: `15297659159` (ZIP 21,888,008 bytes)
- Unsigned release APK artifact: `15297594642` (ZIP 14,753,149 bytes)
- Lint report artifact: `15298380455` (ZIP 36,144 bytes)

Both APK ZIPs were downloaded and inspected. The debug ZIP contains `app-debug.apk` (22,868,001 bytes); the release ZIP contains `app-release-unsigned.apk` (15,671,624 bytes). Both archives passed `unzip -t` with no compressed-data errors. The release APK is unsigned because no private production keystore is configured. CI validates the APK structure, but physical-device installation and media playback/export testing remain outstanding.

## 2. Feature status

| Area | Status | Evidence / remaining limitation |
|---|---|---|
| Android foundation, Compose UI, navigation, dark theme | CI-VERIFIED | Debug and release builds pass in #262–#264. |
| Project management | IMPLEMENTED / PARTIAL | Room-backed create/open/rename/delete. Duplication copies timeline clips and source-scoped photo history atomically. Device validation remains. |
| Media import and library | IMPLEMENTED / PARTIAL | Document picker, persisted URI access/private-copy handling, metadata and thumbnails. Provider-specific and device testing remains. |
| Timeline editing | IMPLEMENTED / PARTIAL | Tracks, gaps, trims, split, move/reorder, duplicate/delete, speed-aware timing and snapshot undo/redo have code and unit coverage. |
| Visual composition | CODE + CI VERIFIED / DEVICE PENDING | Independent per-clip sequences enable same-track overlap. Cross-dissolve is implemented with paired fades and shared preview/export compositor settings. Device validation remains. |
| Undo/redo | PARTIAL | Timeline snapshots restore clip state; photo history is source-scoped and cloned during project duplication. Other non-timeline editing tools do not yet have complete state-restoring history. |
| Audio editing | IMPLEMENTED / PARTIAL | Concurrent audio tracks, volume and fades are implemented; device synchronization and export mixing require physical-device tests. |
| Photo editing | IMPLEMENTED / PARTIAL | Crop, filters, tone adjustments, highlights, shadows and sharpness have pixel-level unit tests. Physical-device validation remains. |
| Video effects | PARTIAL | Rotation, speed, filters, per-clip fades and same-track cross-dissolve code exist. Additional transition types and device verification remain. |
| Text and image overlays | PARTIAL | Text overlays and PIP layers are composed. Richer controls and arbitrary placement remain. |
| AI Studio | LIMITED / HONESTLY DISABLED | Local luminance/frame-change heuristics only; no generative or speech provider is connected. Do not present heuristics as AI generation. |
| Export | IMPLEMENTED / PARTIAL | Media3 Transformer, WorkManager, progress, cancellation and error handling have CI coverage. This commit hardens private request/output path validation; process-death and physical export recovery still need device testing. |
| Accessibility, performance and security | PARTIAL | Basic safeguards exist. Full audits remain. |
| Release packaging | CI-VERIFIED, UNSIGNED | Debug and unsigned release APKs build and validate. Production keystore and signed-release verification are outstanding. |

## 3. Export path hardening in the current commit

- WorkManager request paths must resolve to a direct `.ffjob` child of the app-private `export-jobs` directory.
- Export output paths must resolve to a direct `.mp4` child of the app-owned `FRAMEFORGE` Movies directory.
- Canonical-path checks reject traversal and symlink escapes.
- The worker validates both paths before reading the request or deleting a partial output.
- Unit tests cover valid paths, outside paths, nested paths, relative paths, wrong extensions and symbolic-link escapes where supported.
- CI verification is pending; no physical-device claim is made.

## 4. Earlier CI backlog

The requested historical backlog is resolved by supersession on current main; obsolete commits are not to be rerun. Runs #174, #177 and #178 were successful rather than cancelled. Cancelled commits #175, #179, #181, #183, #188, #190, #191, #194, #196, #197, #202 and #204 are covered by later successful descendants. Failed #182, #184 and #205 are also superseded by later successful fixes.

## 5. Remaining work

1. Verify the export path hardening in the next main-branch CI run. Diagnose and repair any Kotlin, lint, unit-test, release-build or APK-validation failure.
2. Physically validate multi-sequence preview and export: playback, seeking, pause/resume, overlay placement, cross-dissolve boundaries, audio sync, cancellation and process-death recovery.
3. Complete remaining state-restoring undo/redo for non-timeline editing tools.
4. Validate Room migrations and media-provider behavior on API 26 through current Android versions.
5. Complete accessibility, large-project performance, storage-pressure and privacy/security audits.
6. Connect AI only through a real, secure, consent-aware provider or on-device model. Keep unavailable features disabled.
7. Configure a private production keystore, generate a signed release APK/AAB and verify its signing certificate. Never distribute the debug-signed or unsigned build.

## 6. Next action

Inspect the newest main-branch Actions run after this commit. If successful, continue with the next incomplete reliability or editing feature. If it fails, inspect the failed job logs, fix the root cause, commit the repair and verify the next run. Maintain exact commit/run evidence; never infer physical-device success from CI.
