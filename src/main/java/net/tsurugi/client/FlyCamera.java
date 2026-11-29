package net.tsurugi.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.tsurugi.TsurugiMod;
import net.neoforged.neoforge.network.PacketDistributor;
import net.tsurugi.net.Packets;

/**
 * Free flight camera. While flying, mouse up/down turns the camera through a full 360 degrees (loops), and the
 * scroll wheel rolls it. Without scrolling the roll eases back to level. Outside flight nothing changes.
 *
 * The player entity keeps a normal, clamped look (so aiming, thrust, bullets and slashes still point where the
 * camera points): past straight up/down the entity holds the mirrored look (yaw + 180, pitch 180 - p) and the
 * camera/body are drawn with the true values.
 */
@EventBusSubscriber(modid = TsurugiMod.MOD_ID, value = Dist.CLIENT)
public final class FlyCamera {
    private static final float ROLL_PER_NOTCH = 15.0F;
    private static final float ROLL_RETURN_PER_TICK = 2.5F;
    private static final int ROLL_IDLE_TICKS = 8;

    private static boolean active = false;
    /** true pitch, wrapped to (-180, 180]; positive = looking down */
    private static double pitch = 0;
    /** |pitch| > 90: the entity holds the mirrored look */
    private static boolean flipped = false;
    private static float lastFolded = 0;
    private static float roll = 0;
    private static float rollO = 0;
    private static int idle = 0;
    private static boolean posed = false;
    private static boolean posedLocal = false;

    private FlyCamera() {}

    public static boolean isActive() {
        return active;
    }

    /** Camera roll in degrees for the current frame (0 when not flying). */
    public static float rollDegrees(float partial) {
        return active ? Mth.lerp(partial, rollO, roll) : 0.0F;
    }

    /** Once per client tick. {@code fly} = suited, powered, airborne and boosting or gliding. */
    public static void tick(LocalPlayer p, boolean fly) {
        if (fly && !active) {
            active = true;
            pitch = p.getXRot();
            flipped = false;
            lastFolded = p.getXRot();
            roll = 0;
            rollO = 0;
            idle = 0;
            return;
        }
        if (!fly) {
            if (active) {
                p.setXRot(lastFolded);
                p.xRotO = lastFolded;
                PacketDistributor.sendToServer(new Packets.Orient(0.0F, 0.0F, false));
            }
            active = false;
            flipped = false;
            roll = 0;
            rollO = 0;
            return;
        }
        rollO = roll;
        if (p.tickCount % 2 == 0) PacketDistributor.sendToServer(new Packets.Orient((float) pitch, wrapRoll(), true));
        p.setXRot(lastFolded); // game logic (aiming, thrust, packets) sees the real look; zeroed again below
        p.xRotO = lastFolded;
        if (++idle > ROLL_IDLE_TICKS) {
            float target = Math.round(roll / 360.0F) * 360.0F;
            roll += Mth.clamp(target - roll, -ROLL_RETURN_PER_TICK, ROLL_RETURN_PER_TICK);
            if (Math.abs(target - roll) < 0.001F) { // arrived: wrap so the numbers never grow
                roll -= target;
                rollO -= target;
            }
        }
    }

    /** Called at the very end of the tick: park the pitch at 0 so the next frame's mouse input is never clamped. */
    public static void endTick(LocalPlayer p) {
        if (!active) return;
        p.setXRot(0.0F);
        p.xRotO = 0.0F;
    }

    private static float wrapRoll() {
        return Mth.wrapDegrees(roll);
    }

    private static double wrap(double d) {
        d = d % 360.0;
        if (d > 180.0) d -= 360.0;
        if (d <= -180.0) d += 360.0;
        return d;
    }

    /** Start of a tick: game logic must see the real (folded) look. */
    @SubscribeEvent
    public static void onTickPre(ClientTickEvent.Pre e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (active && p != null) {
            p.setXRot(lastFolded);
            p.xRotO = lastFolded;
        }
    }

