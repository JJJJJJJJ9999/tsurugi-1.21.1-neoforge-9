package net.tsurugi.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.neoforged.neoforge.network.PacketDistributor;
import net.tsurugi.net.Packets;

/** Client cache of the id lists behind the "locate X Y" autocomplete. Each list is fetched once per world. */
public final class LocateSuggest {
    /** Same order as the server side: feature, jigsaw, template, structure, poi. */
    public static final String[] KINDS = {"feature", "jigsaw", "template", "structure", "poi"};

    private static final Map<Byte, List<String>> LISTS = new HashMap<>();
    private static final Set<Byte> REQUESTED = new HashSet<>();
    /** Bumped whenever a list arrives, so the chat box knows to refresh. */
    public static int version = 0;

    private LocateSuggest() {}

    public static byte kindOf(String x) {
        for (byte i = 0; i < KINDS.length; i++) {
            if (KINDS[i].equals(x)) return i;
        }
        return -1;
    }

    public static void set(byte kind, List<String> ids) {
        LISTS.put(kind, ids);
        version++;
    }

    /** The list, or null while it is still being fetched (the request is sent the first time it is asked for). */
    public static List<String> get(byte kind) {
        List<String> l = LISTS.get(kind);
        if (l == null && REQUESTED.add(kind)) {
            PacketDistributor.sendToServer(new Packets.LocateRequest(kind));
        }
        return l;
    }

    public static void clear() {
        if (LISTS.isEmpty() && REQUESTED.isEmpty()) return;
        LISTS.clear();
        REQUESTED.clear();
        version++;
    }
}
