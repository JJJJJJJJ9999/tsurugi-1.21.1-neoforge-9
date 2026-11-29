package net.tsurugi.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.tsurugi.TsurugiMod;
import net.tsurugi.suit.TsurugiSuit;
import org.lwjgl.glfw.GLFW;

/**
 * Autocomplete box above the chat bar for "locate X Y" (X = feature / jigsaw / template / structure, Y = an id of
 * that kind). Vanilla only suggests for slash commands, so this draws its own. Tab completes the highlighted
 * entry, Up/Down move the highlight. Only active while the briefcase is carried.
 */
@EventBusSubscriber(modid = TsurugiMod.MOD_ID, value = Dist.CLIENT)
public final class LocateChat {
    private static final String TRIGGER = "locate ";
    private static final int MAX_ROWS = 10;
    private static final int MAX_OPTIONS = 500;
    private static final int ROW_H = 12;

    private static String lastText = null;
    private static int lastVersion = -1;
    private static List<String> options = List.of();
    private static boolean loading = false;
    /** Text before the word being completed, and what follows the completed word. */
    private static String before = "";
    private static String after = "";
    private static int sel = 0;

    private LocateChat() {}

    private static EditBox inputOf(Screen s) {
        for (GuiEventListener l : s.children()) {
            if (l instanceof EditBox b) return b;
        }
        return null;
    }

    /** Recompute the suggestions, but only when the text (or a freshly arrived list) changed. */
    private static void refresh(EditBox box) {
        String text = box.getValue();
        if (text.equals(lastText) && LocateSuggest.version == lastVersion) return;
        if (!text.equals(lastText)) sel = 0;
        lastText = text;
        lastVersion = LocateSuggest.version;
        options = List.of();
        loading = false;
        before = "";
        after = "";

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !TsurugiSuit.hasBriefcase(mc.player)) return;
        if (text.length() < TRIGGER.length() || !text.regionMatches(true, 0, TRIGGER, 0, TRIGGER.length())) return;

        String rest = text.substring(TRIGGER.length());
        int sp = rest.indexOf(' ');
        List<String> out = new ArrayList<>();
        if (sp < 0) {
            // typing X
            String q = rest.toLowerCase();
            for (String k : LocateSuggest.KINDS) {
                if (k.startsWith(q)) out.add(k);
            }
            before = text.substring(0, TRIGGER.length());
            after = " ";
        } else {
            // typing Y
            String x = rest.substring(0, sp).toLowerCase();
            String q = rest.substring(sp + 1);
            if (q.indexOf(' ') >= 0) return;
            byte kind = LocateSuggest.kindOf(x);
            if (kind < 0) return;
            List<String> all = LocateSuggest.get(kind);
            if (all == null) {
                loading = true;
                before = text.substring(0, TRIGGER.length() + sp + 1);
                return;
            }
            String ql = q.toLowerCase();
            List<String> r0 = new ArrayList<>(); // whole id starts with it
            List<String> r1 = new ArrayList<>(); // path (after the namespace) starts with it
            List<String> r2 = new ArrayList<>(); // contains it
            for (String id : all) {
                if (id.startsWith(ql)) {
                    r0.add(id);
                } else {
                    int colon = id.indexOf(':');
                    if (id.startsWith(ql, colon + 1)) r1.add(id);
                    else if (id.contains(ql)) r2.add(id);
                }
            }
            out.addAll(r0);
            out.addAll(r1);
            out.addAll(r2);
            if (out.size() > MAX_OPTIONS) out = new ArrayList<>(out.subList(0, MAX_OPTIONS));
            before = text.substring(0, TRIGGER.length() + sp + 1);
        }
        options = out;
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post e) {
        if (!(e.getScreen() instanceof ChatScreen)) return;
        EditBox box = inputOf(e.getScreen());
        if (box == null) return;
        refresh(box);
        if (!loading && options.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        GuiGraphics g = e.getGuiGraphics();

        List<String> rows = new ArrayList<>();
        int first = 0;
        int more = 0;
        if (loading) {
            rows.add("Loading...");
        } else {
            int n = options.size();
            first = Math.max(0, Math.min(sel - MAX_ROWS / 2, n - MAX_ROWS));
            int last = Math.min(n, first + MAX_ROWS);
            rows.addAll(options.subList(first, last));
            more = n - (last - first);
        }
        int width = 0;
        for (String r : rows) width = Math.max(width, font.width(r));
        String footer = more > 0 ? (options.size() + " matches - Tab to complete") : null;
        if (footer != null) width = Math.max(width, font.width(footer));
        width += 8;

        int total = rows.size() + (footer != null ? 1 : 0);
        int x = box.getX() + 4 + font.width(before) - 2;
        x = Math.max(2, Math.min(x, mc.getWindow().getGuiScaledWidth() - width - 2));
        int bottom = box.getY() - 2;
        int top = bottom - total * ROW_H;

        g.pose().pushPose();
        g.pose().translate(0, 0, 400); // above the chat history
        g.fill(x - 1, top - 1, x + width + 1, bottom + 1, 0xD0000000);
        for (int i = 0; i < rows.size(); i++) {
            int y = top + i * ROW_H;
            boolean selected = !loading && first + i == sel;
            if (selected) g.fill(x, y, x + width, y + ROW_H, 0x60FFFF55);
            int color = loading ? 0xFFAAAAAA : selected ? 0xFFFFFF55 : 0xFFDDDDDD;
            g.drawString(font, rows.get(i), x + 4, y + 2, color, false);
        }
        if (footer != null) {
            g.drawString(font, footer, x + 4, top + rows.size() * ROW_H + 2, 0xFF888888, false);
        }
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void onKey(ScreenEvent.KeyPressed.Pre e) {
        if (!(e.getScreen() instanceof ChatScreen)) return;
        EditBox box = inputOf(e.getScreen());
        if (box == null) return;
        refresh(box);
        if (loading || options.isEmpty()) return;
        int n = options.size();
        switch (e.getKeyCode()) {
            case GLFW.GLFW_KEY_TAB -> {
                box.setValue(before + options.get(sel) + after);
                e.setCanceled(true);
            }
            case GLFW.GLFW_KEY_DOWN -> {
                sel = (sel + 1) % n;
                e.setCanceled(true);
            }
            case GLFW.GLFW_KEY_UP -> {
                sel = (sel - 1 + n) % n;
                e.setCanceled(true);
            }
            default -> {
            }
        }
    }
}
