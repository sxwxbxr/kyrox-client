package com.sxwxbxr.kyrox;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.process.IBaritoneProcess;
import baritone.api.process.IFollowProcess;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import com.sxwxbxr.kyrox.core.Resume;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;

/** Talks to the separately installed Baritone, if there is one. */
public final class BaritoneLink {
    /** The 1.12 build is a launch tweaker, not a Forge mod, so only its classes tell. */
    private static boolean loaded = present();
    /** Set every tick: a module needs hands, look or movement. The job goes on once it is false. */
    private static boolean pause;
    /** The last job given here, null when it is done. */
    private static Runnable job;
    private static boolean ownTools;
    private static final Resume RESUME = new Resume();

    private BaritoneLink() {}

    private static boolean present() {
        try {
            Class.forName("baritone.api.BaritoneAPI", false, BaritoneLink.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    public static boolean loaded() {
        return loaded;
    }

    public static void setPause(boolean wanted) {
        if (wanted && loaded) try {
            Api.register();
        } catch (LinkageError e) {
            unusable(e);
        }
        pause = wanted;
    }

    /** Once per tick after {@link #setPause}: a job that got lost or stuck in a fight is given again. */
    public static void resume(double x, double y, double z) {
        boolean working = working();
        if (RESUME.tick(pause, working, x, y, z) && job != null) {
            Runnable again = job;
            Kyrox.LOG.info("Baritone's job is given again after a pause, it was {}", working ? "stuck" : "lost");
            stop();
            again.run();
        } else if (!pause && !working && !RESUME.waiting()) {
            job = null;
        }
    }

    public static boolean working() {
        try {
            return loaded && Api.working();
        } catch (LinkageError e) {
            unusable(e);
            return false;
        }
    }

    /** Baritone walks a path it has planned, with its descents and bridges. */
    public static boolean pathing() {
        try {
            return loaded && !pause && Api.main().getPathingBehavior().isPathing();
        } catch (LinkageError e) {
            unusable(e);
            return false;
        }
    }

    private static void unusable(LinkageError e) {
        loaded = false;
        Kyrox.LOG.error("This version of Baritone does not fit", e);
        Modules.message("Diese Baritone-Version passt nicht");
    }

    public static void go(int x, Integer y, int z) {
        job = () -> go(x, y, z);
        Api.go(x, y, z);
    }

    /** Some blocks away from here, no matter where. */
    public static void leave(int x, int y, int z) {
        job = () -> leave(x, y, z);
        Api.leave(x, y, z);
    }

    /** Out of the water to the nearest dry place. */
    public static void dry() {
        job = BaritoneLink::dry;
        Api.dry();
    }

    /** The path leads higher than this. In water Baritone sometimes only waits below the next step. */
    public static boolean rises(int y) {
        try {
            return pathing() && Api.rises(y);
        } catch (LinkageError e) {
            unusable(e);
            return false;
        }
    }

    /** No ways through water. Only between {@link #careful} and {@link #normal}. */
    public static void avoidWater(boolean wanted) {
        Api.avoidWater(wanted);
    }

    public static void mine(List<String> blocks) {
        job = () -> mine(blocks);
        Api.main().getMineProcess().mineByName(blocks.toArray(new String[0]));
    }

    public static void follow(String player) {
        job = () -> follow(player);
        Predicate<Object> who = e -> e instanceof EntityPlayer && ((EntityPlayer) e).getName().equalsIgnoreCase(player);
        try {
            // The released jar names Entity in this signature by its obfuscated name, which javac cannot resolve.
            IFollowProcess.class.getMethod("follow", Predicate.class).invoke(Api.main().getFollowProcess(), who);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Protects tools, uses the whole inventory and takes no risky jumps, until {@link #normal}. @param cheap blocks for bridges */
    public static void careful(int toolReserve, List<Item> cheap) {
        Api.careful(toolReserve, cheap);
    }

    /** Only between {@link #careful} and {@link #normal}. */
    public static void building(boolean allowed) {
        Api.building(allowed);
    }

    /** While a job runs Baritone leaves the choice of the tool to {@link com.sxwxbxr.kyrox.modules.Items.AutoTool}. */
    static void ownTools(boolean wanted) {
        wanted &= working();
        if (wanted == ownTools) return;
        ownTools = wanted;
        try {
            Api.ownTools(wanted);
        } catch (LinkageError e) {
            unusable(e);
        }
    }

    /** Baritone is hitting a block. */
    public static boolean digging() {
        try {
            return loaded && Api.digging();
        } catch (LinkageError e) {
            unusable(e);
            return false;
        }
    }

    public static void normal() {
        Api.normal();
    }

    public static void stop() {
        job = null;
        RESUME.reset();
        Api.main().getPathingBehavior().cancelEverything();
    }

    /** Own class, so that nothing of Baritone is loaded when the mod is missing. */
    private static final class Api {
        private static boolean registered;
        private static final Map<Settings.Setting<?>, Object> OLD = new HashMap<>();

        static IBaritone main() {
            return BaritoneAPI.getProvider().getPrimaryBaritone();
        }

        static boolean working() {
            return main().getPathingControlManager().mostRecentInControl().filter(x -> x.isActive() && x != PAUSE).isPresent()
                    || main().getMineProcess().isActive() || main().getCustomGoalProcess().isActive() || main().getFollowProcess().isActive();
        }

        static void leave(int x, int y, int z) {
            // GoalRunAway wants a position in the names of the plain game, which do not exist here.
            main().getCustomGoalProcess().setGoalAndPath(new Goal() {
                @Override public boolean isInGoal(int toX, int toY, int toZ) {
                    return away(toX, toZ) >= 36;
                }

                @Override public double heuristic(int toX, int toY, int toZ) {
                    return -4 * Math.sqrt(away(toX, toZ));
                }

                private int away(int toX, int toZ) {
                    return (toX - x) * (toX - x) + (toZ - z) * (toZ - z);
                }
            });
        }

        static void go(int x, Integer y, int z) {
            Goal goal = y == null ? new GoalXZ(x, z) : new GoalBlock(x, (int) y, z);
            main().getCustomGoalProcess().setGoalAndPath(goal);
        }

        private static <T> void change(Settings.Setting<T> s, T value) {
            OLD.putIfAbsent(s, s.value);
            s.value = value;
        }

        static void building(boolean allowed) {
            Settings s = BaritoneAPI.getSettings();
            // Switched off by the player before: stays off.
            change(s.allowPlace, allowed && (Boolean) OLD.getOrDefault(s.allowPlace, s.allowPlace.value));
        }

        static void dry() {
            net.minecraft.client.multiplayer.WorldClient world = net.minecraft.client.Minecraft.getMinecraft().world;
            main().getCustomGoalProcess().setGoalAndPath(new Goal() {
                @Override public boolean isInGoal(int x, int y, int z) {
                    net.minecraft.util.math.BlockPos at = new net.minecraft.util.math.BlockPos(x, y, z);
                    return !world.getBlockState(at).getMaterial().isLiquid() && !world.getBlockState(at.down()).getMaterial().isLiquid();
                }

                @Override public double heuristic(int x, int y, int z) {
                    return 0;
                }
            });
        }

        static boolean rises(int y) {
            var now = main().getPathingBehavior().getCurrent();
            if (now == null || now.getPosition() >= now.getPath().movements().size()) return false;
            try {
                // Its position class extends one of the plain game, which the compiler does not know here.
                Object to = baritone.api.pathing.movement.IMovement.class.getMethod("getDest").invoke(now.getPath().movements().get(now.getPosition()));
                return to.getClass().getField("y").getInt(to) > y;
            } catch (ReflectiveOperationException e) {
                return false;
            }
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        static void avoidWater(boolean wanted) {
            Settings.Setting s = BaritoneAPI.getSettings().blocksToAvoid;
            List<net.minecraft.block.Block> old = (List<net.minecraft.block.Block>) s.value;
            if (old.contains(net.minecraft.init.Blocks.WATER) == wanted) return;
            List<net.minecraft.block.Block> blocks = new java.util.ArrayList<>(old);
            if (wanted) blocks.add(net.minecraft.init.Blocks.WATER);
            else blocks.remove(net.minecraft.init.Blocks.WATER);
            change(s, blocks);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        static void careful(int toolReserve, List<Item> cheap) {
            Settings s = BaritoneAPI.getSettings();
            change((Settings.Setting) s.acceptableThrowawayItems, cheap);
            change(s.allowInventory, true);
            change(s.itemSaver, true);
            change(s.itemSaverThreshold, toolReserve);
            change(s.allowParkour, false);
            // Never digs through the chests with the ores.
            Settings.Setting unbroken = s.blocksToDisallowBreaking;
            List<Object> kept = new java.util.ArrayList<>((List<Object>) unbroken.value);
            kept.add(net.minecraft.init.Blocks.CHEST);
            change(unbroken, kept);
            change(s.allowWaterBucketFall, false);
        }

        @SuppressWarnings("unchecked")
        static void normal() {
            OLD.forEach((s, v) -> ((Settings.Setting<Object>) s).value = v);
            OLD.clear();
        }

        private static boolean external;

        static void ownTools(boolean on) {
            Settings.Setting<Boolean> s = BaritoneAPI.getSettings().assumeExternalAutoTool;
            if (on) external = s.value;
            s.value = on || external;
        }

        static boolean digging() {
            return main().getInputOverrideHandler().isInputForcedDown(baritone.api.utils.input.Input.CLICK_LEFT);
        }

        static void register() {
            if (registered) return;
            registered = true;
            main().getPathingControlManager().registerProcess(PAUSE);
        }

        /** Temporary processes interrupt the running one without ending it. */
        private static final IBaritoneProcess PAUSE = new IBaritoneProcess() {
            @Override public boolean isActive() {
                return pause;
            }

            @Override public PathingCommand onTick(boolean calcFailed, boolean safeToCancel) {
                return new PathingCommand(null, PathingCommandType.REQUEST_PAUSE);
            }

            @Override public boolean isTemporary() {
                return true;
            }

            @Override public void onLostControl() {}

            @Override public double priority() {
                return 10;
            }

            @Override public String displayName0() {
                return "Kyrox Client";
            }
        };
    }
}
