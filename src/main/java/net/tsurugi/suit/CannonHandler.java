package net.tsurugi.suit;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Arm cannons: auto-firing energy rounds. Ammo is free; the cost is hunger, paid per shot on top of
 * everything else the suit already drains. Fires alternately from the right and left arm.
 *
 * Rounds glow golden yellow. They are fast projectiles (10 blocks per tick, 200 blocks/s) rather than hitscan: each one flies from
 * the muzzle toward whatever the crosshair is on, and every tick it sweeps its whole path for blocks and
 * living things, so it can't tunnel through thin targets.
 */
public final class CannonHandler {
    /** Ticks between shots (5 = 4 shots per second). */
    public static final int INTERVAL = 5;
    public static final double RANGE = 64.0;
    /** Round speed in blocks per tick. */
    public static final double BULLET_SPEED = 10.0;
    /** How far past a target's hitbox a round still connects (bigger = fatter bullet). */
    public static final double BULLET_RADIUS = 0.5;
    public static final int BULLET_LIFETIME = (int) Math.ceil(RANGE / BULLET_SPEED) + 1;
    /** 20 damage: one-shots a zombie (20 HP) unless it wears armor. */
    public static final float DAMAGE = 20.0F;
    /** Exhaustion per shot: continuous fire is about 0.75 exhaustion/s, roughly 11 extra hunger points per minute. */
    public static final float SHOT_DRAIN = 0.15F;

