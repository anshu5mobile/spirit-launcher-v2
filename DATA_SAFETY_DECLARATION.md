# Google Play Data safety — guidance for Spirit Launcher

Prepared from the source code on 2026-12-19. **AV Studios is responsible for the final answers in Play Console.** Re-verify against the release build.

Key concept: Google counts data as "collected" when it leaves the device to the developer *or a third party*. AV Studios runs no backend, but the app sends requests to third-party services, so do **not** declare "no data collected" without reading this table.

| Play data type | Handled? | Collected (leaves device)? | Shared? | Notes / suggested answer |
|---|---|---|---|---|
| Personal info: name, user IDs | Yes (Minecraft profile name/UUID, Microsoft/ely.by identity) | Yes, sent to Microsoft/Mojang/ely.by to sign in | Declare as shared with the identity provider for app functionality | Purpose: App functionality, Account management. Required (cannot play online without it); optional for offline play |
| Email, address, phone, financial | No | No | – | Not requested |
| Photos and files | User-picked skins/capes/mods/worlds | Skin PNG uploaded to catbox.moe only after explicit consent | Yes, public link | Purpose: App functionality. Optional |
| Audio | Microphone used by game voice-chat mods | Not by the app; mods may send audio to servers | – | Declare mic permission use in the form/foreground-service declaration; the launcher itself does not record |
| App activity / search history | Search text in Browse | Sent to Modrinth/CurseForge | Yes | Purpose: App functionality |
| App info and performance (crash logs) | Stored locally only | No | – | Not collected unless the user shares them |
| Device or other IDs, location, contacts, calendar, health, messages | No | No | – | Not accessed |
| IP address (implicit) | Seen by every contacted host | Yes (implicit) | – | Google does not require declaring implicit IPs for ordinary network requests; mention in privacy policy |

Other answers:
- **Data encrypted in transit:** Yes (HTTPS enforced).
- **Users can request deletion:** No server-side data held by AV Studios; local data is removed by clearing app data / uninstalling. State this in the form.
- **Account creation inside the app:** No (sign-in uses Microsoft/ely.by). The Play "account deletion" requirement is therefore not triggered by an AV Studios account; re-check if one is ever added.
- **Independent security review:** No.
- **Privacy policy URL:** must be a public HTTPS page. The repository file `PRIVACY_POLICY.md` is not enough by itself; host it (GitHub Pages or a website) and enter that URL. The in-app link currently points to the GitHub copy.
