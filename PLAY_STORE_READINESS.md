# Play Store readiness — Spirit Launcher

Honest status: **not ready to submit yet.** No approval is guaranteed. Nothing below was built or device-tested by me.

## Verified policy facts (Google Play Help, checked 2026-12-19)
- New apps and updates must target **Android 16 (API 36)** since 2026-08-31 (extension to 2026-11-01 existed). The app already has `targetSdkVersion 36`, `compileSdk 36`. Source: support.google.com/googleplay/android-developer/answer/11926878
- Re-check the page before each release.

## Release blockers (need AV Studios / legal)
1. **JVM + downloaded code.** The launcher runs a bundled JRE and downloaded mod JARs. Google's Device and Network Abuse policy limits downloading executable code outside Play. Upstream MojoLauncher has been on Play with this model, but this is not a guarantee for a new publisher. Treat as a risk: keep downloads explicit, user-initiated, documented in the store listing. *Needs your judgement or a policy-support ticket.*
2. **Upload key.** `spiritPlay` needs your own keystore (env vars). Do not use the upstream `.jks` files.
3. **Privacy policy URL** must be a public HTTPS page and the contact e-mail in `PRIVACY_POLICY.md` is a placeholder.
4. **Minecraft trademark / assets.** Store screenshots must not use Mojang logos; gameplay screenshots are allowed only within Minecraft's Usage Guidelines (read them yourself, I could not fetch the page here). Icon/name must not look official.
5. **Foreground service declarations** in Play Console for `dataSync`, `specialUse` (text in manifest) and `microphone`; plus a video demo if asked.
6. **LGPL/GPL/AGPL review** (see `THIRD_PARTY_LICENSES.md`), especially bundled OpenJDK and authlib-injector (AGPL).
7. **16 KB page size:** native libraries (JRE, renderers, prebuilt AARs) must be 16 KB aligned for Android 15+ devices; not verified.
8. **New personal developer accounts** usually must run closed testing (e.g. 12 testers for 14 days) before production access. Check your Console.

## Done in code
Application id, no install-APK permission in Play build, HTTPS-only, backup off, token log removal, zip-slip guard, consent for skin upload, About/disclaimer/privacy link, docs.

## Not done / needs approval
Keystore removal from git, token encryption (format change), R8, per-file "modified" headers, store listing text, content rating questionnaire (answer honestly: user-generated mods/servers can show anything).

## Suggested store description line
"Spirit Launcher is an independent launcher. NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT. You need your own Minecraft: Java Edition account."

## Readiness assessment
- TECHNICAL BUILD: NOT VERIFIED (no build run; Actions needed)
- SECURITY: NEEDS REVIEW
- LGPL COMPLIANCE: LEGAL REVIEW
- PRIVACY: NEEDS REVIEW (policy contact + hosting)
- MINECRAFT BRANDING: NEEDS REVIEW
- GOOGLE PLAY POLICY: NEEDS REVIEW
- RELEASE READINESS: **NOT READY**
