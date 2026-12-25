package com.atw.rebrand.marks;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Who is on Dawn, which Feather became, from the address Dawn documents as public: https://dawn.gg/servers/docs/rewards-api#presence.
 * It takes one player at a time, so only those without another mark are asked about, slowly.
 */
final class DawnPresence {
    static final long EVERY = 1_500, FIRST_WAIT = 60_000, MOST_WAIT = 1_800_000;

    final Answers answers = new Answers(900_000, 900_000);
    private final Function<UUID, CompletableFuture<Boolean>> ask;
    private final LongSupplier clock;
    private final Executor thread;
    private long next, wait = FIRST_WAIT;
    private boolean busy;

    DawnPresence(Function<UUID, CompletableFuture<Boolean>> ask, LongSupplier clock, Executor thread) {
        this.ask = ask;
        this.clock = clock;
        this.thread = thread;
    }

    void step(Set<UUID> around) {
        long now = clock.getAsLong();
        if (busy || now < next) return;
        for (UUID id : around) if (answers.due(id, now)) {
            busy = true;
            next = now + EVERY;
            ask.apply(id).whenCompleteAsync((on, error) -> {
                busy = false;
                if (error == null && on != null) {
                    answers.put(id, on, clock.getAsLong());
                    wait = FIRST_WAIT;
                } else {
                    next = clock.getAsLong() + wait;
                    wait = Math.min(wait * 2, MOST_WAIT);
                }
            }, thread);
            return;
        }
    }
}
