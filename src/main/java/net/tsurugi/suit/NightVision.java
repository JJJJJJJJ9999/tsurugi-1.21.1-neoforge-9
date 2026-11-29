package net.tsurugi.suit;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * "run nightvision on" / "run nightvision off" in chat. While it is on and the suit is worn, the Tsurugi keeps
 * you in night vision (no particles, no icon, no flicker, no hunger cost). The setting is remembered.
 */
public final class NightVision {
    private static final Pattern TRIGGER = Pattern.compile(
            "^\\s*run\\s+night\\s*vision(?:\\s+(on|off))?\\s*[.!]*\\s*$", Pattern.CASE_INSENSITIVE);
    /** Players whose command is answered next tick, so the reply lands after their own chat line. 1 on, 0 off, -1 status. */
    private static final Map<UUID, Integer> PENDING = new ConcurrentHashMap<>();
    /** Night vision below this many ticks left starts to flicker, so it is topped up well before that. */
    private static final int REFRESH_BELOW = 260;
    private static final int DURATION = 400;

    private NightVision() {}

    public static void chat(ServerPlayer p, String raw) {
        Matcher m = TRIGGER.matcher(raw == null ? "" : raw);
        if (!m.matches() || !TsurugiSuit.hasBriefcase(p)) return;
        String arg = m.group(1);
        PENDING.put(p.getUUID(), arg == null ? -1 : arg.equalsIgnoreCase("on") ? 1 : 0);
    }

    public static void forget(UUID id) {
        PENDING.remove(id);
    }

    public static boolean enabled(ServerPlayer p) {
        return TsurugiOptions.get(p, TsurugiOptions.NIGHT_VISION);
    }

    /** Answers a queued chat command. Runs every tick, suited or not. */
    public static void tick(ServerPlayer p) {
        Integer cmd = PENDING.remove(p.getUUID());
        if (cmd == null) return;
        if (cmd == -1) {
            reply(p, enabled(p) ? "msg.tsurugi.nv.status_on" : "msg.tsurugi.nv.status_off", ChatFormatting.GRAY);
            return;
        }
        boolean on = cmd == 1;
        TsurugiOptions.set(p, TsurugiOptions.NIGHT_VISION, on);
        if (!on) {
            release(p);
            reply(p, "msg.tsurugi.nv.off", ChatFormatting.YELLOW);
        } else if (TsurugiSuit.isPiloting(p)) {
            apply(p);
            reply(p, "msg.tsurugi.nv.on", ChatFormatting.GREEN);
        } else {
            reply(p, "msg.tsurugi.nv.on_standby", ChatFormatting.GREEN);
        }
    }

    /** Every tick while the suit is worn. */
    public static void apply(ServerPlayer p) {
        if (!enabled(p)) {
            release(p);
            return;
        }
        MobEffectInstance cur = p.getEffect(MobEffects.NIGHT_VISION);
        if (cur == null || cur.getDuration() < REFRESH_BELOW) {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, DURATION, 0, true, false, false));
        }
    }

    /**
     * Takes the suit's night vision away (toggled off, or suit taken off). Only touches the quiet kind the suit
     * applies (ambient, no particles); night vision from a potion is left alone.
     */
    public static void release(ServerPlayer p) {
        MobEffectInstance cur = p.getEffect(MobEffects.NIGHT_VISION);
        if (cur != null && cur.isAmbient() && !cur.isVisible()) {
            p.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    private static void reply(ServerPlayer p, String key, ChatFormatting color) {
        p.sendSystemMessage(Diagnosis.prefix().append(Component.translatable(key).withStyle(color)));
    }
}
