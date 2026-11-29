package net.tsurugi;

import java.util.EnumMap;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.tsurugi.item.TsurugiArmorItem;
import net.tsurugi.item.TsurugiBladeItem;
import net.tsurugi.item.TsurugiBriefcaseItem;

public final class ModItems {
    public static final DeferredRegister<ArmorMaterial> ARMOR_MATERIALS =
            DeferredRegister.create(Registries.ARMOR_MATERIAL, TsurugiMod.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TsurugiMod.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TsurugiMod.MOD_ID);

    /** Unbreakable (no durability), very high defense / toughness / knockback resistance. */
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> TSURUGI_MATERIAL =
            ARMOR_MATERIALS.register("tsurugi", () -> new ArmorMaterial(
                    Util.make(new EnumMap<>(ArmorItem.Type.class), m -> {
                        m.put(ArmorItem.Type.HELMET, 4);
                        m.put(ArmorItem.Type.CHESTPLATE, 9);
                        m.put(ArmorItem.Type.LEGGINGS, 7);
                        m.put(ArmorItem.Type.BOOTS, 4);
                    }),
                    0,
                    SoundEvents.ARMOR_EQUIP_NETHERITE,
                    () -> Ingredient.EMPTY,
                    List.of(new ArmorMaterial.Layer(ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "tsurugi"))),
                    4.0F,
                    0.2F));

    private static Item.Properties props() {
        return new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC);
    }

    /** Crafting component only. */
    public static final DeferredItem<Item> CORE =
            ITEMS.register("tsurugi_core", () -> new Item(new Item.Properties().rarity(Rarity.UNCOMMON)));
    /** The usable item: sensors + calls the mass-produced Tsurugi. */
    public static final DeferredItem<Item> BRIEFCASE =
            ITEMS.register("tsurugi_briefcase", () -> new TsurugiBriefcaseItem(props()));
    public static final DeferredItem<Item> BLADE =
            ITEMS.register("tsurugi_blade", () -> new TsurugiBladeItem(props().attributes(TsurugiBladeItem.createAttributes())));
    public static final DeferredItem<Item> HELMET = ITEMS.register("tsurugi_helmet",
            () -> new TsurugiArmorItem(TSURUGI_MATERIAL, ArmorItem.Type.HELMET, props()));
    public static final DeferredItem<Item> CHESTPLATE = ITEMS.register("tsurugi_chestplate",
            () -> new TsurugiArmorItem(TSURUGI_MATERIAL, ArmorItem.Type.CHESTPLATE, props()));
    public static final DeferredItem<Item> LEGGINGS = ITEMS.register("tsurugi_leggings",
            () -> new TsurugiArmorItem(TSURUGI_MATERIAL, ArmorItem.Type.LEGGINGS, props()));
    public static final DeferredItem<Item> BOOTS = ITEMS.register("tsurugi_boots",
            () -> new TsurugiArmorItem(TSURUGI_MATERIAL, ArmorItem.Type.BOOTS, props()));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("tsurugi",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.tsurugi"))
                    .icon(() -> new ItemStack(BRIEFCASE.get()))
                    .displayItems((params, out) -> {
                        out.accept(BRIEFCASE.get());
                        out.accept(CORE.get());
                    })
                    .build());

    private ModItems() {}
}
