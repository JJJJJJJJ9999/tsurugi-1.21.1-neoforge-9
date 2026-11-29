package net.tsurugi.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.tsurugi.TsurugiMod;
import net.tsurugi.net.Packets;
import net.tsurugi.suit.TsurugiSuit;

/**
 * Two buttons that link the inventory and the Tsurugi Storage:
 * - "Tsurugi Storage" on the survival inventory screen, only while the suit is engaged;
 * - "Back to Inventory" on the Tsurugi Storage screen, which returns to your normal inventory.
 * Both follow the panel when something (the recipe book) shifts it sideways.
 */
@EventBusSubscriber(modid = TsurugiMod.MOD_ID, value = Dist.CLIENT)
public final class StorageButton {
    private static final int W = 88;
    private static final int H = 20;

    private static Button button;
    private static Screen owner;

    private StorageButton() {}

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post e) {
        Screen screen = e.getScreen();
        if (screen instanceof InventoryScreen) {
            button = Button.builder(Component.translatable("gui.tsurugi.storage"),
                            b -> PacketDistributor.sendToServer(new Packets.OpenStorage()))
                    .bounds(0, 0, W, H).build();
        } else {
            return;
        }
        owner = screen;
        place((AbstractContainerScreen<?>) screen);
        e.addListener(button);
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Pre e) {
        if (button == null || e.getScreen() != owner || !(e.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        place(screen);
    }

    @SubscribeEvent
    public static void onClose(ScreenEvent.Closing e) {
        if (e.getScreen() == owner) {
            button = null;
            owner = null;
        }
    }

    private static void place(AbstractContainerScreen<?> screen) {
        Minecraft mc = Minecraft.getInstance();
        int left = screen.getGuiLeft();
        int top = screen.getGuiTop();
        boolean suited = mc.player != null && TsurugiSuit.isPiloting(mc.player);
        button.visible = suited;
        button.active = suited;
        // above the top-right corner of the inventory panel (clear of the potion-effect list and the recipe book)
        button.setX(left + 176 - W);
        button.setY(Math.max(2, top - H - 2));
    }
}
