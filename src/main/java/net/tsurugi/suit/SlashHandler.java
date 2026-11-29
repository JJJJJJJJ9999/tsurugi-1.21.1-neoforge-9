package net.tsurugi.suit;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.common.Tags;
import net.tsurugi.item.TsurugiBladeItem;

/**
 * Server side of the Type-00 slash. The client sends the swing angle (0/45/90/135 deg, 0 = horizontal).
 * The slash is a flat line across the view, so a horizontal swing cuts a horizontal gash, a vertical
 * swing a vertical one, and so on. Soft blocks along it are cut into the surface; living things in the
 * blade's plane take heavy damage: 20 normally, 30 while flying, 50 when diving.
 */
public final class SlashHandler {
    /** A normal swing. */
    public static final float BASE_DAMAGE = 20.0F;
    /** A swing while flying (thrusting or gliding). */
    public static final float FLYING_DAMAGE = 30.0F;
    /** A downward strike while flying, with gravity behind it. */
    public static final float DIVE_DAMAGE = 50.0F;
    /** Blocks per tick of downward movement that counts as diving (about 6 blocks/s). */
    public static final double DIVE_SPEED = 0.3;
    public static final double REACH = 8.5;
    public static final double HALF_LENGTH = 5.5;
    public static final double HALF_THICKNESS = 1.4;
    /** Cooldown after a slash that caught a living thing (0.6 s). */
    public static final int COOLDOWN_TICKS = 12;
    /** Cooldown after a slash through air / blocks only: 1 tick = 0.05 s. */
    public static final int MISS_COOLDOWN_TICKS = 1;
    /** Blocks this hard or harder are never cut (obsidian is 50, reinforced deepslate 55). */
    public static final float HARDNESS_LIMIT = 50.0F;
    public static final int DEPTH = 2;
    public static final int MAX_BLOCKS = 96;

    /**
     * True only while a slash is breaking blocks. The blade's canAttackBlock() reports this value:
     * Forge's break hook treats "can't attack block" as a veto, which is what used to stop every cut.
     */
    private static volatile boolean slashing = false;

    private SlashHandler() {}

    public static boolean isSlashing() {
        return slashing;
    }

    /**
     * Wood, dirt, stone, deepslate, concrete, glass... everything except unbreakables (bedrock and friends),
     * obsidian-class blocks, ores/ancient debris, and block entities (chests, furnaces, spawners).
     */
    private static boolean isCuttable(ServerLevel level, BlockPos pos, BlockState st) {
        float hardness = st.getDestroySpeed(level, pos);
        if (hardness < 0 || hardness >= HARDNESS_LIMIT) return false;
        if (st.is(Tags.Blocks.ORES) || st.is(Blocks.ANCIENT_DEBRIS)
                || st.is(Blocks.OBSIDIAN) || st.is(Blocks.CRYING_OBSIDIAN)) {
            return false;
        }
        return level.getBlockEntity(pos) == null;
    }

    public static int snap(int deg) {
        int d = Math.floorMod(deg, 180);
        return (Math.round(d / 45.0F) * 45) % 180;
    }

