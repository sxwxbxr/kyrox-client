package com.sxwxbxr.kyrox;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.client.CPacketEntityAction;
import net.minecraft.network.play.client.CPacketPlayer;
import net.minecraft.network.play.server.SPacketAnimation;
import net.minecraft.network.play.server.SPacketEntityVelocity;
import net.minecraft.network.play.server.SPacketExplosion;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ChatType;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import org.lwjgl.input.Keyboard;
import net.minecraftforge.event.world.GetCollisionBoxesEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * What the other versions do with mixins, done with Forge events and a packet handler: nothing here patches classes,
 * so it cannot collide with the mixin mods of a pack.
 */
public final class Hooks {
    private static final String HANDLER = "kyrox";
    private final Map<String, Integer> lines = new HashMap<>();
    private int times, nextLine = 0x48430000;
    private String last;
    private boolean held;

    /** A full block keeps the player far enough from the spikes; the water surface carries him. */
    @SubscribeEvent
    public void collision(GetCollisionBoxesEvent e) {
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p == null || e.getEntity() != p) return;
        boolean cactus = Modules.ANTI_CACTUS.active(), water = Modules.JESUS.stands(p);
        if (!cactus && !water) return;
        AxisAlignedBB box = e.getAabb();
        for (BlockPos pos : BlockPos.getAllInBox(new BlockPos(box.minX, box.minY, box.minZ), new BlockPos(box.maxX, box.maxY, box.maxZ))) {
            Block block = p.world.getBlockState(pos).getBlock();
            AxisAlignedBB solid = null;
            if (cactus && block == Blocks.CACTUS) solid = new AxisAlignedBB(pos);
            // Only from above, so that somebody already in the water is not stuck inside a solid block.
            else if (water && p.world.getBlockState(pos).getMaterial() == Material.WATER && p.getEntityBoundingBox().minY >= pos.getY() + 0.85)
                solid = new AxisAlignedBB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 0.875, pos.getZ() + 1);
            if (solid != null && box.intersects(solid)) e.getCollisionBoxesList().add(solid);
        }
    }

    /** Own mouse hits: attackEntity sends its packet before the attack event of Forge. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void mouse(MouseEvent e) {
        if (e.isButtonstate()) attackKey(e.getButton() - 100);
    }

    @SubscribeEvent
    public void keyboard(InputEvent.KeyInputEvent e) {
        if (Keyboard.getEventKeyState()) attackKey(Keyboard.getEventKey());
        dropEarlyHit();
    }

    @SubscribeEvent
    public void button(InputEvent.MouseInputEvent e) {
        dropEarlyHit();
    }

    /** Takes back a press the game has noted but not carried out yet. */
    private static void dropEarlyHit() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.objectMouseOver == null || !Modules.TIMING.refuses(mc.player, mc.objectMouseOver.entityHit)) return;
        while (mc.gameSettings.keyBindAttack.isPressed());
    }

    private static void attackKey(int code) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen == null && mc.gameSettings.keyBindAttack.isActiveAndMatches(code) && mc.objectMouseOver != null && mc.objectMouseOver.entityHit != null
                && !Modules.TIMING.refuses(mc.player, mc.objectMouseOver.entityHit))
            Modules.CRITICALS.before(mc.player, mc.objectMouseOver.entityHit);
    }

    /** Folds repeated lines into one with a counter. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void chat(ClientChatReceivedEvent e) {
        if (!Modules.ANTI_SPAM.active() || e.getType() == ChatType.GAME_INFO) return;
        String text = e.getMessage().getUnformattedText();
        times = text.equals(last) ? times + 1 : 1;
        if (times == 1) nextLine++;
        last = text;
        ITextComponent line = times == 1 ? e.getMessage() : e.getMessage().createCopy().appendText(" [x" + times + "]");
        e.setCanceled(true);
        Minecraft.getMinecraft().ingameGUI.getChatGUI().printChatMessageWithOptionalDeletion(line, nextLine);
    }

    /** Takes back the push of flowing water, computed as the game does it; runs after it, before the player moves. */
    @SubscribeEvent
    public void flow(InputUpdateEvent e) {
        var p = e.getEntityPlayer();
        if (!Modules.ANTI_WATER_PUSH.active() || !p.isInWater() || p.capabilities.isFlying) return;
        AxisAlignedBB box = p.getEntityBoundingBox().grow(0, -0.4, 0).shrink(0.001);
        Vec3d push = Vec3d.ZERO;
        for (BlockPos pos : BlockPos.getAllInBox(new BlockPos(box.minX, box.minY, box.minZ), new BlockPos(box.maxX, box.maxY, box.maxZ))) {
            var state = p.world.getBlockState(pos);
            if (state.getMaterial() == Material.WATER) push = state.getBlock().modifyAcceleration(p.world, pos, p, push);
        }
        if (push.length() == 0) return;
        push = push.normalize().scale(0.014);
        p.motionX -= push.x;
        p.motionY -= push.y;
        p.motionZ -= push.z;
    }

    /** AntiFall's edge guard, after every change of the input. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void edge(InputUpdateEvent e) {
        var p = Minecraft.getMinecraft().player;
        if (p != null && e.getEntityPlayer() == p) Modules.ANTI_FALL.guard(p, e.getMovementInput());
    }

    /** Lets go of the attack key for the length of a tick, so that the game does not dig during a fight. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void dig(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding key = mc.gameSettings.keyBindAttack;
        if (e.phase == TickEvent.Phase.START) {
            held = mc.player != null && mc.currentScreen == null && key.isKeyDown() && Modules.fighting();
            if (held) KeyBinding.setKeyBindState(key.getKeyCode(), false);
        } else if (held && mc.currentScreen == null && GameSettings.isKeyDown(key)) KeyBinding.setKeyBindState(key.getKeyCode(), true);
    }

    @SubscribeEvent
    public void connect(TickEvent.ClientTickEvent e) {
        var connection = Minecraft.getMinecraft().getConnection();
        if (connection == null) return;
        Channel channel = connection.getNetworkManager().channel();
        if (channel.pipeline().get(HANDLER) == null && channel.pipeline().get("packet_handler") != null)
            channel.pipeline().addBefore("packet_handler", HANDLER, new Packets());
    }

    /** Runs on the network thread. */
    private static final class Packets extends ChannelDuplexHandler {
        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            EntityPlayerSP p = Minecraft.getMinecraft().player;
            if (msg instanceof SPacketAnimation && ((SPacketAnimation) msg).getAnimationType() == 4) {
                int hit = ((SPacketAnimation) msg).getEntityID();
                Minecraft.getMinecraft().addScheduledTask(() -> Modules.CRITICALS.seen(hit));
            }
            if (Modules.ANTI_KNOCKBACK.active() && p != null) {
                if (msg instanceof SPacketEntityVelocity && ((SPacketEntityVelocity) msg).getEntityID() == p.getEntityId()) return;
                if (msg instanceof SPacketExplosion) {
                    SPacketExplosion x = (SPacketExplosion) msg;
                    msg = new SPacketExplosion(x.getX(), x.getY(), x.getZ(), x.getStrength(), x.getAffectedBlockPositions(), Vec3d.ZERO);
                }
            }
            super.channelRead(ctx, msg);
        }

        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            // The server charges sprinting only if it knows of it.
            if (msg instanceof CPacketEntityAction && ((CPacketEntityAction) msg).getAction() == CPacketEntityAction.Action.START_SPRINTING && Modules.ANTI_HUNGER.active()) {
                ReferenceCountUtil.release(msg);
                promise.setSuccess();
                return;
            }
            if (msg instanceof CPacketPlayer) msg = ground((CPacketPlayer) msg);
            super.write(ctx, msg, promise);
        }

        private CPacketPlayer ground(CPacketPlayer m) {
            EntityPlayerSP p = Minecraft.getMinecraft().player;
            if (p == null) return m;
            boolean real = m.isOnGround(), fly = Modules.FLIGHT.active();
            // The server adds up fall distance during a descending flight, which the client does not see.
            boolean claim = real || fly || Modules.NO_FALL.active() && p.fallDistance > 2;
            if (claim == real) return m;
            if (m instanceof CPacketPlayer.PositionRotation)
                return new CPacketPlayer.PositionRotation(m.getX(0), m.getY(0), m.getZ(0), m.getYaw(0), m.getPitch(0), claim);
            if (m instanceof CPacketPlayer.Position) return new CPacketPlayer.Position(m.getX(0), m.getY(0), m.getZ(0), claim);
            if (m instanceof CPacketPlayer.Rotation) return new CPacketPlayer.Rotation(m.getYaw(0), m.getPitch(0), claim);
            return new CPacketPlayer(claim);
        }
    }
}
