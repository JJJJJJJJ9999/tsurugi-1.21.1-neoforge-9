package net.tsurugi.suit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.tsurugi.net.Packets;

/**
 * Tsurugi sensors. Works with the core anywhere in the inventory (stronger range while piloting).
 * Threat detection is behavior based, so modded mobs are picked up too:
 * anything {@link Enemy} / MONSTER category, anything targeting a player or aggressive, and anything
 * "acting": swinging its arm (mining, attacking), recently broke a block, carrying a stolen block,
 * a fusing creeper or lit TNT.
 */
public final class ThreatScanner {
    public static final byte HOSTILE = 1;
    public static final byte AGGRESSIVE = 2;
    public static final byte ACTIVITY = 3;
    public static final byte DANGER = 4;
    /** Entity from another mod (purple). Upgrades to AGGRESSIVE (red) if it is going after a player. */
    public static final byte MODDED = 5;
    /** Passive / peaceful mob: not hostile, not after anyone, or one of yours (pets, allies, your golems). Green. */
    public static final byte PEACEFUL = 6;

    public static final double RANGE_CARRIED = 40.0;
    public static final double RANGE_PILOTING = 64.0;
    private static final int MAX_TRACKED = 96;
    /** Scan + sync interval in ticks. */
    private static final int SCAN_INTERVAL = 5;
    /** A flagged entity keeps its flag (and its most serious label) this long after the scan stops seeing it. */
    private static final int HOLD_TICKS = 40;
    /** Extra range an already-flagged entity may drift out to before it is dropped. */
    private static final double RANGE_SLACK = 6.0;

    private static final Map<UUID, Long> RECENT_MINING = new HashMap<>();
    private static final Map<UUID, Set<Integer>> KNOWN = new HashMap<>();
    private static final Map<UUID, Long> LAST_ALERT = new HashMap<>();
    private static final Map<UUID, Map<Integer, Held>> HELD = new HashMap<>();

    private ThreatScanner() {}

    public static void markMining(Player p, long time) {
        RECENT_MINING.put(p.getUUID(), time);
    }

    public static void forget(UUID id) {
        RECENT_MINING.remove(id);
        KNOWN.remove(id);
        LAST_ALERT.remove(id);
        HELD.remove(id);
    }

