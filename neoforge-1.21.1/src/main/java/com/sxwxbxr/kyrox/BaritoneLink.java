package com.sxwxbxr.kyrox;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalGetToBlock;
import baritone.api.pathing.goals.GoalRunAway;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.pathing.goals.GoalYLevel;
import baritone.api.process.IBaritoneProcess;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import com.sxwxbxr.kyrox.core.Resume;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.fml.ModList;

/** Talks to the separately installed Baritone, if there is one. */
public final class BaritoneLink {
    /** Baritone's NeoForge build really has this id. */
    private static boolean loaded = ModList.get().isLoaded("baritoe");
    /** Set every tick: a module needs hands, look or movement. The job goes on once it is false. */
    private static boolean pause;
    /** The last job given here, null when it is done. */
    private static Runnable job;
    private static boolean ownTools;
    private static final Resume RESUME = new Resume();

    private BaritoneLink() {}

    public static boolean loaded() {
        return loaded;
    }

    private static boolean warm;

    /** Once, in a world: Baritone 1.11.3 joins its own resource load on the render thread, which that load needs to finish. */
    public static void warmUp() {
        if (warm || !loaded) return;
        warm = true;
        try {
            var stub = Class.forName("baritone.api.utils.BlockOptionalMeta$ServerLevelStub");
            var load = stub.getDeclaredField("registryAccess");
            load.setAccessible(true);
            // managedBlock keeps running the render thread's tasks while it waits.
            Minecraft.getInstance().managedBlock(((CompletableFuture<?>) load.get(null))::isDone);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Kyrox.LOG.warn("Could not load Baritone's block data ahead, its first #mine may freeze the game", e);
        }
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
        Modules.message("This version of Baritone does not fit");
    }

    public static void go(int x, Integer y, int z) {
        job = () -> go(x, y, z);
        Api.go(x, y, z);
    }

    /** To this height, no matter where. */
    public static void level(int y) {
        job = () -> level(y);
        Api.level(y);
    }

    /** Next to this block. */
    public static void beside(int x, int y, int z) {
        job = () -> beside(x, y, z);
        Api.beside(x, y, z);
    }

    /** Neither digs nor places until this is false again. Applies to ways planned from now on. */
    public static void gentle(boolean wanted) {
        if (loaded) Api.gentle(wanted);
    }

    /** Some blocks away from here, no matter where. */
    public static void leave(int x, int y, int z) {
        job = () -> leave(x, y, z);
        Api.leave(x, y, z);
    }

    /** Out of this area to any side. */
    public static void outside(com.sxwxbxr.kyrox.core.Zone area) {
        job = () -> outside(area);
        Api.outside(area);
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
        Api.main().getMineProcess().mineByName(blocks.toArray(String[]::new));
    }

