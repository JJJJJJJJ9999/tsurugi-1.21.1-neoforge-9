package net.tsurugi;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.tsurugi.suit.TsurugiMenu;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, TsurugiMod.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<TsurugiMenu>> STORAGE =
            MENUS.register("storage", () -> new MenuType<>(TsurugiMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private ModMenus() {}
}
