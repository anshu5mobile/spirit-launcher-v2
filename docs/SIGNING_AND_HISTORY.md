# Signing material and git history — findings and cleanup plan

Scanned 2026-12-19: all 132 commits reachable from any ref of this clone (`git rev-list --all`).

## Findings
| Item | Result |
|---|---|
| `*.jks / *.keystore / *.p12 / *.pem / *.key` ever added | `app_mojo/mojo_release_next.jks`, `app_mojo/mojo_upload_next.jks`, `app_mojo/debug.keystore`, `app_mojo/src/main/assets/cert.pem`, all added in the root commit `cc8b41a` (2026-11-09) and still tracked |
| `BEGIN … PRIVATE KEY` blocks in any revision | None found |
| Plain-text passwords/API keys/tokens (regex scan for `password|secret|api_key|token = "..."`, AIza…, ghp_…, github_pat_, AKIA…, JWT-like) | None found |
| Keystore passwords in `build.gradle` | Only `"android"` for the standard debug keystore; release/upload passwords come from environment variables (`UPLOAD_KEYSTORE_PASSWORD`, `MOJOPUB_KEYSTORE_PASSWORD`) |
| `cert.pem` | One public certificate, no private key |
| CurseForge key | Read from env / untracked `curseforge_key.txt` (in `.gitignore`); never committed |
| `.github/workflows/android.yml` | Uses `secrets.*` only; contains a Play upload step and `packageName: git.artdeell.mjlaunch`, guarded by `github.repository_owner == 'MojoLauncher'`, so it does not run for this repository |

The two `.jks` files are password protected (`keytool -list` asks for a password; I did **not** try to guess or crack it). They are **upstream MojoLauncher's** keys (named for their upload/release flow). Because they sit in a public repository, anyone can attempt offline password guessing. If they are weak, upstream's identity is at risk — that is upstream's problem, but it also means **Spirit must never be signed with them**.

Whether the keys were truly exposed cannot be determined from the repository; treat them as potentially exposed. The history has a single root commit by `anshu5mobile`, so the upstream commit history is **not** in this repository (the fork was squashed/imported), and there is no upstream history to preserve or lose here.

## What was changed
- Spirit has its own signing config `spiritUpload` (environment variables only; no file in the repo) used by build type `spiritPlay`.
- `.gitignore` now ignores new `*.jks`, `*.p12`, `keystore.properties`.
- Upstream `googlePlayBuild` / `publicBuild` signing configs were **not** removed or edited (no approval yet).

## Safe cleanup plan (nothing below has been executed)
1. Generate Spirit's own upload key offline (`RELEASE_CHECKLIST.md`), store in a password manager + offline backup. Enrol in Play App Signing.
2. Add the key and passwords only as GitHub Actions secrets.
3. Remove the upstream signing configs and the two `.jks` files from the **current tree** in a normal commit (`git rm`). This keeps every other commit identical.
4. Decide on history rewriting. Rewriting is only worthwhile if the files were secret; they are upstream's public files, so removing them from history gives no real protection and changes every later commit hash. Recommended: **do not rewrite history**. If you still want it: `git filter-repo --path app_mojo/mojo_release_next.jks --path app_mojo/mojo_upload_next.jks --invert-paths` on a fresh clone, then coordinate a force-push, re-tag, and have every clone re-fetch. Requires your explicit approval.
5. If upstream confirms its key was compromised, tell them; it is their key to rotate.
6. Never reuse `debug.keystore` for release.
