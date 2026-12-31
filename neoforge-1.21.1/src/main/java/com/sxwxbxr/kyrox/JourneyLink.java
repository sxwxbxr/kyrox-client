package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Zone;
import java.util.Comparator;
import java.util.List;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.JourneyMapPlugin;
import net.minecraft.client.player.LocalPlayer;

/** JourneyMap finds this class by itself; without the mod nobody loads it. Only reads waypoints. */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyLink implements IClientPlugin {
    private static final int SHOWN = 20;

    @Override public String getModId() {
        return "kyrox";
    }

    @Override public void initialize(IClientAPI api) {
        Kyrox.LOG.info("JourneyMap is there");
        Modules.HOME.waypoints(p -> near(api, p));
    }

    /** The nearest ones of this dimension, as "name · x y z dimension". */
    private static List<String> near(IClientAPI api, LocalPlayer p) {
        var here = p.level().dimension().location();
        return api.getAllWaypoints().stream().filter(w -> here.toString().equals(w.getPrimaryDimension()))
                .sorted(Comparator.comparingDouble(w -> w.getBlockPos().distSqr(p.blockPosition()))).limit(SHOWN)
                .map(w -> w.getName() + " · " + new Zone.Spot(w.getBlockPos().getX(), w.getBlockPos().getY(), w.getBlockPos().getZ(), here.getPath())).toList();
    }
}
