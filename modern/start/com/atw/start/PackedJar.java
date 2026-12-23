package com.atw.start;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** A jar in memory. Writing it again copies what did not change as it is packed, so only changed files cost time. */
final class PackedJar {
    /** data is where the packed bytes start. */
    record Entry(String name, int method, int time, int crc, int packed, int size, int data) {}

    private final byte[] bytes;
    final Map<String, Entry> entries = new LinkedHashMap<>();

    PackedJar(Path file) throws IOException {
        bytes = Files.readAllBytes(file);
        ByteBuffer all = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int end = bytes.length - 22;
        while (end >= 0 && all.getInt(end) != 0x06054b50) end--;
        try {
            if (end < 0) throw new IndexOutOfBoundsException();
            int count = all.getShort(end + 10) & 0xffff, at = all.getInt(end + 16);
            if (count == 0xffff || at == -1) throw new IOException("The jar is too large: " + file);
            for (int i = 0; i < count; i++) {
                if (all.getInt(at) != 0x02014b50) throw new IndexOutOfBoundsException();
                int names = all.getShort(at + 28) & 0xffff, local = all.getInt(at + 42);
                String name = new String(bytes, at + 46, names, StandardCharsets.UTF_8);
                int data = local + 30 + (all.getShort(local + 26) & 0xffff) + (all.getShort(local + 28) & 0xffff);
                Entry entry = new Entry(name, all.getShort(at + 10) & 0xffff, all.getInt(at + 12), all.getInt(at + 16), all.getInt(at + 20), all.getInt(at + 24), data);
                if (entry.packed < 0 || entry.size < 0 || data < 0 || data + entry.packed > bytes.length || entry.method != 0 && entry.method != 8) throw new IndexOutOfBoundsException();
                entries.put(name, entry);
                at += 46 + names + (all.getShort(at + 30) & 0xffff) + (all.getShort(at + 32) & 0xffff);
            }
        } catch (IndexOutOfBoundsException damaged) {
            throw new IOException("Not a jar, or a damaged one: " + file);
        }
    }

    byte[] read(Entry entry) throws IOException {
        byte[] out = new byte[entry.size];
        if (entry.method == 0) {
            System.arraycopy(bytes, entry.data, out, 0, entry.size);
        } else {
            Inflater inflater = new Inflater(true);
            try {
                inflater.setInput(bytes, entry.data, entry.packed);
                int have = 0, more;
                while (have < out.length && (more = inflater.inflate(out, have, out.length - have)) > 0) have += more;
                if (have != out.length) throw new IOException("Damaged in the jar: " + entry.name);
            } catch (DataFormatException damaged) {
                throw new IOException("Damaged in the jar: " + entry.name);
            } finally {
                inflater.end();
            }
        }
        if (sum(out) != entry.crc) throw new IOException("Damaged in the jar: " + entry.name);
        return out;
    }

    private static int sum(byte[] data) {
        CRC32 sum = new CRC32();
        sum.update(data);
        return (int) sum.getValue();
    }

    private static byte[] pack(byte[] data) {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            byte[] out = new byte[data.length + data.length / 1000 + 64];
            int size = 0;
            while (!deflater.finished()) size += deflater.deflate(out, size, out.length - size);
            return java.util.Arrays.copyOf(out, size);
        } finally {
            deflater.end();
        }
    }

    /** The same jar with these files in place of its own. New ones come last, with the oldest date a jar can have. */
    void write(Path file, Map<String, byte[]> changed) throws IOException {
        List<Entry> list = new ArrayList<>();
        Map<String, byte[]> fresh = new LinkedHashMap<>(changed);
        int at = 0;
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file), 1 << 20)) {
            for (Entry entry : entries.values()) {
                byte[] data = fresh.remove(entry.name);
                at = put(out, list, at, entry, data);
            }
            for (Map.Entry<String, byte[]> each : fresh.entrySet())
                at = put(out, list, at, new Entry(each.getKey(), 8, 0x210000, 0, 0, 0, 0), each.getValue());
            int directory = at;
            for (Entry entry : list) {
                byte[] name = entry.name.getBytes(StandardCharsets.UTF_8);
                out.write(little(46).putInt(0x02014b50).putShort((short) 20).put(about(entry, name.length)).putShort((short) 0).putShort((short) 0).putShort((short) 0)
                    .putInt(0).putInt(entry.data).array());
                out.write(name);
                at += 46 + name.length;
            }
            out.write(little(22).putInt(0x06054b50).putInt(0).putShort((short) list.size()).putShort((short) list.size()).putInt(at - directory).putInt(directory).putShort((short) 0).array());
        }
    }

    /** Here data of an entry is where its header starts. */
    private int put(OutputStream out, List<Entry> list, int at, Entry like, byte[] data) throws IOException {
        byte[] packed = data == null ? null : like.method == 0 ? data : pack(data);
        Entry entry = data == null ? new Entry(like.name, like.method, like.time, like.crc, like.packed, like.size, at)
            : new Entry(like.name, like.method, like.time, sum(data), packed.length, data.length, at);
        byte[] name = entry.name.getBytes(StandardCharsets.UTF_8);
        out.write(little(30).putInt(0x04034b50).put(about(entry, name.length)).array());
        out.write(name);
        if (data == null) out.write(bytes, like.data, like.packed);
        else out.write(packed);
        list.add(entry);
        return at + 30 + name.length + entry.packed;
    }

    /** What the header of a file and the list at the end say in the same words. 0x800: the name is UTF-8. */
    private static byte[] about(Entry entry, int name) {
        return little(26).putShort((short) 20).putShort((short) 0x800).putShort((short) entry.method).putInt(entry.time).putInt(entry.crc).putInt(entry.packed).putInt(entry.size)
            .putShort((short) name).putShort((short) 0).array();
    }

    private static ByteBuffer little(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }
}
