# FRAMEFORGE — Verified Development Checkpoint

- **Repository:** https://github.com/shashidev731/FRAMEFORGE
- **Branch:** `main`
- **Current HEAD:** `59aa840a3dcd39b82eb2a2f416b04392e81e7468` — `fix: clean up orphaned imported media safely`.
- **Latest successful CI:** [#272](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46584055951), commit `59aa840a`. Debug APK, lint, unit tests, release APK, APK validation, and debug/release artifact uploads all passed.
- **Earlier CI repair:** #269 failed because `TimelineExportJobMarkerTest.kt` omitted the JUnit `assertEquals` import. Commit `3f9960d9` fixed it; #270 passed the full pipeline.
- **Current code work:** startup cleanup now removes old unreferenced imported media and is being extended to clean stale export request snapshots while preserving the active WorkManager request. This commit's CI must verify it.
- **Completion:** Not 100% complete. Physical-device validation, full non-timeline undo/redo coverage, production signing, and accessibility/security/performance audits remain outstanding.

## 1. Latest CI and artifacts

| Run | Commit | Result | Verified steps |
|---|---|---|---|
| [#269](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46357056668) | `6ff459c6` | Failure | Debug and lint passed; unit-test Kotlin compilation failed because `assertEquals` was not imported. Release and APK uploads were skipped; only lint report artifact `15347789797` was produced. |
| [#270](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46582491816) | `3f9960d9` | Success | Debug APK, lint, unit tests, release APK, APK validation, debug/release uploads |
| [#271](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46583230523) | `8349ba4b` | Success | Debug APK, lint, unit tests, release APK, APK validation, debug/release uploads |
| [#272](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46584055951) | `59aa840a` | Success | Debug APK, lint, unit tests, release APK, APK validation, debug/release uploads |

Run #272 artifacts are present, unexpired, and expire 2027-03-01 05:35:26 UTC:
- Debug artifact `15456815815`, ZIP 21,897,545 bytes; contains `app-debug.apk` (22,884,385 bytes).
- Unsigned release artifact `15455957385`, ZIP 14,759,099 bytes; contains `app-release-unsigned.apk` (15,671,624 bytes).
- Lint report artifact `15455673120`, ZIP 36,119 bytes.
- Both APK ZIPs were downloaded and passed ZIP integrity checks; expected APK filenames were present.

The release remains unsigned because production signing secrets are not configured. Do not distribute unsigned output as a production release.

## 2. Implemented and verified

- Atomic local media import with temporary sibling files, fsync, complete-copy publication, destination protection, stale partial cleanup, and path/symlink tests; verified by #268.
- Startup orphaned-import cleanup checks library URIs, every project's timeline clips, and persisted photo snapshots; only old UUID-managed files inside app-private import storage are eligible. A 24-hour grace period and symlink/path checks are covered by #272.
- Export retry ownership uses one versioned, atomically replaced manifest containing both WorkManager ID and request path. The reader accepts the legacy two-file format. Tests cover consistency, stale cancellation, migration, and path containment; verified by #271.
- Cross-dissolve adjacency and persisted-overlap guards; verified by #267.
- Timeline multi-input preview graph configuration; verified in successful descendant run #259.
- Source-specific photo snapshot undo/redo and project-duplication preservation; verified by earlier successful CI.

## 3. Current code work in this commit

- Startup now prunes export request snapshots older than seven days, except the path owned by the current active marker.
- Marker-write temporary files older than the same threshold are eligible for cleanup.
- Cleanup fails closed when marker metadata is corrupt or points outside the private export directory.
- Direct-child, canonical-path, regular-file, age, active-request, and symlink guards have tests.
- This change is committed to `main`; CI is pending.

## 4. Feature status

| Area | Status | Remaining work |
|---|---|---|
| Android foundation / Compose / navigation | CI-verified | Physical-device and accessibility validation |
| Project management / duplication | Implemented with CI tests | Device and migration validation |
| Media import / library | Atomic import and orphan cleanup CI-verified | Provider-specific device tests |
| Timeline trims, splits, gaps, move/reorder, duplicate/delete | Implemented / partial | Richer drag-based interaction and device tests |
| Timeline snapshot undo/redo | Implemented / partial | Verify all non-timeline editor flows restore exact state |
| Photo adjustments and source-isolated history | Implemented with CI tests | Physical-device validation |
| Visual multitrack composition | Code + CI verified | Preview/export playback and seeking on device |
| Same-track cross-dissolve | Code + CI verified | Visual boundary and audio-sync device validation |
| Audio tracks, gain and fades | Implemented / partial | Physical audio-mix validation |
| Export progress/cancel/retry | Implemented / partial | Process-death recovery and interruption tests on device; #273 cleanup CI pending |
| AI Studio | Heuristics only; no generative provider connected | Integrate only a real secure provider or on-device model |
| Accessibility / performance / security | Partial | Full audits and large-project stress tests |
| Release packaging | Debug + unsigned release CI verified | Configure private signing keystore and verify signed APK/AAB |

## 5. Historical CI backlog

The requested older backlog is resolved by supersession on current `main`; do not rerun obsolete commits. Runs #174, #177 and #178 were successful rather than cancelled. Cancelled #175, #179, #181, #183, #188, #190, #191, #194, #196, #197, #202 and #204 are covered by later successful descendants. Failed #182, #184 and #205 are superseded by later successful fixes. More recent failures #260, #261 and #265 were superseded by #262, #263 and #266. #269 was repaired by #270.

## 6. Next actions

1. Verify stale export request cleanup in the next main-branch CI run; repair any failure from logs.
2. Validate WorkManager process-death recovery and explicit cancellation on a physical Android device.
3. Verify multitrack preview, cross-dissolve boundaries, seeking, and audio synchronization on device.
4. Finish state-restoring undo/redo for non-timeline editing tools.
5. Complete accessibility, performance, storage, and privacy/security audits.
6. Configure production signing and verify a signed release APK/AAB.