    /** After everything else has run this tick: park the pitch at 0 again. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTickPost(ClientTickEvent.Post e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) endTick(p);
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (!active || p == null) return;
        boolean was = flipped;
        // between ticks the entity pitch rests at 0, so this is exactly the mouse movement of this frame
        double delta = p.getXRot();
        if (delta != 0.0) {
            pitch = wrap(pitch + delta);
            boolean f = Math.abs(pitch) > 90.0;
            float folded = f ? (float) (Math.signum(pitch) * 180.0 - pitch) : (float) pitch;
            if (f != flipped) {
                flipped = f;
                p.setYRot(p.getYRot() + 180.0F);
                p.yRotO += 180.0F;
                p.yBodyRot += 180.0F;
                p.yBodyRotO += 180.0F;
                p.yHeadRot += 180.0F;
                p.yHeadRotO += 180.0F;
            }
            lastFolded = folded;
            p.setXRot(0.0F);
            p.xRotO = 0.0F;
        }
        // the camera was set up from the entity before this flip, so undo the old mirror yaw
        e.setYaw(e.getYaw() - (was ? 180.0F : 0.0F));
        e.setPitch(mc.options.getCameraType().isMirrored() ? (float) -pitch : (float) pitch);
        e.setRoll(rollDegrees((float) e.getPartialTick()));
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent e) {
        if (!active || Minecraft.getInstance().screen != null) return;
        double d = e.getScrollDeltaY();
        if (d == 0.0) return;
        e.setCanceled(true); // the wheel rolls the camera instead of changing the hotbar slot
        roll += (float) d * ROLL_PER_NOTCH;
        idle = 0;
    }

    /** The body leans and rolls with the camera (own player from local state, other players from the server). */
    @SubscribeEvent
    public static void onPlayerPre(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        float partial = (float) e.getPartialTick();
        PoseStack ps = e.getPoseStack();
        if (p == Minecraft.getInstance().player) {
            if (!active) return;
            p.setXRot(lastFolded); // head follows the look while the body is drawn
            p.xRotO = lastFolded;
            pose(ps, p, p.getYRot(), lastFolded, Mth.lerp(partial, rollO, roll) + (flipped ? 180.0F : 0.0F));
            posed = true;
            posedLocal = true;
        } else {
            ClientOrient.State st = ClientOrient.get(p.getId());
            if (st == null) return;
            float pf = Mth.lerp(partial, p.xRotO, p.getXRot());
            float yaw = Mth.rotLerp(partial, p.yRotO, p.getYRot());
            pose(ps, p, yaw, pf, st.shownRoll + (Math.abs(st.pitch) > 90.0F ? 180.0F : 0.0F));
            posed = true;
            posedLocal = false;
        }
    }

    private static void pose(PoseStack ps, Player p, float yaw, float pf, float rollDeg) {
        ps.pushPose();
        double yr = Math.toRadians(yaw);
        double pr = Math.toRadians(pf);
        float lx = (float) (-Math.sin(yr) * Math.cos(pr));
        float ly = (float) -Math.sin(pr);
        float lz = (float) (Math.cos(yr) * Math.cos(pr));
        float cy = p.getBbHeight() * 0.5F;
        ps.translate(0.0, cy, 0.0);
        ps.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(rollDeg), lx, ly, lz));
        if (!p.isFallFlying()) {
            // stand-in for the elytra pose: lean the body towards where you look
            ps.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(90.0F + pf),
                    (float) Math.cos(yr), 0.0F, (float) Math.sin(yr)));
        }
        ps.translate(0.0, -cy, 0.0);
    }

    @SubscribeEvent
    public static void onPlayerPost(RenderPlayerEvent.Post e) {
        if (posed) {
            if (posedLocal) {
                e.getEntity().setXRot(0.0F);
                e.getEntity().xRotO = 0.0F;
            }
            e.getPoseStack().popPose();
            posed = false;
        }
    }
}
