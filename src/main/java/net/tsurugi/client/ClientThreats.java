package net.tsurugi.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;

/** Client copy of the sensor results; entries expire quickly if the server stops refreshing them. */
public final class ClientThreats {
    public record Entry(byte cat, long expires) {}

    private static final Map<Integer, Entry> THREATS = new HashMap<>();

    /** What the G key cycles through. */
    public enum Mode {
        /** Entity ESP, outlines show through walls. */
        THROUGH,
        /** Entity ESP, only entities in line of sight. */
        LINE_OF_SIGHT,
        /** No entities at all: only chests are highlighted. */
        CHEST,
        /** Nothing is highlighted. */
        OFF;

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public String messageKey() {
            return switch (this) {
                case THROUGH -> "msg.tsurugi.esp_on";
                case LINE_OF_SIGHT -> "msg.tsurugi.esp_off";
                case CHEST -> "msg.tsurugi.esp_chest";
                case OFF -> "msg.tsurugi.esp_none";
            };
        }
    }

    public static Mode mode = Mode.THROUGH;

    private ClientThreats() {}

    public static void set(int[] ids, byte[] cats) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long expires = mc.level.getGameTime() + 80; // generous: a server hitch must not blink the outlines
        THREATS.clear();
        for (int i = 0; i < ids.length; i++) {
            THREATS.put(ids[i], new Entry(cats[i], expires));
        }
    }

    public static Map<Integer, Entry> get() {
        return THREATS;
    }

    public static void clear() {
        THREATS.clear();
    }
}
