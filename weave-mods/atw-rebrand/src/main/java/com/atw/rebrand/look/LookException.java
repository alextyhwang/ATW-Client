package com.atw.rebrand.look;

/** Carries only a kind and a status code, so nothing private can reach a log through it. No cause is kept. */
final class LookException extends Exception {
    final Problem problem;
    final int status, waitSeconds;

    LookException(Problem problem, int status, int waitSeconds) {
        super(problem + (status == 0 ? "" : " (HTTP " + status + ")"));
        this.problem = problem; this.status = status; this.waitSeconds = waitSeconds;
    }

    LookException(Problem problem) { this(problem, 0, 0); }
}
