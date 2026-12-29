package com.sxwxbxr.hausclient.core;

/** Chooses the on-ground flag of outgoing movement packets for AntiHunger, NoFall and Flight. */
public final class GroundFlag {
    private double lastY = Double.NaN;
    private boolean serverIsFalling;

    /**
     * AntiHunger claims to be in the air so the server charges no sprint hunger. The server adds up fall distance while
     * it believes that, so any descent is followed by one honest packet.
     */
    public boolean next(boolean real, double y, double fallDistance, boolean antiHunger, boolean noFall) {
        if (y < lastY) serverIsFalling = true;
        lastY = y;
        boolean flag = real;
        if (!real && noFall && fallDistance > 2) flag = true;
        else if (real && antiHunger && !serverIsFalling) flag = false;
        if (flag) serverIsFalling = false;
        return flag;
    }
}
