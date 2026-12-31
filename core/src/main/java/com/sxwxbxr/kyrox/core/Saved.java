package com.sxwxbxr.kyrox.core;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

/** Files of the player: one is replaced in one go or not at all, and one that cannot be read is kept before anything takes its place. */
public final class Saved {
    /** Could neither be read nor copied, so they must not be replaced. */
    private static final Set<Path> LOCKED = new HashSet<>();

    private Saved() {}

    /** @param out gets what could be read @throws IOException when that is not all; there is a copy beside it then, or {@link #write} refuses */
    public static synchronized void read(Path file, Properties out) throws IOException {
        if (!Files.exists(file)) return;
        try {
            byte[] raw = Files.readAllBytes(file);
            // What a crash of the computer leaves: the right length, but nothing in it.
            for (byte b : raw) if (b == 0) throw new IOException("Zero bytes in " + file);
            out.load(new StringReader(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString()));
        } catch (IOException | IllegalArgumentException e) {
            LOCKED.add(file);
            keep(file);
            throw new IOException("Cannot read " + file, e);
        }
    }

    /** Copies it to the first free name, unless the same copy is there already. */
    private static void keep(Path file) throws IOException {
        byte[] raw = Files.readAllBytes(file);
        for (int i = 1; ; i++) {
            Path copy = file.resolveSibling(file.getFileName() + ".bak" + (i == 1 ? "" : i));
            if (Files.exists(copy)) {
                if (!Arrays.equals(Files.readAllBytes(copy), raw)) continue;
            } else Files.copy(file, copy);
            LOCKED.remove(file);
            return;
        }
    }

    public static synchronized void write(Path file, Properties values, String title) throws IOException {
        if (LOCKED.contains(file)) {
            if (Files.exists(file)) keep(file);
            LOCKED.remove(file);
        }
        StringWriter text = new StringWriter();
        values.store(text, title);
        Path fresh = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName().toString(), ".tmp");
        try {
            try (FileChannel out = FileChannel.open(fresh, StandardOpenOption.WRITE)) {
                ByteBuffer raw = ByteBuffer.wrap(text.toString().getBytes(StandardCharsets.UTF_8));
                while (raw.hasRemaining()) out.write(raw);
                // Otherwise the new name can reach the disk before the content.
                out.force(true);
            }
            try {
                Files.move(fresh, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(fresh);
        }
    }
}
