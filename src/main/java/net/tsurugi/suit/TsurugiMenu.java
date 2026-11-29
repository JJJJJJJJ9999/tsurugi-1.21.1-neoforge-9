package net.tsurugi.suit;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.tsurugi.ModMenus;

/**
 * Menu of the Tsurugi storage: 6x9 storage slots, the player's inventory, and four look-don't-touch armour
 * slots (helm, frame, greaves, sabatons) that the screen draws to the left of the panel.
 */
public class TsurugiMenu extends AbstractContainerMenu {
    public static final int ROWS = TsurugiStorage.ROWS;
    public static final int STORAGE_END = ROWS * 9;
    public static final int PLAYER_END = STORAGE_END + 36;
    public static final int ARMOR_END = PLAYER_END + 4;

    private final Container storage;

    /** Client side. */
    public TsurugiMenu(int id, Inventory inv) {
        this(id, inv, new SimpleContainer(TsurugiStorage.SIZE), new SimpleContainer(4));
    }

    /** Server side. */
    public TsurugiMenu(int id, Inventory inv, Container storage, Container armor) {
        super(ModMenus.STORAGE.get(), id);
        this.storage = storage;
        storage.startOpen(inv.player);
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(storage, c + r * 9, 8 + c * 18, 18 + r * 18));
        int off = (ROWS - 4) * 18;
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 103 + off + r * 18));
        for (int c = 0; c < 9; c++)
            addSlot(new Slot(inv, c, 8 + c * 18, 161 + off));
        for (int i = 0; i < 4; i++)
            addSlot(new BaySlot(armor, i, -22, 18 + i * 18));
    }

    /** An armour slot you can look at but not use. */
    private static final class BaySlot extends Slot {
        BaySlot(Container c, int i, int x, int y) {
            super(c, i, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index >= PLAYER_END) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved = index < STORAGE_END
                ? moveItemStackTo(stack, STORAGE_END, PLAYER_END, true)
                : moveItemStackTo(stack, 0, STORAGE_END, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        return copy;
    }

    /** Closes by itself the moment the suit is dismissed. */
    @Override
    public boolean stillValid(Player player) {
        return TsurugiSuit.isPiloting(player) && storage.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        storage.stopOpen(player);
    }
}
