package com.atw.rebrand.marks;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** What a service said about players, a no as much as a yes, for some minutes. */
final class Answers {
    private static final int MANY = 2000;
    private final Map<UUID, Answer> all = new ConcurrentHashMap<>();
    private final long yes, no;

    private record Answer(boolean on, long until) {}

    Answers(long yes, long no) {
        this.yes = yes;
        this.no = no;
    }

    void put(UUID id, boolean on, long now) {
        if (all.size() >= MANY) all.values().removeIf(each -> each.until < now);
        if (all.size() >= MANY) all.clear();
        all.put(id, new Answer(on, now + (on ? yes : no)));
    }

    /** A yes holds while it is asked again. */
    boolean on(UUID id, long now) {
        Answer answer = all.get(id);
        return answer != null && answer.on && now < answer.until + yes;
    }

    boolean due(UUID id, long now) {
        Answer answer = all.get(id);
        return answer == null || now >= answer.until;
    }
}
