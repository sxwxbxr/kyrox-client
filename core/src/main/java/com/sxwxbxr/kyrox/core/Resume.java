package com.sxwxbxr.kyrox.core;

/** Finds out after a pause whether the job of Baritone really goes on. */
public final class Resume {
    private static final int LOST = 20, STUCK = 200;

    private boolean interrupted;
    private int calm;
    private double x, y, z;

    /** Once per tick. @param working Baritone has a job @return true once when the job has to be given again */
    public boolean tick(boolean paused, boolean working, double nowX, double nowY, double nowZ) {
        if (paused) {
            interrupted |= working;
            calm = 0;
            return false;
        }
        if (!interrupted) return false;
        if (calm++ == 0) {
            x = nowX;
            y = nowY;
            z = nowZ;
        }
        boolean moved = Math.abs(nowX - x) + Math.abs(nowY - y) + Math.abs(nowZ - z) > 1;
        if (calm < LOST || working && !moved && calm < STUCK) return false;
        interrupted = false;
        return !working || !moved;
    }

    public boolean waiting() {
        return interrupted;
    }

    public void reset() {
        interrupted = false;
    }
}
