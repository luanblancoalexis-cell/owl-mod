package com.owlmod.client;

import com.owlmod.OwlMod;
import com.owlmod.entity.OwlEntity;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

public class OwlModel extends HierarchicalModel<OwlEntity> {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(OwlMod.id("owl"), "main");

    private final ModelPart root;
    private final ModelPart bone;   // pata izquierda
    private final ModelPart bone2;  // pata derecha
    private final ModelPart bone3;  // cuerpo
    private final ModelPart bone4;  // ala
    private final ModelPart bone5;  // ala
    private final ModelPart bone6;  // cabeza

    public OwlModel(ModelPart root) {
        this.root = root;
        this.bone = root.getChild("bone");
        this.bone2 = root.getChild("bone2");
        this.bone3 = root.getChild("bone3");
        this.bone4 = this.bone3.getChild("bone4");
        this.bone5 = this.bone3.getChild("bone5");
        this.bone6 = this.bone3.getChild("bone6");
    }

    // Exportado de Blockbench (tu Owl.java) sin cambios en la geometria
    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition bone = partdefinition.addOrReplaceChild("bone", CubeListBuilder.create().texOffs(3, 3).addBox(-0.5F, 0.05F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F))
        .texOffs(0, 12).addBox(-1.0F, 3.05F, -1.5F, 2.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(-1.5F, 20.95F, -0.5F));

        PartDefinition bone2 = partdefinition.addOrReplaceChild("bone2", CubeListBuilder.create().texOffs(3, 3).addBox(-0.5F, 0.05F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F))
        .texOffs(2, 13).mirror().addBox(-1.0F, 3.05F, -1.5F, 2.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(1.5F, 20.95F, -0.5F));

        PartDefinition bone3 = partdefinition.addOrReplaceChild("bone3", CubeListBuilder.create().texOffs(30, 33).addBox(-4.5F, -13.0F, -3.7F, 9.0F, 5.0F, 8.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition cube_r1 = bone3.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(0, 12).addBox(-4.0F, -12.0F, -1.5F, 8.0F, 9.0F, 7.0F, new CubeDeformation(0.0F))
        .texOffs(26, 3).addBox(-4.0F, -3.0F, 4.8F, 8.0F, 2.0F, 0.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.1745F, 0.0F, 0.0F));

        PartDefinition bone4 = bone3.addOrReplaceChild("bone4", CubeListBuilder.create(), PartPose.offset(-4.5F, -11.5487F, -0.3918F));

        PartDefinition cube_r2 = bone4.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 28).addBox(-5.0F, -11.1F, -0.7F, 1.0F, 6.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(4.5F, 11.5487F, 0.3918F, 0.2618F, 0.0F, 0.0F));

        PartDefinition bone5 = bone3.addOrReplaceChild("bone5", CubeListBuilder.create(), PartPose.offset(4.5F, -11.5487F, -0.3918F));

        PartDefinition cube_r3 = bone5.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(27, 5).addBox(4.0F, -11.1F, -0.7F, 1.0F, 6.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-4.5F, 11.5487F, 0.3918F, 0.2618F, 0.0F, 0.0F));

        PartDefinition bone6 = bone3.addOrReplaceChild("bone6", CubeListBuilder.create().texOffs(24, 22).addBox(-3.0F, -5.4333F, -2.6F, 6.0F, 5.0F, 6.0F, new CubeDeformation(0.0F))
        .texOffs(26, 0).addBox(-4.0F, -6.0333F, -2.8F, 8.0F, 3.0F, 0.0F, new CubeDeformation(0.0F))
        .texOffs(4, 0).addBox(-0.5F, -2.1333F, -3.6F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -12.5667F, -0.4F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }

    @Override
    public void setupAnim(OwlEntity owl, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch) {
        this.root().getAllParts().forEach(ModelPart::resetPose);

        boolean asleep = owl.sleepState.isStarted();
        boolean flying = owl.flyState.isStarted();

        // La cabeza sigue la mirada solo cuando esta posado, despierto y sin acicalarse
        if (!asleep && !flying && !owl.preenState.isStarted()) {
            this.bone6.yRot += Mth.clamp(netHeadYaw, -60.0F, 60.0F) * Mth.DEG_TO_RAD;
            this.bone6.xRot += Mth.clamp(headPitch, -30.0F, 30.0F) * Mth.DEG_TO_RAD;
        }

        if (!asleep && !flying) {
            this.animateWalk(OwlAnimation.walk, limbSwing, limbSwingAmount, 2.5F, 4.0F);
        }
        this.animate(owl.idleState, OwlAnimation.idle, ageInTicks);
        this.animate(owl.flyState, OwlAnimation.flying, ageInTicks);
        this.animate(owl.sleepState, OwlAnimation.sleep, ageInTicks);
        this.animate(owl.preenState, OwlAnimation.anotheranimation, ageInTicks);
        this.animate(owl.hopState, OwlAnimation.otheranimation, ageInTicks);
    }

    @Override
    public ModelPart root() {
        return this.root;
    }
}
