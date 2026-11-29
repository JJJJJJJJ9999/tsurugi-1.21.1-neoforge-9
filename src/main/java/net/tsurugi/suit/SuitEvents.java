package net.tsurugi.suit;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffects;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public class SuitEvents {
    /** player -> game time until which the thruster key is considered held (refreshed by packets). */
    private static final Map<UUID, Long> BOOST_UNTIL = new HashMap<>();
    /** player -> game time until which the arm cannon trigger is considered held. */
    private static final Map<UUID, Long> CANNON_UNTIL = new HashMap<>();
    /** Players the suit is holding in glide. The suit is no longer an elytra in the chest slot, so vanilla would end it. */
    private static final Set<UUID> GLIDING = new HashSet<>();

    public static void setBoost(ServerPlayer p, boolean on) {
        if (on) {
            BOOST_UNTIL.put(p.getUUID(), p.level().getGameTime() + 8);
        } else {
            BOOST_UNTIL.remove(p.getUUID());
        }
    }

    /** True while the thruster key is held (server view). */
    public static boolean isBoosting(ServerPlayer p) {
        Long until = BOOST_UNTIL.get(p.getUUID());
        return until != null && until >= p.level().getGameTime();
    }

    public static void clearBoost(ServerPlayer p) {
        BOOST_UNTIL.remove(p.getUUID());
        CANNON_UNTIL.remove(p.getUUID());
    }

    public static void setCannon(ServerPlayer p, boolean on) {
        if (on) {
            CANNON_UNTIL.put(p.getUUID(), p.level().getGameTime() + 8);
        } else {
            CANNON_UNTIL.remove(p.getUUID());
        }
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        TsurugiSuit.applyAttributes(p);

        if (TsurugiSuit.isPiloting(p)) {
            if (!TsurugiSuit.hasBriefcase(p)) {
                TsurugiSuit.disengage(p, true);
            } else {
                suitTick(p);
            }
        } else if (p.tickCount % 10 == 0) {
            TsurugiSuit.purge(p);
            NightVision.release(p);
        }
        ThreatScanner.tick(p);
        Diagnosis.tick(p);
        NightVision.tick(p);
        Locator.tick(p);
    }

    /** Glide request from the client (jump again in the air, or the thruster key while airborne). */
    public static void startGlide(ServerPlayer p) {
        if (!TsurugiSuit.isPiloting(p) || !TsurugiSuit.hasPower(p) || !canGlideNow(p)) return;
        p.startFallFlying();
        GLIDING.add(p.getUUID());
    }

    public static void stopGlide(ServerPlayer p) {
        if (GLIDING.remove(p.getUUID()) && p.isFallFlying()) p.stopFallFlying();
    }

    private static boolean canGlideNow(ServerPlayer p) {
        return !p.onGround() && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying
                && !p.hasEffect(MobEffects.LEVITATION);
    }

    /** Keeps glide alive past vanilla's elytra check, drains power, ends it on landing / water / no power. */
    private static void glideTick(ServerPlayer p, boolean powered) {
        if (!GLIDING.contains(p.getUUID())) return;
        if (powered && canGlideNow(p)) {
            if (!p.isFallFlying()) p.startFallFlying();
            if (p.tickCount % 20 == 0) TsurugiSuit.drain(p, TsurugiSuit.GLIDE_DRAIN_PER_SECOND);
        } else {
            stopGlide(p);
        }
    }

    private void suitTick(ServerPlayer p) {
        boolean powered = TsurugiSuit.hasPower(p);
        Long cannon = CANNON_UNTIL.get(p.getUUID());
        if (cannon != null && cannon >= p.level().getGameTime() && powered
                && p.tickCount % CannonHandler.INTERVAL == 0) {
            CannonHandler.fire(p, (p.tickCount / CannonHandler.INTERVAL) % 2 == 0);
        }
        if (powered) {
            TsurugiSuit.drain(p, TsurugiSuit.PASSIVE_DRAIN_PER_TICK);
        } else if (p.tickCount % 100 == 0) {
            p.displayClientMessage(Component.translatable("msg.tsurugi.low_power"), true);
        }

        // fire immunity: no burning (the damage itself is cancelled in the damage handler)
        if (p.getRemainingFireTicks() > 0) p.setRemainingFireTicks(0);
        glideTick(p, powered);
        if (p.tickCount % 10 == 0) TsurugiSuit.purgeArmorPieces(p);
        NightVision.apply(p);
        Diagnosis.auto(p);

        Long until = BOOST_UNTIL.get(p.getUUID());
        if (until != null && until >= p.level().getGameTime() && powered) {
            TsurugiSuit.drain(p, TsurugiSuit.BOOST_DRAIN_PER_TICK);
            p.fallDistance = 0;
            if (p.tickCount % 3 == 0) {
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35F, 1.8F);
            }
        }
    }

    /** Heavy plating soaks up fall damage. */
    @SubscribeEvent
    public void onFall(LivingFallEvent e) {
        if (TsurugiSuit.isPiloting(e.getEntity())) {
            e.setDistance(Math.max(0.0F, e.getDistance() - 20.0F));
            e.setDamageMultiplier(e.getDamageMultiplier() * 0.25F);
        }
    }

    /** ...and crashing into walls while gliding. */
    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent e) {
        if (!TsurugiSuit.isPiloting(e.getEntity())) return;
        if (e.getSource().is(DamageTypeTags.IS_FIRE)) { // fire immunity: fire, lava, hot floors, fireballs
            e.setCanceled(true);
            return;
        }
        if (e.getSource().is(DamageTypes.FLY_INTO_WALL)) {
            e.setAmount(e.getAmount() * 0.25F);
        }
    }

    /** Suit pieces can't exist as dropped items (they dissolve). */
    @SubscribeEvent
    public void onItemJoin(EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide && e.getEntity() instanceof ItemEntity ie
                && TsurugiSuit.isSuitPiece(ie.getItem())) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent e) {
        ThreatScanner.markMining(e.getPlayer(), e.getPlayer().level().getGameTime());
    }

    /** Advance the arm cannon rounds in flight. */
    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post e) {
        CannonHandler.tickBullets();
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) {
        CannonHandler.clearBullets();
        Locator.clearCache();
    }

    /** Chat commands ("run diagnosis on", "run nightvision on", "locate ..."). Never cancels the message; the reply follows it. */
    @SubscribeEvent
    public void onChat(ServerChatEvent e) {
        Diagnosis.chat(e.getPlayer(), e.getRawText());
        NightVision.chat(e.getPlayer(), e.getRawText());
        Locator.request(e.getPlayer(), e.getRawText());
    }

    /** Storage contents join the death drops (unless keepInventory). */
    @SubscribeEvent
    public void onDrops(LivingDropsEvent e) {
        TsurugiStorage.onDrops(e);
    }

    /** Storage follows the player through respawns. */
    @SubscribeEvent
    public void onClone(PlayerEvent.Clone e) {
        TsurugiStorage.copyOnClone(e.getOriginal(), e.getEntity());
        TsurugiOptions.copyOnClone(e.getOriginal(), e.getEntity(), e.isWasDeath());
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        BOOST_UNTIL.remove(e.getEntity().getUUID());
        CANNON_UNTIL.remove(e.getEntity().getUUID());
        ThreatScanner.forget(e.getEntity().getUUID());
        Diagnosis.forget(e.getEntity().getUUID());
        NightVision.forget(e.getEntity().getUUID());
        GLIDING.remove(e.getEntity().getUUID());
        Locator.forget(e.getEntity().getUUID());
    }
}
