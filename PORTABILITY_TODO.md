# Portability status

Current as of 2026-12-20. Use [the portable guide](docs/PORTABLE.md) for packaging,
sign-in, download and diagnostics.

## Verified

- Self-contained Java/Qt/Lunar/Weave package with private home and relative settings.
- Account-free private GitHub releases; Microsoft device sign-in, DPAPI storage,
  saved-sign-in relaunch and sign-out.
- Lunar retains the account when `refreshToken` is omitted; regressions and the
  release account-file scan pass under Windows PowerShell 5.1.
- Local normal and fresh-Minecraft-settings launches, account readiness and
  Bedwars Practice joins passed. Fresh settings used VSync and produced a capped
  60 FPS sample. See [test details](docs/PORTABLE_SMOKE_TEST_20261102.md).
- Alayna's Windows 11 laptop joined Hypixel with the fixed launcher on the same
  home network on 2026-11-02. This is a second-PC result, not a different-network test.
- Windows download cut from 618 MB to 326 MB by leaving out files the game never
  opens (traced 2026-11-03). The slim package joined Bedwars Practice signed in.
  See [the size audit](docs/PACKAGE_SIZE.md). The Mac app followed in 1.0.4
  (archive about 875 MB down to 364 MB; package 1,179 MB down to 558 MB).

- BLACKBOX now joins Hypixel: on 2026-12-20 the 2026-11-11 package played about
  30 minutes of Bed Wars on `mc.hypixel.net` (game log evidence). The earlier
  “Disconnected” results no longer reproduce; the cause was not identified.

## Open

- No benchmarked Hypixel FPS baseline exists yet (the 2026-12-20 session was
  normal play, not a `/atwboost bench` run).
- Validate on a different network.
- Measure the Hypixel FPS baseline on Alayna's PC with the game focused.
- External window-close requests remain ineffective. Quit using Lunar's in-game
  close button. A trace of `Display.isCloseRequested` and `Minecraft.shutdown`
  is a proposed diagnostic, not a completed fix.
- A relocated Java binary may show Windows Firewall's network-access prompt.
  Cancelling it still allowed the local Bedwars Practice test. Do not describe
  the package as universally prompt-free.

For a stationary baseline, use `/atwboost bench 30 10 stationary` in a focused,
unpaused lobby and leave the camera still for 40 seconds. The mod exports CSV
and properties under `data/home/.weave/atw-render-boost/benchmarks`. Record
settings, cap/VSync, resolution and crowd; a capped run is not an uncapped
performance comparison.
