package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finished models, kept as long as somebody shows them: the corners of each thing with each of its textures, once. T is what the game calls a way of drawing (its render type),
 * F the layout of corners. The game's side only writes the corners and gives each {@link Store} a buffer on the graphics card.
 */
public final class Shelf<T, F> {
    /** One thing as it can be asked for: shining or not, in these colors, or only its outline. */
    public static final class Look {
        final Object kind;
        final int[] tints;
        private Object[] parts;
        /** Cannot be kept, the game has to draw it. */
        public boolean never;
        /** Numbers of its models, or null as long as nobody has made them. */
        public int[] models;
        private int asked, frame;
        private Look next;
        Look(Object kind, int[] tints) { this.kind = kind; this.tints = tints; }
        public int[] tints() { return tints; }
        /** What is only there for a moment is not worth keeping: true from the third time on. */
        public boolean wanted() { return ++asked > 2; }
    }

    /** The corners of one thing with one texture. */
    public static final class Model<T, F> {
        public final T type;
        public final Store<F> store;
        /** Counted in corners. */
        public final int first, corners;
        /** Smallest x y z, then largest. */
        public final float[] box;
        Model(T type, Store<F> store, int first, int corners, float[] box) { this.type = type; this.store = store; this.first = first; this.corners = corners; this.box = box; }
    }

    /** All corners of one layout. */
    public static final class Store<F> {
        public final F layout;
        private byte[] data = new byte[1 << 16];
        private int end, sent;
        /** The game's buffer. */
        public Object buffer;
        Store(F layout) { this.layout = layout; }
        public int end() { return end; }
        public int room() { return data.length; }
        /** Where {@link #fresh} begins, 0 after a new buffer. */
        public int sent() { return sent; }
        public void again() { sent = 0; }
        public boolean waiting() { return sent < end; }
        public ByteBuffer fresh() {
            ByteBuffer more = ByteBuffer.allocateDirect(end - sent).put(data, sent, end - sent);
            more.flip();
            sent = end;
            return more;
        }
    }

    private static final int MOST = 24 << 20, IDLE = 1200, KINDS = 60;
    private final Map<Object, Look> looks = new IdentityHashMap<Object, Look>();
    private final List<Model<T, F>> models = new ArrayList<Model<T, F>>();
    private final List<Store<F>> stores = new ArrayList<Store<F>>();
    private int frame, longest;

    /** For versions where a finished model has one list of faces that never changes: what is that list, compared by identity. */
    public Look look(Object what, Object kind, int[] tints) { return look(what, null, kind, tints); }

    /** For versions where whoever holds something fills a list of their own anew each time: only the faces in it say what it is, each compared by identity. */
    public Look lookInto(List<?> faces, Object kind, int[] tints) { return look(faces.get(0), faces, kind, tints); }

    private static boolean same(Object[] parts, List<?> faces) {
        if (faces == null) return true;
        if (parts.length != faces.size()) return false;
        for (int i = 0; i < parts.length; i++) if (parts[i] != faces.get(i)) return false;
        return true;
    }

    private Look look(Object what, List<?> faces, Object kind, int[] tints) {
        Look first = looks.get(what);
        int many = 0;
        for (Look look = first; look != null; look = look.next, many++)
            if (look.kind.equals(kind) && Arrays.equals(look.tints, tints) && same(look.parts, faces)) { look.frame = frame; return look; }
        Look look = new Look(kind, tints.clone());
        look.frame = frame;
        look.parts = faces == null ? null : faces.toArray();
        // Somebody changes the colors all the time.
        look.never = many >= KINDS;
        if (look.never) return look;
        look.next = first;
        looks.put(what, look);
        return look;
    }

    /** Puts a model there and says its number, or -1 when there is no more room. */
    public int put(T type, F layout, int cornerSize, ByteBuffer corners, float[] box) {
        Store<F> store = null;
        for (Store<F> s : stores) if (s.layout == layout) store = s;
        if (store == null) stores.add(store = new Store<F>(layout));
        int size = corners.remaining();
        if (store.end + size > MOST) return -1;
        if (store.end + size > store.data.length) store.data = Arrays.copyOf(store.data, Math.max(store.data.length * 2, store.end + size));
        corners.get(store.data, store.end, size);
        models.add(new Model<T, F>(type, store, store.end / cornerSize, size / cornerSize, box));
        store.end += size;
        longest = Math.max(longest, size / cornerSize);
        return models.size() - 1;
    }

    public Model<T, F> model(int number) { return models.get(number); }
    public int models() { return models.size(); }
    public List<Store<F>> stores() { return stores; }
    /** Corners of the longest model. */
    public int longest() { return longest; }

    /** After each frame. True when much of it has not been seen for a while, as after a change of resource packs: then close the buffers and {@link #clear}. */
    public boolean stale() {
        if (++frame % IDLE != 0) return false;
        int idle = 0, all = 0;
        for (Look first : looks.values()) for (Look look = first; look != null; look = look.next) { all++; if (frame - look.frame > IDLE) idle++; }
        return idle * 2 > all;
    }

    public void clear() {
        looks.clear();
        models.clear();
        stores.clear();
        longest = 0;
    }
}
