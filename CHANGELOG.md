# Changelog

## Unreleased — Play Store readiness (2026-12-19)
### Security
- Microsoft/Xbox/Minecraft access tokens are no longer written to logcat.
- ZIP and tar extraction reject entries that would escape the target directory.
- Network security config: HTTPS only (loopback excepted). ely.by skin URL is HTTPS.
- Android cloud backup disabled (`allowBackup=false`) so account tokens are not backed up.
### Privacy
- Skin upload to catbox.moe now needs one-time user consent.
- New `PRIVACY_POLICY.md` and `DATA_SAFETY_DECLARATION.md`; About screen links to the policy.
### Play policy
- New application id `com.avstudios.spiritlauncher`.
- New build type `spiritPlay` (signed with a Spirit upload key supplied through environment variables) that removes `REQUEST_INSTALL_PACKAGES` and in-app APK installing.
### Branding / legal
- About screen: "Spirit Launcher – Developed by AV Studios", independent third-party notice and the Mojang/Microsoft disclaimer.
- Added licence and source documents.
