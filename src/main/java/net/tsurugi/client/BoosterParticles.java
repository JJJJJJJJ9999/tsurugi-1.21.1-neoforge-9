package net.tsurugi.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.player.AbstractClientPlayer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.tsurugi.suit.TsurugiSuit;

/**
 * Flame and smoke jetting out of the four back-mounted booster nozzles of every flying suit (yours and other
 * players'). Spawned on the client, from the same nozzle positions the booster model is drawn at, and
 * thrown backwards along the body so it actually looks like exhaust.
 */
public final class BoosterParticles {
    /** {sideways model px, px below the shoulder line, px behind the body center} (matches BoosterLayer). */
    private static final double[][] NOZZLES = {
            {-3, 2.5, 9.8}, {3, 2.5, 9.8},
            {-3, 7.5, 8.8}, {3, 7.5, 8.8},
    };
    private static final double FLAME_SPEED = 0.45;
    private static final double SMOKE_SPEED = 0.28;

    /**
     * Exhaust within this many blocks of the camera is never spawned and is deleted if it drifts in, so the
     * flames and smoke trailing behind you (third-person from behind, or looking back) can't fill the screen.
     */
    private static final double CAMERA_CLEARANCE = 3.5;
    private static final double CLEARANCE_SQ = CAMERA_CLEARANCE * CAMERA_CLEARANCE;
    private static final int MAX_LIVE = 600;
    /** Exhaust particles we spawned and still watch (client thread only). */
    private static final List<Particle> LIVE = new ArrayList<>();

    private BoosterParticles() {}

    /**
     * Spawns straight into the particle engine instead of through the level, which skips the Particles video
     * setting (Minimal / Decreased) and the 32-block particle range: the exhaust always shows.
     */
    private static void spawn(Minecraft mc, Vec3 cam, ParticleOptions type, Vec3 pos, Vec3 vel) {
        if (pos.distanceToSqr(cam) < CLEARANCE_SQ || LIVE.size() >= MAX_LIVE) return;
        Particle part = mc.particleEngine.createParticle(type, pos.x, pos.y, pos.z, vel.x, vel.y, vel.z);
        if (part == null) return;
        mc.particleEngine.add(part);
        LIVE.add(part);
    }

    /** Drop finished particles and delete any that drifted into the camera. */
    private static void cull(Vec3 cam) {
        Iterator<Particle> it = LIVE.iterator();
        while (it.hasNext()) {
            Particle part = it.next();
            if (!part.isAlive()) {
                it.remove();
            } else if (part.getBoundingBox().getCenter().distanceToSqr(cam) < CLEARANCE_SQ) {
                part.remove();
                it.remove();
            }
        }
    }

    /** Once per client tick. {@code localBoosting}: the thruster key is held (covers the launch off the ground). */
    public static void tick(Minecraft mc, boolean localBoosting) {
        ClientLevel level = mc.level;
        if (level == null) {
            LIVE.clear();
            return;
        }
        if (mc.isPaused()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        cull(cam);
        for (AbstractClientPlayer p : level.players()) {
            if (p.isInvisible() || !TsurugiSuit.isPiloting(p)) continue;
            if (p.isFallFlying() || (p == mc.player && localBoosting)) {
                emit(mc, cam, level, p);
            }
        }
    }

    private static void emit(Minecraft mc, Vec3 cam, ClientLevel level, AbstractClientPlayer p) {
        RandomSource rnd = level.random;
        double unit = 0.9375 / 16.0 * TsurugiSuit.MODEL_SCALE;

        // body axis (feet -> head) and the direction the back faces
        Vec3 axis;
        Vec3 back;
        double lift = 0.0;
        if (p.isFallFlying()) {
            // gliding: the body lies along the view direction, back to the sky
            Vec3 look = p.getLookAngle();
            double hl = Math.sqrt(look.x * look.x + look.z * look.z);
            double fx;
            double fz;
            if (hl > 1.0E-4) {
                fx = look.x / hl;
                fz = look.z / hl;
            } else {
                float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
                fx = -Mth.sin(yaw);
                fz = Mth.cos(yaw);
            }
            axis = look;
            back = new Vec3(-fx * look.y, hl, -fz * look.y);
        } else {
            float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
            axis = new Vec3(0, 1, 0);
            back = new Vec3(Mth.sin(yaw), 0, -Mth.cos(yaw));
            lift = p.isCrouching() ? -0.3 : 0.0;
        }
        Vec3 side = axis.cross(back);

        // per-tick displacement; spawn halfway along it so the flame never appears ahead of the drawn nozzle
        Vec3 move = new Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
        Vec3 base = new Vec3(p.getX(), p.getY(), p.getZ()).subtract(move.scale(0.5))
                .add(axis.scale(24.0 * unit)).add(0, lift, 0);

        for (double[] n : NOZZLES) {
            Vec3 pos = base.add(side.scale(n[0] * unit)).subtract(axis.scale(n[1] * unit)).add(back.scale(n[2] * unit));
            for (int i = 0; i < 2; i++) {
                Vec3 v = move.add(back.scale(FLAME_SPEED * (0.8 + rnd.nextDouble() * 0.4)))
                        .add((rnd.nextDouble() - 0.5) * 0.06, (rnd.nextDouble() - 0.5) * 0.06,
                                (rnd.nextDouble() - 0.5) * 0.06);
                spawn(mc, cam, ParticleTypes.FLAME, pos, v);
            }
            Vec3 sv = move.scale(0.8).add(back.scale(SMOKE_SPEED * (0.8 + rnd.nextDouble() * 0.4)))
                    .add((rnd.nextDouble() - 0.5) * 0.05, (rnd.nextDouble() - 0.5) * 0.05,
                            (rnd.nextDouble() - 0.5) * 0.05);
            spawn(mc, cam, ParticleTypes.LARGE_SMOKE, pos, sv);
        }
    }
}
