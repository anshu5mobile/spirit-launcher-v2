# Third-party components and licences

Spirit Launcher (AV Studios) is a fork of **MojoLauncher**, which is itself based on **PojavLauncher**. Spirit Launcher does **not** claim ownership of that code. The repository `LICENSE` file is the GNU LGPL v3 and applies to the covered code.

Status column: **Confirmed** = licence stated in this repository (README or `app_mojo/src/main/assets/licenses`); **Verify** = commonly known licence that is *not* shown in the repository and must be confirmed by a human before release.

| Component | Used for | Licence | Status |
|---|---|---|---|
| MojoLauncher (MojoLauncher project) | Upstream of this fork | LGPL-3.0 | Confirmed (README, LICENSE) |
| PojavLauncher (PojavLauncherTeam) | Upstream of MojoLauncher | LGPL-3.0 | Confirmed (README) |
| Holy GL4ES / gl4es | OpenGL ES renderer | MIT | Confirmed (`licenses/LICENSE-gl4es`) |
| Mesa 3D (+ c11threads) | Zink / Vulkan renderer plugin | MIT | Confirmed (`licenses/LICENSE-mesa*`) |
| mojoexec | Native launcher helper | MIT | Confirmed (`licenses/LICENSE-mojoexec`) |
| bytehook | Native hooking | MIT (per file) | Confirmed file present; read it |
| PFFFT (modified) | Audio | BSD-like | Confirmed (`licenses/LICENSE-pffft`) |
| GLFW fork, SDL fork (MojoSDL) | Windowing/input | zlib | Confirmed (README) |
| LWJGL 2-GLFW, LWJGL 3 | Game bindings (downloaded/used by the game) | BSD-3-Clause | Confirmed (README) |
| OpenJDK (bundled Java runtime, *full* flavor) | Runs Minecraft | GPLv2 + Classpath Exception | Confirmed (README); **source offer required, see SOURCE_CODE_AVAILABILITY.md** |
| OpenAL Soft (alsoft-android-aar) | Audio output | LGPL-2.0+ | Confirmed (README); relinking obligation, see below |
| Oboe | Audio | Apache-2.0 | Confirmed (README) |
| pro-grade | Java sandbox | Apache-2.0 | Confirmed (README) |
| **authlib-injector 1.2.8** (yushijinhun) | ely.by / local skin server javaagent, bundled in `assets/components/authlib-injector` | **AGPL-3.0** | Confirmed (README). **LEGAL REVIEW:** it is shipped as a separate jar loaded as a Java agent in the game process; confirm that this separate-work arrangement meets AGPL/LGPL obligations and that its source is offered |
| Caciocavallo (cacio-*) | AWT support for installers | GPLv2 + Classpath Exception | **Verify** |
| Android Support Libraries / AndroidX | UI | Apache-2.0 | Confirmed (README) |
| Gson 2.8.6, Apache Commons (codec, io, compress, ExagearApacheCommons.jar) | Utilities | Apache-2.0 | Verify (not shown in repo) |
| exp4j (PojavLauncherTeam fork) | Math expressions | Apache-2.0 | Verify |
| XZ for Java | Archives | 0BSD / public domain | Verify |
| HtmlCleaner 2.29 | OptiFine page parsing | BSD-3-Clause | Verify |
| checkerboarddrawable, ExtendedView, android_gamepad_remapper, virtual-joystick-android, portrait-sdp/ssp | UI/controls | Various | **Verify each** |
| shaderc, spvc (AAR) | Shader compilation | Apache-2.0 | Verify |
| FreeType (`libfreetype.so`) | Font rendering for AWT | FreeType License or GPLv2 | **Verify** |
| JNA (`libjnidispatch.so`) | Native access for mods/libs | LGPL-2.1 or Apache-2.0 | **Verify** |
| `libunpack200.so` (OpenJDK) | Pack200 | GPLv2 + Classpath Exception | **Verify** |
| Vulkan timeline semaphore layer | Zink support | Apache-2.0 (Khronos) | **Verify** |
| LTW (MojoLauncher/LTW) | Alternative renderer | See its repository | **Verify** |
| Fabric/Quilt/Forge/NeoForge/OptiFine metadata & installers | Downloaded at user request | Each project's own terms; **OptiFine** terms restrict redistribution (the app only links to / downloads from the official site) | Verify |
| Spirit helper mods (`spirit-nametag`, `spirit-fps`) | Written for Spirit Launcher | Same licence as this repository (LGPL-3.0), copyright AV Studios | Owner decision |

Minecraft itself is **not** part of this app. It is downloaded from Mojang/Microsoft servers on the user's device.

## LGPL notes (human/legal verification required)
- Launcher Java code is LGPL-3.0: keep the licence text, keep upstream notices, mark modified files, and make corresponding source available (see `SOURCE_CODE_AVAILABILITY.md`).
- Dynamically linked LGPL native libraries (e.g. OpenAL Soft) must be replaceable. Whether the APK/AAB packaging permits a user to relink or replace them was **not verified** here.
- Android App Bundle and Play App Signing do not by themselves satisfy LGPL "installation information" duties. Seek legal advice.
