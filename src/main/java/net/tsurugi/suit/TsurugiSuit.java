package net.tsurugi.suit;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.tsurugi.ModItems;
import net.tsurugi.item.TsurugiArmorItem;
import net.tsurugi.item.TsurugiBladeItem;

/**
 * Shared suit state + helpers. "Piloting" == the suit is engaged. The Tsurugi armour is not worn in the real
 * armour slots: it is a separate layer on top of whatever armour the player wears, shown in Tsurugi Storage, and
 * its defense stacks with the real armour's.
 *
 * Server side the engaged flag lives in {@link TsurugiOptions}. Other clients cannot see that, so the server also
 * puts a zero-value "marker" modifier on the movement speed attribute (attributes are synced to everyone who
 * can see the player), and clients read piloting off that marker.
 */
public final class TsurugiSuit {
    /** Suit output is cut when the hunger bar is at or below this (never starves you). */
    public static final int POWER_FLOOR = 4;
    /** Visual size of a piloted player (render only). */
    public static final float MODEL_SCALE = 1.2F;
    /** +50% walk/sprint speed. */
    public static final double SPEED_BONUS = 0.5;
    /** Extra upward jump velocity: vanilla 0.42 -> about a 5.6 block apex, enough to clear 5 blocks. */
    public static final double JUMP_BONUS = 0.55;
    /** 0.6 vanilla + 1.4 = 2 blocks of step height. */
    public static final double STEP_BONUS = 1.4;
    /** Tsurugi defense, stacked on top of the real armour (the four old pieces: 4 + 9 + 7 + 4 points). */
    public static final double ARMOR_BONUS = 24.0;
    public static final double TOUGHNESS_BONUS = 4.0;
    public static final double KNOCKBACK_BONUS = 0.2;
    private static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_speed");
    private static final ResourceLocation JUMP_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_jump");
    private static final ResourceLocation STEP_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_step");
    private static final ResourceLocation SCALE_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_scale");
    private static final ResourceLocation MARK_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_marker");
    private static final ResourceLocation ARMOR_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_armor");
    private static final ResourceLocation TOUGH_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_toughness");
    private static final ResourceLocation KB_ID = ResourceLocation.fromNamespaceAndPath("tsurugi", "suit_knockback");
    /** Exhaustion per tick just for wearing the suit (4.0 exhaustion = 1 hunger point). */
    public static final float PASSIVE_DRAIN_PER_TICK = 0.002F;
    public static final float GLIDE_DRAIN_PER_SECOND = 0.15F;
    public static final float BOOST_DRAIN_PER_TICK = 0.02F;

    private TsurugiSuit() {}

    /**
     * Server side, every tick: speed, jump, step height and body size as transient attribute modifiers
     * (the attribute system syncs them to the client, and SCALE also resizes the hitbox, camera and model).
     */
    public static void applyAttributes(Player p) {
        boolean piloting = isPiloting(p);
        boolean boosted = piloting && hasPower(p);
        setModifier(p.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_ID, SPEED_BONUS,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, boosted);
        setModifier(p.getAttribute(Attributes.JUMP_STRENGTH), JUMP_ID, JUMP_BONUS,
                AttributeModifier.Operation.ADD_VALUE, boosted);
        setModifier(p.getAttribute(Attributes.STEP_HEIGHT), STEP_ID, STEP_BONUS,
                AttributeModifier.Operation.ADD_VALUE, boosted);
        setModifier(p.getAttribute(Attributes.SCALE), SCALE_ID, MODEL_SCALE - 1.0,
                AttributeModifier.Operation.ADD_VALUE, piloting);
        // marker other clients read "piloting" from, and the Tsurugi defense stacked on the real armour
        setModifier(p.getAttribute(Attributes.MOVEMENT_SPEED), MARK_ID, 0.0,
                AttributeModifier.Operation.ADD_VALUE, piloting);
        setModifier(p.getAttribute(Attributes.ARMOR), ARMOR_ID, ARMOR_BONUS,
                AttributeModifier.Operation.ADD_VALUE, piloting);
        setModifier(p.getAttribute(Attributes.ARMOR_TOUGHNESS), TOUGH_ID, TOUGHNESS_BONUS,
                AttributeModifier.Operation.ADD_VALUE, piloting);
        setModifier(p.getAttribute(Attributes.KNOCKBACK_RESISTANCE), KB_ID, KNOCKBACK_BONUS,
                AttributeModifier.Operation.ADD_VALUE, piloting);
    }

    private static void setModifier(AttributeInstance inst, ResourceLocation id, double amount,
                                    AttributeModifier.Operation op, boolean want) {
        if (inst == null) return;
        boolean has = inst.getModifier(id) != null;
        if (want && !has) {
            inst.addTransientModifier(new AttributeModifier(id, amount, op));
        } else if (!want && has) {
            inst.removeModifier(id);
        }
    }