    /** Golden-yellow tracer: the body of the streak, and a brighter, larger core spark. */
    /** how long a hit keeps its target burning (ticks) */
    private static final int FIRE_TICKS = 100;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0F, 0.90F, 0.38F), 1.4F);
    private static final DustParticleOptions GOLD_CORE = new DustParticleOptions(new Vector3f(1.0F, 0.96F, 0.62F), 2.0F);

    /** Rounds currently in flight (server thread only). */
    private static final List<Bullet> BULLETS = new ArrayList<>();

    private CannonHandler() {}

    private static final class Bullet {
        final ServerLevel level;
        final UUID owner;
        final Vec3 vel;
        Vec3 pos;
        int age;

        Bullet(ServerLevel level, UUID owner, Vec3 pos, Vec3 vel) {
            this.level = level;
            this.owner = owner;
            this.pos = pos;
            this.vel = vel;
        }
    }

    private static boolean canHit(Entity e, Player owner) {
        return e instanceof LivingEntity le && le.isAlive() && !le.isSpectator() && !(e instanceof ArmorStand)
                && !e.isAlliedTo(owner) && !(e instanceof TamableAnimal ta && ta.isOwnedBy(owner));
    }

    public static void fire(ServerPlayer p, boolean rightArm) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 end = eye.add(look.scale(RANGE));

        // where is the crosshair pointing? (first block, or the first living thing in front of it)
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, p, eye, stop,
                new AABB(eye, stop).inflate(1.0), e -> canHit(e, p));
        Vec3 aim = eh != null ? eh.getLocation() : stop;

        // muzzle: out in front of the chosen arm, so the round visibly leaves the cannon
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        double s = TsurugiSuit.MODEL_SCALE;
        Vec3 origin = eye.add(look.scale(0.9)).add(right.scale((rightArm ? 0.5 : -0.5) * s)).add(0, -0.45 * s, 0);
        // muzzle pushed into a wall (standing right up against it): start the round at the wall instead
        BlockHitResult mz = level.clip(new ClipContext(eye, origin, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (mz.getType() != HitResult.Type.MISS) origin = mz.getLocation();

        Vec3 dir = aim.subtract(origin);
        dir = dir.lengthSqr() < 1.0 ? look : dir.normalize();
        BULLETS.add(new Bullet(level, p.getUUID(), origin, dir.scale(BULLET_SPEED)));

        burst(level, GOLD_CORE, origin.x, origin.y, origin.z, 3, 0.04, 0.04, 0.04, 0.0);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_BLAST,
                SoundSource.PLAYERS, 0.5F, 1.7F);

        TsurugiSuit.drain(p, SHOT_DRAIN);
    }

    /** Players within this distance (squared) get the round's particles. */
    private static final double FX_RANGE_SQ = 128.0 * 128.0;

    /**
     * Sends particles flagged "override limiter", so clients show them even on Minimal / Decreased particle
     * settings (and past the normal 32-block particle range).
     */
    private static <T extends ParticleOptions> void burst(ServerLevel level, T type, double x, double y, double z,
                                                         int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer sp : level.players()) {
            if (sp.distanceToSqr(x, y, z) <= FX_RANGE_SQ) {
                level.sendParticles(sp, type, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }

    private record Strike(LivingEntity entity, Vec3 pos) {}

    /** First living thing along from->to, hit boxes widened by BULLET_RADIUS. */
    private static Strike findTarget(ServerLevel level, ServerPlayer owner, Vec3 from, Vec3 to) {
        Strike best = null;
        double bestSq = Double.MAX_VALUE;
        AABB sweep = new AABB(from, to).inflate(1.0 + BULLET_RADIUS);
        for (Entity c : level.getEntities(owner, sweep, e -> canHit(e, owner))) {
            if (!(c instanceof LivingEntity le)) continue;
            AABB bb = c.getBoundingBox().inflate(BULLET_RADIUS);
            Vec3 hit = bb.contains(from) ? from : bb.clip(from, to).orElse(null);
            if (hit == null) continue;
            double d = from.distanceToSqr(hit);
            if (d < bestSq) {
                bestSq = d;
                best = new Strike(le, hit);
            }
        }
        return best;
    }

    /** Advance every round in flight by one tick (called from the server tick). */
    public static void tickBullets() {
        if (BULLETS.isEmpty()) return;
        Iterator<Bullet> it = BULLETS.iterator();
        while (it.hasNext()) {
            if (!step(it.next())) it.remove();
        }
    }

    public static void clearBullets() {
        BULLETS.clear();
    }

    /** @return true while the round keeps flying. */
    private static boolean step(Bullet b) {
        ServerLevel level = b.level;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(b.owner);
        if (owner == null) return false;

        Vec3 from = b.pos;
        Vec3 to = from.add(b.vel);
        BlockHitResult bh = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner));
        boolean hitBlock = bh.getType() != HitResult.Type.MISS;
        Vec3 stop = hitBlock ? bh.getLocation() : to;

        Strike strike = findTarget(level, owner, from, stop);
        Vec3 impact = strike != null ? strike.pos() : stop;

        // glowing streak along the path travelled this tick
        Vec3 seg = impact.subtract(from);
        double len = seg.length();
        if (len > 0.01) {
            Vec3 d = seg.scale(1.0 / len);
            for (double t = 0.0; t < len; t += 1.0) {
                Vec3 pt = from.add(d.scale(t));
                // fat streak: a cluster of sparks, with a bright core every other block
                burst(level, GOLD, pt.x, pt.y, pt.z, 3, 0.12, 0.12, 0.12, 0.0);
                if (((int) t & 1) == 0) {
                    burst(level, GOLD_CORE, pt.x, pt.y, pt.z, 1, 0.02, 0.02, 0.02, 0.0);
                }
            }
        }

        if (strike != null) {
            LivingEntity target = strike.entity();
            target.invulnerableTime = 0; // rapid fire shouldn't be eaten by damage immunity frames
            // ignite first: a bullet that kills in one hit must still count as "died burning" (cooked drops)
            if (!target.fireImmune()) {
                target.setRemainingFireTicks(Math.max(target.getRemainingFireTicks(), FIRE_TICKS));
                target.addTag(CookedDrops.TAG);
            }
            target.hurt(level.damageSources().playerAttack(owner), DAMAGE);
            burst(level, GOLD_CORE, impact.x, impact.y, impact.z, 10, 0.2, 0.2, 0.2, 0.0);
            burst(level, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 4, 0.2, 0.2, 0.2, 0.1);
            return false;
        }
        if (hitBlock) {
            burst(level, GOLD, impact.x, impact.y, impact.z, 5, 0.1, 0.1, 0.1, 0.0);
            burst(level, ParticleTypes.SMOKE, impact.x, impact.y, impact.z, 3, 0.1, 0.1, 0.1, 0.02);
            return false;
        }
        b.pos = to;
        return ++b.age < BULLET_LIFETIME;
    }
}
