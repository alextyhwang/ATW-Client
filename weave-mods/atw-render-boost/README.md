# ATW Render Boost

Minecraft **1.8.9 only**, Weave Gradle/API **1.4.1**, Java 17 build toolchain,
Java 8 class files. An opt-in frame error-poll policy, a bounded experimental
default-font geometry cache, a guarded terrain VAO cache, a bounded name parse
cache and a local frame benchmark. Moving Bedwars Practice comparisons at
windowed 2560×1421 observed **12.6% higher average FPS with the name parse cache**;
see [measurements and limits](../../docs/archive/NAME_PARSE_PERFORMANCE.md).
**Double FPS has not been demonstrated.** The integrated jar reached a live local world;
the captured Lunar font path is incompatible with this per-glyph cache.

## Menu page

The client menu (Right Shift, then Mods) has a Render Boost page. It switches the
name parse cache and, under Tests, the five session-only requests that also have
commands. Nothing on it is saved, as with the commands. Benchmark, probe and
per-cache clear commands stay commands only. See
[MODULE_SETTINGS.md](../MODULE_SETTINGS.md).

## Exact behavior

### Active chunks in crowded worlds

`ActiveChunkHook` recognizes the 1.8.9 nested chunk insertion loops inside
`World.setActivePlayerChunksAndCheckLight`. Once a player has contributed
the full square around a chunk, the same center and radius add nothing to
the set. The client skips those duplicate loops. For a different center with
a radius of 1–64, it also skips allocating and inserting coordinates inside
the largest intersection with one previously completed square. The first insertion order,
player list, visible distance, random light check and server behavior remain
unchanged. Each invocation tracks up to 64 distinct centers. Additional
uncached centers run the original loops. A changed radius resets the cache.
Use `-Datw.renderboost.uniqueChunks=false` to leave the method unchanged.

### Windows Lunar Vulkan

The standard Windows launcher selects Zink optimizations through the
bundled Java process environment. Set a switch
to `0` to disable that feature for a diagnostic launch or `1` to force it
on for comparison. Restart after changing switches.

- `ATW_PACKED_PARTICLES` writes the four ordinary EntityFX billboard
  vertices directly into Minecraft's existing particle batch. The original
  camera math, lighting, texture coordinates and colors still apply.
  The hook requires a recognized instruction
  sequence, an unshifted 28-byte format and compatible buffer state.
  Unknown formats and specialized paths keep Minecraft's writer.
- `ATW_QUAD_PARTICLES` defaults on under Zink with packed particles.
  It packs four corners into one buffer and combines vertex accounting
  only when the shader-off path has no callbacks and the int view has
  enough room to avoid growth. The fourth completion runs the original
  cursor reset. Changed bytecode or insufficient capacity keeps all four
  completions. Look for `Grouped particle quads active` or set
  `ATW_QUAD_PARTICLES=0` to restore `Packed particle vertices active`.
- `ATW_FAST_PARTICLES=1` opts into an experimental variant of the packed
  writer. It takes precedence over grouped quads and requires
  `ATW_PACKED_PARTICLES` to be active. For standard
  billboards with identical color fields and light locals on all corners,
  it packs color and light once per quad and writes each vertex with four
  buffer stores. Each vertex still calls `endVertex`. The Lunar cancellation
  event and the particle's own brightness calculation stay in place.
  Check for `Fast particle vertices active` to confirm the variant ran.
- `ATW_FAST_TEXTURE_READ` converts standard sRGB image strips directly
  into Minecraft's ARGB staging array. It supports integer RGB/ARGB and
  byte BGR/ABGR images. Unsupported layouts, premultiplied alpha, custom
  image classes and nonstandard region requests use `getRGB`. Upload
  order and texture lifetime are unchanged. Check for `Fast texture read active`.
  On with every graphics driver, since it is only work of the processor; `0` switches it off.

### Particle light reuse

Zink enables this independently of the vertex writer. Use
`ATW_PARTICLE_LIGHT=0` to disable it, or `1` to opt in on other drivers.
Look for `Particle light reuse active` on the first hit.
During one particle pass the render thread can reuse a combined light value
for the same block in the same client world. Each particle still computes
its own brightness and checks whether the block is loaded. Nonzero minimum
light, nested passes and other worlds fall back to the game. Leaving the
pass, including on exceptions, invalidates the samples.

For correctness checks in the disposable lab only, also set
`ATW_LAB_CHECK_LIGHT=1` and `ATW_LAB_DISPOSABLE=1`. This returns the
original value on every hit, logs the first disagreement and reports a
summary after 100,000 hits. Never use that run for timing. Custom light
changes during a particle pass could invalidate cached results.

### Live multiplayer frame timing

Set `ATW_LOBBY_TIMING=1` in the launcher process environment for a diagnostic
session. It is off by default. The renderer log gets a line beginning with
`[ATW Lobby]` for each ten seconds of focused multiplayer play without menus.
An interruption, world change, resize or chunk distance change starts a fresh
window. The sample buffer holds 65,536 intervals and flushes early if full.
The benchmark worker formats results off the render thread. If the previous
report is still pending, the next report is dropped.

FPS uses total elapsed time. Percentiles and maximum are in milliseconds.
`over360`, `over240`, `over237`, `over120`, `over60` and `over40` count frame intervals longer
than the respective budgets, including any stalls. These are client loop
intervals. They cannot measure displayed frames or input latency. The player
range counts the local world's player entities, including self and any NPCs
represented as players. `drawsPerFrame` counts Weave pre-render events for
remote player entities per completed frame. These events measure render
submissions, including any later cancelled or occluded, rather than unique
players or GPU draw calls. This listener is registered only during timing.
The diagnostic does not log names, chat, server
addresses or coordinates. Keep the full game logs private.

### Mac source integration status

The Mac copy retains Lunar/Weave 1.4.1, Minecraft 1.8.9, Java 17 and the complete
OpenGL drawing path. Name parsing remains requested ON; all other experimental
requests retain their OFF defaults. Exact bytecode profiles and runtime guards
are unchanged. Mac admission, visuals and performance are not qualified.

