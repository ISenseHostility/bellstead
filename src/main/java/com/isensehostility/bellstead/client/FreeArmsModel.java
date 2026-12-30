package com.isensehostility.bellstead.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

//? if >=26.1 {
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
//?} else {
/*import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.world.entity.npc.villager.Villager;
*///?}

/** Two arms for a villager who needs them, in place of the crossed ones. */
//? if >=26.1 {
final class FreeArmsModel extends EntityModel<VillagerRenderState> {
//?} else {
/*final class FreeArmsModel extends HierarchicalModel<Villager> {
    private final ModelPart root;
*///?}
    private final ModelPart rightArm;
    private final ModelPart leftArm;

    FreeArmsModel(ModelPart root) {
        //? if >=26.1 {
        super(root);
        //?} else {
        /*this.root = root;
        *///?}
        rightArm = root.getChild("right_arm");
        leftArm = root.getChild("left_arm");
    }

    static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(0, 0).addBox(-3, -2, -2, 4, 12, 4), PartPose.offset(-5, 2, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(0, 0).mirror().addBox(-1, -2, -2, 4, 12, 4), PartPose.offset(5, 2, 0));
        return LayerDefinition.create(mesh, 32, 16);
    }

    //? if >=26.1 {
    @Override
    public void setupAnim(VillagerRenderState state) {
        super.setupAnim(state);
        VillagerLooks.Armed armed = VillagerLooks.armed(state);
        move(armed != null && armed.isFighting(), armed == null ? 0 : armed.swing(), state.walkAnimationPos, state.walkAnimationSpeed, state.ageInTicks);
    }
    //?} else {
    /*@Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(Villager villager, float walked, float speed, float age, float headYaw, float headPitch) {
        root.getAllParts().forEach(ModelPart::resetPose);
        move(villager.isAggressive(), attackTime, walked, speed, age);
    }
    *///?}

    private void move(boolean isFighting, float swing, float walked, float speed, float age) {
        if (isFighting || swing > 0) {
            // The same as other mobs do with a weapon, but always with the right arm.
            float strike = Mth.sin(swing * Mth.PI);
            float follow = Mth.sin((1 - (1 - swing) * (1 - swing)) * Mth.PI);
            rightArm.yRot = Mth.PI / 20;
            leftArm.yRot = -Mth.PI / 20;
            rightArm.xRot = -1.8849558F + Mth.cos(age * 0.09F) * 0.15F + strike * 2.2F - follow * 0.4F;
            leftArm.xRot = Mth.cos(age * 0.19F) * 0.5F + strike * 1.2F - follow * 0.4F;
        } else {
            float step = walked * 0.6662F;
            rightArm.xRot = Mth.cos(step + Mth.PI) * speed * 0.7F - 0.15F;
            leftArm.xRot = Mth.cos(step) * speed * 0.7F;
        }
        AnimationUtils.bobArms(rightArm, leftArm, age);
    }

    void translateToHand(PoseStack pose) {
        root.translateAndRotate(pose);
        rightArm.translateAndRotate(pose);
    }
}