    public static void slash(ServerPlayer p, int angleDeg) {
        var held = p.getMainHandItem();
        if (!TsurugiSuit.isPiloting(p) || !(held.getItem() instanceof TsurugiBladeItem)
                || !TsurugiSuit.hasPower(p) || p.getCooldowns().isOnCooldown(held.getItem())) {
            return;
        }
        ServerLevel level = p.serverLevel();

        boolean flying = p.isFallFlying() || SuitEvents.isBoosting(p);
        // striking downwards while flying is a dive strike, however fast you are falling
        boolean diving = flying && p.getLookAngle().y < -0.3;
        float damage = diving ? DIVE_DAMAGE : flying ? FLYING_DAMAGE : BASE_DAMAGE;

        double rad = Math.toRadians(snap(angleDeg));
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        Vec3 look = p.getLookAngle();
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        Vec3 up = right.cross(look).normalize();
        Vec3 dir = right.scale(cos).add(up.scale(sin)); // direction of the slash line
        Vec3 eye = p.getEyePosition();

        // ---- where is the slash centered? ----
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(REACH + 1)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        Vec3 center = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : eye.add(look.scale(4.0));

        // ---- blocks: trace the line across the surface, follow its contour, cut DEPTH deep ----
        Set<BlockPos> targets = new LinkedHashSet<>();
        for (double t = -HALF_LENGTH; t <= HALF_LENGTH + 1e-6 && targets.size() < MAX_BLOCKS; t += 0.5) {
            Vec3 ray = center.add(dir.scale(t)).subtract(eye);
            double len = ray.length();
            if (len < 0.5) continue;
            Vec3 rd = ray.scale(1.0 / len);
            BlockHitResult h = level.clip(new ClipContext(eye, eye.add(rd.scale(REACH + 2.0)),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
            if (h.getType() != HitResult.Type.BLOCK) continue;
            for (int k = 0; k < DEPTH; k++) {
                targets.add(BlockPos.containing(h.getLocation().add(rd.scale(0.05 + k))));
            }
        }
        int broken = 0;
        // slashing is free: remember the exhaustion level and put it back afterwards, so neither the slash itself
        // nor vanilla's per-block break exhaustion costs any hunger
        float exhaustionBefore = p.getFoodData().getExhaustionLevel();
        slashing = true;
        try {
            for (BlockPos pos : targets) {
                BlockState st = level.getBlockState(pos);
                if (st.isAir() || !st.getFluidState().isEmpty()) continue;
                if (!isCuttable(level, pos, st)) continue;
                if (p.gameMode.destroyBlock(pos)) broken++;
            }
        } finally {
            slashing = false;
        }

        // ---- entities in the blade's plane ----
        boolean hitSomething = false;
        boolean engaged = false; // at least one living thing was in the blade's path
        AABB area = new AABB(eye, eye.add(look.scale(REACH))).inflate(HALF_LENGTH + 1.5);
        for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (t == p || !t.isAlive() || t.isSpectator() || t instanceof ArmorStand) continue;
            if (t.isAlliedTo(p) || (t instanceof TamableAnimal ta && ta.isOwnedBy(p))) continue;
            Vec3 c = t.getBoundingBox().getCenter().subtract(eye);
            double a = c.dot(look);
            double x = c.dot(right);
            double y = c.dot(up);
            double along = x * cos + y * sin;
            double across = -x * sin + y * cos;
            double pad = Math.max(t.getBbWidth(), t.getBbHeight()) * 0.5 + 0.3;
            if (a < -pad || a > REACH + pad) continue;
            if (Math.abs(along) > HALF_LENGTH + pad || Math.abs(across) > HALF_THICKNESS + pad) continue;
            if (NeoForge.EVENT_BUS.post(new AttackEntityEvent(p, t)).isCanceled()) continue;
            engaged = true;
            if (t.hurt(level.damageSources().playerAttack(p), damage)) {
                hitSomething = true;
                t.knockback(0.9, Mth.sin(p.getYRot() * Mth.DEG_TO_RAD), -Mth.cos(p.getYRot() * Mth.DEG_TO_RAD));
            }
        }

        // swinging at air or blocks barely costs any time; connecting with something does
        p.getCooldowns().addCooldown(held.getItem(), engaged ? COOLDOWN_TICKS : MISS_COOLDOWN_TICKS);

        // ---- feedback ----
        int i = 0;
        for (double t = -HALF_LENGTH; t <= HALF_LENGTH; t += 0.6, i++) {
            Vec3 pt = center.add(dir.scale(t));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pt.x, pt.y, pt.z, 2, 0.08, 0.08, 0.08, 0.02);
            if (i % 3 == 0) {
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
            }
        }
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1.3F, 0.7F);
        if (hitSomething) {
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
                    SoundSource.PLAYERS, 1.0F, 0.8F);
            p.displayClientMessage(Component.literal("Impact " + Math.round(damage)), true);
        }
        p.getFoodData().setExhaustion(exhaustionBefore);
    }
}
