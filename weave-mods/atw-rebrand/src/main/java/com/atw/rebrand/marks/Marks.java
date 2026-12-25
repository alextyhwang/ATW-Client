package com.atw.rebrand.marks;

import com.atw.rebrand.look.Account;
import com.atw.rebrand.look.ProfileApi;
import com.atw.rebrand.skin.Theme;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The marks beside players' names that say which client they use (docs/CLIENT_MARKS.md). A name being drawn only reads what is known here.
 * Whom to ask about is looked at once a second, and the asking is on a thread of its own.
 */
public final class Marks {
    /** Off until Alex has decided whether every player's game may ask Dawn (docs/CLIENT_MARKS.md). */
    private static final boolean DAWN = Boolean.getBoolean("atw.marks.dawn");
    private static final Map<UUID, Mark> SHOWN = new ConcurrentHashMap<>();
    /** Whom Lunar itself told this game about. Asked on the game's thread only. */
    public static Predicate<UUID> lunar = id -> false;

    private static ExecutorService worker;
    private static AtwService atw;
    private static DawnPresence dawn;
    private static boolean on;

    private Marks() {}

    /** The mark beside this player's name, or null. */
    public static Mark of(UUID id) { return id == null ? null : SHOWN.get(id); }

    public static boolean any() { return !SHOWN.isEmpty(); }

    /** Once a second on the game's thread, with everybody in the list and in sight; empty in the menus. */
    public static void tick(Set<UUID> around, UUID self, Supplier<Account> account) {
        boolean wanted = Theme.marks();
        if (!wanted && !on) return;
        if (worker == null) start();
        // Players have ids of version 4. Hypixel's figures and disguises, and names without an account, do not.
        Set<UUID> others = new HashSet<>();
        if (wanted) for (UUID id : around) if (id != null && id.version() == 4 && !id.equals(self)) others.add(id);
        on = wanted;
        long now = CLOCK.getAsLong();
        Set<UUID> rest = new HashSet<>();
        for (UUID id : others) {
            Mark mark = atw != null && atw.answers.on(id, now) ? Mark.ATW : lunar.test(id) ? Mark.LUNAR : dawn != null && dawn.answers.on(id, now) ? Mark.DAWN : null;
            if (mark == null) SHOWN.remove(id); else SHOWN.put(id, mark);
            if (mark == null || mark == Mark.DAWN) rest.add(id);
        }
        SHOWN.keySet().removeIf(id -> !others.contains(id) && !id.equals(self));
        if (self != null) if (others.isEmpty()) SHOWN.remove(self); else SHOWN.put(self, Mark.ATW);
        worker.execute(() -> {
            try {
                if (atw != null) if (wanted) atw.step(others, String.valueOf(self), account); else atw.hangUp();
                if (dawn != null) dawn.step(rest);
            } catch (RuntimeException unusual) { log("asking failed: " + unusual.getClass().getSimpleName()); }
        });
    }

    private static final LongSupplier CLOCK = () -> System.nanoTime() / 1_000_000;

    /** Never with an address: it is in no log. */
    private static void log(String words) { System.out.println("[ATW] Client marks: " + words); }

    private static void start() {
        worker = Executors.newSingleThreadExecutor(job -> {
            Thread thread = new Thread(job, "ATW Client Marks");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        HttpClient[] client = {null};
        Supplier<HttpClient> web = () -> client[0] != null ? client[0] : (client[0] = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        URI address = address();
        if (address != null) {
            boolean here = "127.0.0.1".equals(address.getHost());
            String test = System.getProperty("atw.look.test");
            // A service on this computer never brings the real token into play.
            ProfileApi api = !here ? ProfileApi.live() : test == null ? null : ProfileApi.test(test, 20);
            atw = new AtwService(ear -> new Call(web.get(), address, ear), who -> api == null || !api.isTest() && !who.signedIn() ? null : api.certificate(who), CLOCK, worker);
        }
        if (DAWN) dawn = new DawnPresence(id -> dawn(web.get(), id), CLOCK, worker);
    }

    /** From a file of the package, so that it is neither in the repository nor on Java's command line. */
    private static URI address() {
        try {
            String file = System.getProperty("atw.marks");
            if (file == null) return null;
            URI address = URI.create(Files.readString(Paths.get(file)).trim());
            if ("wss".equals(address.getScheme()) || "ws".equals(address.getScheme()) && "127.0.0.1".equals(address.getHost())) return address;
        } catch (java.io.IOException | RuntimeException absent) { }
        log("only what Lunar says, because there is no address for ATW's");
        return null;
    }

    private static CompletableFuture<Boolean> dawn(HttpClient web, UUID id) {
        String at = System.getProperty("atw.marks.dawn.test", "https://api.dawn.gg");
        return web.sendAsync(HttpRequest.newBuilder(URI.create(at + "/v2/profile/client-presence/" + id)).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(answer -> answer.statusCode() != 200 ? null : new JsonParser().parse(answer.body()).getAsJsonObject().get("onDawn").getAsBoolean());
    }

    /** One connection to our service. */
    private static final class Call implements AtwService.Line, WebSocket.Listener {
        private final StringBuilder part = new StringBuilder();
        private final AtwService.Ear ear;
        private final WebSocket socket;

        Call(HttpClient web, URI address, AtwService.Ear ear) throws Exception {
            this.ear = ear;
            CompletableFuture<WebSocket> made = web.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(address, this);
            socket = made.get(15, TimeUnit.SECONDS);
        }

        @Override public void say(String words) throws Exception { socket.sendText(words, true).get(10, TimeUnit.SECONDS); }

        @Override public void hangUp() {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "").whenComplete((done, error) -> CompletableFuture.delayedExecutor(3, TimeUnit.SECONDS).execute(socket::abort));
        }

        @Override public CompletionStage<?> onText(WebSocket from, CharSequence words, boolean last) {
            part.append(words);
            if (part.length() > 100_000) { from.abort(); ear.gone(); return null; }
            if (last) {
                ear.hear(part.toString());
                part.setLength(0);
            }
            from.request(1);
            return null;
        }

        @Override public CompletionStage<?> onClose(WebSocket from, int code, String reason) { ear.gone(); return null; }

        @Override public void onError(WebSocket from, Throwable error) { ear.gone(); }
    }
}
