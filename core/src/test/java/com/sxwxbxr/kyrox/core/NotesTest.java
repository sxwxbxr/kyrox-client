package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class NotesTest {
    @Test void everyVersionSaysWhatIsNew() {
        Set<String> seen = new HashSet<>();
        for (Notes.Version v : Notes.all()) {
            assertTrue(seen.add(v.id()), v.id() + " twice");
            assertFalse(v.release().isEmpty(), v.id());
            assertFalse(v.added().isEmpty() && v.changed().isEmpty() && v.fixed().isEmpty(), v.id());
        }
        assertEquals("0.2.0 Prerelease 4", Notes.parse(java.util.List.of("= 0.2.0-prerelease4 | heute | 1.21.1")).get(0).title());
    }

    /** Only the newest mention of a value has to match, older versions had other ones. */
    @Test void newValuesAreThoseInTheCode() throws IOException {
        Set<String> seen = new HashSet<>();
        for (Notes.Version v : Notes.all()) for (Notes.Value value : Stream.concat(v.values().stream(), v.internal().stream()).toArray(Notes.Value[]::new)) {
            if (value.code().isEmpty()) continue;
            int literal = value.code().indexOf('~');
            if (literal > 0) {
                assertTrue(source(value.code().substring(0, literal)).contains(value.code().substring(literal + 1)), value.code() + " is not in the code");
                continue;
            }
            Matcher m = Pattern.compile("(\\w+)([.#])(\\w+)=([\\w.]+)(?:/(\\d+))?(?:\\*(\\d+)-(\\d+))?").matcher(value.code());
            assertTrue(m.matches(), value.code());
            if (!seen.add(m.group(1) + m.group(2) + m.group(3))) continue;
            String source = source(m.group(1));
            Pattern p = m.group(2).equals("#") ? Pattern.compile("static final [^;]*\\b" + m.group(3) + " = ([\\w.]+)")
                    : Pattern.compile("\\w+\\(\"" + m.group(3) + "\",\\s*\"[^\"]*\",\\s*([\\w.]+)");
            Matcher code = p.matcher(source);
            assertTrue(code.find(), value.code() + " is not in the code");
            assertEquals(m.group(4), code.group(1), v.id() + ", " + value.setting());
            Matcher shown = Pattern.compile("\\d+(,\\d+)?").matcher(value.after());
            if (m.group(4).equals("true")) assertTrue(value.after().startsWith("an"), value.setting());
            else {
                assertTrue(shown.find(), value.setting());
                double n = Double.parseDouble(m.group(4));
                if (m.group(5) != null) n /= Double.parseDouble(m.group(5));
                if (m.group(6) != null) n = n * Double.parseDouble(m.group(6)) - Double.parseDouble(m.group(7));
                assertEquals(n, Double.parseDouble(shown.group().replace(',', '.')), 1e-9, value.setting());
            }
        }
    }

    /** Runs in core and in forge-1.12.2, both lie beside the newest version. */
    private static String source(String name) throws IOException {
        for (String root : new String[] {"../core/src/main/java", "../neoforge-1.21.1/src/main/java"})
            try (Stream<Path> files = Files.walk(Path.of(root))) {
                Path file = files.filter(f -> f.getFileName().toString().equals(name + ".java")).findFirst().orElse(null);
                if (file != null) return Files.readString(file);
            }
        return fail(name + ".java not found");
    }
}
