package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.List;
import net.minecraft.client.entity.EntityPlayerSP;

/** Buttons for Baritone. */
public final class Jobs {
    private Jobs() {}

    private abstract static class Job extends Module {
        Job(String id, String name) {
            super(Category.BARITONE, id, name, true);
        }

        /** @return message for the player */
        abstract String start();

        @Override protected void run(EntityPlayerSP p) {
            Modules.message(BaritoneLink.loaded() ? start() : "Baritone ist nicht installiert");
        }
    }

    public static final class Go extends Job {
        private final Setting.Text goal = text("ziel", "x y z oder x z", "");

        public Go() {
            super("ziel", "Ziel");
        }

        @Override String start() {
            String[] n = goal.value.trim().split("[\\s,]+");
            try {
                int x = Integer.parseInt(n[0]), last = Integer.parseInt(n[n.length - 1]);
                if (n.length != 2 && n.length != 3) throw new NumberFormatException();
                BaritoneLink.go(x, n.length == 3 ? Integer.valueOf(n[1]) : null, last);
                return "Unterwegs nach " + String.join(" ", n);
            } catch (NumberFormatException e) {
                return "Kein Ziel eingestellt (x y z oder x z)";
            }
        }
    }

    public static final class Mine extends Job {
        private final Setting.Ids blocks = ids("bloecke", "Blöcke", true);

        public Mine() {
            super("abbauen", "Abbauen");
        }

        boolean wants(String block) {
            return blocks.value.contains(block);
        }

        /** Without tags, which Baritone does not know. */
        List<String> plain() {
            return blocks.value.stream().filter(b -> !b.startsWith("#")).collect(java.util.stream.Collectors.toList());
        }

        @Override String start() {
            var plain = plain();
            if (plain.isEmpty()) return "Keine Blöcke gewählt (Tags kennt Baritone nicht)";
            BaritoneLink.mine(plain);
            return "Baue ab: " + String.join(", ", plain);
        }
    }

    public static final class Follow extends Job {
        private final Setting.Text player = text("spieler", "Spielername", "");

        public Follow() {
            super("folgen", "Folgen");
        }

        @Override String start() {
            if (player.value.isBlank()) return "Kein Spieler eingestellt";
            BaritoneLink.follow(player.value.trim());
            return "Folge " + player.value.trim();
        }
    }

    public static final class Stop extends Job {
        public Stop() {
            super("stopp", "Stopp");
        }

        @Override String start() {
            BaritoneLink.stop();
            return "Baritone gestoppt";
        }
    }
}
