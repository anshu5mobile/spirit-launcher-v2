# Release checklist

1. Create an upload keystore once (keep it OUT of git, back it up):
   `keytool -genkeypair -v -keystore spirit-upload.jks -alias spirit -keyalg RSA -keysize 4096 -validity 10000`
2. Set secrets in GitHub Actions (or your shell): `SPIRIT_KEYSTORE_PATH`, `SPIRIT_KEYSTORE_PASSWORD`, `SPIRIT_KEY_ALIAS`, `SPIRIT_KEY_PASSWORD`, `CURSEFORGE_API_KEY`.
3. Enrol in Play App Signing in Play Console.
4. Build: `./gradlew :app_mojo:bundleFullSpiritPlay` → `.aab` in `app_mojo/build/outputs/bundle/fullSpiritPlay/`.
5. Check the merged manifest: no `REQUEST_INSTALL_PACKAGES`, application id `com.avstudios.spiritlauncher`.
6. Install the matching APK on a real device (arm64, low-end, and Android 9 / 13 / 16): first launch, Microsoft login, download a version, launch Vanilla, Fabric, Forge, voice mic prompt, background/foreground, skin consent dialog.
7. Host `PRIVACY_POLICY.md` on public HTTPS; fill the contact e-mail; update the URL in `AboutFragment` and Play Console.
8. Fill Data safety from `DATA_SAFETY_DECLARATION.md`; foreground-service declarations; content rating; target audience.
9. Tag the release in git and add the tag to the source-availability page.
10. Re-verify the target API page and policy updates.
