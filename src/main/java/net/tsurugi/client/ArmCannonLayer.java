package net.tsurugi.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.tsurugi.TsurugiMod;
import net.tsurugi.suit.TsurugiSuit;

/** Cannon casings + barrels strapped over both forearms, pointing forward. */
public class ArmCannonLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "arm_cannon"), "main");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "textures/entity/booster.png");

    private final ModelPart right;
    private final ModelPart left;

    public ArmCannonLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                          ModelPart root) {
        super(parent);
        this.right = root.getChild("right");
        this.left = root.getChild("left");
    }

    /** Model space is the arm's: shoulder pivot at the origin, the arm hangs along +y, forward is -z. */
    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition r = mesh.getRoot();
        r.addOrReplaceChild("right", CubeListBuilder.create()
                .texOffs(0, 8).addBox(-3.5F, 4.0F, -2.5F, 5.0F, 6.0F, 5.0F)     // casing
                .texOffs(0, 8).addBox(-2.5F, 6.0F, -8.5F, 3.0F, 3.0F, 6.0F)     // barrel
                .texOffs(32, 0).addBox(-2.0F, 6.5F, -9.5F, 2.0F, 2.0F, 1.0F),   // muzzle glow
                PartPose.ZERO);
        r.addOrReplaceChild("left", CubeListBuilder.create()
                .texOffs(0, 8).addBox(-1.5F, 4.0F, -2.5F, 5.0F, 6.0F, 5.0F)
                .texOffs(0, 8).addBox(-0.5F, 6.0F, -8.5F, 3.0F, 3.0F, 6.0F)
                .texOffs(32, 0).addBox(0.0F, 6.5F, -9.5F, 2.0F, 2.0F, 1.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!TsurugiSuit.isPiloting(player) || player.isInvisible()) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));

        ps.pushPose();
        getParentModel().rightArm.translateAndRotate(ps); // follows the arm swing
        right.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        ps.pushPose();
        getParentModel().leftArm.translateAndRotate(ps);
        left.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
