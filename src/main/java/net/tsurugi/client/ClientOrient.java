package net.tsurugi.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** What other players' flight orientation looks like on this client (id -> true pitch + roll), fed by the server. */
public final class ClientOrient {
    public static final class State {
        public float pitch;
        public float roll;
        public float shownRoll;
        long expires;
    }

    private static final Map<Integer, State> MAP = new HashMap<>();

    private ClientOrient() {}

    public static void set(int id, float pitch, float roll, boolean on) {
        if (!on) {
            MAP.remove(id);
            return;
        }
        long now = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        State s = MAP.computeIfAbsent(id, k -> {
            State n = new State();
            n.shownRoll = roll;
            return n;
        });
        s.pitch = pitch;
        s.roll = roll;
        s.expires = now + 40;
    }

    /** The current state, or null when that player is not flying (or went quiet). Eases the shown roll. */
    public static State get(int id) {
        State s = MAP.get(id);
        if (s == null) return null;
        long now = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        if (s.expires < now) {
            MAP.remove(id);
            return null;
        }
        s.shownRoll += Mth.wrapDegrees(s.roll - s.shownRoll) * 0.3F;
        return s;
    }

    public static void clear() {
        MAP.clear();
    }
}
