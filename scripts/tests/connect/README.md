# Connections that break off

A made-up server and a runner for "Connecting to the server" in 1.8.9 and the newer versions. What should happen is in [docs/CONNECTING.md](../../../docs/CONNECTING.md). Everything stays on this computer.

1. `python scripts/tests/connect/server.py --log server.log` listens on 127.0.0.1; its first lines name the ways and ports.
2. Build `SlowNames.java` as a Java agent (`Premain-Class: SlowNames`, `Can-Retransform-Classes: true`, ASM 9 on the class path). It lets name
   lookups and the account check hang on demand and sends SRV questions to the server above.
3. Put the driver into a **test package**, never into one somebody plays with: for 1.8.9 the jar of `gradlew driverJar` in
   `weave-mods/atw-rebrand`, into `.weave/mods`; for the newer versions build the mod with `modern/build.py --test` ([the driver](../../../modern/README.md#test-it)).
4. Start the game with these arguments and an empty server list. The hosts file keeps every other name off the network; it needs
   `127.0.0.1 localhost`, `127.0.0.1 made.slowsrv.test` and the file servers the game starts from.
   `-javaagent:slownames.jar=asm=asm-9.x.jar,dns=25653 -Djdk.net.hosts.file=HOSTS -Datw.selftest=STEPS.txt`
5. `python scripts/tests/connect/cases.py --log GAME.log --steps STEPS.txt`, for attempts that are cancelled, and once more with `--ends` for those that end by themselves.

`lan PORT` (1.8.9: `lan`, the port is in the log) opens the world of one test game to a second one, without accounts; `connect 127.0.0.1:PORT` joins it.

Space on the launcher's loading screen (1.8.9): ports 25611 to 25617 are worlds and what can go wrong on the way into one. Start `atw-launch --offline` of a
build with `-DATW_TESTS=ON` and `ATW_TEST_ONLINE=1`, with `-Datw.join.test=127.0.0.1:25611` among the Java arguments, and press Space.

A server that wants to send the player on (1.8.9): `connect 127.0.0.1:25618`, the question comes after some seconds. The server log says `sent on: refused` or `accepted`, then a visit at 25611.

Without an account Lunar shows its sign-in page in the place of the server list, so the tests put a stand-in behind the connecting screen.