Source-only changes avoid temporary field-token substrings on name-parse
admission and the reverse-encoding tuple hash's varargs array. Name-parse storage
weights use wide arithmetic before narrowing, and eviction avoids addition
overflow. Original getters, decoded fields, exact equality, fresh results and
cache limits remain. No JNI or Metal rendering implementation is included.
See the [whole-frame ownership map and blockers](../../docs/archive/MAC_RENDER_INTEGRATION.md).
No build, test, installation, launch or runtime jar refresh was performed for
these changes.

### Strict flat show-entity SNBT parse cache (independent, enabled by default)

`/atwboost names on|off|status|clear` controls the bounded parse cache for the
current session. Normal startup requests this measured optimization; actual
activation still requires all exact hooks and runtime guards below.
`-Datwboost.names=false` forces it OFF on startup. Invalid values or an unavailable
property read also start OFF. Commands do not persist the startup preference.
The measured benefit is local to the tested multiplayer route; exhaustive visual
parity and Hypixel performance remain unproved. Every current entity/getter,
component/style path and plain serialization still runs. At one exact captured
show-entity converter callsite, OFF and misses execute the original `Codec.decode`
instruction and return its original compound through its original cast/local store.
Hits build a fresh native compound and fresh string tags from immutable strings
read from an earlier successful original decode. Original type/key validation,
UUID parsing, fresh text/ShowEntity construction, warnings and handlers still run.
No entity, component/style, mutable NBT/tag, key, UUID or ShowEntity result is shared.

Keys use exact equality of the already-produced complete SNBT String. Admission
accepts only a complete flat compound containing unique `name` and `id` and optional
`type`, with native unquoted field names and quoted string values.
Backslashes, control characters, nested/list/numeric/unquoted values, duplicate or
unknown keys, incomplete/trailing input bypass caching and retain the original
parser, including its warnings/errors. Lexical validation occurs only on misses;
decoded fields come from the successful original compound, never a new decoder.
Storage is limited to 256 entries, 4096 characters per key and 524288 total retained
UTF-16 key/field characters; eviction is LRU. OFF/clear, world/render-thread changes,
reload and evidence changes invalidate entries. Helper failure latches fallback.

Ten exact captured classes, 123 method bodies, field layout/constants and sixteen
Mixin provenance entries independently gate this candidate. Detached comparison
proves Weave temporary conflict names without changing running names/operands.
The original retransformation layout and ten explicitly observed startup member
orders are separate exact profiles; arbitrary sorting or order is not admitted.
Startup differs only in method declaration order and the PUBLIC bit on exactly
three `<clinit>()V` declarations (NBTBase, JsonToNBT and JsonToNBT$Primitive).
Only after the full startup order/access/field profile matches, detached copies of
those three initializers remove that ignored PUBLIC bit before checking the
unchanged executable hashes. Every instruction/operand/handler remains exact;
mixed unobserved order/access combinations and other access changes reject.
Accepted definitions receive a synthetic constant proof field so runtime checks
bind evidence to the actual loaded classes and common loader. The passed codec
must equal the converter's captured private static final singleton field, have
the captured `Codec$1` class and share that loader; arbitrary codecs bypass/clear.
Unknown class/body/metadata retains original execution. Loader callbacks publish
immutable proof state and queue invalidation; only the render thread touches the
cache. Epoch validation spans eligibility and fresh-object return. Marker checks
read declaration metadata only and do not initialize parser classes before the
original decode. A later redefinition/repeated hook containing the proof marker
or wrapper fails closed, clears admission and retains original codec execution;
it is not dynamically rebased. No parser replacement occurs.

Benchmark summaries export `namesRequested`, `namesHooksInstalled`, `namesActive`,
`namesFailed`, `namesCacheActive`, current entries/characters and measured-window
`nameParseHits`, `nameParseMisses`, admission/unsupported/oversize/eviction/failure/
guard/invalidation deltas. Active requires actual hits in that measurement window.
Names-ON sampling requires the exact loaded singleton guard to be active; changes
or failures abort with no export. Compare moving OFF → ON → ON → OFF with probe,
terrain and frame/glyph optimizations OFF, unchanged scene/quality and features.
The parent must establish startup admission, native activation, visual/exception
parity and repeatable multiplayer benefit before making any gain claim.

`-PnameCodecCaptureTests=required` reads twelve designated private inputs in place,
including the captured Codec interface factory. Public mode explicitly excludes
these tests with `-PnameCodecCaptureTests=public`; captured bytes are never archived.
`-PnameCodecStartupTests=required` additionally reads ten actual startup metadata
reports in place and reconstructs their exact order/access from captured bodies,
including the three PUBLIC-only hash predictions. Without that explicit mode,
startup replay proof is excluded. Reports contain no class bytes.
Actual captured converter execution uses controlled dependency stubs, and captured
native compound/string constructor/getter bodies test fresh ownership. Public
tests execute the production runtime singleton/lifecycle/evidence/failure/benchmark
paths plus strict grammar/equality/bounds. These are offline proofs, not live FPS
or complete game visual proofs.

### Immutable reverse show-entity encoding cache (independent, default OFF)

`/atwboost encoding on|off|status|clear` controls this session-only experiment.
It caches only the original successful `Codec.encode` String at the exact
`serializeShowEntity` callsite. The original fresh compound/map/tags, id/type
getters, UUID conversion, both name reads, plain serializer, NBT writes and final
fresh `Component.text` construction still run. Misses and unsupported invocations
execute the unchanged original encode instruction. Entries commit only immediately
before normal return, after final component construction succeeds. No returned
component, native object, callback, entity, key or UUID enters storage.
Accepted hits create a fresh String wrapper before rechecking the epoch and
counting a skipped encode. The cached String remains internal; fresh components
expose fresh content String references on misses and consecutive hits. Wrapper
allocation failure or an invalid epoch retains original encoding. This does not
promise equal allocation, GC or resource-exhaustion behavior.

