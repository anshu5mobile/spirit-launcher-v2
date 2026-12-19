# Spirit Launcher Privacy Policy

**Publisher:** AV Studios  **Developer:** ItsAnshuXD
**App:** Spirit Launcher (`com.avstudios.spiritlauncher`)
**Last updated:** 2026-12-19
**Privacy contact:** `[TODO: AV Studios must insert a monitored e-mail address before submission]`

Spirit Launcher is an independent, third-party launcher for Minecraft: Java Edition. It is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.

This policy was written from the app's source code. It describes what the app actually does. Items marked *verify* must be re-checked by AV Studios before each release.

## 1. Short version
- AV Studios runs **no server** for this app and receives **no data** from it. The app has no analytics, advertising or crash-reporting SDK.
- The app talks directly from your device to the third-party services listed in section 3. Those services receive your IP address and the request itself, and have their own privacy policies.
- Spirit Launcher has no account system of its own. If you sign in, you sign in with Microsoft (or ely.by) and the sign-in tokens are stored only on your device.

## 2. Data stored on your device
| Data | Why | Where |
|---|---|---|
| Account profile (name, UUID, Minecraft/Microsoft/ely.by access and refresh tokens) | To start the game and keep you signed in | App-private storage (`allowBackup` is disabled, so Android cloud backup does not copy it) |
| Game instances, mods, worlds, settings | To run the game | App-private / game folder |
| Skin and cape library | Wardrobe feature | App-private storage |
| Game logs and crash logs (`latest_crash`, `latest.log`) | Troubleshooting | App storage, never sent automatically. You may share them yourself. |

Uninstalling the app, or clearing app data, deletes all of it. You can also remove an account inside the launcher.

## 3. Network requests and third parties
The app contacts the following hosts. Each request exposes at least your IP address and user agent to that host.

| Purpose | Host(s) | Data sent |
|---|---|---|
| Minecraft version metadata, libraries, assets | piston-meta.mojang.com, libraries.minecraft.net, resources.download.minecraft.net, launchermeta (Mojang/Microsoft) | Download requests |
| Optional download mirror (user-selectable, hash-checked) | bmclapi2.bangbang93.com | Download requests |
| Microsoft / Xbox / Minecraft sign-in | login.live.com, user.auth.xboxlive.com, xsts.auth.xboxlive.com, api.minecraftservices.com, api.mojang.com, sessionserver.mojang.com | Your Microsoft sign-in (done in a WebView on Microsoft's page; the app never sees your password) and the resulting tokens, sent only to those services |
| ely.by sign-in and skins (optional) | account.ely.by, authserver.ely.by, skinsystem.ely.by | OAuth sign-in, skin lookups |
| Mod browsing and installing | api.modrinth.com, api.curseforge.com, edge.forgecdn.net | Search queries, file requests |
| Loaders | meta.fabricmc.net, meta.quiltmc.org, meta.legacyfabric.net, maven.minecraftforge.net, maven.neoforged.net, optifine.net | Download requests |
| Server status (Browse > Servers) | api.mcsrvstat.us | The server address you look up |
| Player head images | mineskin.eu | Your player name or UUID |
| Skin sharing (Wardrobe) | catbox.moe | Your skin PNG, **only if you consent** in the dialog shown the first time. The file becomes publicly reachable by link. |
| Optional FFmpeg plugin | github.com | Download request |

While playing, the game itself connects to the servers you choose. Servers and mods have their own privacy practices that Spirit Launcher does not control.

## 4. Permissions
- **Internet / network state:** downloads and sign-in.
- **Microphone:** only for in-game voice-chat mods, and only after you grant it. Audio is never recorded or sent by Spirit Launcher.
- **Notifications and foreground service:** to show download/game progress and keep the game running in the background.
- **Vibration, audio settings:** touch feedback and game audio.
- **Storage (Android 9 and lower only):** reading and writing the game folder. On newer Android versions the app uses its own folders and the system file picker.
- **Install packages (not in the Play Store build):** only in non-Play builds to install the optional FFmpeg plugin, and only after the Android system asks for your confirmation.

## 5. Sharing, retention, deletion
AV Studios does not collect, sell or share personal data. Data stays on your device until you delete it (remove the account, clear app data or uninstall). Third parties keep data under their own policies. For Microsoft account data see account.microsoft.com/privacy.

## 6. Security
HTTPS is required for all network traffic (cleartext is permitted only to the device-internal loopback address used by the game's skin helper). Tokens are not written to logs. Archive extraction refuses paths that escape the target folder. *Tokens are stored in app-private storage as files; they are not yet encrypted with the Android Keystore* (see `SECURITY_AUDIT.md`).

## 7. Children
The app is not directed at children under 13. Minecraft account rules of Microsoft apply.

## 8. Changes
Updates will be published at this page with a new date.
