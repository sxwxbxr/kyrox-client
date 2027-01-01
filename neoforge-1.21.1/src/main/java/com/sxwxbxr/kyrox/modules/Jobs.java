package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;

/** Buttons for Baritone. */
public final class Jobs {
    private Jobs() {}

    private abstract static class Job extends Module {
        Job(String id, String name) {
            super(Category.BARITONE, id, name, true);
        }

        /** @return message for the player */
        abstract String start();

        @Override protected void run(LocalPlayer p) {
            Modules.message(BaritoneLink.loaded() ? start() : "Baritone is not installed");
        }
    }

    public static final class Go extends Job {
        private final Setting.Text goal = text("ziel", "x y z or x z", "");

        public Go() {
            super("ziel", "Go To");
        }

        @Override String start() {
            String[] n = goal.value.trim().split("[\\s,]+");
            try {
                int x = Integer.parseInt(n[0]), last = Integer.parseInt(n[n.length - 1]);
                if (n.length != 2 && n.length != 3) throw new NumberFormatException();
                BaritoneLink.go(x, n.length == 3 ? Integer.valueOf(n[1]) : null, last);
                return "On the way to " + String.join(" ", n);
            } catch (NumberFormatException e) {
                return "No target set (x y z or x z)";
            }
        }
    }

    public static final class Mine extends Job {
        private final Setting.Ids blocks = ids("bloecke", "Blocks", true);

        public Mine() {
            super("abbauen", "Mine");
        }

        public boolean wants(String block) {
            return blocks.value.contains(block);
        }

        /** Without tags, which Baritone does not know. */
        List<String> plain() {
            return blocks.value.stream().filter(b -> !b.startsWith("#")).toList();
        }

        @Override String start() {
            var plain = plain();
            if (plain.isEmpty()) return "No blocks chosen (Baritone does not know tags)";
            BaritoneLink.mine(plain);
            return "Mining: " + String.join(", ", plain);
        }
    }

    public static final class Follow extends Job {
        private final Setting.Text player = text("spieler", "Player name", "");

        public Follow() {
            super("folgen", "Follow");
        }

        @Override String start() {
            if (player.value.isBlank()) return "No player set";
            BaritoneLink.follow(player.value.trim());
            return "Following " + player.value.trim();
        }
    }

    public static final class Stop extends Job {
        public Stop() {
            super("stopp", "Stop");
        }

        @Override String start() {
            BaritoneLink.stop();
            return "Baritone stopped";
        }
    }
}