The immutable key is `(idString, typeString, namePresent, nameString)` from the
already-evaluated original setter operands. Absence and empty name differ. Exact
String equality handles delimiter/hash collisions; original escaping/order is
retained without a replacement formatter. The LRU caps at 256 entries, 4096 input
UTF-16 characters, 8192 output characters and 524288 combined retained characters.
Toggle/clear, world/render-thread change, reload and proof changes invalidate it.
Helper failure or singleton/loader guard rejection latches fallback until restart.
Encoding helper catches propagate the same `ThreadDeath` and every
`VirtualMachineError` except deliberately recoverable `OutOfMemoryError`.
Recoverable recording failure preserves the original return; fatal commit errors
propagate after construction. The existing parse-cache policy remains unchanged.

`NameEncodingHook` follows unchanged `NameParseHook`. Two separately generated
exact post-name converter profiles admit captured/conflict and observed startup
member ordering; detached provenance checks and all complete executable hashes
remain mandatory. The other nine dependencies reuse the original name gate on
copies with only its exact marker removed. Per-definition unique encoding marker
names bind the actual loaded definitions to the immutable admission snapshot;
metadata checks do not initialize parser classes. The codec must be the actual
private static-final converter singleton. All ten definitions share its loader.
Guava resolves through that loader but independently proves its own defining
loader/unique marker. Repeated transformations/redefinitions reject admission.

**Exact startup factory profile approved offline and subsequently bound live:**
`name-encoding-factory-live.properties` has `captureKind=actual-loaded-exact-startup`
and `parentApproved=true`. It joins PID 8044's actual-loaded header, ordered fields
and all 97 method fingerprints with ONLY PID 20072's exact startup method order,
reproduced by pinned packaged Guava and corroborated by the complete hook report.
The two full ordered shapes and their digests remain pinned; only startup shape
`7108c017...` is admitted. The historical loaded order is provenance only.
Its four-instruction factory returns a fresh HashMap and never reflects method
declaration order. No generic sorting or arbitrary permutation is accepted.
Private regressions approve this exact startup layout and reject changed bodies,
fields, access, arbitrary reorders and metadata flag promotion. Unique loaded
markers, actual caller resolution and encoding hits subsequently passed live qualification
(see [the pilot](../../docs/archive/NAME_ENCODING_PILOT.md)).
The admitted factory must still be exactly `new HashMap()` with no callbacks.
An exact disk match or hook-input diagnostic cannot authorize it. If Weave never
observes this parent-loaded class, this implementation stays unavailable; a
separately reviewed loaded-definition mechanism is needed. Never flip the two
metadata flags to bypass that gap.

Optional `-Datwboost.nameEncodingEvidenceOutput=<absolute private directory>`
writes CREATE_NEW hash-only converter/Maps hook-input reports exactly under the
pre-existing Performance `upgrade-work/environment-20261005/name-encoding/hookstage`.
It publishes no class bytes, constants or private text; its reports explicitly
say `captureKind=hook-input-only`, `parentApproved=false` and never grant admission.

Benchmark metadata records request/admission/factory/active state, retained bounds
and measured-window hit/miss/admission/oversize/eviction/collision/failure/guard/
invalidation/fallback deltas. `encodingEncodeCallsSkipped` counts accepted hits,
not saved time or bytes. Encoding-ON sampling requires active exact admission;
mode/lifecycle/proof/failure changes abort, and zero measured-window hits prevents
export. Names remain independently requested ON by default; glyph/error/terrain
experiments remain OFF. No new gain or live visual acceptance is claimed.

Public executable differential and isolated production-runtime tests cover callback
order, warnings, exceptions, collisions, bounds, lifecycles and guards. Injected
executable tests also call the production runtime directly, checking public
`content()` reference freshness, unchanged termination/fatal error identity,
wrapper allocation fallback and post-allocation epoch invalidation. Private
codec/startup modes also execute the actual reverse method with controlled
callbacks, captured NBT stringifiers, exact post-name composition and relocated
ASM admission. `-PencodingEvidenceOutput=<absolute module resource path>` is an
explicit offline test-generator option for the two composed converter profiles.
`-PencodingFactoryEvidenceOutput=<absolute module factory resource path>` explicitly
generates the parent-approved exact startup join after all pinned private checks;
it does not qualify actual loaded identity on the next restart. See
[implementation and parent handoff](../../docs/archive/NAME_ENCODING_IMPLEMENTATION.md).

### Bounded living-name diagnostic (default OFF)

An opt-in startup mismatch diagnostic for the parse gate is available with
`-Datwboost.nameParseEvidenceOutput=<absolute private directory>` pointing exactly
to the pre-existing Performance `upgrade-work/environment-20261005/name-parse-cache/hookstage`.
It writes one CREATE_NEW `.mismatch.properties` per exact gate target before
mutation. Reports contain ordered member metadata, field signatures, hashed
ConstantValues and exact body hash mismatches; no ClassNode/class bytes, text/NBT
payloads, getters, class resolution, frame computation or GL calls. This diagnostic
does not alter admission/evidence. Remove the property after the parent startup
investigation; startup failure is not cache activation or an FPS result.

`/atwboost probe10 counters` starts a ten-second counter control.
`/atwboost probe10 timing` starts the same counters plus inclusive wall/thread-CPU
durations on frame indices 0, 32, 64, ... . `/atwboost probe10 status` reports state;
`/atwboost probe10 stop` stops early. These commands are local CommandBus commands.
There is no persistent switch, automatic startup collection, cache, replay, name
suppression, getter replacement, or production optimization in this probe.
An active benchmark/export prevents starting a probe; an active probe prevents a
benchmark. Finish collection/export before benchmarking with the probe OFF.

