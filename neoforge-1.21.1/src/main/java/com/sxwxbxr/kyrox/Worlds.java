package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.mixin.BiomeSeed;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;

/** Tells worlds apart. */
final class Worlds {
    private Worlds() {}

    /**
     * From the folder or the address, and the scrambled seed that every server sends: behind the same address can be another world tomorrow.
     * Hashed, so that no file names a server. @return null when nothing tells it apart
     */
    static String id(Minecraft mc) {
        ServerData server = mc.getCurrentServer();
        var own = mc.getSingleplayerServer();
        String where = own != null ? "folder " + own.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize() : server != null ? "server " + server.ip.trim().toLowerCase(Locale.ROOT) : null;
        if (where == null || !((Object) mc.level.getBiomeManager() instanceof BiomeSeed seed)) return null;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest((where + " " + seed.kyroxSeed()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
