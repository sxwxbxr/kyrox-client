package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SavedTest {
    @TempDir Path dir;

    private static Properties of(String key, String value) {
        Properties p = new Properties();
        p.setProperty(key, value);
        return p;
    }

    private static Properties read(Path file) throws IOException {
        Properties p = new Properties();
        Saved.read(file, p);
        return p;
    }

    private long files() throws IOException {
        try (var all = Files.list(dir)) {
            return all.count();
        }
    }

    @Test void replacesTheFileAndLeavesNothingBehind() throws IOException {
        Path f = dir.resolve("kyrox.properties");
        assertEquals(new Properties(), read(f));
        Saved.write(f, of("a", "Müll · 1"), "t");
        Saved.write(f, of("a", "Erz · 2"), "t");
        assertEquals(of("a", "Erz · 2"), read(f));
        assertEquals(1, files());
    }

    @Test void keepsWhatItCannotReadBeforeDefaultsTakeItsPlace() throws IOException {
        Path f = dir.resolve("kyrox.properties");
        byte[][] broken = {new byte[200], {'a', '=', (byte) 0xFF, (byte) 0xFE}, "a=\\u12".getBytes()};
        for (int i = 0; i < broken.length; i++) {
            Files.write(f, broken[i]);
            assertThrows(IOException.class, () -> read(f));
            // The same damage twice needs no second copy.
            assertThrows(IOException.class, () -> read(f));
            Saved.write(f, of("a", "default"), "t");
            assertArrayEquals(broken[i], Files.readAllBytes(dir.resolve("kyrox.properties.bak" + (i == 0 ? "" : i + 1))));
            assertEquals(of("a", "default"), read(f));
            assertEquals(i + 2, files());
        }
    }

    @Test void aFailedWriteLeavesTheOldFile() throws IOException {
        Path f = dir.resolve("kyrox.properties");
        // A folder with something in it cannot be replaced, like a file that another program holds.
        Files.createDirectories(f.resolve("inside"));
        assertThrows(IOException.class, () -> Saved.write(f, of("a", "1"), "t"));
        assertEquals(1, files());
        assertFalse(Files.isRegularFile(f));
    }
}
