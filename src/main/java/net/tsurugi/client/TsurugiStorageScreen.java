package net.tsurugi.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.tsurugi.suit.TsurugiMenu;

/** The Tsurugi storage: a big chest with the Tsurugi's own armour slots to its left. */
public class TsurugiStorageScreen extends AbstractContainerScreen<TsurugiMenu> {
    private static final ResourceLocation TEX = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int W = 88;
    private static final int H = 20;

    public TsurugiStorageScreen(TsurugiMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 114 + TsurugiMenu.ROWS * 18;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos + imageWidth + 4;
        int y = topPos + 4;
        if (x + W > width - 2) {
            x = leftPos + imageWidth - W;
            y = Math.max(2, topPos - H - 2);
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.tsurugi.back"), b -> {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer p = mc.player;
            if (p == null) return;
            p.closeContainer();
            mc.setScreen(new InventoryScreen(p));
        }).bounds(x, y, W, H).build());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int rows = TsurugiMenu.ROWS;
        g.blit(TEX, leftPos, topPos, 0, 0, imageWidth, rows * 18 + 17);
        g.blit(TEX, leftPos, topPos + rows * 18 + 17, 0, 126, imageWidth, 96);
        // armour strip to the left of the panel
        int x0 = leftPos - 27;
        int y0 = topPos + 13;
        int y1 = topPos + 18 + 4 * 18 + 4;
        g.fill(x0, y0, leftPos, y1, 0xFF373737);
        g.fill(x0 + 1, y0 + 1, leftPos, y1 - 1, 0xFFC6C6C6);
        for (int i = 0; i < 4; i++) g.blit(TEX, leftPos - 23, topPos + 17 + i * 18, 7, 17, 18, 18);
    }

    @Override
    protected boolean hasClickedOutside(double mx, double my, int left, int top, int button) {
        boolean inStrip = mx >= left - 27 && mx < left && my >= top + 13 && my < top + 18 + 4 * 18 + 4;
        return !inStrip && super.hasClickedOutside(mx, my, left, top, button);
    }
}
