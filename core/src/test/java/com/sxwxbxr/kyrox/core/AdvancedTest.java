package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AdvancedTest {
    /** A renamed setting would silently move back to the normal page. */
    @Test void everyKeyIsASetting() throws Exception {
        StringBuilder all = new StringBuilder();
        try (var files = java.nio.file.Files.walk(java.nio.file.Path.of("../neoforge-1.21.1/src/main/java"))) {
            for (var f : files.filter(f -> f.toString().endsWith(".java")).toList()) all.append(java.nio.file.Files.readString(f));
        }
        for (String k : Advanced.KEYS) {
            String[] parts = k.split("\\.");
            assertTrue(all.indexOf('"' + parts[0] + '"') >= 0 && all.indexOf("(\"" + parts[1] + "\", ") >= 0, k);
        }
    }
}
