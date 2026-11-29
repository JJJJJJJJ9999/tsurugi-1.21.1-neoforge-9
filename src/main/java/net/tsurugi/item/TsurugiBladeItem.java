package net.tsurugi.item;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.tsurugi.suit.SlashHandler;
import net.tsurugi.TsurugiMod;

/**
 * The Type-00 blade. Powered slashes are driven by {@code SlashHandler} (client click packet).
 * When the suit is out of power it falls back to a normal (heavy) melee weapon.
 */
public class TsurugiBladeItem extends Item {
    public TsurugiBladeItem(Properties props) {
        super(props);
    }

    public static ItemAttributeModifiers createAttributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(
                        ResourceLocation.withDefaultNamespace("base_attack_damage"), 19.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(
                        ResourceLocation.withDefaultNamespace("base_attack_speed"), -3.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "blade_reach"), 4.5,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    /** No vanilla block breaking; only the slash may (the break hook treats false as a veto). */
    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return SlashHandler.isSlashing();
    }

    /** Slash cuts count as the right tool, so stone, concrete and deepslate still drop their items. */
    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        return SlashHandler.isSlashing();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tips, TooltipFlag flag) {
        tips.add(Component.translatable("tooltip.tsurugi.blade.1"));
        tips.add(Component.translatable("tooltip.tsurugi.blade.2"));
        tips.add(Component.translatable("tooltip.tsurugi.blade.3"));
        tips.add(Component.translatable("tooltip.tsurugi.suit"));
    }
}