    public static boolean isArmorPiece(ItemStack s) {
        return s.getItem() instanceof TsurugiArmorItem;
    }

    public static boolean isSuitPiece(ItemStack s) {
        return isArmorPiece(s) || s.getItem() instanceof TsurugiBladeItem;
    }

    /** Is the Tsurugi engaged? Authoritative on the server, read off the synced marker everywhere else. */
    public static boolean isPiloting(LivingEntity e) {
        if (!(e instanceof Player p)) return false;
        if (p instanceof ServerPlayer sp) return TsurugiOptions.get(sp, TsurugiOptions.ENGAGED);
        AttributeInstance inst = p.getAttribute(Attributes.MOVEMENT_SPEED);
        return inst != null && inst.getModifier(MARK_ID) != null;
    }

    public static boolean hasPower(LivingEntity e) {
        return e instanceof Player p
                && (p.getAbilities().instabuild || p.getFoodData().getFoodLevel() > POWER_FLOOR);
    }

    /** Drain hunger (server side). Vanilla ignores this in creative. */
    public static void drain(Player p, float exhaustion) {
        if (!p.level().isClientSide) {
            p.causeFoodExhaustion(exhaustion);
        }
    }

    public static boolean hasBriefcase(Player p) {
        Inventory inv = p.getInventory();
        Item core = ModItems.BRIEFCASE.get();
        for (ItemStack s : inv.items) {
            if (s.is(core)) return true;
        }
        for (ItemStack s : inv.offhand) {
            if (s.is(core)) return true;
        }
        return false;
    }

    public static void toggle(ServerPlayer p) {
        if (isPiloting(p)) {
            disengage(p, false);
        } else {
            engage(p);
        }
    }

    public static void engage(ServerPlayer p) {
        if (isPiloting(p)) return;
        TsurugiOptions.set(p, TsurugiOptions.ENGAGED, true);
        purge(p); // no stray suit items; the armour itself is not an item you carry
        giveBlade(p);
        p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.4F);
        p.displayClientMessage(Component.translatable("msg.tsurugi.boarded"), true);
    }

    public static void disengage(ServerPlayer p, boolean lostCore) {
        boolean wasPiloting = isPiloting(p);
        TsurugiOptions.set(p, TsurugiOptions.ENGAGED, false);
        purge(p);
        SuitEvents.clearBoost(p);
        SuitEvents.stopGlide(p);
        NightVision.release(p);
        if (wasPiloting) {
            p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0F, 1.2F);
            p.displayClientMessage(Component.translatable(
                    lostCore ? "msg.tsurugi.no_core" : "msg.tsurugi.disengaged"), true);
        }
    }

    /** Remove every suit piece from the player's inventory / armor / offhand. */
    public static void purge(Player p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            if (isSuitPiece(inv.items.get(i))) inv.items.set(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < inv.armor.size(); i++) {
            if (isSuitPiece(inv.armor.get(i))) inv.armor.set(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            if (isSuitPiece(inv.offhand.get(i))) inv.offhand.set(i, ItemStack.EMPTY);
        }
    }

    /** Remove stray Tsurugi armour items (they only ever exist as the display in Tsurugi Storage). Keeps the blade. */
    public static void purgeArmorPieces(Player p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            if (isArmorPiece(inv.items.get(i))) inv.items.set(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < inv.armor.size(); i++) {
            if (isArmorPiece(inv.armor.get(i))) inv.armor.set(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            if (isArmorPiece(inv.offhand.get(i))) inv.offhand.set(i, ItemStack.EMPTY);
        }
    }

    private static void giveOrDrop(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) {
            p.drop(s, false);
        }
    }

    /** Put the blade in a hotbar slot (never the one holding the core) and select it. */
    private static void giveBlade(ServerPlayer p) {
        Inventory inv = p.getInventory();
        Item core = ModItems.BRIEFCASE.get();
        int target = -1;
        for (int i = 0; i < 9 && target < 0; i++) {
            int slot = (inv.selected + i) % 9;
            if (inv.getItem(slot).isEmpty()) target = slot;
        }
        if (target < 0) {
            target = inv.selected;
            if (inv.getItem(target).is(core)) target = (target + 1) % 9;
        }
        ItemStack displaced = inv.getItem(target);
        inv.setItem(target, new ItemStack(ModItems.BLADE.get()));
        if (!displaced.isEmpty()) {
            giveOrDrop(p, displaced);
        }
        inv.selected = target;
        p.connection.send(new ClientboundSetCarriedItemPacket(target));
    }
}
