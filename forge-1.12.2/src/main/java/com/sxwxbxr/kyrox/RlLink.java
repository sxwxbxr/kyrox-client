package com.sxwxbxr.kyrox;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.common.Loader;

/** What RLCraft knows about the player beyond vanilla: First Aid body parts and SimpleDifficulty. Read only, all optional. */
public final class RlLink {
    private static final boolean FIRST_AID = Loader.isModLoaded("firstaid"), SIMPLE_DIFFICULTY = Loader.isModLoaded("simpledifficulty");
    private static boolean warned;

    private RlLink() {}

    private static Field animation;
    private static boolean noAnimation = !Loader.isModLoaded("fbp");

    /** Fancy Block Particles shows every placed block for a moment as a block that is not registered. Baritone crashes the game when it looks at one. */
    static void stillBlocks() {
        if (noAnimation) return;
        try {
            if (animation == null) animation = Class.forName("com.TominoCZ.FBP.FBP").getField("fancyPlaceAnim");
            animation.setBoolean(null, false);
        } catch (ReflectiveOperationException e) {
            noAnimation = true;
            warn("Fancy Block Particles", e);
        }
    }

    private static boolean raised;

    /** Baritone aims for eyes at 1.54 while sneaking. FermiumMixins lowers them, so it would look past the block it wants to place against and wait forever. */
    static void sneakingEyes(EntityPlayer p) {
        if (raised) {
            p.eyeHeight = p.getDefaultEyeHeight();
            raised = false;
        }
        if (!p.isSneaking() || p.isPlayerSleeping() || p.isElytraFlying() || !BaritoneLink.pathing()) return;
        float now = p.getEyeHeight();
        if (now <= 0 || Math.abs(now - 1.54F) < 0.01F) return;
        p.eyeHeight *= 1.54F / now;
        raised = true;
    }

    public static boolean firstAid() {
        return FIRST_AID;
    }

    /** Health of the weakest part whose loss kills, as health and as share; {health, share} or null without First Aid. */
    public static double[] vital(EntityPlayer p) {
        if (!FIRST_AID) return null;
        try {
            Field instance = Class.forName("ichttt.mods.firstaid.api.CapabilityExtendedHealthSystem").getField("INSTANCE");
            Object model = p.getCapability((Capability<?>) instance.get(null), null);
            if (model == null) return null;
            double[] out = null;
            Method max = null;
            for (Object part : (Iterable<?>) model) {
                Class<?> type = Class.forName("ichttt.mods.firstaid.api.damagesystem.AbstractDamageablePart");
                if (!type.getField("canCauseDeath").getBoolean(part)) continue;
                if (max == null) max = type.getMethod("getMaxHealth");
                double now = type.getField("currentHealth").getFloat(part), share = now / Math.max(1, (int) max.invoke(part));
                if (out == null) out = new double[] {now, share};
                else out = new double[] {Math.min(out[0], now), Math.min(out[1], share)};
            }
            return out;
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn("First Aid", e);
            // Unreadable counts as empty: the unattended run has to stop rather than trust the total.
            return new double[] {0, 0};
        }
    }

    /** 0 to 20, or -1 when there is no thirst to read. */
    public static int thirst(EntityPlayer p) {
        Object data = data(p, "getThirstData");
        if (data == null) return -1;
        try {
            return (int) Class.forName("com.charles445.simpledifficulty.api.thirst.IThirstCapability").getMethod("getThirstLevel").invoke(data);
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn("SimpleDifficulty", e);
            return -1;
        }
    }

    /** FREEZING, COLD, NORMAL, HOT, BURNING, or null when there is no temperature to read. */
    public static String temperature(EntityPlayer p) {
        Object data = data(p, "getTemperatureData");
        if (data == null) return null;
        try {
            return String.valueOf(Class.forName("com.charles445.simpledifficulty.api.temperature.ITemperatureCapability").getMethod("getTemperatureEnum").invoke(data));
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn("SimpleDifficulty", e);
            return null;
        }
    }

    private static Object data(EntityPlayer p, String getter) {
        if (!SIMPLE_DIFFICULTY) return null;
        try {
            return Class.forName("com.charles445.simpledifficulty.api.SDCapabilities").getMethod(getter, EntityPlayer.class).invoke(null, p);
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn("SimpleDifficulty", e);
            return null;
        }
    }

    private static void warn(String mod, Exception e) {
        if (!warned) Kyrox.LOG.warn("Cannot read {}", mod, e);
        warned = true;
    }
}
