package com.atw.rebrand.look;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * What the account wears, and changing it: the engine of the game's Skin page and, through
 * {@link LookService}, of the launcher's. One thread does all the work in order; the page's thread
 * only reads {@link #state()} and starts things. Looking at skins and capes never sends anything:
 * only {@link #wear(SkinImage)} and {@link #wearCape(String)} do.
 */
public final class Look {
    /** The service allows 20 uploads a minute, and punishes accounts that keep going over. */
    static final long BETWEEN_CHANGES = 3_500, FRESH = 5 * 60_000, LOOK_AGAIN = 1_000;

    /** What a change did, for the player in the world. cape is null when none is worn. */
    public record Change(boolean skinChanged, SkinImage skin, boolean capeChanged, BufferedImage cape) {}

    /** One skin of the list. Only the included ones have a name. */
    public record Choice(String name, SkinImage skin) {}

    /**
     * One moment of the page. doing is the running job in words, or null; problem and done are how the last
     * one ended. profile is null until it has loaded; skin is null while its picture is missing.
     */
    public record State(String doing, Problem problem, String done, long waitUntil, Profile profile, SkinImage skin,
                        Map<String, BufferedImage> capes, List<Choice> skins, SkinImage opened) {
        State doing(String now) { return new State(now, null, null, waitUntil, profile, skin, capes, skins, opened); }

        State failed(Problem why, long until) { return new State(null, why, null, until, profile, skin, capes, skins, opened); }

        State done(String what) { return new State(null, null, what, waitUntil, profile, skin, capes, skins, opened); }

        State with(Profile p, SkinImage s) { return new State(doing, problem, done, waitUntil, p, s, capes, skins, opened); }

        State capes(Map<String, BufferedImage> pictures) { return new State(doing, problem, done, waitUntil, profile, skin, pictures, skins, opened); }

        State skins(List<Choice> list) { return new State(doing, problem, done, waitUntil, profile, skin, capes, list, opened); }

        State opened(SkinImage file) { return new State(doing, problem, done, waitUntil, profile, skin, capes, skins, file); }

        public boolean busy() { return doing != null; }
    }

    private static final String LOADING = "Loading your skin and capes...";
    private static final State EMPTY = new State(null, null, null, 0, null, null, Map.of(), List.of(), null);

    private final ProfileApi api;
    private final Supplier<Account> account;
    private final IncludedSkins included;
    private final SkinList skins;
    /** Removed a moment ago; the file is still being written. */
    private final Set<Choice> leaving = ConcurrentHashMap.newKeySet();
    /** Touched after every change, so the launcher and the game notice each other's. */
    private final Path stamp;
    private final Consumer<Change> changed;
    private final LongSupplier clock;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "ATW look");
        thread.setDaemon(true);
        return thread;
    });
    private volatile State state = EMPTY;
    private String owner;
    private long loaded, looked, lastChange = Long.MIN_VALUE / 2;
    private volatile long stamped;

    /** root is the package's folder. account is asked right before each request, so a token is never kept here. changed runs on the worker. */
    public Look(ProfileApi api, Supplier<Account> account, Path root, Consumer<Change> changed) { this(api, account, root, changed, System::currentTimeMillis); }

    Look(ProfileApi api, Supplier<Account> account, Path root, Consumer<Change> changed, LongSupplier clock) {
        Path folder = root.resolve("config/skins");
        this.api = api; this.account = account; this.stamp = folder.resolve("changed"); this.changed = changed; this.clock = clock;
        included = new IncludedSkins(root);
        skins = new SkinList(folder, included);
    }

    public State state() { return state; }

    /** The skins to pick from now. */
    public List<Choice> skins() {
        List<Choice> list = state.skins;
        return leaving.isEmpty() ? list : list.stream().filter(each -> !leaving.contains(each)).toList();
    }

    boolean removing() { return !leaving.isEmpty(); }

    /** Minecraft's own Steve, or Alex with slim arms, or null. */
    SkinImage own(boolean slim) { return included.own(slim); }

    /** Seconds until the service may be asked again, or 0. */
    public int waiting() { return (int) Math.max(0, (state.waitUntil - clock.getAsLong() + 999) / 1000); }

    /** Milliseconds until a change can be sent again. */
    public long pause() { return Math.max(0, Math.max(state.waitUntil, lastChange + BETWEEN_CHANGES) - clock.getAsLong()); }

    /** True when a change can be sent: loaded, nothing running, and no waiting time left. */
    public boolean ready() {
        State now = state;
        return !now.busy() && now.profile != null && pause() == 0;
    }

    /** What the page says, or null for nothing. Looking again now and then is not worth a word. */
    public String message(State now) {
        if (now.busy()) return now.profile != null && now.doing.equals(LOADING) ? null : now.doing;
        if (now.problem == null) return now.done;
        int waiting = waiting();
        return now.problem.text + (now.problem != Problem.RATE_LIMITED ? "" : waiting > 0 ? " Minecraft asks you to wait " + waiting + " seconds." : " You can try again now.");
    }

    /** Call while the page shows. Loads once, then again for another account, after a few minutes, or when the other program changed something. */
    public synchronized void open() {
        String id = account.get().id;
        boolean same = id.equals(owner);
        if (same && state.busy()) return;
        boolean look = same && clock.getAsLong() - looked >= LOOK_AGAIN;
        if (look) looked = clock.getAsLong();
        if (same && (state.problem != null || clock.getAsLong() - loaded < FRESH && !(look && stamp.toFile().lastModified() != stamped))) {
            if (look && skins.changed()) worker.execute(this::list);
            return;
        }
        if (!same) state = EMPTY;
        load(id);
    }

    /** On the worker. The list needs no answer from Minecraft. */
    private void list() {
        List<Choice> now = skins.all();
        synchronized (this) { state = state.skins(now); }
    }

    /** Takes a skin out of the list for good. What the account wears stays as it is. */
    public void remove(Choice choice) {
        if (!leaving.add(choice)) return;
        worker.execute(() -> {
            skins.remove(choice);
            list();
            leaving.remove(choice);
        });
    }

    private void stamp() {
        try {
            Files.write(stamp, new byte[0]);
            stamped = stamp.toFile().lastModified();
        } catch (IOException unwritable) { /* The other page then notices after a few minutes. */ }
    }

    /** The button beside a failure. */
    public synchronized void again() {
        if (!state.busy() && waiting() == 0) load(account.get().id);
    }

    private void load(String id) {
        owner = id;
        loaded = looked = clock.getAsLong();
        stamped = stamp.toFile().lastModified();
        state = state.doing(LOADING);
        run(id, () -> {
            state = state.skins(skins.all());
            Profile profile = api.profile(signedIn(id));
            SkinImage skin = SkinImage.DEFAULT;
            if (profile.skinUrl() != null) try {
                skin = SkinImage.read(api.picture(profile.skinUrl())).withArms(profile.slim());
                skins.seen(skin);
            } catch (LookException | IOException missing) { skin = null; }
            require(id);
            state = state.with(profile, skin).skins(skins.all());
            pictures(profile);
            require(id);
            state = state.done(null);
        });
    }

    private void pictures(Profile profile) {
        Map<String, BufferedImage> capes = new HashMap<>(state.capes);
        for (Profile.Cape cape : profile.capes()) if (cape.url() != null && !capes.containsKey(cape.id())) try {
            capes.put(cape.id(), SkinImage.cape(api.picture(cape.url())));
            state = state.capes(Map.copyOf(capes));
        } catch (LookException | IOException missing) {
            // Its tile keeps the name, and it can still be worn.
        }
    }

    /** Reads a chosen file for the preview. Sends nothing. */
    public synchronized void openFile(Path file) {
        if (state.busy()) return;
        state = state.doing("Opening the file...");
        run(owner, () -> {
            try {
                if (Files.size(file) > SkinImage.MOST_BYTES) throw new SkinImage.Unusable("This file is too large for a skin.");
                state = state.opened(SkinImage.read(Files.readAllBytes(file))).done(null);
            } catch (SkinImage.Unusable reason) {
                state = state.done(reason.getMessage());
            } catch (IOException | SecurityException unreadable) {
                state = state.done("This file could not be opened.");
            }
        });
    }

    /** Sends the skin, or goes back to Minecraft's own for {@link SkinImage#DEFAULT}. */
    public synchronized void wear(SkinImage skin) {
        if (!ready() || skin.same(state.skin)) return;
        String id = owner;
        start("Changing your skin...");
        run(id, () -> {
            Account who = signedIn(id);
            Profile answer = skin.png == null ? api.resetSkin(who) : api.upload(who, skin);
            boolean kept = skins.chosen(skin);
            stamp();
            state = state.with(answer == null ? state.profile : answer, skin).skins(skins.all()).opened(null)
                    .done(kept ? "Skin changed. Other players see it after you rejoin a server." : "Skin changed, but it could not be kept in the list.");
            changed.accept(new Change(true, skin, false, null));
        });
    }

    /** Wears a cape the account owns, or none for null. */
    public synchronized void wearCape(String cape) {
        if (!ready() || java.util.Objects.equals(cape, state.profile.wornCape())) return;
        String id = owner;
        start(cape == null ? "Taking your cape off..." : "Changing your cape...");
        run(id, () -> {
            Account who = signedIn(id);
            Profile answer = cape == null ? api.hideCape(who) : api.wearCape(who, cape);
            Profile now = answer == null ? worn(state.profile, cape) : answer;
            stamp();
            state = state.with(now, state.skin).done(cape == null ? "Cape taken off. Other players see it after you rejoin a server." : "Cape changed. Other players see it after you rejoin a server.");
            changed.accept(new Change(false, null, true, cape == null ? null : state.capes.get(cape)));
        });
    }

    private void start(String what) {
        lastChange = clock.getAsLong();
        state = state.doing(what);
    }

    private static Profile worn(Profile profile, String cape) {
        return new Profile(profile.id(), profile.name(), profile.skinUrl(), profile.slim(),
                profile.capes().stream().map(c -> new Profile.Cape(c.id(), c.name(), c.url(), c.id().equals(cape))).toList());
    }

    /** The session as it is now. Another account may have signed in since the page was drawn. */
    private Account signedIn(String id) throws LookException {
        Account now = account.get();
        if (!now.signedIn()) throw new LookException(Problem.SIGNED_OUT);
        if (!now.id.equals(id)) throw new Replaced();
        return now;
    }

    private void require(String id) { if (!id.equals(owner)) throw new Replaced(); }

    /** The page belongs to someone else by now; what was being done no longer matters. */
    private static final class Replaced extends RuntimeException {
        Replaced() { super(null, null, false, false); }
    }

    private interface Job { void run() throws LookException; }

    private void run(String id, Job job) {
        worker.execute(() -> {
            if (!java.util.Objects.equals(id, owner)) return;
            try { job.run(); }
            catch (LookException failed) {
                if (!java.util.Objects.equals(id, owner)) return;
                System.out.println("[ATW Rebrand] Skin page: " + failed.getMessage());
                state = state.failed(failed.problem, failed.waitSeconds == 0 ? state.waitUntil : clock.getAsLong() + failed.waitSeconds * 1000L);
            } catch (Replaced other) {
                synchronized (this) { if (java.util.Objects.equals(id, owner)) { owner = null; state = EMPTY; } }
            } catch (RuntimeException | LinkageError unexpected) {
                // Only the kind: a message could quote what was being sent.
                System.out.println("[ATW Rebrand] Skin page: " + unexpected.getClass().getName());
                state = state.failed(Problem.SERVICE, state.waitUntil);
            }
        });
    }
}
