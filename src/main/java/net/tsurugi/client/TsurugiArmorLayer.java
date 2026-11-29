package net.tsurugi.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.tsurugi.TsurugiMod;
import net.tsurugi.suit.TsurugiSuit;

/**
 * Draws the Tsurugi armour on top of whatever armour the player wears. The Tsurugi pieces are not in the real
 * armour slots, so the vanilla armour layer never draws them; this layer does, after it.
 *
 * Each piece comes in a "tight" size (same as vanilla armour) and a "wide" size. A piece is drawn wide when the
 * player has real armour in the same slot, so it sits over that armour instead of fighting it for the same pixels.
 */
public class TsurugiArmorLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ModelLayerLocation OUTER_TIGHT = location("armor_outer_tight");
    public static final ModelLayerLocation OUTER_WIDE = location("armor_outer_wide");
    public static final ModelLayerLocation INNER_TIGHT = location("armor_inner_tight");
    public static final ModelLayerLocation INNER_WIDE = location("armor_inner_wide");

    /** Vanilla's armour growth is 1.0 (outer) and 0.5 (leggings); the wide sizes go past it. */
    public static final float GROW_OUTER_TIGHT = 1.0F;
    public static final float GROW_OUTER_WIDE = 1.25F;
    public static final float GROW_INNER_TIGHT = 0.5F;
    public static final float GROW_INNER_WIDE = 0.75F;

    private static final ResourceLocation TEXTURE_OUTER =
            ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "textures/models/armor/tsurugi_layer_1.png");
    private static final ResourceLocation TEXTURE_INNER =
            ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "textures/models/armor/tsurugi_layer_2.png");

    private final HumanoidModel<AbstractClientPlayer> outerTight;
    private final HumanoidModel<AbstractClientPlayer> outerWide;
    private final HumanoidModel<AbstractClientPlayer> innerTight;
    private final HumanoidModel<AbstractClientPlayer> innerWide;

    public TsurugiArmorLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                             EntityModelSet models) {
        super(parent);
        this.outerTight = new HumanoidModel<>(models.bakeLayer(OUTER_TIGHT));
        this.outerWide = new HumanoidModel<>(models.bakeLayer(OUTER_WIDE));
        this.innerTight = new HumanoidModel<>(models.bakeLayer(INNER_TIGHT));
        this.innerWide = new HumanoidModel<>(models.bakeLayer(INNER_WIDE));
    }

    private static ModelLayerLocation location(String name) {
        return new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, name), "main");
    }

    public static LayerDefinition definition(float grow) {
        return LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(grow), 0.0F), 64, 32);
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!TsurugiSuit.isPiloting(player) || player.isInvisible()) return;
        piece(ps, buffers, light, player, EquipmentSlot.CHEST);
        piece(ps, buffers, light, player, EquipmentSlot.LEGS);
        piece(ps, buffers, light, player, EquipmentSlot.FEET);
        piece(ps, buffers, light, player, EquipmentSlot.HEAD);
    }

    private void piece(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       EquipmentSlot slot) {
        boolean inner = slot == EquipmentSlot.LEGS;
        boolean wide = !player.getItemBySlot(slot).isEmpty(); // real armour here: go over it
        HumanoidModel<AbstractClientPlayer> m = inner ? (wide ? innerWide : innerTight) : (wide ? outerWide : outerTight);
        getParentModel().copyPropertiesTo(m); // same pose as the player: sneaking, swimming, arm swing...
        VertexConsumer vc = buffers.getBuffer(RenderType.armorCutoutNoCull(inner ? TEXTURE_INNER : TEXTURE_OUTER));
        int overlay = OverlayTexture.NO_OVERLAY;
        switch (slot) {
            case HEAD -> {
                m.head.render(ps, vc, light, overlay);
                m.hat.render(ps, vc, light, overlay);
            }
            case CHEST -> {
                m.body.render(ps, vc, light, overlay);
                m.rightArm.render(ps, vc, light, overlay);
                m.leftArm.render(ps, vc, light, overlay);
            }
            case LEGS -> {
                m.body.render(ps, vc, light, overlay);
                m.rightLeg.render(ps, vc, light, overlay);
                m.leftLeg.render(ps, vc, light, overlay);
            }
            default -> { // FEET
                m.rightLeg.render(ps, vc, light, overlay);
                m.leftLeg.render(ps, vc, light, overlay);
            }
        }
    }
}
