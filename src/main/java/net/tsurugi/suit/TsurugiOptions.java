package net.tsurugi.suit;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/**
 * Per-player Tsurugi settings, kept in the player's persistent data so they survive logging out and respawning:
 * whether the suit is engaged, and the night vision / diagnosis toggles.
 */
public final class TsurugiOptions {
    private static final String KEY = "TsurugiOptions";
    public static final String ENGAGED = "engaged";
    public static final String NIGHT_VISION = "nightvision";
    public static final String DIAGNOSIS = "diagnosis";

    private TsurugiOptions() {}

    public static boolean get(Player p, String key) {
        return p.getPersistentData().getCompound(KEY).getBoolean(key);
    }

    public static void set(Player p, String key, boolean value) {
        CompoundTag root = p.getPersistentData();
        CompoundTag t = root.getCompound(KEY);
        t.putBoolean(key, value);
        root.put(KEY, t);
    }

    /** Respawn / End-portal return create a new player object. Dying takes the suit off, the toggles stay. */
    public static void copyOnClone(Player original, Player fresh, boolean death) {
        CompoundTag old = original.getPersistentData().getCompound(KEY).copy();
        if (death) old.putBoolean(ENGAGED, false);
        if (!old.isEmpty()) fresh.getPersistentData().put(KEY, old);
    }
}