    public static void follow(String player) {
        job = () -> follow(player);
        Api.main().getFollowProcess().follow(e -> e instanceof Player other && other.getGameProfile().getName().equalsIgnoreCase(player));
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

    /** Baritone works on a job from Kyrox, not on a command of the player. */
    static boolean ours() {
        return job != null && working();
    }

    /** Baritone is clicking a block to place one or to open a door. */
    static boolean placing() {
        try {
            return loaded && Api.placing();
        } catch (LinkageError e) {
            unusable(e);
            return false;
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

    /** For the log when a job stands still. */
    public static String describe() {
        return Api.describe();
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

        static IBaritone main() {
            return BaritoneAPI.getProvider().getPrimaryBaritone();
        }

        static Settings settings() {
            return BaritoneAPI.getSettings();
        }

        static String describe() {
            var path = main().getPathingBehavior();
            var now = path.getCurrent();
            String step = "no path";
            if (now != null && now.getPosition() < now.getPath().movements().size()) {
                var m = now.getPath().movements().get(now.getPosition());
                step = m.getClass().getSimpleName() + " " + m.getSrc() + " to " + m.getDest();
            }
            return step + ", searching " + path.getInProgress().isPresent() + ", goal " + path.getGoal();
        }

        static boolean working() {
            return main().getPathingControlManager().mostRecentInControl().filter(x -> x.isActive() && x != PAUSE).isPresent()
                    || main().getMineProcess().isActive() || main().getCustomGoalProcess().isActive() || main().getFollowProcess().isActive();
        }

        static void leave(int x, int y, int z) {
            main().getCustomGoalProcess().setGoalAndPath(new GoalRunAway(6, new net.minecraft.core.BlockPos(x, y, z)));
        }

        static void outside(com.sxwxbxr.kyrox.core.Zone area) {
            main().getCustomGoalProcess().setGoalAndPath(new Goal() {
                @Override public boolean isInGoal(int x, int y, int z) {
                    return !area.contains(x, y, z);
                }

                @Override public double heuristic(int x, int y, int z) {
                    // About the ticks that a block takes at a run.
                    return isInGoal(x, y, z) ? 0 : 3.5 * (1 + Math.min(Math.min(x - area.x1(), area.x2() - x), Math.min(z - area.z1(), area.z2() - z)));
                }
            });
        }

        static void level(int y) {
            main().getCustomGoalProcess().setGoalAndPath(new GoalYLevel(y));
        }

        static void beside(int x, int y, int z) {
            main().getCustomGoalProcess().setGoalAndPath(new GoalGetToBlock(new net.minecraft.core.BlockPos(x, y, z)));
        }

        /** The values that hold again after {@link #gentle}; until then every other change goes in here. */
        private static final java.util.Map<Settings.Setting<?>, Object> ROUGH = new java.util.HashMap<>();

        @SuppressWarnings("unchecked")
        static void gentle(boolean wanted) {
            Settings s = settings();
            if (!wanted) {
                ROUGH.forEach((k, v) -> ((Settings.Setting<Object>) k).value = v);
                ROUGH.clear();
                return;
            }
            if (!ROUGH.isEmpty()) return;
            for (var k : List.of(s.allowBreak, s.allowPlace, s.allowBreakAnyway)) ROUGH.put(k, k.value);
            s.allowBreak.value = false;
            s.allowPlace.value = false;
            s.allowBreakAnyway.value = new java.util.ArrayList<>();
        }

        static void go(int x, Integer y, int z) {
            Goal goal = y == null ? new GoalXZ(x, z) : new GoalBlock(x, y, z);
            main().getCustomGoalProcess().setGoalAndPath(goal);
        }

        private static final java.util.Map<Settings.Setting<?>, Object> OLD = new java.util.HashMap<>();

        private static <T> void change(Settings.Setting<T> s, T value) {
            OLD.putIfAbsent(s, ROUGH.getOrDefault(s, s.value));
            set(s, value);
        }

        @SuppressWarnings("unchecked")
        private static void set(Settings.Setting<?> s, Object value) {
            if (ROUGH.containsKey(s)) ROUGH.put(s, value);
            else ((Settings.Setting<Object>) s).value = value;
        }

        static void building(boolean allowed) {
            // Switched off by the player before: stays off.
            var s = settings().allowPlace;
            change(s, allowed && (Boolean) OLD.getOrDefault(s, ROUGH.getOrDefault(s, s.value)));
        }

        static void dry() {
            var world = Minecraft.getInstance().level;
            main().getCustomGoalProcess().setGoalAndPath(new Goal() {
                @Override public boolean isInGoal(int x, int y, int z) {
                    net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(x, y, z);
                    return world.getFluidState(at).isEmpty() && world.getFluidState(at.below()).isEmpty();
                }

                @Override public double heuristic(int x, int y, int z) {
                    return 0;
                }
            });
        }

        static boolean rises(int y) {
            var now = main().getPathingBehavior().getCurrent();
            return now != null && now.getPosition() < now.getPath().movements().size() && now.getPath().movements().get(now.getPosition()).getDest().getY() > y;
        }

        static void avoidWater(boolean wanted) {
            var s = settings().blocksToAvoid;
            if (s.value.contains(net.minecraft.world.level.block.Blocks.WATER) == wanted) return;
            List<net.minecraft.world.level.block.Block> blocks = new java.util.ArrayList<>(s.value);
            if (wanted) blocks.add(net.minecraft.world.level.block.Blocks.WATER);
            else blocks.remove(net.minecraft.world.level.block.Blocks.WATER);
            change(s, blocks);
        }

        static void careful(int toolReserve, List<Item> cheap) {
            Settings s = settings();
            change(s.allowInventory, true);
            change(s.acceptableThrowawayItems, cheap);
            change(s.itemSaver, true);
            change(s.itemSaverThreshold, toolReserve);
            change(s.allowParkour, false);
            // Never digs through the chests with the ores.
            List<net.minecraft.world.level.block.Block> kept = new java.util.ArrayList<>(s.blocksToDisallowBreaking.value);
            kept.add(net.minecraft.world.level.block.Blocks.CHEST);
            change(s.blocksToDisallowBreaking, kept);
            change(s.allowWaterBucketFall, false);
        }

        static void normal() {
            OLD.forEach(Api::set);
            OLD.clear();
        }

        private static boolean external;

        static void ownTools(boolean on) {
            var s = settings().assumeExternalAutoTool;
            if (on) external = s.value;
            s.value = on || external;
        }

        static boolean placing() {
            return main().getInputOverrideHandler().isInputForcedDown(baritone.api.utils.input.Input.CLICK_RIGHT);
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
