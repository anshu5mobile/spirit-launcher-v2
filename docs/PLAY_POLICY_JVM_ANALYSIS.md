# Google Play "Device and Network Abuse" vs. running Java and downloaded JARs

Researched 2026-12-19 from Google Play Console Help (page "Device and Network Abuse", `support.google.com/googleplay/android-developer/answer/16559646`, retrieved copy dated 2026-12-17). This is a reading of public text, **not legal or Google advice**, and Google's reviewers decide.

## Exact wording (short quotes)
- "may not modify, replace, or update itself using any method other than Google Play's update mechanism."
- "an app may not download executable code (such as dex, JAR, .so files) from a source other than Google Play."
- "This restriction does not apply to code that runs in a virtual machine or an interpreter" — the full sentence in the policy continues with "where either provides indirect access to Android APIs (such as JavaScript in a webview or browser)".
- "interpreted languages (JavaScript, Python, Lua, etc.) loaded at run time (for example, not packaged with the app)" must not "allow potential violations of Google Play policies."
- Examples list: "Apps that install other apps on a device without the user's prior consent."
- "We don't allow code that introduces or exploits security vulnerabilities."

## How Spirit Launcher maps onto it
| Behaviour (verified in source) | Policy angle | Assessment |
|---|---|---|
| Bundled JRE (OpenJDK) in the *full* flavor, shipped inside the app (`assets/components/jre`, fetched at build time) and unpacked at first run | Packaged with the app, not downloaded later | Lower risk. Native `.so` files inside the archive are unpacked and executed, which Google could still scrutinise |
| **Java 17/21 runtimes** (`NewJREUtil`, `MultiRTUtils`): downloaded automatically from `https://mojolauncher.github.io/jre-download/` (a site run by the MojoLauncher project) as `universal.tar.xz` + `bin-<arch>.tar.xz`, re-checked about every 3 days, installed without a separate user action when a game version needs them | Downloads a VM **and its native binaries** after install, from a non-Play source, and refreshes them on its own | **Highest risk in this project.** The VM exception is about code that *runs in* a VM, not the VM's own native executables/`.so` files. Integrity is checked: each archive is verified against an RSA signature using the public certificate in `assets/cert.pem`, which belongs to the upstream project, so Spirit cannot sign its own runtimes and depends on upstream's key and server (not run-tested here) |
| Bundled Java 8 runtime in the `full` flavor | Shipped inside the app | Packaged with the app (lower risk) |
| Minecraft client/libraries JARs downloaded from Mojang (`MoJsonDownloader`) | JARs downloaded from a non-Play source, but they are **bytecode run by the JVM** | Plausibly inside the "virtual machine" exception, which is about code that runs in a VM. The exception speaks of "indirect access to Android APIs"; the game JVM reaches Android only via the launcher's JNI/GLFW layer, which supports this reading. Not guaranteed |
| Mod/loader JARs (Fabric, Forge installers, Modrinth/CurseForge mods) installed on user request | Same as above, plus *user-initiated* | Same reading. Mitigations: explicit user action, hashes where published, no silent updates |
| Native libs downloaded as plugins (Zink/ANGLE/Mesa plugin apps via `LibraryPlugin`) | Separate apps, installed by the user from elsewhere | Not downloaded by Spirit itself; Spirit only loads them if installed. Keep it that way |
| FFmpeg plugin APK downloaded from GitHub and handed to the Android installer (`PluginInstaller`) | Downloading/installing an APK outside Play; restricted permission `REQUEST_INSTALL_PACKAGES` | Removed in the `spiritPlay` build (link only). Other builds keep it |
| Self-update | None found (no update mechanism in the source) | Good — keep it that way |
| `DexClassLoader`/`PathClassLoader`/`System.load` of downloaded code | Grep found none; `System.loadLibrary` is only used for the packaged `mojort`/`mojoawt`. The downloaded runtime is run as a separate process through the launcher, not loaded into the app | Does not remove the runtime-download concern above |

## Conclusion
Neither "all JVM execution is prohibited" nor "all of it is permitted" is supportable from the text. The best-supported position is:
1. Java bytecode that runs *in* the JVM (Minecraft, mods) fits the VM/interpreter exception, with the caveat about "indirect access to Android APIs".
2. Downloading **native libraries or a runtime** after install is the weakest point, and the app does it automatically for Java 17/21 (needed by modern Minecraft). Options: ship all needed runtimes inside the app bundle (large; use Play Asset Delivery), or ask Google for a written opinion. Until decided this is a **release blocker**.
3. Upstream MojoLauncher has been on Play with a similar architecture, but that is precedent, not a guarantee for a new publisher.

## Remaining uncertainty / actions for a human
- Decide whether the Play build should be `full` only (bundled runtime) and disable runtime downloads in the UI for `spiritPlay`. **Not done here** (it changes functionality; needs your approval).
- Describe the downloads clearly in the store listing and the review "App content" notes. Consider asking Play Developer Support for a pre-review opinion.
- Re-check the policy text before each release; this page changes.