    public static void tick(ServerPlayer p) {
        if (p.tickCount % SCAN_INTERVAL != 0) return;
        if (!TsurugiSuit.hasBriefcase(p)) {
            HELD.remove(p.getUUID());
            if (KNOWN.remove(p.getUUID()) != null) {
                PacketDistributor.sendToPlayer(p, new Packets.Threats(new int[0], new byte[0])); // clear the outlines once
            }
            return;
        }
        long now = p.level().getGameTime();
        double range = TsurugiSuit.isPiloting(p) ? RANGE_PILOTING : RANGE_CARRIED;
        Map<Integer, Held> held = HELD.computeIfAbsent(p.getUUID(), k -> new HashMap<>());

        List<Hit> hits = new ArrayList<>();
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(range + RANGE_SLACK),
                en -> en instanceof LivingEntity || en instanceof PrimedTnt)) {
            double d = e.distanceTo(p);
            Held prev = held.get(e.getId());
            boolean wasHeld = prev != null && prev.until() >= now;
            if (d > range + (wasHeld ? RANGE_SLACK : 0.0)) continue;
            byte cat = classify(p, e, now);
            if (cat != 0) {
                if (wasHeld && rank(prev.cat()) > rank(cat)) {
                    cat = prev.cat(); // keep the more serious label until its hold runs out (no red/orange flicker)
                } else {
                    held.put(e.getId(), new Held(cat, now + HOLD_TICKS));
                }
            } else if (wasHeld && e.isAlive()) {
                cat = prev.cat(); // one missed scan must not make the outline blink off
            }
            if (cat != 0) hits.add(new Hit(e, cat, d));
        }
        held.values().removeIf(h -> h.until() < now);
        // threats first; peaceful mobs only fill the leftover slots (a farm must not crowd out a creeper)
        hits.sort(Comparator.comparingInt((Hit h) -> h.cat == PEACEFUL ? 1 : 0).thenComparingDouble(h -> h.dist));
        if (hits.size() > MAX_TRACKED) hits = hits.subList(0, MAX_TRACKED);

        int[] ids = new int[hits.size()];
        byte[] cats = new byte[hits.size()];
        Set<Integer> current = new HashSet<>();
        int hostile = 0, aggressive = 0, activity = 0, danger = 0, modded = 0, peaceful = 0;
        boolean fresh = false;
        Set<Integer> before = KNOWN.getOrDefault(p.getUUID(), Set.of());
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            ids[i] = h.entity.getId();
            cats[i] = h.cat;
            current.add(ids[i]);
            switch (h.cat) {
                case HOSTILE -> hostile++;
                case AGGRESSIVE -> aggressive++;
                case ACTIVITY -> activity++;
                case MODDED -> modded++;
                case PEACEFUL -> peaceful++;
                default -> danger++;
            }
            boolean serious = h.cat != HOSTILE && h.cat != MODDED && h.dist <= 32;
            if (h.cat != PEACEFUL && !before.contains(ids[i]) && (serious || h.dist <= 16)) fresh = true;
        }
        KNOWN.put(p.getUUID(), current);

        PacketDistributor.sendToPlayer(p, new Packets.Threats(ids, cats));

        if (hits.size() > peaceful && p.tickCount % 20 == 0) { // peaceful mobs never reach the action bar
            List<String> parts = new ArrayList<>();
            if (danger > 0) parts.add("§4" + danger + " DANGER§r");
            if (aggressive > 0) parts.add("§c" + aggressive + " aggressive§r");
            if (hostile > 0) parts.add("§6" + hostile + " hostile§r");
            if (modded > 0) parts.add("§5" + modded + " modded§r");
            if (activity > 0) parts.add("§e" + activity + " active§r");
            p.displayClientMessage(Component.translatable("msg.tsurugi.scan",
                    String.join(", ", parts) + " §7(" + (int) hits.get(0).dist + "m)"), true);
        }
        if (fresh && now - LAST_ALERT.getOrDefault(p.getUUID(), -100L) >= 40) {
            LAST_ALERT.put(p.getUUID(), now);
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.PLAYERS, 0.4F, 1.6F);
        }
    }

    private static byte classify(ServerPlayer owner, Entity e, long now) {
        if (e == owner || !e.isAlive() || e.isSpectator()) return 0;
        // yours: allies, tamed pets, player-built golems. Peaceful by definition (green), and never a threat.
        if (e.isAlliedTo(owner) || (e instanceof TamableAnimal t && t.isOwnedBy(owner))
                || (e instanceof IronGolem g && g.isPlayerCreated())) {
            return e instanceof Mob ? PEACEFUL : 0;
        }
        if (e instanceof PrimedTnt) return DANGER;
        if (!(e instanceof LivingEntity le)) return 0;
        if (le instanceof Creeper c && c.getSwellDir() > 0) return DANGER;

        if (le instanceof Player other) {
            boolean mining = now - RECENT_MINING.getOrDefault(other.getUUID(), -1000L) < 60;
            return (mining || other.swinging) ? ACTIVITY : 0;
        }

        boolean modded = isModded(le);
        boolean hostile = le instanceof Enemy || le.getType().getCategory() == MobCategory.MONSTER;
        if (le instanceof Mob m) {
            if (m.getTarget() instanceof Player) return AGGRESSIVE;
            if (modded && m.isAggressive()) return AGGRESSIVE; // modded + aggressive: red beats purple
            if (hostile) return modded ? MODDED : HOSTILE;
            if (m.isAggressive()) return AGGRESSIVE;
        } else if (hostile) {
            return modded ? MODDED : HOSTILE;
        }
        if (modded) return MODDED; // any other living entity added by a mod: sensed, purple
        if (le instanceof EnderMan em && em.getCarriedBlock() != null) return ACTIVITY;
        if (le.swinging) return ACTIVITY;
        return le instanceof Mob ? PEACEFUL : 0; // vanilla passive animals, villagers, calm neutrals
    }

    /** True when the entity's type is registered by any namespace other than vanilla Minecraft. */
    public static boolean isModded(Entity e) {
        return !"minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace());
    }

    private record Hit(Entity entity, byte cat, double dist) {}

    private record Held(byte cat, long until) {}

    private static int rank(byte cat) {
        return switch (cat) {
            case DANGER -> 5;
            case AGGRESSIVE -> 4;
            case ACTIVITY -> 3;
            case HOSTILE -> 2;
            case MODDED -> 1;
            default -> 0; // PEACEFUL
        };
    }
}