The optional hook independently admits twelve exact method bodies/descriptors in
seven classes using method-only executable fingerprints from eleven private actual
2026-10-05 retransformation inputs. Fingerprints inspect the provided ClassNode
directly and use the existing relocatable ASM operand tags. They do not serialize
the node or compare a post-Weave whole-class shape. Existing ATWHooks in other
methods neither block nor authorize these diagnostics. Missing/unknown methods
explicitly report UNAVAILABLE and execute their originals. No optimization gate,
terrain evidence resource, or fixture is relaxed or updated.

All original instruction nodes, methods, access flags, return objects/values and
exception-handler priority remain. A finally wrapper rethrows the same original
Throwable. Normal rendering, visibility decisions, GL calls, Lunar/Weave events,
and Overlay's one full normal player render remain in their original paths.
The inactive entry reads one OFF branch and skips collector entry; return/finally
cleanup skips the collector for token zero. The wrapper itself still has a small
fixed inactive cost, which needs comparison against the prior jar.

Only the outermost `RendererLivingEntity.renderName(Entity/EntityLivingBase,DDD)`
counts as a name invocation. Its overload forwarding shares a depth counter,
entity bucket and frame mask. Nested actual calls count separately for
display-component construction, Entity/EntityPlayer display-name getters,
Entity hover getter, Adventure-component font width, Minecraft-to-Adventure
component/style bridges, living-label, sneaking-label, and draw-label subpasses.
Calls outside that outer name invocation contribute nothing. Buckets follow the
runtime class hierarchy: EntityPlayer (including player-shaped NPCs), armor stand,
and other living. There are no network/player-identity checks or extra entity
getters. Subclass overrides not among these captured method owners are outside
getter coverage; zero calls do not prove zero work. Direct show-entity encode/decode
implementations and a complete world-render phase are unavailable in these inputs;
their original calls run, with cost included in supported enclosing scopes.

Storage is fixed: three buckets, ten metrics, a 64-entry scope stack, fixed timing
scratch, and bounded coverage metadata. Overflow skips deeper scopes and increments
a counter; cleanup restores the outer stack. Nothing retains entity/component
objects, names, UUIDs, text/NBT, semantic keys, or produced values. Safe redundancy
is unresolved, so this probe makes no reuse/cache eligibility claim.

Every active scope entry/exit shares a monotonic deadline check in **both** modes.
The counter control has no scope-duration or CPU reads; these common deadline
reads are part of its overhead. Timing uses ThreadMXBean only if current-thread
CPU timing is already supported and enabled; it never enables that VM facility.
Unavailable/failed CPU readings retain wall timing and export explicit source and
valid CPU sample counts. All nested durations are **inclusive and overlapping**;
never sum construction, getters, hover, width and label times into a frame budget.
Timing is committed only for completed sampled frames; the final incomplete frame
and in-flight scopes are marked abandoned and their durations discarded. Counts
cover admitted entries in all frames, including the final partial frame.

The ten-second deadline automatically stops collection at the next frame/scope
boundary (or status call). A paused/stalled render thread has no new samples or
background timer; a late returning invocation is discarded before more collection.
Elapsed time can exceed ten seconds by that boundary delay. Export is deferred
until OFF and uses the existing export executor, with no disk writes during
collection. One properties file goes to
`<Java user.home>/.weave/atw-render-boost/name-probes/` (package-private data/home).
It contains counts, completed sampled durations, frame interval/work aggregates,
coverage, overflow/abandonment and CPU availability; no captured bytes or payloads.

For attribution, use completed sampled outer-name CPU/wall totals across the three
buckets and compare with the completed sampled frame totals, qualifying CPU sample
coverage. Nested metrics explain portions of outer-name cost; they are not additive.
Raw sampled durations are unscaled; multiplying by 32 is an estimate, not measured
all-frame time. Compare same-scene counter versus timing frame-interval throughput
(`frameIntervals * 1e9 / frameIntervalWallNs`) and mean frame-work wall time to
estimate added timing overhead. Also compare the new jar OFF with the prior jar
using the existing benchmark. Crowd, camera, scene and elapsed order remain manual
controls; neither a lobby class mix nor these timings establishes an FPS gain.

The private inputs are retransformation-stage evidence, already containing existing
Weave/ATW work. A real startup hook stage may differ: unknown target methods stay
UNAVAILABLE, and later transformers may move/add work after these hooks. Parent
installation, restart, startup coverage, visual/exception parity, and repeated
2560x1421 moving multiplayer measurement remain required before any optimization.
Build proof alone establishes no live durations or benefit. The previous terrain
ON ~547 versus OFF ~566 FPS pair still demonstrated no gain.

The name gate compares detached methods at Weave 1.4.1's temporary conflict-name
stage. It proves visible MixinMerged provenance and same-owner declarations before
removing loader prefixes from comparisons. Four explicitly enumerated Lunar lambda
names also contain the last six digits of their shared Mixin session UUID; only
those four names are normalized after the suffix and captured mixin/priority match.
Actual method names and operands remain untouched, and all twelve original body
fingerprints remain exact. Unknown references, metadata, sessions and bodies retain
their original paths. A fresh local startup admitted all twelve diagnostic hooks.
This validates coverage, not an optimization or FPS gain.

Private capture tests read the eleven inputs in place only with
`-PnameCaptureTests=required` (or auto when local captures exist). Public mode
`-PterrainCaptureTests=public -PnameCaptureTests=public` explicitly excludes all
private name/terrain/restart tests. New private tests check the twelve captured
method gates, original instructions/handlers, ASM verification, relocation, node
subclasses, mutation rejection, and execution of the actual captured width body
with controlled dependency stubs. Public tests execute production wrappers and
collector paths for disabled, nested, exceptions, returns, finite stop, frame-mask,
matched timing windows, CPU fallback, overflow and class buckets.
`-PnameRestartCaptureTests=required` additionally checks the two original bodies
from a second startup in place; it requires the private name inputs. Without this
option, cross-startup capture proof is explicitly excluded. The complete local
suite passed 144 tests; public mode passed 108 tests. These counts include all
existing terrain and frame-policy tests, not just name diagnostics.

