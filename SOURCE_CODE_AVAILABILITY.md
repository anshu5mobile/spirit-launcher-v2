# Source code availability

- Launcher source (branch `spirit-ui`): https://github.com/anshu5mobile/spirit-launcher-v2
- Every released build should be tagged in that repository so the source for that exact version is retrievable. Add the tag name to the Play release notes.
- Native components come from git submodules (`glfw`, `mojoexec`, `sdl`, `NoBlocklist`) pointing at the MojoLauncher organisation. They are not checked out in every clone; run `git submodule update --init`. If upstream deletes them, mirror them into AV Studios repositories.
- The bundled Java runtime (OpenJDK build `MojoLauncher/android-openjdk-build-multiarch`) and authlib-injector are GPL/AGPL-family works. A written offer or link to their exact corresponding source is required: https://github.com/MojoLauncher/android-openjdk-build-multiarch and https://github.com/yushijinhun/authlib-injector (**legal review: confirm the versions match what is shipped**).
- Building: see `README.md`. Build secrets (CurseForge key, signing keys) are not in the repository.
- Relinking materials for LGPL native libraries: **not determined**, needs human/legal verification.
