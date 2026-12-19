# Licence obligations — findings (not legal advice)

I could only inspect this repository, its submodules and the bundled authlib-injector jar. I did **not** inspect the bundled OpenJDK binaries or fetch upstream source for them, so no compliance claim is made for those.

## authlib-injector (AGPL-3.0)
- Bundled as `assets/components/authlib-injector/authlib-injector.jar`, version 1.2.8 (from the jar manifest), vendor yushijinhun. The jar carries its own licence texts in `META-INF/licenses/` (AGPL-3.0 text, json-simple, asm, nanohttpd).
- Used as a `-javaagent` inside the game JVM (`GameRunner`), i.e. a separate program started with the game, not linked into the launcher's Java code.
- AGPL-3.0 §13 (network use) applies to *modified* versions; none is known here. Obligations on distributing the jar: pass on the licence and offer the corresponding source for that exact version.
- Open: Spirit should (a) link to the exact upstream release/commit for 1.2.8, (b) not modify it without publishing the changes, (c) have a lawyer confirm that bundling an AGPL agent alongside an LGPL launcher in one APK is an "aggregate" and not a combined work. **LEGAL REVIEW.**

## OpenJDK runtime (GPLv2 + Classpath Exception)
- Shipped in the full flavor from `MojoLauncher/android-openjdk-build-multiarch` (release asset `jre8-pojav.zip`, downloaded at build time, unpacked as assets).
- GPLv2 requires the licence text and a source offer (written offer or link) for the exact binaries. The Classpath Exception covers *running Java programs* on it, not the obligations of the JRE binaries themselves.
- Open: record the exact release tag/commit of the runtime used for each build (the URL is the moving `rolling` tag) and provide that source. **Currently not compliant by documentation alone: no pinned version.** NEEDS ACTION.

## LGPL-3.0 launcher code
- `LICENSE` is the LGPLv3 text. Keep upstream notices (none removed). Source is public (`SOURCE_CODE_AVAILABILITY.md`).
- LGPL-3.0 §4 for a "Combined Work": the user must be able to modify the library and relink/replace it. For an Android APK on Play (signed, App Bundle) this is a known grey area. Spirit's own code is also LGPL, and the source plus build instructions are public, so a user *can* rebuild and sideload; whether Play distribution alone satisfies §4(d) is **LEGAL REVIEW**.
- OpenAL Soft (LGPL) is dynamically linked (`alsoft-android-aar`): replaceable in principle by rebuilding the app; not verified how it is packaged.

## Other items
- `jniLibs` prebuilt libs (`libfreetype`, `libgl4es`, `libunpack200`, `libjnidispatch`, `VkLayer timeline semaphore`): source licences not recorded in the repo except gl4es (MIT). Freetype (FTL/GPLv2), JNA `libjnidispatch` (LGPL-2.1/Apache-2.0) and `libunpack200` (OpenJDK, GPLv2+CE) need to be added to `THIRD_PARTY_LICENSES.md` — added as **Verify** rows below.
- Submodules (`glfw`, `sdl`, `mojoexec`, `NoBlocklist`) were checked out for this audit; their licences are in their own folders (see README list). Not individually reviewed.
- "Spirit helper mods" (`spirit-nametag`, `spirit-fps`) are Spirit's own code and are distributed as jars built from `tools/` sources in this repository.

No statement in this repository claims that Spirit Launcher is "fully license compliant".
