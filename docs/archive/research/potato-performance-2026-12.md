# Potato-hardware performance research: JVM, runtime, packaging and 1.8.9 rendering

**Research only · 2026-12-20 · ATW Client (Lunar 1.8.9 + OptiFine, Weave 1.4.1, GraalVM EE 22.3.5 / Java 17.0.10)**

Nothing was launched, attached to, profiled, built or changed. No Java process was started. The live package
(`releases/ATW-Portable-20261111-231721`) was only read: file sizes, `runtime/java/release`, `config/settings.json`.
Every number marked **estimate** is a planning guess, not a measurement. A zero gain is possible for each of them.

This note complements [potato-ideas-2026-12.md](potato-ideas-2026-12.md), which covers ATW-owned seams (LevelHead, Overlay,
allocation sites, iGPU frame pacing). This note covers what that one does not: the JVM, the runtime package, the GC
and compiler choice, memory attribution, and which 1.8.9 techniques already exist in Lunar/OptiFine.

**Labels.** *Verified* = I read the quoted source this session. *Inference* = reasoning from verified facts. *Unverified* =
plausible but not confirmed; do not act on it without a test. **Confidence** is per finding: High / Medium / Low.

## 0. What matters most (read this first)

1. **Gate: the packaged GraalVM EE 22.3.5 may not be redistributable.** *Verified:* Oracle's licence for GraalVM
   Enterprise 22.x grants internal use "for developing, testing, prototyping, and demonstrating"; it forbids making the
   Programs "available ... to any third party" and distributing them
   ([OTN licence](https://www.oracle.com/downloads/licenses/graalvm-otn-license.html),
   [EE 22 licensing and support](https://docs.oracle.com/en/graalvm/enterprise/22/docs/support/): production use needs a Java SE subscription).
   The successor Oracle GraalVM terms permit redistribution "as long as it is not for a fee"
   ([GFTC overview](https://docs.oracle.com/en/graalvm/jdk/22/docs/docs/introduction/),
   [GFTC text](https://www.oracle.com/downloads/licenses/graal-free-license.html)), but I did **not** verify that a
   GFTC build exists for JDK 17 with libgraal for Windows/Mac, or which 17.0.x builds carry which licence.
   This is not legal advice. The decision changes Sections 2 and 4 (which JDK to jlink or replace), so resolve it first.
2. **The biggest RAM lever is the heap ceiling and the young-generation cap, not exotic flags.** With `-Xms=-Xmx=4067m` G1
   may grow young to 60% of the heap (2.4 GB) and cycles through all of it. That matches the measured "2.4 GB per 25–40 s"
   (*inference*). Allocation also scales with frame rate, so a potato PC at 60 FPS allocates far less per second
   (*inference*; 229 kB/frame × 60 ≈ 14 MB/s, from the sibling note's per-frame figure).
3. **Several popular flags do not save RAM.** `-XX:ReservedCodeCacheSize` and `-XX:MaxDirectMemorySize` only cap; NMT counts
   reserved separately from committed. `-XX:+DisableExplicitGC` can interfere with direct-buffer cleanup. See §1.
4. **An explicit-GC fix is not supported by local evidence.** Earlier ATW JFR captures across a world transition recorded
   zero `jdk.SystemGC` events ([PVP_CROWD_TRANSITIONS.md](PVP_CROWD_TRANSITIONS.md#gc-and-networking),
   [PVP_BASELINE_PROFILE.md](PVP_BASELINE_PROFILE.md)), although vanilla 1.8.9 `Minecraft.loadWorld` ends with `System.gc()`.
   Something in the Lunar/OptiFine stack evidently removes it. Do not build suppression.
5. **"Private bytes" is commit, not RAM in use.** *Verified:* Windows `MEM_COMMIT` charges commit but "actual physical pages
   are not allocated unless/until the virtual addresses are actually accessed"
   ([VirtualAlloc](https://learn.microsoft.com/en-us/windows/win32/api/memoryapi/nf-memoryapi-virtualalloc)). Split the
   7.1 GB into committed-untouched, resident and off-heap before spending effort on the 2.3 GB.
6. **Lunar already ships several features ATW would otherwise port**: unfocused FPS cap, main-menu FPS cap, HUD caching,
   entity/tile-entity distance, lazy chunk loading, turbo nametags. See §5.

### What is live today (read from the package, not from a process)

- `jvmArgs` = `-Xss2M -XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:-UsePerfData -XX:+PerfDisableSharedMem`, `-Xms=-Xmx=4067m`,
  `maxFps` 1000, `javaOptimizationProfile` `stable-g1`. The launcher adds `-XX:+UseStringDeduplication` itself
  ([offlinelauncher.cpp:633](../../../src/launch/offlinelauncher.cpp)). No JVMCI flags appear, so libgraal is active only
  because the GraalVM build enables it by default ([JVM operations manual](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/operations/): "the JVM is configured to use the Graal compiler as the top tier compiler by default").
- The source default string in [config.cpp:55](../../../src/config/config.cpp) (used when no `jvmArgs` is saved on a non-portable build) still contains
  `-Xverify:none -Xmn1G -XX:+AlwaysPreTouch -XX:+UseLargePages -XX:+EagerJVMCI`. These are bad defaults for low-RAM PCs (§1).
- `runtime/java`: `bin` 75 MB, `lib` 161 MB (`lib/modules` 159 MB), `bin/jvmcicompiler.dll` 42.1 MB, `bin/server/classes.jsa`
  (default CDS archive) 12.6 MB. The `release` file lists 90+ modules including `jdk.compiler`, `jdk.javadoc`, `jdk.jshell`,
  `org.graalvm.truffle`, `org.graalvm.js.scriptengine`, `jdk.hotspot.agent` and `com.oracle.graal.graal_enterprise`.

## 1. JVM tuning for a small-heap game client on Java 17

### Findings

| Topic | What the primary source says | Verdict for ATW | Confidence |
|---|---|---|---|
| G1 defaults | `MaxGCPauseMillis` 200, `G1NewSizePercent` 5, `G1MaxNewSizePercent` 60, `G1ReservePercent` 10, `ConcGCThreads` = `ParallelGCThreads`/4, `ParallelGCThreads` = all CPUs if ≤ 8 else +5/8 of the rest, region size ≈ heap/2048 ([Oracle G1 guide](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-g1-garbage-collector1.html)). | On 2–4 cores the thread counts are already small; nothing to tune. On a 16-thread CPU the JVM may start ~13 GC workers. | High |
| Young sizing | "Setting the young generation size to a single value overrides and practically disables pause-time control" ([G1 tuning](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-garbage-collector-tuning.html)). Lower `G1NewSizePercent` for shorter pauses; lower `G1MaxNewSizePercent` "to limit spikes". Oracle's latency example: `-XX:MaxGCPauseMillis=50 -XX:G1NewSizePercent=3 -XX:G1MaxNewSizePercent=30`. | Never use `-Xmn` (the unused source default has `-Xmn1G`). Cap young with `G1MaxNewSizePercent` instead. | High |
| Flag status | `G1NewSizePercent` and `G1MaxNewSizePercent` are **experimental** in JDK 17, so they need `-XX:+UnlockExperimentalVMOptions`; `G1ReservePercent`, `G1HeapRegionSize`, `G1PeriodicGCInterval` are product ([g1_globals.hpp, jdk17u](https://github.com/openjdk/jdk17u/blob/master/src/hotspot/share/gc/g1/g1_globals.hpp)). | The launcher allowlist ([offlinelauncher.cpp:957](../../../src/launch/offlinelauncher.cpp)) must permit the unlock flag and both options if tiers use them. | High |
| Heap resizing | "The G1 collector considers to resize the Java heap during ... the Remark and the Full GC pauses only" ([G1 guide](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-g1-garbage-collector1.html)). `-Xms` = `-Xmx` means the heap never resizes. | A smaller `-Xms` helps commit charge at start but not steady residency, because eden cycles through its whole range. | High |
| Humongous objects | Objects ≥ half a region are humongous, never move, and cause fragmentation or early GCs; "A larger `-XX:G1HeapRegionSize` raises the humongous threshold" ([G1 guide](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-g1-garbage-collector1.html)). | A 1.5–2 GB heap gets 1 MB regions (≈ 512 kB threshold). Texture and atlas arrays exceed that. Pin `G1HeapRegionSize` to 2–4 MB for small heaps (*inference*; check `Humongous regions` in a `gc+heap=info` log). | Medium |
| Full-GC avoidance | Give concurrent marking time: larger heap, more `ConcGCThreads`, higher `G1ReservePercent`. For explicit `System.gc()`: `-XX:+ExplicitGCInvokesConcurrent` or `-XX:+DisableExplicitGC` ([G1 tuning](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-garbage-collector-tuning.html)). | Local JFR shows no explicit GC, so skip both. If ever needed, prefer `ExplicitGCInvokesConcurrent`: JDK 17 `Bits.reserveMemory` calls `System.gc()` and retries with back-off before throwing `OutOfMemoryError` ([Bits.java](https://github.com/openjdk/jdk17u/blob/master/src/java.base/share/classes/java/nio/Bits.java)); `DisableExplicitGC` removes that safety net once direct memory nears its cap. | Medium |
| `UseStringDeduplication` | G1-only; "reduces memory by letting identical `String` objects share the same character array" ([java man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html)). Costs a concurrent thread and CPU. | No evidence it saves anything on a 0.8 GB live set. Test OFF on the low tiers. | Low |
| `TieredStopAtLevel` | Product flag, range 0–4, default 4; `CompileThresholdScaling` default 1.0, values above 1.0 delay first compilation ([compiler_globals.hpp, jdk17u](https://github.com/openjdk/jdk17u/blob/master/src/hotspot/share/compiler/compiler_globals.hpp)). `=1` means C1 only. | Option for the lowest tier (§2): no libgraal, no top-tier compile CPU, slower peak code. Unmeasured for this game. | Medium (flag), Low (effect) |
| `ReservedCodeCacheSize` | Default 240 MB with tiered compilation ([man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html)). NMT separates reserved from committed: "only committed memory is actually used" ([NMT](https://docs.oracle.com/en/java/javase/17/troubleshoot/diagnostic-tools.html)). | **Not a RAM saver** (observed ≈ 100 MB is committed, not the reservation). A too-small cache risks stopped compilation. Leave default. | High |
| `MaxDirectMemorySize` | A cap on `java.nio` direct buffers; default "0, meaning that the JVM chooses the size ... automatically" ([man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html)). | **Not a RAM saver**; a low cap risks `OutOfMemoryError` in chunk uploads. Leave default. | High |
| `UseCompressedOops` | On by default; limits the ergonomic heap to what compressed pointers cover (~32 GB) ([man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html)). | Already on for any sensible heap. ZGC does not use it (§1.3). | High |
| `AlwaysPreTouch`, `UseLargePages` | "touch every page on the Java heap" at start; large pages on Windows need the *Lock pages in memory* right even for administrators ([man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html)). | Remove both from the source default string. PreTouch makes the whole heap resident at launch, which is the opposite of the goal. | High |
| `-Xverify:none` | Not on the 17 man page. *Unverified* here that it still works; it was deprecated in JDK 13 (my recollection). | Drop it. Agents and Weave transform classes, and it saves little with CDS. | Low |

### 1.1 Heap sizing and RAM tiers

Oracle's guide says to start from defaults and "eventually giv[e] it a different pause-time goal and ... a maximum Java heap
size by using `-Xmx`". [Lunar's own guide](https://support.lunarclient.com/solutions/how-to-fix-fps-issues-in-lunar-client)
recommends 3 GB on an 8 GB PC, 4 GB on 16 GB, and warns that "allocating too much causes Java's garbage collector to pause
longer". The package ships 4067 MB for every machine.

The live set after young GC is ≈ 0.8 GB (measured). Older captures
([PVP_BASELINE_PROFILE.md](PVP_BASELINE_PROFILE.md)) saw before/after-GC of 3.3/0.8 GB and GC intervals near 6 s, so the allocation rate
is scene-dependent. Size small heaps against the worst scene, not the lobby average.

**What ATW should try (candidate matrix, measure before shipping):**

| Tier | Detect | Candidate flags | Expected gain (estimate) | Risk |
|---|---|---|---|---|
| A, ≥ 16 GB or strong PC | RAM ≥ 12 GB, ≥ 6 cores | Keep today's args. Optional: `-XX:+UnlockExperimentalVMOptions -XX:G1MaxNewSizePercent=40` | Eden ≤ 1.6 GB instead of 2.4 GB: about −0.8 GB resident, same FPS | More frequent young GCs (4–11 ms each); check p99 |
| B, 8 GB quad | RAM 6–11 GB | `-Xms1024m -Xmx2560m`, `G1HeapRegionSize=2M`, dedup off | −1.4 GB max heap; commit at start −3 GB | Pack reload OOM; GC every few seconds in crowds |
| C, 4–5 GB, 2 cores | RAM ≤ 5 GB | `-Xms768m -Xmx1536m`, `G1HeapRegionSize=2M`, dedup off, optionally Serial GC (below) | −2.5 GB max heap | Highest: OOM on large packs, GC every ~1–3 s if uncapped FPS |

The launcher currently ties `initialMemory` to `maximumMemory` (`keepMemorySame`); the sibling note
([M1](potato-ideas-2026-12.md#heap-native-memory-threads-and-handles)) covers that plumbing.
A frame cap (§5) cuts per-frame garbage and so makes tier C viable.

**SerialGC for ≤ 2 cores, ≤ 1.5 GB heap (experiment, Low confidence).** The man page calls it "generally the best choice for
small and simple applications" and it has no concurrent GC threads or G1 remembered-set overhead, but its pauses are
single-threaded, and a rare full GC with a 0.8 GB live set could take around a second (*inference*). Try it only on real
dual-core hardware and reject it if p99 frame time worsens.

### 1.2 CDS and AppCDS

- *Verified:* `bin/server/classes.jsa` (default archive) is already present, and CDS is on by default
  ([man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html): `-Xshare:auto` default).
- *Verified:* a dynamic archive is created with `-XX:ArchiveClassesAtExit=<file>` and used with `-XX:SharedArchiveFile=<file>`; it holds "all loaded
  application classes and library classes that are not present in the default CDS archive" and is dumped at normal VM exit,
  not on a crash ([Oracle CDS docs](https://docs.oracle.com/en/java/javase/17/vm/class-data-sharing.html),
  [JEP 350](https://openjdk.org/jeps/350)). `-XX:+AutoCreateSharedArchive` is JDK 19+ (*inference*), so 17 needs an explicit dump step.
- *Verified, important for a portable package:* in JDK 17 the archive records absolute jar paths, sizes and mtimes. A relocated
  or touched jar makes the archive silently unusable ([JDK-8284692](https://bugs.openjdk.org/browse/JDK-8284692)
  describes the checks; relocation support arrived in JDK 20, [JDK-8279366](https://bugs.openjdk.org/browse/JDK-8279366), "Fix
  Version 20, Affects 17"). The archive must therefore be generated on the user's machine, in place, and regenerated whenever
  a classpath jar changes. The classpath must be identical or a prefix ([dynamic archive limits](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html)).
- *Verified:* `java.lang.instrument` does not request the JVMTI capabilities that disable CDS. In JDK 17,
  [JPLISAgent.c](https://github.com/openjdk/jdk17u/blob/master/src/java.instrument/share/native/libinstrument/JPLISAgent.c)
  adds only redefine, retransform, native-prefix and method-order capabilities, never `can_generate_early_class_hook_events`.
  CDS is disabled only when an agent has the early class-hook capability
  ([JDK-8212200 discussion](https://mail.openjdk.org/archives/list/hotspot-runtime-dev@openjdk.org/message/2IJ36JFWJZIGSO5CC3LRBM3NWIPZMHTQ/)).
  Weave and Lunar's Java agents should not disable it. A *native* JVMTI agent inside Lunar could (*unverified*).
- *Verified:* classes redefined by agents are excluded from the dump (`Has been redefined`), and classes from unsupported locations
  too ([systemDictionaryShared.cpp, jdk17u](https://github.com/openjdk/jdk17u/blob/jdk-17.0.20%2B1/src/hotspot/share/classfile/systemDictionaryShared.cpp)).
  Weave and Lunar transform many Minecraft classes, so a dump will skip those and archive the rest (*inference*: expect a partial gain).

**What ATW should try:** at first launch of an installed copy, run one session with `-XX:ArchiveClassesAtExit=data/cds/app.jsa`
(only if no valid archive exists), then pass `-XX:SharedArchiveFile` afterwards. Check `-Xlog:cds` and `-Xlog:class+path=info`
for "shared class paths mismatch". Fall back silently. Never use `-Xshare:on`, which "can make the VM exit at startup".
- Expected gain (**estimate**): faster class loading at startup and fewer metaspace pages; Oracle gives no number for this workload. The archive is
  memory-mapped and read sequentially, which helps HDDs. Private memory may drop by tens of MB; unmeasured.
- Risk: low. The failure mode is "archive ignored". Cost: an extra exit-time dump of several seconds, and the game must exit normally
  (the repo notes say external close requests are ineffective, so the dump may only happen on in-game Quit).
- Confidence: Medium on mechanism, Low on size of benefit.

### 1.3 ZGC, Shenandoah and Java 21

- *Verified:* ZGC is production-ready in 15 and supported on Windows ([JEP 377](https://openjdk.org/jeps/377)); "ZGC always uses 64-bit object
  pointers" and non-generational ZGC uses multi-mapped memory, so tools such as `ps` report about three times the heap in use
  ([JEP 439](https://openjdk.org/jeps/439)). The man page describes it as "max pause times of a few milliseconds, at some throughput cost".
  Generational ZGC needs JDK 21 (`-XX:+UseZGC -XX:+ZGenerational`) and targets lower memory and CPU overhead than the old mode.
- *Verified:* **Shenandoah is not in any Oracle build**, including GraalVM EE ("Oracle: Does not ship Shenandoah in any release, both OpenJDK builds
  and proprietary builds"), but is in Temurin and other OpenJDK builds, with generational mode only from JDK 25
  ([OpenJDK Shenandoah wiki](https://wiki.openjdk.org/spaces/shenandoah/pages/25002018/Main)).
- *Verified:* Lunar moved legacy versions (1.7, 1.8, 1.12) to Java 17 in 2023 ([Patch Notes #21](https://www.lunarclient.com/news/patch-notes-21));
  a third-party Weave launcher documents Lunar's Java as 17.0.18 ([Sorel README](https://github.com/ZOONGG/MoonRise)). I found **no** statement that
  Lunar 1.8.9, OptiFine, Weave 1.4.1 (ASM-based) or LWJGL 2 run on Java 21. Treat it as untested.
- ATW already has a `low-pause` profile (ZGC generational) that falls back on Java 17 ([portable-java-performance.md](../portable-java-performance.md)).

**Verdict (Medium confidence): do not pursue ZGC or Shenandoah for potato PCs.** Current G1 pauses are 1.5–11.7 ms
([JFR](PVP_CROWD_TRANSITIONS.md#gc-and-networking)), and a concurrent collector needs spare cores plus load barriers on exactly the
machines that have neither. They would also cost the libgraal JIT (Shenandoah) or heap (ZGC 64-bit pointers). Revisit generational ZGC only if
a Java 21 build of the whole stack is qualified for other reasons, and only for tier A hitches.

## 2. GraalVM EE libgraal vs HotSpot C2

### Findings

- *Verified:* libgraal is a Native Image of the compiler; it "uses memory separate from the HotSpot heap, and it runs compiled from the start" and is the
  default ([operations manual](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/operations/)). `-XX:-UseJVMCICompiler` switches back to the native top tier (C2);
  `-XX:-UseJVMCINativeLibrary` selects jargraal (same page).
- *Verified, memory structure:* from GraalVM 22.3 libgraal uses **one isolate per compiler thread**, "reduces GC pauses during compilation",
  and has "a dedicated Native Image GC policy ... that will adjust the Eden space aggressively to minimize RSS memory usage"
  ([22.3 release notes](https://www.graalvm.org/release-notes/22_3/), [EE 22.3 notes](https://docs.oracle.com/en/graalvm/enterprise/22/docs/release-notes/),
  [JDK-8293019](https://bugs.openjdk.org/browse/JDK-8293019): "reducing the ratio of libgraal threads to C1 threads also helps keep the max RSS down").
  Flags (from [jvmci_globals.hpp](https://github.com/openjdk/jdk/blob/0b8c9f6d2397dcb480dc5ae109607d86f2b15619/src/hotspot/share/jvmci/jvmci_globals.hpp)):
  `JVMCINativeLibraryThreadFraction` (0.33 there; later raised to 0.66, see [JDK-8337493](https://github.com/openjdk/jdk/commit/7cc7c080b5dbab61914512bf63227944697c0cbe),
  "Reducing this value could reduce the max RSS but also increase the warmup time"), `JVMCIThreadsPerNativeLibraryRuntime` (default 1),
  `JVMCICompilerIdleDelay` (1000 ms: an idle compiler thread detaches and "once the last thread is detached ... all resources associated with the runtime are reclaimed").
  The 22.3 note gives the old behaviour as `-XX:JVMCINativeLibraryThreadFraction=0.66 -XX:JVMCIThreadsPerNativeLibraryRuntime=0`.
  *Unverified:* the exact defaults inside the 22.3.5 labsjdk; read them with `-XX:+PrintFlagsFinal` on a scratch run.
- *Inference (testable):* on a 16-thread CPU the JVM runs more compiler threads, hence more libgraal isolates, than on a 2–4 core PC; each isolate has
  its own heap that NMT does not see. That could be part of the ~2.3 GB "unknown" off-heap. Idle detach reclaims it, so steady-state size may be small.
  Libgraal GC logging is available with `-Dlibgraal.PrintGC=true` ([EE 20 release notes](https://docs.oracle.com/en/graalvm/enterprise/20/docs/overview/release-notes/)).
- *Verified, tuning knobs:* `-Dgraal.CompilerConfiguration=enterprise|community|economy` ("enterprise: highly optimized code with a possible trade-off to compilation time",
  "economy: compile as fast as possible with less optimal throughput"); `-Dgraal.TuneInlinerExploration` (below 0 reduces inlining effort for warmup, above 0 raises it for peak);
  `-Dgraal.UsePriorityInlining`, `-Dgraal.Vectorization`, `-Dgraal.OptDuplication` can be disabled
  ([compiler options](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/options/)). ATW's `graal-experimental` profile uses `TuneInlinerExploration=1`, the opposite of a potato setting.
- *Evidence on warmup:* a Graal issue reports 5× slower warmup than C2 in a Netty benchmark with similar steady throughput
  ([oracle/graal#9115](https://github.com/oracle/graal/issues/9115), GraalVM CE, a server workload, not this game). A 2020 libgraal talk lists a larger shared library and slower Native Image GC under compile load
  ([slides](https://graalworkshop.github.io/2020/libgraal.pdf)). I found **no** published comparison of libgraal vs C2 for a game client or at 2–4 cores. Confidence in any claimed gap: Low.
- *Verified, package cost:* `jvmcicompiler.dll` is 42.1 MB of the 326 MB download; the C2 path needs no such file.

### What ATW should try

A paired A/B on one potato-class PC (or a 4-core VM pinned to 2 cores), same world, 15 minutes, FPS CSV plus private/working-set memory at 2, 10 and 30 minutes:

1. Baseline (libgraal, enterprise).
2. `-Dgraal.CompilerConfiguration=community`, then `economy`.
3. `-XX:JVMCINativeLibraryThreadFraction=0.2` or `-XX:JVMCIThreadsPerNativeLibraryRuntime=0` (single isolate).
4. `-XX:-UseJVMCICompiler` (C2).
5. `-XX:TieredStopAtLevel=1` (C1 only).

Expected (**estimate**): lower RSS and less compile CPU in arms 3–5 and a faster first minute in 2 and 5; a steady-state FPS loss in 5 that may be
unacceptable on the strong-PC tier. Arm 4 is also the cheapest way to learn how much of ATW's FPS comes from Graal, which decides whether the 42 MB DLL and the licence issue (§0) are worth keeping.
Risk: Medium (FPS regression on the strong tier). Keep libgraal for tier A until proven otherwise. Confidence: Low–Medium.

## 3. Cutting and measuring off-heap memory

### How to measure (all on a **scratch copy**, never the live session)

- **NMT:** start with `-XX:NativeMemoryTracking=summary`, then `jcmd <pid> VM.native_memory baseline` after warmup and
  `jcmd <pid> VM.native_memory summary.diff` later; `detail` adds call sites. *Verified overhead:* "5–10 percent JVM performance drop"
  ([Oracle NMT docs](https://docs.oracle.com/en/java/javase/17/troubleshoot/diagnostic-tools.html)). Categories: Java Heap, Class, Thread, Code, GC, Compiler, Internal, Other, Symbol, Arena Chunk, Logging, Module.
  *Verified limit:* "NMT doesn't track memory allocations by non-JVM code", so libgraal isolates, the GL driver and other native libraries are invisible to it.
- **OS view:** [VMMap](https://learn.microsoft.com/en-us/sysinternals/downloads/vmmap) "shows a breakdown of a process's committed virtual memory types as well as the amount of physical memory (working set)
  assigned ... to those types" and can export snapshots. Compare committed against working set per type. Reconcile with NMT's *committed* column, not *reserved*.
- **Heap commit semantics:** *Verified* (VirtualAlloc, §0). A 4067 MB heap with `-Xms=-Xmx` is fully committed from the first second but only resident once touched; eden is touched in full within a few GC cycles.
- **Also:** `-Dlibgraal.PrintGC=true`, `-Xlog:gc*,gc+heap=info,safepoint:file=...`, and the buffer-pool MXBean (see the sibling note's M3) for direct buffers.
- OptiFine 1.8.9 added "native memory info in debug screen" in K3 ([changelog](https://optifine.net/changelog?f=OptiFine_1.8.9_HD_U_M5.jar)); the F3 screen is a cheap sanity check.

### Known big off-heap and non-heap users (what to expect to find)

| Source | Evidence | Size | Confidence |
|---|---|---|---|
| Chunk-builder buffers | *Verified (vanilla source):* the dispatcher keeps 5 pooled `RegionRenderCacheBuilder` plus one for `updateChunkNow`, and 2 worker threads ([ChunkRenderDispatcher](https://github.com/Marcelektro/MavenMCP-1.8.9/blob/master/src/main/java/net/minecraft/client/renderer/chunk/ChunkRenderDispatcher.java)). Each builder allocates `WorldRenderer`s of 2,097,152 + 131,072 + 131,072 + 262,144 ints ([RegionRenderCacheBuilder](https://github.com/Marcelektro/MavenMCP-1.8.9/blob/master/src/main/java/net/minecraft/client/renderer/RegionRenderCacheBuilder.java)); `WorldRenderer` creates a direct buffer of `size * 4` bytes ([1.8.8 source](https://github.com/ZeroedInOnTech/1.8.8/blob/master/1.8.8/Build%20918/src/minecraft/net/minecraft/client/renderer/WorldRenderer.java)). | ≈ 10 MiB × 6 ≈ **60 MiB** direct memory (vanilla; OptiFine/Lunar change this, *unverified*) | Medium |
| Classes and code | Observed Metaspace 130 MB, code cache ≈ 100 MB | ≈ 230 MB | High (measured) |
| GC structures | G1 card table, mark bitmap, remembered sets scale with heap; NMT "GC" category | tens to ~200 MB at 4 GB (*unverified* numbers) | Low |
| Thread stacks | 177 threads; Windows reserves stack and commits on use (*inference*) | small unless threads run deep | Low |
| libgraal isolates | §2 | unknown; measure | Low |
| GL driver | System-memory shadow copies, shader caches, VBO/texture staging; Intel/AMD iGPUs take this from system RAM | likely hundreds of MB; VMMap only | Low |
| OpenAL/AWT/ImageIO/JNA natives | AWT, `freetype`, `lcms` DLLs are in `bin`; Lunar loads natives from a Jna path (launcher args) | tens of MB | Low |

A **blanket direct-memory cap, tiny stacks or forced full GC** are the wrong first moves (the sibling note's M3 note says the same).

## 4. Shrinking the Java runtime

### Findings

- *Verified:* jlink options in JDK 17: `--compress={0|1|2}` (0 none, 1 constant string sharing, 2 ZIP), `--strip-debug`, `--no-header-files`, `--no-man-pages`, `--add-modules`,
  `--include-locales`; the man page's own example shrinks an image from 36 MB to 23 MB ([jlink man page](https://docs.oracle.com/en/java/javase/17/docs/specs/man/jlink.html)). Run `jlink --list-plugins` for the rest.
- *Verified, GraalVM specifics:* since 22.3 "a jlink-ed image produced from GraalVM uses JVMCI by default" and includes libgraal ([22.3 notes](https://www.graalvm.org/release-notes/22_3/));
  GraalVM's jlink persists `--add-modules=jdk.internal.vm.ci` and the JVMCI `--add-options` automatically, and a jlink from a modified `java.base` fails with `Module jdk.internal.vm.ci not found`
  ([oracle/graal#7064](https://github.com/oracle/graal/issues/7064)). libgraal is copied via a GraalVM-only plugin, not as a module ([JDK-8294394](https://bugs.openjdk.org/browse/JDK-8294394)).
- *Verified, size reality check:* a `java.base`-only jlink image was 102 MB with Oracle GraalVM 21 vs 49.6 MB with OpenJDK; Oracle attributes the gap to libgraal
  ([oracle/graal#7702](https://github.com/oracle/graal/issues/7702)). libgraal is **our 42 MB DLL**, so it is not removable inside a GraalVM image.
- *Verified, current waste:* [PACKAGE_SIZE.md](../../PACKAGE_SIZE.md) already removed installer, truffle, svm and `lib/graalvm`, but `release` still lists
  `jdk.compiler`, `jdk.javadoc`, `jdk.jshell`, `jdk.jdi`, `jdk.jdwp.agent`, `jdk.hotspot.agent`, `jdk.jpackage`, `jdk.jlink`, `jdk.jconsole`, `org.graalvm.truffle`,
  `org.graalvm.js.scriptengine`, `jdk.incubator.*`, `jdk.localedata`, `java.rmi`, `java.smartcardio`, `jdk.httpserver`, `jdk.sctp` and more. Of the 159 MB `lib/modules`, most of that is never used by the game.

### What ATW should try

Build a **runtime image with jlink** from the same GraalVM EE JDK (or from whichever JDK §0 settles on), on a scratch copy:

1. Collect needed modules from evidence, not guesses: `jdeps --print-module-deps --multi-release 17` over the Lunar/Weave/mod jars, plus a class-load trace
   (`-Xlog:class+load`) of a long session that joins a server, opens the ATW menu and the Lunar mod menu.
   Starting set (**inference**): `java.base, java.desktop, java.logging, java.management, java.naming, jdk.naming.dns, java.instrument, jdk.unsupported, java.xml, java.prefs,
   java.datatransfer, java.sql, jdk.crypto.ec, jdk.zipfs, jdk.management, java.net.http, java.scripting, jdk.jfr` (JFR is useful for diagnostics) plus the persisted `jdk.internal.vm.ci`.
   The launcher itself already adds `jdk.naming.dns` ([offlinelauncher.cpp:628](../../../src/launch/offlinelauncher.cpp)).
2. `jlink --add-modules <set> --strip-debug --no-header-files --no-man-pages --compress=2 --output runtime/java`.
3. Verify libgraal is used: start with `-Dgraal.ShowConfiguration=info -XX:+EagerJVMCI` and expect "loaded from a Native Image shared library" (*verified* output format in the
   [operations manual](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/operations/) and [options page](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/options/)).
4. Keep `bin/server/classes.jsa` (jlink can generate one; the 17 man page does not document the plugin, so check `--list-plugins`).
5. Re-run the access-time trace from PACKAGE_SIZE.md and a full Bedwars session; join, chat, pack reload, screenshot, exit.

Expected gain (**estimate**, derived from the GR-51461 figures and the sizes above): extracted runtime from ≈ 236 MB (`bin` 75 + `lib` 161) to roughly 90–120 MB, so ≈ −115 to −145 MB
extracted and perhaps −40 to −70 MB in the ZIP (ZIP savings are smaller than raw savings, as the size audit already warns). Fewer pages to map on HDDs. No runtime effect expected.
Risk: Medium. A missing module fails only on a rare path (the size audit's own warning), so the full-session trace and a "jar-by-jar `jdeps` against every agent" check are mandatory. The Mac needs its own build.
Confidence: High that it works, Medium on the size.

**Smaller-JDK alternatives (all need the §2 A/B first):**
- Temurin 17 jlink, no libgraal: about 45–60 MB (*estimate*; Oracle gives no number). Loses Graal.
- **Eclipse OpenJ9 / IBM Semeru 17:** vendor benchmark (Open Liberty DayTrader, 4-core Linux): "31%–38% smaller startup footprint", "48% smaller footprint during application ramp-up", 10–30% faster startup,
  comparable throughput, with a shared-classes cache and AOT ([OpenJ9 17 results](https://eclipse.dev/openj9/performance/benchmark17/daytrader8_java17.html), default policy `gencon`, [GC policies](https://eclipse.dev/openj9/docs/gc/)).
  That is a server workload on Linux from the vendor. *Unverified* for Weave (ASM agents), LWJGL 2, OptiFine's reflection and Lunar's native/JNA bits on OpenJ9; JVMCI/libgraal is impossible there and every `-XX:` flag changes. Treat as an R&D spike on one potato PC, **not** a plan.

## 5. 1.8.9 performance techniques a Weave mod could use

### What already exists in Lunar or OptiFine (don't port)

- Lunar's [FPS guide](https://support.lunarclient.com/solutions/how-to-fix-fps-issues-in-lunar-client) lists: **Max Unfocused FPS** (default ON), **Max Main Menu FPS**, **HUD Caching** (needs OptiFine *Fast Render* OFF),
  **Entities** and **Tile Entities** distance (legacy versions), **Lazy Chunk Loading** (Medium for biggest boost), **Turbo Nametags** (1.8), **Use Particle Physics** OFF by default, **Render Regions**.
  Its "Memory Savings" option exists only for newer versions.
- OptiFine 1.8.9 M5 changelog ([source](https://optifine.net/changelog?f=OptiFine_1.8.9_HD_U_M5.jar)): world memory leak fixes (K3, K5), cape-download leak fix (I5),
  repeated "optimized memory allocation", Java 9+ connection fix (M3), OpenGL error rate-limit and stack traces (K4), "Show OpenGL Errors" option (J2), Render Regions and VBO optimisation (J1), Fast Math accuracy (K4).
  So MemoryFix's cape-callback idea (see [PVP_PATCHER_RESEARCH.md](PVP_PATCHER_RESEARCH.md)) is probably already covered. The changelog has no entry for "Smooth FPS" or lazy chunk loading.
- Vanilla `Minecraft.getLimitFramerate()` returns 30 when there is no world and a screen is open, and the frame limiter is skipped when the limit is at the slider maximum
  ([MCP 1.8.9 source](https://mc-packet-reference.netlify.app/1.8.9/source/net/minecraft/client/minecraft/)). ATW's `maxFps` 1000 therefore means "unlimited" (*inference*).
- [PolyPatcher](https://github.com/Polyfrost/PolyPatcher/blob/main/README.md) lists the community reference set: entity culling, entity back-face culling, per-class render distances,
  `Optimized Font Renderer` and `Cache Font Data`, `Optimized World Swapping` ("remove unnecessary garbage collection"), `Limit Chunk Updates`, `Low Animation Tick`, `Batch Model Rendering`,
  `Unstacked Items`, `Downscale Pack Images` (64×64 pack icons "to reduce memory usage"), HUD caching, unfocused FPS. Licence **CC BY-NC-SA 4.0**; the existing
  [licence table](PVP_PATCHER_RESEARCH.md#reproducible-source-inventory-and-licensing) applies (BetterFps LGPL-2.1, FoamFix GPL-3+, Legacy_EntityCulling a protective licence, MemoryFix no licence found).
  Re-implement from observed behaviour; do not copy.

### Techniques worth testing for potato PCs

| Technique | Source and evidence | What ATW should try | Gain (estimate) | Risk | Confidence |
|---|---|---|---|---|---|
| **Frame cap by hardware tier** | LWJGL 2 `Sync.sync` sleeps in 1 ms steps then `Thread.yield()` spins for the remainder, and runs a "LWJGL Timer" daemon thread on Windows ([Sync.java](https://github.com/LWJGL/lwjgl/blob/master/src/java/org/lwjgl/opengl/Sync.java)). Unlimited FPS keeps a core and the GPU at 100%. | Default cap = display refresh (or 60–144) on tiers B/C; keep 1000 on tier A. Also lowers per-frame garbage (§1.1). | Large CPU/GPU/thermal drop on iGPU laptops; fewer GCs | Input feel on strong PCs, so tier-gate it | High (mechanism) |
| **Render Regions off on iGPUs** | Lunar: "Set to OFF if you're on integrated graphics, including Apple silicon" ([guide](https://support.lunarclient.com/solutions/how-to-fix-fps-issues-in-lunar-client)). ATW's +62% was measured on an RTX 4070 only. | Detect GPU vendor/class and default Regions OFF on iGPUs; A/B ON vs OFF once on real Intel/AMD iGPUs before keeping it ON anywhere. | Unknown; avoids the §6 errors | Slower terrain on dGPU if mis-detected | Medium |
| **`-Dorg.lwjgl.util.NoChecks=true`** | *Verified:* disables "all runtime function checks, buffer checks and state tracking" for "a tiny performance gain" ([LWJGL 2 forum](http://forum.lwjgl.org/index.php?topic=3316.0), [LWJGLUtil.CHECKS](https://github.com/LWJGL/lwjgl/blob/master/src/java/org/lwjgl/LWJGLUtil.java)). `GLContext.getCapabilities` stays (thread-local). | A/B on a CPU-bound potato scene. | 0–3% CPU (estimate) | A bad GL call may crash instead of throwing; hides bugs | Medium (flag), Low (gain) |
| **Entity/tile-entity distance defaults** | Lunar "Entities: Lowest" for crowds; PolyPatcher lists the same. | Set tier B/C Lunar defaults (these are Lunar settings, not new code). | Medium in crowded lobbies | Players pop-in | Medium |
| **Particle culling and batching** | Existing analysis: [PVP_PATCHER_RESEARCH.md](PVP_PATCHER_RESEARCH.md) ranks model batching 1st and particle culling 5th; sibling note R6. | Only after a profile on the target hardware shows submission cost. | Scene-dependent | Visual regressions | Low |
| **Allocation reduction at hot sites** | `ChunkRenderDispatcher` keeps a 100-entry task queue and small builder pool; sibling note A1–A7 list the ATW sites. PolyPatcher's `EnumFacing` allocation fix derives from Lithium (LGPL). | Follow the sibling note; on potato hardware GC frequency matters more than on the 4070. | 1–10 MB/s per site | Mutation/aliasing bugs | Medium |
| **Text and font caching** | Repo evidence: Lunar already caches/batches text and ATW's glyph experiment did not help ([ATW_RENDER_BOOST.md](../../../ATW_RENDER_BOOST.md)). | Skip. | – | – | Medium |
| **Texture/mipmap/AA on iGPUs** | Lunar: Antialiasing OFF, Anisotropic Filtering OFF. OptiFine changelog only records mipmap bug fixes. No first-party number. | Set OFF in tier B/C defaults; reduce mipmap level as an A/B on iGPU. Treat any gain claim as *unverified*. | Unknown | Texture shimmer | Low |
| **World-swap `System.gc()` suppression** | *Contradicted locally*: zero `SystemGC` events in earlier JFR across a world transition. | **Do not build.** Re-check with `-Xlog:gc` only if a hitch appears at world change. | – | – | Medium |

### Logs and threads (small CPU, real RAM/handle hygiene)

- *Verified:* "Item entity N has no item?!" is logged from `EntityItem.getEntityItem()` when the data watcher has no stack, which then returns a stone stack
  ([1.8.9 source](https://raw.githubusercontent.com/Marcelektro/MavenMCP-1.8.9/master/src/main/java/net/minecraft/entity/item/EntityItem.java)). 771 per 30 min is 0.43/s, so the CPU cost is negligible;
  the sibling note ([D3](potato-ideas-2026-12.md#measure-and-contain-the-recurring-work)) says commit `40115fa` already added suppression in Rebrand. Verify it, but do not spend more effort.
- Lunar assets 403 reconnect every 2 min on a new thread: bound with backoff or confirm that old threads exit; see the sibling note's D4/M6. Count threads by name over an hour on a scratch run before assuming a leak.

## 6. iGPU and low-end specifics, and the GL 1281 "Expand VBO" error

### Findings

- *Verified, Lunar's low-end advice for OptiFine 1.8.9* ([guide](https://support.lunarclient.com/solutions/how-to-fix-fps-issues-in-lunar-client)): Graphics Fast, Smooth Lighting Off, render distance 2–8,
  Smooth FPS OFF, Fast Render ON (this disables Lunar's HUD caching), Fast Math ON, Chunk Updates 1, Dynamic Updates OFF, **Render Regions OFF on integrated graphics**, Lazy Chunk Loading ON,
  Antialiasing and Anisotropic Filtering OFF, and animation/particle/detail toggles for low-end machines. Also: "Laptop/PC with two graphics cards? ... make sure Minecraft is actually using your dedicated GPU."
  Lunar recommends 3 GB at 8 GB RAM.
- *Verified:* "Expand VBO" is an OptiFine label for a GL error raised while growing a Render Regions VBO. Public reports (all newer OptiFine versions, not 1.8.9):
  - [sp614x/optifine#1950](https://github.com/sp614x/optifine/issues/1950): `GL_INVALID_VALUE` from `glBufferSubData` in `net.optifine.render.VboRegion.bufferData`, "Suppressed 30938 OpenGL errors",
    appears with **VBOs + Render Regions** and a resource pack with CTM overlays; the maintainer: "Looks like a race condition between the chunk loading threads and the forced chunks reload";
    disabling VBOs or Render Regions fixed it for reporters; marked "not reproducible"; reportedly gone in 1.13.2.
  - A Forge-forum log shows paired "Copy VBO: <n>" and "Expand VBO" 1281 errors ([forum thread](https://forums.minecraftforge.net/topic/119655-cant-play-with-create-mod/)).
  - [sp614x/optifine#6318](https://github.com/sp614x/optifine/issues/6318): a 1282 "Expand VBO" error on 1.17.1 fixed in an OptiFine preview; turning Regions off also fixed it.
  - OptiFine has "Show OpenGL Errors" (J2) and rate-limiting (K4) in 1.8.9; the option hides the chat message, it does not remove the failing call
    ([#2055](https://github.com/sp614x/optifine/issues/2055) calls it "not a problem" for the user but a message flood).
- *Inference:* ATW's burst of 1281 under Regions on 1.8.9 matches this pattern: a region buffer being resized while chunk uploads and a reload overlap, with or without CTM packs. The error text alone does not say which call failed.
- *Verified, rendering cost model:* the 1.8.9 dispatcher uploads chunk buffers on the main thread inside a time budget (`runChunkUploads(finishTimeNano)`), so slow GPUs/iGPUs show it as long frames during chunk bursts ([ChunkRenderDispatcher](https://github.com/Marcelektro/MavenMCP-1.8.9/blob/master/src/main/java/net/minecraft/client/renderer/chunk/ChunkRenderDispatcher.java)).

### What ATW should try

1. **Tier the video defaults** by GPU class and RAM (table in §5): Regions OFF on Intel/AMD iGPU and Apple silicon until an A/B on that hardware says otherwise; Fast graphics; Chunk Updates 1; AA/AF off.
   Expected (**estimate**): the largest single FPS/hitch change on a real iGPU; strong tier unchanged. Risk: Low. Confidence: Medium (Lunar's advice is first-party but not measured by us).
2. **GL 1281 gating:** reproduce on a scratch install: Regions ON, fast flight to force chunk bursts, `F3+A` reload, with and without a CTM pack ([#1950](https://github.com/sp614x/optifine/issues/1950) lists these triggers).
   If it reproduces, ship Regions as "ON only on known-good vendor/driver tuples" and log the first occurrence for support (the sibling note's R1 describes the diagnostic). Never silence the error.
   Gain: no FPS credit, avoids a stall and chat/log flood on affected machines. Risk: Medium (disabling Regions costs terrain FPS). Confidence: Medium.
3. **Do not claim the +62% for iGPUs.** It was measured on one 4070 PC; ATW has no iGPU measurement.

## 7. Not recommended (and why)

- **ZGC/Shenandoah/Java 21** for the game client (§1.3). **`DisableExplicitGC`** and **explicit-GC suppression mods** (§1, §5). **`MaxDirectMemorySize` or `ReservedCodeCacheSize` as memory savers** (§1).
- **Shrinking `-Xss`** to save RAM: Windows reserves rather than commits stacks (*inference*), so little to gain and deep recursion risk.
- **Un-guarded flags from blogs:** `-Xverify:none`, `AlwaysPreTouch`, `UseLargePages`, `-Xmn1G` in the source default string (§0).
- **Third-party aggregate advice on G1:** a web search returned articles that disagree on `G1NewSizePercent` direction (raise to 30–35 vs lower to 10). Only the Oracle guide and your own GC logs decide it.

## 8. Ranked top 10 for "potato first, headroom for more mods"

Ranking weighs expected benefit on weak PCs, evidence quality, effort and risk to the strong-PC FPS. **Gate G0 (the GraalVM EE licence, §0) is not a performance item but blocks items 4–5; resolve it first.**

| # | Experiment | Expected gain (estimate) | Risk | Effort | Confidence |
|---|---|---|---|---|---|
| 1 | **RAM-tiered heap and young cap**: tier A/B/C table, `G1MaxNewSizePercent`, `G1HeapRegionSize`, dedup off on B/C; remove `Xmn`/`PreTouch`/`LargePages`/`Xverify:none` from the source defaults | −0.8 GB resident on A, −1.4 to −2.5 GB max heap on B/C | Medium (OOM on big packs; more GCs) | M | Medium-High |
| 2 | **One attribution session** on a scratch copy: NMT, VMMap, `libgraal.PrintGC`, `-Xlog:gc*`; split the 7.1 GB into committed-untouched, resident, heap, libgraal, driver | Attribution only; decides items 4 and 8 | Low | S | High |
| 3 | **Hardware-tiered video/Lunar defaults**: Regions OFF on iGPU, Fast graphics, Chunk Updates 1, AA/AF off, entity distance Lowest, frame cap = refresh on B/C | Largest FPS/heat change on real iGPUs; fewer GCs | Low | S-M | Medium |
| 4 | **Compiler A/B for ≤ 4 cores**: `graal.CompilerConfiguration=community/economy`, lower `JVMCINativeLibraryThreadFraction`, `-UseJVMCICompiler`, `TieredStopAtLevel=1` | Lower RSS and compile CPU; possible −42 MB DLL | Medium (peak FPS) | M | Low-Medium |
| 5 | **jlink runtime image** (module set from `jdeps` plus a class-load trace) | −115 to −145 MB extracted, −40 to −70 MB ZIP | Medium (missing module on rare path) | M | High (works), Medium (size) |
| 6 | **Per-machine AppCDS** via `ArchiveClassesAtExit`, generated at first run, regenerated on jar change | Faster startup; tens of MB less private memory | Low | M | Medium / Low (benefit size) |
| 7 | **GL 1281 reproduction and Regions gating** | Avoids stalls/error floods on affected GPUs | Medium | M | Medium |
| 8 | **Allocation reduction at hot ATW/Lunar sites** (sibling note A1–A7) | Fewer GCs, matters most on tier B/C | Medium-High | M-L | Medium |
| 9 | **OpenJ9/Semeru spike** on one potato PC | Vendor claims 31–48% lower footprint on a server benchmark | High (agent/LWJGL/OptiFine compatibility; no libgraal) | L | Low |
| 10 | **`-Dorg.lwjgl.util.NoChecks=true`** and other tiny flag hygiene | 0–3% CPU | Low-Medium (crash instead of exception) | S | Low |

## 9. Unverified or open items

- Whether a redistributable (GFTC/CE) JDK 17 build with libgraal exists for Windows and Mac, and which licence applies to each 17.0.x build (§0).
- The actual `JVMCINativeLibraryThreadFraction` and isolate behaviour inside GraalVM EE 22.3.5; `-XX:+PrintFlagsFinal` on a scratch copy settles it.
- How much of the 2.3 GB off-heap is libgraal, driver or direct buffers (§3); every "unknown" size above is a guess until NMT/VMMap exist.
- Whether Lunar 1.8.9, Weave 1.4.1 and LWJGL 2 run on Java 21, and whether Lunar installs a native JVMTI agent that would disable CDS.
- OptiFine's actual `Expand VBO` code in the 1.8.9 build Lunar ships; public sources cover newer versions only.
- That `-Xverify:none` is deprecated in JDK 17 (recollection only).
- Windows stack commit behaviour for Java threads (`-Xss`), and the size of G1 auxiliary structures at 4 GB.
- Whether Lunar's own Max Unfocused FPS / Main Menu FPS settings are enabled in the ATW profile.

## Sources (grouped)

- JDK 17 docs: [G1 guide](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-g1-garbage-collector1.html), [G1 tuning](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-garbage-collector-tuning.html),
  [ergonomics](https://docs.oracle.com/en/java/javase/17/gctuning/ergonomics.html), [java command](https://docs.oracle.com/en/java/javase/17/docs/specs/man/java.html), [jlink](https://docs.oracle.com/en/java/javase/17/docs/specs/man/jlink.html),
  [CDS](https://docs.oracle.com/en/java/javase/17/vm/class-data-sharing.html), [NMT](https://docs.oracle.com/en/java/javase/17/troubleshoot/diagnostic-tools.html).
- OpenJDK: [JEP 346](https://openjdk.org/jeps/346), [JEP 350](https://openjdk.org/jeps/350), [JEP 377](https://openjdk.org/jeps/377), [JEP 379](https://openjdk.org/jeps/379), [JEP 439](https://openjdk.org/jeps/439),
  [JDK-8279366](https://bugs.openjdk.org/browse/JDK-8279366), [JDK-8284692](https://bugs.openjdk.org/browse/JDK-8284692), [JDK-8293019](https://bugs.openjdk.org/browse/JDK-8293019), [JDK-8294394](https://bugs.openjdk.org/browse/JDK-8294394),
  [g1_globals.hpp](https://github.com/openjdk/jdk17u/blob/master/src/hotspot/share/gc/g1/g1_globals.hpp), [compiler_globals.hpp](https://github.com/openjdk/jdk17u/blob/master/src/hotspot/share/compiler/compiler_globals.hpp),
  [jvmci_globals.hpp](https://github.com/openjdk/jdk/blob/0b8c9f6d2397dcb480dc5ae109607d86f2b15619/src/hotspot/share/jvmci/jvmci_globals.hpp), [JPLISAgent.c](https://github.com/openjdk/jdk17u/blob/master/src/java.instrument/share/native/libinstrument/JPLISAgent.c),
  [Bits.java](https://github.com/openjdk/jdk17u/blob/master/src/java.base/share/classes/java/nio/Bits.java), [Shenandoah wiki](https://wiki.openjdk.org/spaces/shenandoah/pages/25002018/Main).
- GraalVM: [JVM operations](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/operations/), [compiler options](https://docs.oracle.com/en/graalvm/jdk/17/docs/reference-manual/java/options/),
  [22.3 release notes](https://www.graalvm.org/release-notes/22_3/), [EE 22 release notes](https://docs.oracle.com/en/graalvm/enterprise/22/docs/release-notes/), [EE licensing/support](https://docs.oracle.com/en/graalvm/enterprise/22/docs/support/),
  [OTN licence](https://www.oracle.com/downloads/licenses/graalvm-otn-license.html), [GFTC](https://www.oracle.com/downloads/licenses/graal-free-license.html),
  issues [#7064](https://github.com/oracle/graal/issues/7064), [#7702](https://github.com/oracle/graal/issues/7702), [#9115](https://github.com/oracle/graal/issues/9115).
- Lunar, OptiFine, Weave: [Lunar FPS guide](https://support.lunarclient.com/solutions/how-to-fix-fps-issues-in-lunar-client), [Lunar patch notes #21](https://www.lunarclient.com/news/patch-notes-21),
  [OptiFine 1.8.9 M5 changelog](https://optifine.net/changelog?f=OptiFine_1.8.9_HD_U_M5.jar), [Weave Loader README](https://github.com/Weave-MC/Weave-Loader), [sp614x/optifine#1950](https://github.com/sp614x/optifine/issues/1950),
  [#6318](https://github.com/sp614x/optifine/issues/6318), [#2055](https://github.com/sp614x/optifine/issues/2055).
- 1.8.9 and LWJGL 2 source: [MCP 1.8.9 `Minecraft`](https://mc-packet-reference.netlify.app/1.8.9/source/net/minecraft/client/minecraft/), [ChunkRenderDispatcher](https://github.com/Marcelektro/MavenMCP-1.8.9/blob/master/src/main/java/net/minecraft/client/renderer/chunk/ChunkRenderDispatcher.java),
  [LWJGL `Sync.java`](https://github.com/LWJGL/lwjgl/blob/master/src/java/org/lwjgl/opengl/Sync.java), [`LWJGLUtil.java`](https://github.com/LWJGL/lwjgl/blob/master/src/java/org/lwjgl/LWJGLUtil.java), [PolyPatcher README](https://github.com/Polyfrost/PolyPatcher/blob/main/README.md).
- OpenJ9: [OpenJDK 17 results](https://eclipse.dev/openj9/performance/benchmark17/daytrader8_java17.html), [GC policies](https://eclipse.dev/openj9/docs/gc/).
- Windows: [VirtualAlloc](https://learn.microsoft.com/en-us/windows/win32/api/memoryapi/nf-memoryapi-virtualalloc), [VMMap](https://learn.microsoft.com/en-us/sysinternals/downloads/vmmap).
- Local evidence: [PVP_CROWD_TRANSITIONS.md](PVP_CROWD_TRANSITIONS.md), [PVP_BASELINE_PROFILE.md](PVP_BASELINE_PROFILE.md), [PVP_PATCHER_RESEARCH.md](PVP_PATCHER_RESEARCH.md),
  [potato-ideas-2026-12.md](potato-ideas-2026-12.md), [PACKAGE_SIZE.md](../../PACKAGE_SIZE.md), [ATW_RENDER_BOOST.md](../../../ATW_RENDER_BOOST.md).
