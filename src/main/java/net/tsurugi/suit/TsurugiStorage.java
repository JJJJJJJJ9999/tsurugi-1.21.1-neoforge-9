package net.tsurugi.suit;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.tsurugi.ModItems;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * The Tsurugi's own storage: a second inventory that only opens while the armour is worn. Opening it costs
 * nothing (no hunger). It is saved in the player's persistent data, so it survives logging out, dimension
 * changes and (via {@link #copyOnClone}) respawning. On death it drops like a normal inventory unless
 * keepInventory is on.
 *
 * It reuses the vanilla chest menu, so no custom screen has to exist on the client.
 */
public final class TsurugiStorage {
    /** Rows of 9 slots (1-6). */
    public static final int ROWS = 6;
    public static final int SIZE = ROWS * 9;
    private static final String KEY = "TsurugiStorage";

    private TsurugiStorage() {}

    /** Server side. Does nothing unless the player is wearing the Tsurugi. */
    public static void open(ServerPlayer p) {
        if (!TsurugiSuit.isPiloting(p)) return;
        // anything held on the cursor goes back to the inventory first (opening a menu would otherwise drop it)
        ItemStack carried = p.containerMenu.getCarried();
        if (!carried.isEmpty()) {
            p.containerMenu.setCarried(ItemStack.EMPTY);
            p.getInventory().placeItemBackInInventory(carried);
        }
        Storage storage = load(p);
        SimpleContainer armor = new SimpleContainer(4);
        armor.setItem(0, new ItemStack(ModItems.HELMET.get()));
        armor.setItem(1, new ItemStack(ModItems.CHESTPLATE.get()));
        armor.setItem(2, new ItemStack(ModItems.LEGGINGS.get()));
        armor.setItem(3, new ItemStack(ModItems.BOOTS.get()));
        p.openMenu(new SimpleMenuProvider(
                (id, inv, player) -> new TsurugiMenu(id, inv, storage, armor),
                Component.translatable("container.tsurugi.storage")));
    }

    // ------------------------------------------------------------------ container + menu

    private static final class Storage extends SimpleContainer {
        Storage() {
            super(SIZE);
        }

        /** Suit pieces dissolve when dropped, so they must not be able to hide in here. */
        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return !TsurugiSuit.isSuitPiece(stack);
        }
    }

    // ------------------------------------------------------------------ persistence

    private static Storage load(ServerPlayer p) {
        Storage c = new Storage();
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            int slot = t.getByte("Slot") & 255;
            if (slot >= SIZE) continue;
            ItemStack s = ItemStack.parse(p.registryAccess(), t).orElse(ItemStack.EMPTY);
            if (!s.isEmpty()) c.setItem(slot, s);
        }
        // every change (including the last one before the menu closes or the player logs out) is written back
        c.addListener(changed -> save(p, c));
        return c;
    }

    private static void save(ServerPlayer p, Container c) {
        ListTag list = new ListTag();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) continue;
            CompoundTag slot = new CompoundTag();
            slot.putByte("Slot", (byte) i);
            list.add(s.save(p.registryAccess(), slot));
        }
        if (list.isEmpty()) {
            p.getPersistentData().remove(KEY);
        } else {
            p.getPersistentData().put(KEY, list);
        }
    }

    /** Respawn / End-portal return create a new player object: carry the stored items across. */
    public static void copyOnClone(Player original, Player fresh) {
        Tag stored = original.getPersistentData().get(KEY);
        if (stored != null) fresh.getPersistentData().put(KEY, stored.copy());
    }

    /** Dying empties the storage into the death drops, unless keepInventory is on. */
    public static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (p.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ItemStack s = ItemStack.parse(p.registryAccess(), list.getCompound(i)).orElse(ItemStack.EMPTY);
            if (s.isEmpty()) continue;
            ItemEntity drop = new ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), s);
            drop.setDefaultPickUpDelay();
            e.getDrops().add(drop);
        }
        p.getPersistentData().remove(KEY);
    }
}
