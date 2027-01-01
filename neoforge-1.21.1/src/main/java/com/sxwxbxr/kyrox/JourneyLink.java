package com.sxwxbxr.kyrox;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.JourneyMapPlugin;
import journeymap.api.v2.common.waypoint.WaypointFactory;
import net.minecraft.core.GlobalPos;

/** JourneyMap finds this class by itself; without the mod nobody loads it. Sets a waypoint where the player died. */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyLink implements IClientPlugin {
    @Override public String getModId() {
        return "kyrox";
    }

    @Override public void initialize(IClientAPI api) {
        Kyrox.LOG.info("JourneyMap is there");
        Modules.DEATH_POINT.waypoint(at -> died(api, at));
    }

    /** JourneyMap can mark deaths itself; one of the two is enough. */
    private static void died(IClientAPI api, GlobalPos at) {
        String dimension = at.dimension().location().toString();
        if (api.getAllWaypoints().stream().anyMatch(w -> dimension.equals(w.getPrimaryDimension()) && w.getBlockPos().closerThan(at.pos(), 3))) return;
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM. HH:mm"));
        api.addWaypoint("kyrox", WaypointFactory.createClientWaypoint("kyrox", at.pos(), "Death Point " + time, at.dimension(), true));
    }
}
