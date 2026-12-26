# Sign-in and accounts

How ATW signs in to Microsoft, where it keeps the accounts, and what the game gets of them. The code is in `src/auth`. What the player sees at the first start is in
[ONBOARDING.md](ONBOARDING.md#sign-in).

Never print, log or commit a token, a password or an account file, also not in a test.

## The way to a Minecraft token

`MsaAuth` asks Microsoft for a device code, the player confirms it in the browser, and Xbox Live, XSTS and Minecraft's services follow. Microsoft's refresh token lasts about 90 days after its last
use, Minecraft's token about a day. Before each start a token with less than 10 minutes left is renewed.

The client ID is Microsoft's own for Minecraft on the Nintendo Switch, because its device codes on login.live.com need no approval of an app. `msaClientId` in `config/settings.json` replaces it. One with
the form of a GUID goes to the Azure addresses instead.

## Where accounts are kept

`AccountStore` owns all of it. The current account is `config/account.dat`, each other one `config/accounts/<localId>/account.dat`; choosing one swaps the files. Every file has that name because the
release checks and `.gitignore` look for it.

| `version` in the file | Sealed by |
| --- | --- |
| 1 | the system: DPAPI on Windows, the login Keychain on the Mac, the desktop's keyring or a key file on Linux (`keyring.*`) |
| 2 | a master password (PBKDF2 and HMAC-SHA256, built from Qt alone, so that all systems read it) |

- An account keeps its protection when its session is renewed. Only `AccountStore::changePassword` changes it.
- **Nobody who did not choose a master password is asked to make one up or, when signing in, to type one.** `"chosen": true` in a version 2 file says that the player wanted it (`choseMasterPassword`). Files
  without it come from builds before December 23, 2026, which demanded a password of everybody, from players who chose one before v16, or from `--headless-sign-in`. "Sign in" asks for the password of a file only when
  it was chosen. One that is known, typed or remembered, goes on to the new sign-in; otherwise the system seals the new one.
- To open such an old file its password is still needed. "Sign in instead" beside that question, or the switch in the Game tab once it is open, ends it for good. The same words are used on the first-start sign-in page.
- When the system cannot seal a new sign-in, the page says so, and "Try again" saves it without another trip to Microsoft.
- `config/unlock.dat` has the remembered master password, sealed by the system, one for all accounts. Where it cannot be kept, the player is told once and types it at each start; it is no error.
- `AccountStore::renew` saves a renewed session where the account is now. It never brings back an account or a password that was changed or removed meanwhile.
- `config/account.lock` exists while one of the two programs replaces a file.
- A secret store that does not answer (`LoadStatus::Unavailable`) is not a broken sign-in: the file stays.

## What the game gets

Both Lunars read an `accounts.json`: `data/home/.lunarclient/settings/game` for 1.8.9, `data/lunar/settings/game` for the others. `AccountStore::writeLunarAccount` writes both, with Minecraft's token
only. They differ in one key:

- **1.8.9: no `refreshToken` key at all.** At startup this Lunar renews every account whose refresh token is not null, with its own client ID. With an empty text that fails, and Lunar wipes the token
  and drops the account ("Going to invalidate this account"). `scripts/tests/test_lunar_account_contract.ps1` checks this against the bundled `lunar.jar`.
- **Newer versions: an empty `refreshToken`.** Without the key they take the account for signed out.

A switch made in the game is taken over when the launcher or `atw-launch` starts next (`AccountStore::followGame`). While the game starts, `OtherSessions` renews the other accounts, so that switching works
there. It only writes to `accounts.json` in the first 8 seconds: Lunar reads the file after about ten, and from then on it is Lunar's.

Lunar's service for cosmetics answers `403 Forbidden` to this launcher. That changes no token and no server minds it.

## Who opens the sign-in, and who asks for the password

- The launcher's window has one `AccountSession`, which belongs to the account plate. The setup, the skin page, the Game tab and LAUNCH all use it and listen to `changed()`, so the password is typed
  once and everybody who waited goes on. It tries what was typed since the window opened, then the remembered password, renews an old token without a window, and asks nobody.
- In the window only `AccountPlate::unlock()` opens the dialog that asks for the password.
- `AccountWork` does the errand: open, renew, change the protection. On the Mac the Keychain answers `atw-launch` alone, so there the window runs `atw-launch --account-work` for each errand. One line of
  JSON goes in and one or two come out, through pipes.
- LAUNCH hands a typed password on through `PasswordPipe`: the command line only names a pipe, which is open for this user, answers once, and only the process LAUNCH has started. `atw-launch` tries that
  password, then the remembered one, and asks by itself (`AccountGate`) when it was started without the window or neither fits.
- The skin page's Java helper gets its token through standard input, never on a command line.

## The Mac's Keychain

- An entry is read without a question only by the program that made it. macOS knows a program without a certificate by its very bytes, so each build of ATW is another one, and so is another file at the same place.
- **So the key belongs to `atw-keychain`**, a tiny program in `atw-launch.app/Contents/Helpers`, which is the same file in every build. `src/mac/keychain` has its text and the finished file; the build copies that and never
  makes a new one, and `relocate_mac_qt.py` stops when a package has another. After an update, or in a copy of the folder on the same Mac, the sign-in opens as before.
- The entry holds 32 random bytes, one for all packages of this user. `account.dat` and `unlock.dat` are sealed with them (`sealWithKey`), so without the Keychain a copy or a backup opens nothing.
- **Any program of the same user can start the helper and gets the key.** That is as with DPAPI on Windows, and no more is promised: macOS cannot tell our builds from others without a certificate from Apple.
- **It never lets macOS open a window**, which would want the Mac's own password and look like a master password of ours. A locked Keychain is `Unavailable`: nothing is lost, and trying again helps.
- Do not build it again for a small reason: everybody on the Mac would have to sign in once more. The entry's name has the hash of the file in it, so a new one makes a new entry and is not stopped by the old.
- Sign-ins from before v16 lay in entries of their own (`keychain-v1`, `keychain-v2`), which only the build that made them could read. They count as sealed elsewhere (`Unreadable`), so the player signs in once more, and
  they stay in the Keychain because we cannot remove them.
- Over SSH the login Keychain is locked. Test the sign-in in the desktop session; [MAC_BUILD.md](MAC_BUILD.md#tests) shows how to start something there from SSH.

## Options of atw-launch

| Option | What it does |
| --- | --- |
| `--sign-in`, `--sign-out`, `--master-password` | Manages the accounts without starting the game |
| `--headless-sign-in FILE` | Prints the device code instead of opening a window, and saves under the master password in FILE. For SSH |
| `--import-account FILE` | Takes over one account from a JSON file with `clientId`, `uuid` and `refreshToken`. FILE is deleted as soon as it is read, also when the import then fails. Outside Windows it must have mode 0600 |
| `--online-readiness` | Checks without the game everything a server join needs, and prints no secret. Ends with 0 when ready, 1 when something failed, 3 when only the token is old, which the next start renews. A sign-in with a master password needs `ATW_MASTER_PASSWORD` in the environment |
| `--auth-selftest` | Checks Microsoft's addresses without signing in |
| `--account-store-selftest` | Checks the account store with made-up accounts |

`--account-work`, `--password-from`, `--sign-in-anew` and `--from-game` are for the launcher and the game.

## Tests

- `accounts_test` in a build with `-DATW_TESTS=ON`: `AccountSession`, the dialogs, the pipe, and two programs at once. `ATW_SIGNIN_TEST=http://127.0.0.1:PORT` puts a made-up Microsoft in place of the
  real one, `ATW_ACCOUNT_HELPER` tries the Mac's way on the other systems.
- `--account-store-selftest` only in an empty copy of the package: it makes accounts and signs out again. Where account files exist it refuses and ends with 2. On Linux give it a message bus of its own
  (`dbus-run-session`), on the Mac `ATW_KEYCHAIN_SERVICE`, or it writes beside the player's own keys.
- After a change to `accounts.json` or to 1.8.9's Lunar, run the contract test with Windows PowerShell 5.1:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/tests/test_lunar_account_contract.ps1
```
