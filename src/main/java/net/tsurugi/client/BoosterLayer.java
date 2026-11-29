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

/** Four rear-facing booster pods bolted to the back of the suit. */
public class BoosterLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "booster"), "main");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, "textures/entity/booster.png");

    private final ModelPart root;

    public BoosterLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                        ModelPart root) {
        super(parent);
        this.root = root;
    }

    /** Model space: +z is behind the player, y=0 is the shoulder line, units are pixels. */
    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition r = mesh.getRoot();
        r.addOrReplaceChild("plate", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-3.0F, 0.5F, 2.0F, 6.0F, 5.0F, 1.0F), PartPose.ZERO);
        r.addOrReplaceChild("pod_ul", CubeListBuilder.create().texOffs(0, 8)
                .addBox(-4.5F, 1.0F, 2.0F, 3.0F, 3.0F, 6.0F), PartPose.ZERO);
        r.addOrReplaceChild("pod_ur", CubeListBuilder.create().texOffs(0, 8)
                .addBox(1.5F, 1.0F, 2.0F, 3.0F, 3.0F, 6.0F), PartPose.ZERO);
        r.addOrReplaceChild("pod_ll", CubeListBuilder.create().texOffs(0, 18)
                .addBox(-4.5F, 6.0F, 2.0F, 3.0F, 3.0F, 5.0F), PartPose.ZERO);
        r.addOrReplaceChild("pod_lr", CubeListBuilder.create().texOffs(0, 18)
                .addBox(1.5F, 6.0F, 2.0F, 3.0F, 3.0F, 5.0F), PartPose.ZERO);
        r.addOrReplaceChild("noz_ul", CubeListBuilder.create().texOffs(32, 0)
                .addBox(-4.0F, 1.5F, 8.0F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
        r.addOrReplaceChild("noz_ur", CubeListBuilder.create().texOffs(32, 0)
                .addBox(2.0F, 1.5F, 8.0F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
        r.addOrReplaceChild("noz_ll", CubeListBuilder.create().texOffs(32, 0)
                .addBox(-4.0F, 6.5F, 7.0F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
        r.addOrReplaceChild("noz_lr", CubeListBuilder.create().texOffs(32, 0)
                .addBox(2.0F, 6.5F, 7.0F, 2.0F, 2.0F, 2.0F), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!TsurugiSuit.isPiloting(player) || player.isInvisible()) return;
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps); // follows sneaking / leaning
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        root.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
