# Connecting to a server

What "Connecting to the server" does in every version, and why it needed our hands.

Cancel and Esc leave "Connecting to the server" at once, whatever the network does. A cancelled attempt is dead: its connection is cut, and nothing it still brings
is shown or joined. After 8 seconds without a sign of life a line says that the server has not answered yet, after 30 the attempt ends with Minecraft's "Timed out".
Every byte from the server starts the clock again. Once the server let us in only Minecraft's own limits count, so queues and resource packs are not touched.

`connect/Attempt` in ATW Rebrand has these rules for all versions. The hooks are `ConnectHook` and `connect/Connecting` on 1.8.9, and `ConnectMixin`,
`ConnectThreadMixin` and `AbortMixin` in `modern/` (from 1.20.1). What they work around:

- 1.8.9: Lunar drops the press on Cancel until the connection is up (`blockDisconnectButton`), because Minecraft would otherwise still join a cancelled server.
  Minecraft asks the account servers on its network thread, and Cancel waited for that thread, which froze the game. The SRV lookup ran on the client thread before
  the screen even came.
- Newer versions: Esc did nothing, and a name lookup that hangs had no limit.
- A name lookup inside Windows cannot be interrupted. The thread of a cancelled attempt ends when Windows answers, without any effect.

After an update of Lunar: when the hook of 1.8.9 does not find its place it logs `Cancelling a connection`.

Test: [scripts/tests/connect](../scripts/tests/connect/README.md) has a made-up server that breaks off in every way, and runs 1.8.9 and the newer versions through
it.
