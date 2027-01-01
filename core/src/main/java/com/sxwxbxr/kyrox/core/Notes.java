package com.sxwxbxr.kyrox.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The notes of every version out of kyrox-notes.txt, which explains its own format. */
public final class Notes {
    /** @param code where the new value stands in the code, for the test, may be empty */
    public record Value(String function, String setting, String before, String after, String code) {}

    public record Version(String id, String date, String minecraft, List<String> release, List<String> added, List<String> changed, List<String> fixed,
                          List<String> known, List<Value> values, List<Value> internal, List<String> hints) {
        public String title() {
            return id.replace("-prerelease", " Prerelease ").replace("-vorab", " Prerelease ");
        }
    }

    private static List<Version> all;

    private Notes() {}

    /** Newest first; the first one is this version, the build sees to that. */
    public static synchronized List<Version> all() {
        if (all != null) return all;
        try (InputStream in = Notes.class.getResourceAsStream("/kyrox-notes.txt");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return all = parse(r.lines().collect(Collectors.toList()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Version> parse(List<String> lines) {
        List<Version> out = new ArrayList<>();
        Version v = null;
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("//")) continue;
            String text = line.substring(1).trim();
            String[] part = text.split("\\|", -1);
            for (int i = 0; i < part.length; i++) part[i] = part[i].trim();
            char kind = line.charAt(0);
            if (kind == '=') {
                v = new Version(part[0], part[1], part[2], new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
                out.add(v);
                continue;
            }
            if (v == null) throw new IllegalArgumentException("Before the first version: " + line);
            switch (kind) {
                case '>' -> v.release.add(text);
                case '+' -> v.added.add(text);
                case '~' -> v.changed.add(text);
                case '*' -> v.fixed.add(text);
                case '!' -> v.known.add(text);
                case '@' -> v.hints.add(text);
                case '#', '%' -> (kind == '#' ? v.values : v.internal).add(new Value(part[0], part[1], part[2], part[3], part[4]));
                default -> throw new IllegalArgumentException(line);
            }
        }
        return out;
    }
}
