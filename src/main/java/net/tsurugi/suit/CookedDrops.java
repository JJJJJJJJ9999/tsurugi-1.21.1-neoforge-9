package net.tsurugi.suit;

import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.core.component.DataComponents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * Animals that die to a bullet's flames drop their cooked food. Vanilla loot tables already do this for mobs that
 * die while burning; this covers modded animals whose loot tables don't, by smelting each food drop.
 */
public class CookedDrops {
    public static final String TAG = "tsurugi_ignited";

    @SubscribeEvent
    public void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof Animal animal) || !animal.getTags().contains(TAG)) return;
        var level = animal.level();
        for (ItemEntity drop : e.getDrops()) {
            ItemStack in = drop.getItem();
            if (in.isEmpty()) continue;
            level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(in), level).ifPresent(h -> {
                ItemStack out = h.value().getResultItem(level.registryAccess());
                if (out.has(DataComponents.FOOD)) drop.setItem(out.copyWithCount(in.getCount()));
            });
        }
    }
}