Frame-error, glyph and terrain optimizations default **OFF**. The independently
guarded name parse cache defaults ON. Frame errors and glyph caching share the existing
switch; terrain has an independent switch. Neither switch is persisted.
It preserves Minecraft/Lunar settings, resolution, FPS cap, VSync, VBO,
render distance, textures, particles, player rendering and chams. It neither
culls players nor changes gameplay. It adds no packet hook or packet generation;
commands use Weave's existing local CommandBus.

### Frame error-poll policy

When ON and the hook matches, the recurring `checkGLError("Pre render")`
call in `Minecraft.runGameLoop()V` is skipped, and `Post render` executes at
its original location on the first post opportunity and then the first post
opportunity at least **250 ms** after the last retained post check. Frames,
rendering commands, GL state, settings, startup checks, capability probes and
other GL error consumers retain their original behavior. The policy issues no
GL calls. A backwards clock checks immediately and rebases the interval.
OFF immediately executes both original frame checks again; re-enabling starts
with an immediate post check. This works independently of glyph-cache failures.

Immediately after the allowlisted diagnostic's existing `glGetError()`, a `DUP`
passes the same result to a game/GL-free observer. The original result store,
conditional logging and error text remain intact; there is no extra error poll.
**Any observed nonzero error, including at startup or while OFF, permanently
restores both original frame diagnostics for the session.** `/atwboost on`
cannot override this fallback; restarting resets the switch to OFF and clears
the latch. Other error consumers can still consume errors before this diagnostic.

The hook requires exactly one Pre render and one Post render call, in that
order, each an `ALOAD 0`, exact label, `INVOKESPECIAL Minecraft.checkGLError`
with descriptor `(Ljava/lang/String;)V`. It rejects changed owners/opcodes/
descriptors/receivers, branches into operands, extra or missing checks, and
unsupported control flow between the checks (including early exits, loops,
switches, and branches bypassing post). It also fingerprints the full inspected
diagnostic method, including locals, fields, constants, calls and branch targets.
Unknown bodies fail closed. Each guard runs before operand loading and leaves
the original call sequence intact. The observer is inserted only after all
diagnostic and call-site checks pass. Frame computation is requested only on acceptance.

The reference comes from the existing read-only PID 28600 class capture documented
in `upgrade-work/renderboost-live/REPORT.md`. Tests accept that actual captured
loop and diagnostic, verifying their stacks and every original instruction.
The prior pre-only policy **was validated live**, but the controlled same-process,
same-world/settings comparison found no gain: OFF 183 frames, **12.175 FPS**,
median 81.750 ms, p95 85.795 ms; ON 183 frames, **12.151 FPS**, median 81.637 ms,
p95 87.078 ms, with 183 actual pre skips. The package-private benchmark prefixes
are `2026-10-05T04-00-02.272904800Z-off` and
`2026-10-05T04-03-25.048408300Z-on`; both used jar `999302e533bcc61c722e830e119da3b342fb1d4f6bf263b2f765a9a268bdb817`.
Removing the pre query may simply move native waiting elsewhere.
**The 250 ms sampled policy was also tested live and did not improve performance.**
With the same jar/process/world/camera/settings, OFF → ON → OFF recorded
12.130 → 12.188 → 12.159 FPS. ON skipped 184 pre and 137 post checks, but its
p95 frame time worsened from 86.536 ms to 163.308 ms; restored OFF measured
86.188 ms. No GL-error fallback occurred. Both optimizations remain OFF.
See [full results and raw intervals](../../docs/archive/UPGRADE_VALIDATION.md).
`/atwboost status` separates requested mode from actual `frameErrors`,
hook observation, pre/post skip counts, polling interval and the error latch.
ON without both observed hook sites reports fallback. The switch starts OFF
after a restart.

Skipping a poll changes error-consumption timing and pre/post attribution.
Errors from different stages/frames may coalesce or be consumed by another error
consumer before a sampled post; a frame that throws before post has no poll at that site.
The interval bounds elapsed time between retained checks only while post
opportunities continue; it does not add a timer or polls during pauses/stalls.
It does not change draw quality or repair GL errors. Supplied JFR samples often
land at `nglGetError`, but do not prove its cause or how much time this policy
will save. Controlled OFF/ON comparisons and error/visual checks remain required.

### Glyph cache

When ON, it can replace the default-font **single glyph primitive** inside
`GuiIngame.renderGameOverlay` with a driver-managed OpenGL display list. A hit
replaces `glBegin`, four texture-coordinate calls, four vertex calls, and
`glEnd` with `glCallList`. This reduces Java/native submission overhead for
repeated, stationary HUD glyphs; it does not accelerate chunk/terrain rendering,
make world geometry use a new GPU pipeline, or select a different GPU.
The driver decides how to store/execute the list; VRAM placement is not promised.

Texture binding and layout still execute normally. Only the ten primitive GL
calls and their original arithmetic are recorded. No colors, texture binds,
matrices, blend/depth/alpha/stencil settings, or shader state are recorded or
changed. The final current texture coordinate remains the same as the original
primitive. Exact position bits, atlas coordinates, shear, quad width, and font
object identity form the key. No rounding or position normalization occurs.
Colors/shadows, bold, italic, underline, strikethrough, obfuscation, and bidi
layout retain the normal font renderer's processing. Obfuscated glyph selection
still runs on every draw. Unicode rendering and Lunar's separate/custom font
renderers are left on their normal paths. The primitive width and advance remain
independent, preserving OptiFine's float advance and HD-font handling.

