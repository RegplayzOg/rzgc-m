package com.limelight.files;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class Ranges {
    private final TreeMap<Long, Long> spans = new TreeMap<>();

    static Ranges read(String text) {
        Ranges out = new Ranges();
        for (String part : text.split(",")) {
            int dash = part.indexOf('-');
            if (dash > 0) {
                out.add(Long.parseLong(part.substring(0, dash)), Long.parseLong(part.substring(dash + 1)));
            }
        }
        return out;
    }

    synchronized String write() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Long, Long> span : spans.entrySet()) {
            out.append(out.length() == 0 ? "" : ",").append(span.getKey()).append('-').append(span.getValue());
        }
        return out.toString();
    }

    synchronized void add(long from, long to) {
        if (from >= to) {
            return;
        }
        Map.Entry<Long, Long> before = spans.floorEntry(from);
        if (before != null && before.getValue() >= from) {
            from = before.getKey();
            to = Math.max(to, before.getValue());
        }
        Map.Entry<Long, Long> next = spans.ceilingEntry(from);
        while (next != null && next.getKey() <= to) {
            to = Math.max(to, next.getValue());
            spans.remove(next.getKey());
            next = spans.ceilingEntry(from);
        }
        spans.put(from, to);
    }

    synchronized long total() {
        long out = 0;
        for (Map.Entry<Long, Long> span : spans.entrySet()) {
            out += span.getValue() - span.getKey();
        }
        return out;
    }

    synchronized long end() {
        return spans.isEmpty() ? 0 : spans.lastEntry().getValue();
    }

    synchronized List<long[]> missing(long size, long most) {
        List<long[]> out = new ArrayList<>();
        long at = 0;
        for (Map.Entry<Long, Long> span : spans.entrySet()) {
            split(out, at, Math.min(size, span.getKey()), most);
            at = Math.max(at, span.getValue());
        }
        split(out, at, size, most);
        return out;
    }

    private static void split(List<long[]> out, long from, long to, long most) {
        for (long at = from; at < to; ) {
            long end = to - at > most ? at + most : to;
            out.add(new long[]{at, end});
            at = end;
        }
    }
}
