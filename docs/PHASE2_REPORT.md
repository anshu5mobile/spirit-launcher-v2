# Phase 2 report — 2026-12-19

Branch `spirit-ui`. No release, no Play Console action, no secret exposed. The throwaway CI key exists only inside one workflow run.

## Results (PASS only where there is evidence)
| Item | Result | Evidence |
|---|---|---|
| Git history scan (132 commits) | PASS (no plaintext secrets found) / FINDING: upstream `.jks` x2 tracked | `docs/SIGNING_AND_HISTORY.md` |
| Debug build (full + noruntime) | PASS | GitHub Actions "Android CI" green on every push of this phase |
| `spiritPlay` AAB build | PASS (`BUILD SUCCESSFUL`, ~73 MB AAB, signed with a throwaway key) | Actions run 50504297476 log |
| AAB package id | PASS `com.avstudios.spiritlauncher` | bundletool dump |
| `REQUEST_INSTALL_PACKAGES` absent in AAB | PASS | bundletool permission list |
| `READ_PHONE_STATE` | Found in the first AAB (merged from a prebuilt dependency, unused). Removed; second AAB: absent | runs 50447457442 → 50504297476 |
| `allowBackup=false` in AAB | PASS | merged manifest |
| Archive guards (ZIP, nested `../`, absolute names, tar symlink rules, planted symlink) | PASS 16/16, run locally and in CI against the real `ZipUtils` | `tools/archive-guard-test/run.sh` |
| Tar symlink code path inside `MultiRTUtils` (Android `Os.symlink`) | NOT TESTED on device; compiles in CI. Argument order was wrong before (see below) | – |
| Catbox consent | Code-verified: upload only runs if the saved consent is `yes`; first use shows a dialog; "Server skin" switch off = never, switching on asks again. NOT TESTED on device | `WardrobeFragment` |
| 16 KB alignment | 374 ELF files in the AAB (including the bundled runtime archives): **1 FAIL**, `x86_64/libspirv-cross-c-shared.so` p_align 4096 (from `spvc.aar`). All arm64-v8a files OK. 32-bit ABIs not subject | `tools/verify_native_alignment.py`, CI log |
| Microsoft login, account persistence, version/JRE downloads, Fabric/Forge install, game launch, audio, touch controls, About screen | **NOT TESTED** (no device or emulator available in this environment) | – |
| Token encryption | Not implemented, plan only | `docs/TOKEN_STORAGE_PLAN.md` |
| Licences | Findings only, no compliance claim | `docs/LICENSE_FINDINGS.md` |

## Fix found while verifying
`MultiRTUtils.uncompressTarXZ` called `Os.symlink(entryName, linkName)` (arguments swapped), so a crafted runtime tar could create a link at an archive-chosen location. It now uses `ZipUtils.safeSymlinkLocation` and the right argument order. Side effect to watch: links that silently failed before may now be created.

## New finding: automatic runtime download
`NewJREUtil` fetches Java runtimes (native binaries) from `mojolauncher.github.io` about every 3 days and verifies an RSA signature with the upstream certificate `assets/cert.pem`. This is the main Play policy uncertainty and a dependency on upstream's key and server. See `docs/PLAY_POLICY_JVM_ANALYSIS.md`. Release blocker until decided.

## Remaining security issues
- Account tokens stored unencrypted (private storage only).
- Upstream `.jks` files and upstream signing configs still in the tree (awaiting approval).
- R8 off; lint errors ignored.
- Hashes not available/checked for every download source (OptiFine, some installers).
- Native C/C++ code of submodules not reviewed.

## Remaining policy blockers
1. Runtime/native downloads vs Device and Network Abuse policy (above).
2. x86_64 16 KB failure (fix: rebuild spirv-cross for 16 KB, or drop x86_64 from the Play build — needs your decision).
3. Real Spirit upload key, public HTTPS privacy URL, privacy contact (placeholder).
4. Foreground-service declarations; content rating; Minecraft Usage Guidelines review (I could not read that page).
5. Legal review: OpenJDK source offer with a pinned runtime version, authlib-injector AGPL, LGPL relinking.
6. Device testing of everything in the NOT TESTED rows.

## Recommendation
**NOT READY** (ready for further review of the items above).
