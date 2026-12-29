package com.sxwxbxr.hausclient;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.process.IBaritoneProcess;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

/** Talks to the separately installed Baritone, if there is one, and applies the server lock to it. */
public final class BaritoneLink {
    /** Baritone's NeoForge build really has this id. */
    private static final boolean LOADED = ModList.get().isLoaded("baritoe");
    /** Set every tick: a module needs hands, look or movement. The job goes on once it is false. */
    private static boolean pause;

    private BaritoneLink() {}

    public static boolean loaded() {
        return LOADED;
    }

    public static void setPause(boolean wanted) {
        pause = wanted;
    }

    public static boolean working() {
        return LOADED && Api.working();
    }

    static void tick(LocalPlayer p, boolean allowed) {
        if (LOADED && p != null) Api.lock(!allowed);
    }

    /** @return the message is a Baritone command and has to be swallowed on this server */
    static boolean blocksChat(String message, boolean allowed) {
        return LOADED && !allowed && message.startsWith(Api.settings().prefix.value);
    }

    public static void go(int x, Integer y, int z) {
        Api.go(x, y, z);
    }

    public static void mine(List<String> blocks) {
        Api.main().getMineProcess().mineByName(blocks.toArray(String[]::new));
    }

    public static void follow(String player) {
        Api.main().getFollowProcess().follow(e -> e instanceof Player other && other.getGameProfile().name().equalsIgnoreCase(player));
    }

    public static void stop() {
        Api.main().getPathingBehavior().cancelEverything();
    }

    /** Own class, so that nothing of Baritone is loaded when the mod is missing. */
    private static final class Api {
        private static boolean registered, locked, chat, anyway, prefix;

        static IBaritone main() {
            return BaritoneAPI.getProvider().getPrimaryBaritone();
        }

        static Settings settings() {
            return BaritoneAPI.getSettings();
        }

        static boolean working() {
            return main().getPathingControlManager().mostRecentInControl().filter(x -> x.isActive() && x != PAUSE).isPresent()
                    || main().getMineProcess().isActive() || main().getCustomGoalProcess().isActive() || main().getFollowProcess().isActive();
        }

        static void go(int x, Integer y, int z) {
            Goal goal = y == null ? new GoalXZ(x, z) : new GoalBlock(x, y, z);
            main().getCustomGoalProcess().setGoalAndPath(goal);
        }

        static void lock(boolean now) {
            if (!registered) {
                registered = true;
                main().getPathingControlManager().registerProcess(PAUSE);
            }
            Settings s = settings();
            if (now && !locked) {
                chat = s.chatControl.value;
                anyway = s.chatControlAnyway.value;
                prefix = s.prefixControl.value;
            }
            if (now) {
                s.chatControl.value = s.chatControlAnyway.value = s.prefixControl.value = false;
                BaritoneAPI.getProvider().getAllBaritones().forEach(b -> b.getPathingBehavior().cancelEverything());
            } else if (locked) {
                s.chatControl.value = chat;
                s.chatControlAnyway.value = anyway;
                s.prefixControl.value = prefix;
            }
            locked = now;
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
                return "Hausclient";
            }
        };
    }
}
