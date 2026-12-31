package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Zone;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.JourneyMapPlugin;
import journeymap.api.v2.common.waypoint.WaypointFactory;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;

/** JourneyMap finds this class by itself; without the mod nobody loads it. Reads waypoints and sets one where the player died. */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyLink implements IClientPlugin {
    private static final int SHOWN = 20;

    @Override public String getModId() {
        return "kyrox";
    }

    @Override public void initialize(IClientAPI api) {
        Kyrox.LOG.info("JourneyMap is there");
        Modules.HOME.waypoints(p -> near(api, p));
        Modules.DEATH_POINT.waypoint(at -> died(api, at));
    }

    /** JourneyMap can mark deaths itself; one of the two is enough. */
    private static void died(IClientAPI api, GlobalPos at) {
        String dimension = at.dimension().location().toString();
        if (api.getAllWaypoints().stream().anyMatch(w -> dimension.equals(w.getPrimaryDimension()) && w.getBlockPos().closerThan(at.pos(), 3))) return;
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM. HH:mm"));
        api.addWaypoint("kyrox", WaypointFactory.createClientWaypoint("kyrox", at.pos(), "Todespunkt " + time, at.dimension(), true));
    }

    /** The nearest ones of this dimension, as "name · x y z dimension". */
    private static List<String> near(IClientAPI api, LocalPlayer p) {
        var here = p.level().dimension().location();
        return api.getAllWaypoints().stream().filter(w -> here.toString().equals(w.getPrimaryDimension()))
                .sorted(Comparator.comparingDouble(w -> w.getBlockPos().distSqr(p.blockPosition()))).limit(SHOWN)
                .map(w -> w.getName() + " · " + new Zone.Spot(w.getBlockPos().getX(), w.getBlockPos().getY(), w.getBlockPos().getZ(), here.getPath())).toList();
    }
}
