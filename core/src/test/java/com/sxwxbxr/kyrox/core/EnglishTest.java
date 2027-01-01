package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Everything the player sees is English. Keys of settings stay German, or saved settings would be lost. */
class EnglishTest {
    private static final Pattern TEXT = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    /** Without words that English has too, such as die, war and also. */
    private static final Pattern GERMAN = Pattern.compile("(?U)[äöüÄÖÜß]|(?i)\\b(der|das|den|dem|und|oder|nicht|nichts|ist|sind|im|ein|eine|einen|einer|mit|von|auf|zu|zum|zur|bei|beim|kein|keine|keinen|wird|aus|wenn|noch|nur|schon|hier|dein|deine|Figur|Leben|Zeit|Basis|Kiste|Kisten|Lager|Werkzeug|Waffe|Essen|Gegner|Spieler|Tiere|Suchen|Abbauen|Menge|Schritte|Fehler|Fehlt|Inventar|Einstellung|Einstellungen|Neu|Alt|Taste|Folgen|Stopp|Ziel|Erweitert|Nutzung|Nutzungen|Jagdplatz|Startpunkt|Beschaffen|Heimkehren|Notbunker|Ofen|Werkbank|Maschinen)\\b");

    @Test void nothingVisibleIsGerman() throws IOException {
        List<String> left = new ArrayList<>();
        for (String root : new String[] {"../core/src/main", "../neoforge-1.21.1/src/main"})
            try (Stream<Path> files = Files.walk(Path.of(root))) {
                for (Path f : files.filter(Files::isRegularFile).toList()) {
                    String name = f.getFileName().toString();
                    // Find turns umlauts into two letters.
                    if (name.equals("Find.java")) continue;
                    boolean java = name.endsWith(".java");
                    if (!java && !name.matches(".*\\.(json|toml)|kyrox-notes\\.txt")) continue;
                    int n = 0;
                    for (String line : Files.readAllLines(f)) {
                        n++;
                        if (line.contains("\"Feld\", \"Maschinen\"")) continue;
                        if (!java && !name.endsWith(".json")) {
                            // The last column of a value is a place in the code.
                            String shown = line.matches("[#%] .*") ? line.substring(0, line.lastIndexOf('|')) : line.replace("«ue» for «ü»", "");
                            if (GERMAN.matcher(shown).find()) left.add(name + ":" + n + " " + line);
                            continue;
                        }
                        Matcher m = TEXT.matcher(line);
                        // A lower case word alone is a key, except these ends of an order.
                        while (m.find()) if (m.group(1).matches("abgebrochen|unterbrochen|gestorben|hinweise") || !m.group(1).matches("[a-z0-9_.]+") && GERMAN.matcher(m.group(1)).find()) left.add(name + ":" + n + " " + m.group(1));
                    }
                }
            }
        assertEquals(List.of(), left);
    }
}
