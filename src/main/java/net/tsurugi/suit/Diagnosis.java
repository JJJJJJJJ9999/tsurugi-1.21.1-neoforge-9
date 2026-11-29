package net.tsurugi.suit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * "run diagnosis on" / "run diagnosis off" in chat. While it is on and the suit is worn, the Tsurugi keeps
 * scanning you for debuffs (any harmful potion effect, modded ones included) and removes them the moment they
 * land, reporting in chat what it cleared. Free: no hunger cost. The setting is remembered.
 */
public final class Diagnosis {
    private static final Pattern TRIGGER = Pattern.compile(
            "^\\s*run\\s+diagnosis(?:\\s+(on|off))?\\s*[.!]*\\s*$", Pattern.CASE_INSENSITIVE);
    /** Players whose command is answered next tick, so the reply lands after their own chat line. 1 on, 0 off, -1 status. */
    private static final Map<UUID, Integer> PENDING = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_REPORT = new ConcurrentHashMap<>();
    /** Ticks between automatic scans (4 = 5 times a second). */
    private static final int AUTO_INTERVAL = 4;
    /** The automatic purge reports at most this often, so a source that keeps re-applying an effect can't flood chat. */
    private static final int REPORT_GAP = 40;

    private Diagnosis() {}

    public static void chat(ServerPlayer p, String raw) {
        Matcher m = TRIGGER.matcher(raw == null ? "" : raw);
        if (!m.matches() || !TsurugiSuit.hasBriefcase(p)) return; // just chat to anyone without a briefcase
        String arg = m.group(1);
        PENDING.put(p.getUUID(), arg == null ? -1 : arg.equalsIgnoreCase("on") ? 1 : 0);
    }

    public static void forget(UUID id) {
        PENDING.remove(id);
        LAST_REPORT.remove(id);
    }

    public static boolean enabled(ServerPlayer p) {
        return TsurugiOptions.get(p, TsurugiOptions.DIAGNOSIS);
    }

    static MutableComponent prefix() {
        return Component.literal("[Tsurugi] ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
    }

    /** Answers a queued chat command. Runs every tick, suited or not. */
    public static void tick(ServerPlayer p) {
        Integer cmd = PENDING.remove(p.getUUID());
        if (cmd == null) return;
        if (cmd == -1) {
            reply(p, enabled(p) ? "msg.tsurugi.diag.status_on" : "msg.tsurugi.diag.status_off", ChatFormatting.GRAY);
            return;
        }
        boolean on = cmd == 1;
        TsurugiOptions.set(p, TsurugiOptions.DIAGNOSIS, on);
        if (!on) {
            reply(p, "msg.tsurugi.diag.off", ChatFormatting.YELLOW);
        } else if (!TsurugiSuit.isPiloting(p)) {
            reply(p, "msg.tsurugi.diag.on_standby", ChatFormatting.GREEN);
        } else {
            reply(p, "msg.tsurugi.diag.on", ChatFormatting.GREEN);
            scan(p); // first sweep, reported in detail
        }
    }

    /** Every tick while the suit is worn: the continuous purge. */
    public static void auto(ServerPlayer p) {
        if (p.tickCount % AUTO_INTERVAL != 0 || !enabled(p)) return;
        List<MobEffectInstance> found = debuffs(p);
        if (found.isEmpty()) return;
        MutableComponent names = null;
        for (MobEffectInstance i : found) {
            MutableComponent label = describe(i, false);
            if (!p.removeEffect(i.getEffect())) continue;
            names = names == null ? label : names.append(", ").append(label);
        }
        long now = p.level().getGameTime();
        if (names != null && now - LAST_REPORT.getOrDefault(p.getUUID(), -1000L) >= REPORT_GAP) {
            LAST_REPORT.put(p.getUUID(), now);
            p.sendSystemMessage(prefix().append(Component.translatable("msg.tsurugi.diag.auto", names)
                    .withStyle(ChatFormatting.GREEN)));
        }
    }

    private static boolean isDebuff(MobEffectInstance i) {
        return i.getEffect().value().getCategory() == MobEffectCategory.HARMFUL;
    }

    private static List<MobEffectInstance> debuffs(ServerPlayer p) {
        List<MobEffectInstance> found = new ArrayList<>();
        for (MobEffectInstance i : p.getActiveEffects()) {
            if (isDebuff(i)) found.add(i);
        }
        return found;
    }

    private static void reply(ServerPlayer p, String key, ChatFormatting color) {
        p.sendSystemMessage(prefix().append(Component.translatable(key).withStyle(color)));
    }

    /** One detailed sweep: lists every debuff found and whether it was removed. */
    private static void scan(ServerPlayer p) {
        List<MobEffectInstance> found = debuffs(p);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.8F, 1.5F);

        if (found.isEmpty()) {
            reply(p, "msg.tsurugi.diag.clean", ChatFormatting.GREEN);
            return;
        }

        p.sendSystemMessage(prefix().append(Component.translatable("msg.tsurugi.diag.found", found.size())
                .withStyle(ChatFormatting.YELLOW)));
        int cleared = 0;
        for (MobEffectInstance i : found) {
            boolean ok = p.removeEffect(i.getEffect());
            if (ok) cleared++;
            p.sendSystemMessage(Component.literal("  - ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(describe(i, true).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.translatable(ok ? "msg.tsurugi.diag.cleared" : "msg.tsurugi.diag.failed")
                            .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED)));
        }
        if (cleared == found.size()) {
            p.sendSystemMessage(prefix().append(Component.translatable("msg.tsurugi.diag.all_clear", cleared)
                    .withStyle(ChatFormatting.GREEN)));
        } else {
            p.sendSystemMessage(prefix().append(Component.translatable("msg.tsurugi.diag.partial",
                    cleared, found.size() - cleared).withStyle(ChatFormatting.RED)));
        }
    }

    /** "Poison II (0:32)", or "Poison II" without the time. */
    private static MutableComponent describe(MobEffectInstance i, boolean withTime) {
        MutableComponent out = i.getEffect().value().getDisplayName().copy();
        int amp = i.getAmplifier();
        if (amp > 0) {
            out.append(" ").append(amp < 9 ? Component.translatable("enchantment.level." + (amp + 1))
                    : Component.literal(String.valueOf(amp + 1)));
        }
        if (!withTime) return out;
        int d = i.getDuration();
        String time = d < 0 ? "infinite" : String.format("%d:%02d", d / 1200, (d / 20) % 60);
        return out.append(" (" + time + ")");
    }
}
