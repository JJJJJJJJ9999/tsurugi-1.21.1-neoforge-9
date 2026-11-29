package net.tsurugi;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.tsurugi.net.Network;
import net.tsurugi.suit.SuitEvents;

@Mod(TsurugiMod.MOD_ID)
public class TsurugiMod {
    public static final String MOD_ID = "tsurugi";

    public TsurugiMod(IEventBus modBus) {
        ModItems.ARMOR_MATERIALS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModItems.TABS.register(modBus);
        ModMenus.MENUS.register(modBus);
        net.tsurugi.suit.ArmorCap.removeAttributeCaps();
        NeoForge.EVENT_BUS.register(new net.tsurugi.suit.ArmorCap());
        modBus.addListener(Network::register);
        NeoForge.EVENT_BUS.register(new SuitEvents());
        NeoForge.EVENT_BUS.register(new net.tsurugi.suit.CookedDrops());
    }
}
