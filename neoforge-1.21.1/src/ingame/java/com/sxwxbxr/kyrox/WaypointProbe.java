package com.sxwxbxr.kyrox;

import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.JourneyMapPlugin;

/** Reads waypoints for the test; only JourneyMap loads this class. */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class WaypointProbe implements IClientPlugin {
    private static final String ID = "kyroxprobe";

    @Override public String getModId() {
        return ID;
    }

    @Override public void initialize(IClientAPI api) {
        SelfTest.marks = at -> api.getAllWaypoints().stream().filter(w -> w.getBlockPos().closerThan(at, 3)).map(w -> w.getName()).toList();
    }
}
