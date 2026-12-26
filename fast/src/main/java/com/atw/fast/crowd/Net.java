package com.atw.fast.crowd;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Under everything of ours that the game calls while it draws. The first error ends our part for good and is told once; from then on nothing of it is asked any more, and the game does
 * the work itself. A class or method that is missing counts too: another mod can come in a version we have never seen.
 */
public final class Net {
    private final Consumer<Throwable> tell;
    private boolean broken;

    public Net(Consumer<Throwable> tell) { this.tell = tell; }

    public boolean broken() { return broken; }

    public void stop(Throwable error) {
        if (broken) return;
        broken = true;
        tell.accept(error);
    }

    /** The answer, or otherwise when there is none. */
    public boolean ask(BooleanSupplier question, boolean otherwise) {
        if (broken) return otherwise;
        try { return question.getAsBoolean(); }
        catch (RuntimeException | LinkageError error) { stop(error); return otherwise; }
    }

    public void run(Runnable work) {
        if (broken) return;
        try { work.run(); }
        catch (RuntimeException | LinkageError error) { stop(error); }
    }
}
