package com.sxwxbxr.kyrox;

import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import top.theillusivec4.curios.api.CuriosApi;

/** What the server side holds in the Curios slots, as "slot worn/size". */
final class CuriosSlots {
    private CuriosSlots() {}

    static int size(String slot) throws Exception {
        return on(p -> CuriosApi.getCuriosInventory(p).flatMap(h -> h.getStacksHandler(slot)).map(s -> s.getSlots()).orElse(0));
    }

    static String all() throws Exception {
        return on(p -> {
            var out = new TreeMap<String, String>();
            CuriosApi.getCuriosInventory(p).ifPresent(h -> h.getCurios().forEach((id, s) -> {
                int worn = 0;
                for (int i = 0; i < s.getSlots(); i++) if (!s.getStacks().getStackInSlot(i).isEmpty()) worn++;
                if (worn > 0 || s.getSlots() > 2) out.put(id, worn + "/" + s.getSlots());
            }));
            return out.toString();
        });
    }

    private static <T> T on(java.util.function.Function<net.minecraft.server.level.ServerPlayer, T> what) throws Exception {
        var server = Minecraft.getInstance().getSingleplayerServer();
        return server.submit(() -> what.apply(server.getPlayerList().getPlayers().getFirst())).get();
    }
}
