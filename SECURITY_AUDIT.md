# Security audit — Spirit Launcher

Scope: static review of `app_mojo` Java/XML/Gradle, workflows and top-level files, 2026-12-19.
**Not covered:** native C/C++ in submodules `glfw`, `mojoexec`, `sdl`, `NoBlocklist` (not checked out in the audit environment), prebuilt AARs/JREs, runtime/dynamic testing. Nothing here was built or run; fixes are untested until the GitHub Actions build and a device test pass.

## Fixed in this change
| ID | Severity | Finding | Fix |
|---|---|---|---|
| S1 | CRITICAL | `MicrosoftBackgroundLogin` logged the Minecraft access token, XBL token and XSTS token/UHS to logcat | Log lines removed |
| S2 | HIGH | `ZipUtils.zipExtract/zipStreamExtract` and the runtime tar unpacker wrote to `new File(dest, entryName)` without a path check (zip-slip → arbitrary file write) | `ZipUtils.safeResolve()` canonical-path guard, used by all three. `NativesExtractor` already used file names only |
| S3 | MEDIUM | Cleartext HTTP allowed for `ely.by`; skin URL was `http://` | HTTPS URL; network config now HTTPS-only (loopback allowed) |
| S4 | MEDIUM | `allowBackup=true` could copy account/token files into cloud/ADB backups | Set to `false` |
| S5 | MEDIUM | Skin silently uploaded to catbox.moe | One-time consent dialog; declining uploads nothing |
| S6 | HIGH (Play) | `REQUEST_INSTALL_PACKAGES` + downloading and installing an APK from GitHub without signature/hash check | Permission and feature removed in the `spiritPlay` build; other builds unchanged |

## Open findings
| ID | Severity | Finding | Recommendation |
|---|---|---|---|
| O1 | HIGH | Upstream signing keystores `mojo_upload_next.jks` and `mojo_release_next.jks` are committed in `app_mojo/`. They belong to MojoLauncher, not AV Studios | Never ship Spirit with them. Create a new upload key (see `RELEASE_CHECKLIST.md`), enrol in Play App Signing. Remove the files from the repo history only after owner approval (not done here). `googlePlayBuild`/`publicBuild` configs left untouched on purpose |
| O2 | MEDIUM | Account tokens are stored as JSON files (`Tools.DIR_ACCOUNT_NEW`) in app-private storage, not encrypted | Encrypt with an Android Keystore key (changes the account file format, needs migration, so it was **not** done automatically) |
| O3 | MEDIUM | `release` has `minifyEnabled false` (comment says java.awt breaks with R8) | Leave off unless you can test; document. Consider keep-rules and testing R8 |
| O4 | MEDIUM | Downloaded JARs (Forge/Fabric installers, mods, OptiFine) and the Java runtime are executed. Hash checks exist for Mojang metadata, Modrinth/CurseForge files and mirrors (`MirrorTamperedException`) but not for every source (e.g. OptiFine scrape, installer JARs) | Verify hashes wherever the publisher provides them; keep all downloads user-initiated |
| O5 | MEDIUM | CurseForge API key is baked into resources (`curseforge_api_key`) and extractable from the APK | Accept (client-side API) or proxy via your own server; rotate if abused |
| O6 | LOW | `FolderProvider` is exported behind `MANAGE_DOCUMENTS` (standard documents provider); `ImportControlActivity` is exported for `content://` JSON/text | Expected for the features; keep input validation |
| O7 | LOW | WebView (Microsoft sign-in) has JavaScript enabled, no JS interfaces, session cleared at start | Acceptable; restrict navigation to Microsoft domains if desired |
| O8 | LOW | `lintOptions.abortOnError false`, Java 8 source level, AGP 8.11.1 | Run lint and fix errors before release |
| O9 | INFO | Unused `supabase_url` / `supabase_anon_key` resValues (no Java reference found) | Remove if the feature is dead |
| O10 | INFO | `LauncherActivity.checkPreviousInstalls` mentions upstream package names for a migration notice | Harmless |
| O11 | INFO | No analytics, ads, Firebase or crash SDK found in dependencies or source | – |
