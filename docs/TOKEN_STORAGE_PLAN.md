# Token storage — current state and proposed migration (NOT implemented)

## Current state (verified in source)
- `authenticator/accounts/Accounts.java` reads/writes one JSON file per account in `Tools.DIR_ACCOUNT_NEW` via `JSONUtils.readFromFile(file, Account.class)`.
- `Account` holds the Minecraft/Microsoft/ely.by access and refresh tokens in plain JSON fields.
- Files live in app-private storage (readable only by the app on a non-rooted device). Backup is now disabled (`allowBackup=false`).
- The game process (`:game`) and the launcher process (`:launcher`) both read the account file, which any migration must respect.

## Proposal
1. Add `AccountCipher` using an Android Keystore AES-256-GCM key (alias `spirit_account_key`, `setUserAuthenticationRequired(false)`; `StrongBox` optional). minSdk is 21: Keystore AES-GCM needs API 23. On API 21–22 keep plain JSON (documented limitation) or use RSA key wrapping.
2. New on-disk format: `{"v":2,"iv":"<b64>","ct":"<b64>"}` written next to the old files with the suffix `.v2`; the plain file is kept.
3. Read order: `.v2` if it decrypts, else the plain file. If decrypt fails (key lost after device restore/reset), fall back to the plain file, else ask the user to sign in again.
4. Rollback: while `v2` is a new file next to the old one, rolling back the app (or toggling a hidden preference `spiritEncryptAccounts=false`) simply ignores `.v2`.
5. Only after one full release cycle without problems: delete the plain copy after verifying `.v2` decrypts, behind a preference.
6. The `:game` process must be able to decrypt too (same UID, same Keystore) — verify on device.
7. Tests needed before enabling: unit test of the cipher round trip (Robolectric or instrumented), upgrade from plain to v2, downgrade, corrupted file, key deleted, two-process access, app update while logged in.

Status: **not implemented, account format unchanged**, as requested.