The hook compares every primitive opcode, local, field, constant, and GL call
against a SHA-256 fingerprint obtained from local vanilla 1.8.9 and reconstructed
local OptiFine 1.8 bytecode. The two inspected primitives match. Unknown routines,
an incoming branch into the primitive, and methods with existing exception
handlers are rejected. The original method remains in place on rejection.
The live Lunar build inspected on 2026-10-04 replaces this primitive with
`WorldRenderer` buffer writes and already caches text through its own display
lists. Its glyph locals include float atlas/shear values, and its vertices include
color and positions relative to the text origin. It has no isolated
`glBegin`/`glEnd` glyph primitive. **This path is intentionally rejected**;
replaying a per-glyph GL list would omit buffer writes and interfere with Lunar's
recording. The allowlisted vanilla fingerprint and cache key remain unchanged.
The hook now identifies that batching/display-list incompatibility explicitly.
An offline check against the actual captured method confirms it stays unchanged.
Live visual compatibility and performance with the cache ON remain unverified.
Startup logs report
whether the glyph hook was accepted; `/atwboost status` reports whether it has
actually been invoked. ON without an accepted/invoked hook provides no caching.

The cache admits a primitive on its third observation, bounds live display lists
to **2,048** (four vertices each), and bounds admission history to **4,096** keys.
Eviction uses LRU and deletes its GL name. Resource/font reloads, explicit clear,
and toggles invalidate the cache. Deletion is deferred to the render thread.
Context replacement drops old names without deleting unrelated names in the new
context. Driver allocation refusal falls back to original rendering. Checked
recording failures disable the cache. Runtime exceptions during the original
primitive disable the cache and propagate; a broken GL context is not repaired.
Restoring the glyph cache after a failure requires restarting Minecraft; the
frame error policy remains independently toggleable. If an exception occurs
inside the original GL primitive or context cleanup fails, bounded driver objects
are left for context destruction rather than issuing unsafe GL cleanup calls.
Driver memory per display list is implementation-specific: entry/vertex limits
are guaranteed, an exact GPU-byte budget is not.

Only the outer HUD scope and the render thread are eligible. Nested invocations
bypass recording. Every candidate checks `GL_LIST_INDEX`; existing display-list
compilation bypasses both replay and recording, avoiding references to lists that
could later be evicted. Scope hooks use exception cleanup. World labels/player
renders outside the HUD scope are not cached. These checks, key allocations,
misses, and compilation can cost more than they save; this is opt-in until live
testing demonstrates benefit and unchanged rendering.

### Terrain VAO cache

`/atwboost terrain on|off|status` controls only the terrain cache. It requires
acceptance of the exact executable fingerprints and class shapes from **15 actual
captured classes** before any cache can activate. Missing, already-loaded,
modified, or rejected prerequisites leave the original bind/pointer path running.
The reference includes the actual Lunar terrain loop, buffer upload/delete/region
assignment, chunk matrices, format, GL wrappers, context lifecycle, and nullable
matrix-bridge owner. Every original draw, current count/mode, matrix call, order,
and geometry remains in place. This cache never batches draws.

Only the admitted standalone VBO path with the exact 28-byte BLOCK layout is
eligible. RenderRegions and shaders must be OFF. Guards also require the render
thread, an unnested outer terrain scope, exact chunk/buffer classes, a live
compatibility GL context, VAO 0, texture-coordinate selector 0, no program or
display-list recording, and only the expected legacy arrays enabled. An active
Lunar modelview callback reference is opaque and causes fallback. A modelview
flag with a **null** reference is allowed by the captured null-check shape;
the injected boolean accessor neither instantiates nor calls the unloaded matrix
type. All original matrix calls remain unchanged. Status exposes the actual
fallback reason, including missing hooks and an active opaque bridge.

A hit replaces the admitted seven-call bind/pointer sequence with a VAO bind
and the **original VBO bind**. Preserving that bind also preserves the global
ARRAY_BUFFER association. Misses execute the original pointers on a newly owned
VAO. At layer end, VAO 0 and the final original VBO descriptors are restored
before the unchanged ARRAY_BUFFER 0 epilogue and outer array disables. Empty
layers leave descriptors alone. VAOs are bounded at **4,096**, keyed by buffer
identity, live VBO name, exact format identity, resource generation, and actual
context lifetime. Upload, delete, region reassignment, reload, world changes and
toggles invalidate entries; context replacement abandons old names without
deleting objects in a different context. Failures latch fallback for the session.
Added setup failure recovery restores the default client selector before any
original pointers, including a first miss that fails with UV1 selected. Cleanup
failure propagates the primary exception with cleanup suppressed and stops the draw.

Scope queries, chunk eligibility scans, misses and restoration have costs.
Offline parity tests do not establish live visual parity, cache activation or
FPS improvement. Parent validation must confirm observed hooks and measured
cache hits, unchanged features and draw resolution, then compare terrain OFF/ON
with Regions OFF. Do not stack the independent RenderRegions candidate.

## Build

```powershell
cd weave-mods/atw-render-boost
./build.ps1
# After dependencies have been cached:
./build.ps1 -Offline
# Force compilation/tests and reproduce both archives:
./build.ps1 -Offline -Rebuild
```

