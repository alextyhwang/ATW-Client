package com.atw.rebrand.marks;

import com.atw.rebrand.look.Account;
import com.atw.rebrand.look.Certificate;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Who is on ATW, from our own service (services/marks). The open connection says that this player is; a question names the players around.
 * Everything here runs on one thread, never on the game's. The pauses keep a thousand players within what the service may use in a day.
 */
final class AtwService {
    interface Line {
        void say(String words) throws Exception;

        void hangUp();
    }

    /** May be called from any thread; Marks brings it to ours. */
    interface Ear {
        void hear(String words);

        void gone();
    }

    interface Phone { Line call(Ear ear) throws Exception; }

    /** Null without an account. Blocks. */
    interface Proof { Certificate of(Account account) throws Exception; }

    static final int MOST = 200, BURST = 6;
    static final long REFILL = 90_000, GATHER = 2_000, PING = 120_000, PATIENCE = 20_000, LINGER = 60_000, FIRST_WAIT = 30_000, MOST_WAIT = 1_800_000, PROOF_AGAIN = 600_000, PROOF_LEFT = 600_000;

    final Answers answers = new Answers(600_000, 300_000);
    private final Phone phone;
    private final Proof proof;
    private final LongSupplier clock;
    private final java.util.concurrent.Executor thread;

    private Line line;
    private int calls;
    private String nonce, self;
    private Certificate certificate;
    private boolean said, accepted, refused;
    private Set<UUID> asked;
    /** Since when something is owed an answer, or 0. */
    private long owed;
    private long pinged, played, again, wait = FIRST_WAIT, proofAt, gathering, tokensAt;
    private double tokens = BURST;

    AtwService(Phone phone, Proof proof, LongSupplier clock, java.util.concurrent.Executor thread) {
        this.phone = phone;
        this.proof = proof;
        this.clock = clock;
        this.thread = thread;
    }

    /** About once a second. around is empty where nobody else is. */
    void step(Set<UUID> around, String player, Supplier<Account> account) {
        long now = clock.getAsLong();
        boolean playing = !around.isEmpty();
        if (playing) played = now;
        if (!player.equals(self)) {
            // Another account: whoever was here before is not any more.
            self = player;
            certificate = null;
            refused = false;
            proofAt = 0;
            hangUp();
        }
        if (line == null) {
            if (playing && now >= again) call(now);
            return;
        }
        if (!playing && now - played > LINGER) { hangUp(); return; }
        if (owed != 0 && now - owed > PATIENCE) { failed(); return; }
        if (nonce == null) return;
        try {
            if (now - pinged >= PING) say("ping", now);
            if (!playing) return;
            if (!said && !refused) introduce(now, account);
            if (asked == null) ask(around, now);
        } catch (Exception broken) { failed(); }
    }

    /** The switch is off, or the game leaves. */
    void hangUp() {
        if (line != null) line.hangUp();
        line = null;
        nonce = null;
        asked = null;
        said = accepted = false;
        owed = 0;
        calls++;
    }

    private void call(long now) {
        hangUp();
        int mine = calls;
        try {
            line = phone.call(new Ear() {
                @Override public void hear(String words) { thread.execute(() -> { if (mine == calls) heard(words); }); }

                @Override public void gone() { thread.execute(() -> { if (mine == calls) failed(); }); }
            });
            owed = pinged = now;
        } catch (Exception offline) { failed(); }
    }

    private void failed() {
        // A proof our service does not take will not get better: from now on as a guest, who sees marks and has none.
        if (said && !accepted) refused = true;
        hangUp();
        // Not everybody comes back in the same second after a fault.
        again = clock.getAsLong() + (long) (wait * (.5 + Math.random()));
        wait = Math.min(wait * 2, MOST_WAIT);
    }

    private void introduce(long now, Supplier<Account> account) throws Exception {
        if (certificate == null || certificate.until - System.currentTimeMillis() < PROOF_LEFT) {
            if (now < proofAt) return;
            proofAt = now + PROOF_AGAIN;
            certificate = null;
            try { certificate = proof.of(account.get()); } catch (Exception later) { return; }
            if (certificate == null) return;
        }
        JsonObject me = new JsonObject(), out = new JsonObject();
        me.addProperty("id", certificate.id);
        me.addProperty("until", certificate.until);
        me.addProperty("key", certificate.key);
        me.addProperty("sig", certificate.sig);
        me.addProperty("proof", certificate.sign("atw-marks:" + nonce + ":" + certificate.id));
        out.add("me", me);
        said = true;
        say(out.toString(), now);
    }

    private void ask(Set<UUID> around, long now) throws Exception {
        Set<UUID> due = new LinkedHashSet<>();
        for (UUID id : around) if (due.size() < MOST && answers.due(id, now)) due.add(id);
        if (due.isEmpty()) { gathering = 0; return; }
        // Players come in groups: a moment later one question does for all.
        if (gathering == 0) gathering = now;
        if (now - gathering < GATHER) return;
        tokens = Math.min(BURST, tokens + (now - tokensAt) / (double) REFILL);
        tokensAt = now;
        if (tokens < 1) return;
        tokens--;
        gathering = 0;
        JsonArray ids = new JsonArray();
        for (UUID id : due) ids.add(new com.google.gson.JsonPrimitive(plain(id)));
        JsonObject out = new JsonObject();
        out.add("who", ids);
        asked = due;
        say(out.toString(), now);
    }

    /** Everything said is answered. */
    private void say(String words, long now) throws Exception {
        line.say(words);
        pinged = now;
        if (owed == 0) owed = now;
    }

    private void heard(String words) {
        long now = clock.getAsLong();
        owed = 0;
        if (words.equals("pong")) return;
        try {
            JsonObject from = new JsonParser().parse(words).getAsJsonObject();
            if (from.has("nonce")) nonce = from.get("nonce").getAsString();
            if (from.has("me")) accepted = true;
            if (from.has("on") && asked != null) {
                Set<String> on = new java.util.HashSet<>();
                for (JsonElement each : from.getAsJsonArray("on")) on.add(each.getAsString());
                for (UUID id : asked) answers.put(id, on.contains(plain(id)), now);
                asked = null;
                wait = FIRST_WAIT;
            }
        } catch (RuntimeException nonsense) { failed(); }
    }

    static String plain(UUID id) { return id.toString().replace("-", ""); }
}