The wrapper pins Gradle 9.5.0 and its official distribution SHA-256. Dependencies
are version-pinned; Weave packages come from the GitLab Maven repository used by
the official ExampleMod. The build uses this repository's `runtime/java` Java 17
toolchain, or an explicit `-JavaHome` override; no toolchain download is used.
`build.ps1` scopes Gradle caches and the build daemon's Java home directory
(`.build-home`, used by Weave's hard-coded Minecraft download cache) to this
directory. Settings initialization also overrides `user.home` before Weave loads,
and the build asserts that Weave's resolved cache path is inside this module.
The script restores environment
variables afterward. Toolchain and cache paths resolve relative to this copy. Archive ordering
and timestamps are normalized. No original files, runtime jars, or settings are
installed/changed by this build.

Artifacts:

- `build/libs/ATWRenderBoost-0.1.0.jar` — standalone mod; does not bundle the loader/API/Minecraft.
- `build/libs/atw-render-boost-0.1.0-sources.jar` — source archive.
- `build/reports/tests/test/index.html` — cache, statistics, and hook test report.

The plugin generates `weave.mod.json`: name `ATW Render Boost`, modId
`atw-render-boost`, namespace `mcp-named`, compiledFor `1.8.9`, entrypoint
`com.atw.renderboost.RenderBoostMod`, and five hooks. Entrypoint implements
`preInit(Instrumentation)` and `init()`, using `net.weavemc.api`.

Integration is the parent's responsibility: use Weave **1.4.1**, make this jar
available in the package's private `data/home/.weave/mods`, and restart Minecraft.
Do not combine with the legacy 0.2.6 loader. This module performs no installation.

Terrain hook tests require 15 private local capture fixtures. Their full class
bytes are ignored and must never be staged or published. See
[fixture provenance and acquisition](src/test/resources/terrain/README.md).
The full local pass count requires all 30 fixtures (15 previous post-load captures
and 15 serialized before-hook inputs). A clean checkout explicitly runs 80
public/state tests; required private mode fails if any fixture is absent.

Terrain admission supports only the two observed member layouts. The hook-stage
profile was proved against every one of the previous captures' **809 executable
methods**, including draw/count/mode, matrices, lifecycle, BLOCK layout, context,
and the nullable Lunar bridge gate. All method operands/targets/handlers and field
types/access/ConstantValue remain checked. Method and field order are exact for
each profile; arbitrary sorting, extra members, duplicates, access widening and
instruction changes are rejected.

Only a detached comparison tree normalizes the observed Weave conflict prefixes
and the exact five RenderGlobal symbols derived from `MixinMerged.sessionId`.
Merged descriptor/mixin/priority/session metadata must agree; real calls, field
references and bootstrap handles must resolve to the real declarations before
comparison. The only access difference supported is the observed PUBLIC bit on
eight `<clinit>()V` declarations; its body is unchanged and the JVM ignores that
bit ([JVMS 4.6](https://docs.oracle.com/javase/specs/jvms/se17/html/jvms-4.html#jvms-4.6)).
The real hook node keeps loader-owned temporary names and every original draw,
matrix and state operation. The bridge accessor resolves its exact merged input
without renaming it or calling the opaque matrix type.

The **99 private / 80 public** offline tests do not establish live hook admission,
GPU state/visual parity, cache activity or an FPS gain for this profile. All 15
prerequisites, defaults OFF, Regions/shaders/active-bridge fallbacks, selector-safe
recovery and failed/mixed-mode measurement rejection remain required.

## Commands and benchmark

- `/atwboost on`, `/atwboost off`, `/atwboost toggle` — shared experimental switch for frame error policy and eligible glyph cache, same jar/build.
- `/atwboost status` — requested mode, actual frame error policy, observed hooks, cache counters/failures, benchmark state.
- `/atwboost clear` — queued cache invalidation.
- `/atwboost terrain on|off|status` — independent, default-OFF terrain cache switch and diagnostics.
- `/atwboost bench [durationSeconds=30] [warmupSeconds=10] [stationary|moving]` — measure one mode; defaults to stationary.
- `/atwboost cancel` — discard a running benchmark.

Duration is 5–240 seconds; warm-up is 1–120 seconds. The command arms a run;
sampling starts after chat closes in a focused, unpaused world. Both the warm-up
and its crossing interval are excluded. Stationary mode rejects camera/player
position, yaw or pitch changes. Explicit `moving` mode permits only those camera
changes, for a user-driven route; the mod never generates movement or server input.
Both modes reject world/focus/menu/window/tracked-setting changes, toggle, reload, or cache
invalidation aborts the run with **no results exported**. The benchmark tracks
resolution, fullscreen, FPS cap, VSync, VBO, render distance, fancy graphics,
GUI scale, FOV, particles, anaglyph, and view bobbing. Other Lunar/OptiFine/mod
settings and changing entities/weather/time still require manual control.

The summary counts intervals longer than one, two and four refresh periods
at 240 Hz. The exported keys are `intervalsOver240HzBudget`,
`intervalsOver120HzBudget` and `intervalsOver60HzBudget`. Counts overlap.
Divide each by `samples` for a frame fraction or by elapsed seconds for a rate.
These are frame-start measurements. Displayed frames require a separate trace.

Successful runs report sample count, nearest-rank median/p95/p99 frame time,
and **average FPS = sample count / total measured time**. Frame-start intervals
include the normal limiter/presentation waits; these are CPU wall times, **not
GPU timestamps or GPU execution times**. Mean game-loop and HUD-scope wall times
and cache hit/miss/compilation deltas provide basic profiling context. HUD scope
may include other mods. Benchmark timestamps, scene checks, and hooks add some
CPU overhead in both modes. Storage is bounded at 240,000 intervals; overflow
aborts rather than silently truncating or inventing samples.

An asynchronous worker exports real sample CSV and summary `.properties` to:

```text
<Java user.home>/.weave/atw-render-boost/benchmarks/
```

In package mode, this should be under the package's private `data/home`; exports
are created only when an installed mod completes a benchmark. CSV includes every
measured interval in nanoseconds. Summary includes GPU/driver/Java strings,
camera and tracked settings, mode, hook observation, cache failure and activity.
`benchmarkMotionMode`, `cameraAtWarmupStart`, `cameraStart` and `cameraEnd`
qualify camera behavior. Measured intervals also export min/max/mean loaded player
and entity counts using collection sizes, without identities; these include the
local player and are not counts of visible or rendered entities.
Render-thread start/end snapshots include `minecraftWidthStart/End`,
`minecraftHeightStart/End`, `displayWidthStart/End`, `displayHeightStart/End`,
`displayFullscreenStart/End` and `glViewportStart/End` (x,y,width,height).
The Display values come from LWJGL; viewport uses two GL_VIEWPORT reads per run,
without changing GL state or polling errors. Window position, Display dimensions
and fullscreen also remain guarded throughout a moving run. These exported
dimensions distinguish Minecraft fields, drawable dimensions and actual viewport
from the decorated Windows window rectangle.
`terrainRequested`, `terrainHooksInstalled`, `terrainFallback` and `terrainFailed`
describe terrain eligibility. Terrain hit/miss/allocation/eviction/invalidation,
setup/restoration/scope, standalone draw and submitted-vertex counters are
measured-window deltas. Terrain-ON sampling requires eligibility at its start;
driver/reader failures, observed GL errors, guard rejection, buffer fallback, or
mode/evidence changes during measurement abort before another sample or completion,
with **no result exported**. Rejection/fallback counters catch transitions even if
eligibility returns between samples. OFF baselines remain valid without terrain
hooks or hits. `terrainCacheActive` requires current eligibility, no failure/error
fallback, and hits in that window;
`terrainOwnedVaos` is the end snapshot, not a delta. Draw counts read the live
buffer count after the unchanged draw and do not include RenderRegions batching.
`optimizationRequested` records the switch; `frameErrorMode` is
`original-pre-and-post`, `sampled-post-250ms`, `fallback-hook-not-observed`, or
`fallback-gl-error-original-pre-and-post`. `frameErrorModeAtSamplingStart` and
`frameErrorFallbackAtSamplingStart` expose a fallback transition during a run.
`preRenderCheckOpportunities`, `preRenderChecksSkipped`,
`postRenderCheckOpportunities` and `postRenderChecksSkipped` are measured-window
deltas; an ON run must show actual pre and post skips to establish sampling ran.
`frameErrorPollIntervalMs` is 250; `frameErrorFallback` and
`frameErrorFirstGlError` report the session latch and first nonzero result.
`cacheEnabled` records eligibility and `cacheActive` requires observed hits;
an unavailable glyph cache cannot be mistaken for active caching.
An export failure is reported explicitly. No synthetic results are checked in.

For a fair comparison, use the same build, scene, camera, settings and mods.
Collect OFF → ON → ON → OFF runs (for example, 30 seconds each with 10 seconds
warm-up), then repeat. Confirm actual pre/post skips, sampled mode and no error
fallback for frame-policy ON runs;
when testing a supported glyph path also confirm actual cache hits. Visually compare
all text/styles, resource-pack/font reload, GUI scale, tab/scoreboard/chat, and
the existing chams overlay. Keep the existing visual settings unchanged.
An existing FPS cap/VSync may hide throughput gains; report that limit instead
of interpreting capped FPS as rendering capacity. Compare median/tail frame
times as well as aggregate FPS. Only measured, repeatable results can support a
speedup claim. Terrain acceptance targets the user's normal multiplayer player and
movement workload at confirmed windowed 2560×1421 with unchanged quality; a small-resolution
stationary control does not establish that outcome.

Temporary private hook-stage diagnostics are disabled unless the launch includes
`-Datwboost.terrainEvidenceOutput=<absolute private directory>`. The directory must
already exist at the Performance checkout's
`upgrade-work/environment-20261005/terrain-hookstage`; other destinations are rejected.
It captures only the 15 terrain hook targets, once each, before terrain mutations.
Files contain serialized hook-input ClassNodes and private shape/fingerprint mismatch
reports, never raw auth data. Serialization uses no frame computation, GL calls,
class resolution, or prerequisite activation. Existing gates and default OFF remain.
Do not publish or bundle these files, use broad loader bytecode dumping, or update
allowlist fixtures automatically. The parent owns opt-in, installation and restart.

Terrain executable fingerprints use stable type tags for ASM Type, Handle and
ConstantDynamic operands because Weave relocates ASM packages at mod load time.
All operand values and the original evidence hashes remain exact. Local tests
exercise the production gate under that relocation, including both captured
Config/RenderGlobal restarts; no new executable shape is admitted by this fix.

Local capture provenance, reproduction results, and the profile-based follow-up
proposal are in `upgrade-work/renderboost-live/REPORT.md` at the repository root.
The capture used a null-returning diagnostic transformer; no replacement bytecode,
game settings, restart, GUI interaction, account data, or credentials were used.

## Forward entity-hover experiment

Forward stringification caching is independently **OFF by default**. Use
`/atwboost forward on|off|status|clear` for session control. Hits retain immutable
serialized characters internally and expose fresh Strings/text/hover objects;
original getters, setters, allocations and constructor callbacks remain.
Exact producer/NBT/factory profiles and actual loaded-class markers are required.
Forward-ON benchmark export requires stable admission and completed measured-window
hits. No forward performance improvement has been established.

See [implementation and validation](../../docs/archive/FORWARD_HOVER_IMPLEMENTATION.md)
for exact composition, the field-read guard, build hash and integration history.
The installed build passed live 5/5 admission and completed-hit checks. Its
[local screen](../../docs/archive/FORWARD_HOVER_LOCAL_SCREEN.md) measured +0.237%, below
control drift and the 3% threshold, so it remains OFF. Reverse encoding likewise
remains OFF after its +0.616% [local screen](../../docs/archive/NAME_ENCODING_LOCAL_SCREEN.md).
Broader cache qualification was stopped conservatively, not declared passed.

Existing OptiFine Render Regions was separately accepted ON for the tested local
installation. Two fully warmed terrain blocks with Default textures improved
625.79 to 1016.66 FPS; a variable-crowd lobby block observed about +25%. This is
an existing renderer setting, not a gain from either new cache or ATW terrain.
See [qualification, restoration and limitations](../../docs/archive/RENDER_REGIONS_QUALIFICATION.md)
and [all execution outcomes](../../docs/archive/RENDER_EXECUTION_TASKS.md).

## Name formatting preparation candidate

`/atwboost nameprep on|off|status|clear` controls a separate default-OFF,
session-only experiment. It reuses only equal current prefix/username/suffix
immutable text at the pinned `ScorePlayerTeam.formatString` final `toString`
seam. Every original getter and append still executes. Teams, components,
styles and hovers are never cached. Storage is bounded to 512 entries and
262,144 retained UTF-16 characters; oversized inputs use the original path.
Unknown compositions, subclasses, off-thread and reentrant calls fall back.
The guarded name parse default and all existing feature defaults are unchanged.
No FPS, network or hit benefit has been qualified. Review and offline build
instructions: [nameprep candidate](../../docs/archive/PVP_NAMEPREP_EXPERIMENT.md).
