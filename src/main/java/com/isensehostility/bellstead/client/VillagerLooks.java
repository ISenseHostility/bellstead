package com.isensehostility.bellstead.client;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Elder;
import com.isensehostility.bellstead.Jobs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemDisplayContext;

//? if >=26.1 {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.jspecify.annotations.Nullable;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?}

/** What the base game does not show about villagers: grey hair, and guards with their weapon at the ready. */
//? if >=26.1 {
public final class VillagerLooks extends RenderLayer<VillagerRenderState, VillagerModel> {
//?} else {
/*public final class VillagerLooks extends RenderLayer<Villager, VillagerModel<Villager>> {
*///?}
    private static final Identifier ARMS_TEXTURE = Bellstead.id("textures/entity/villager/guard_arms.png");
    private static final Identifier ELDER_TEXTURE = Bellstead.id("textures/entity/villager/elder.png");
    private static final int WHITE = -1;

    private final FreeArmsModel arms = new FreeArmsModel(FreeArmsModel.createLayer().bakeRoot());

    //? if >=26.1 {
    public VillagerLooks(RenderLayerParent<VillagerRenderState, VillagerModel> renderer) {
        super(renderer);
    }
    //?} else {
    /*public VillagerLooks(RenderLayerParent<Villager, VillagerModel<Villager>> renderer) {
        super(renderer);
    }
    *///?}

    private static boolean isElder(Villager villager) {
        return !villager.isBaby() && Elder.is(villager);
    }

    /** Whether they have their hands free because of the weapon they hold. */
    public static boolean isArmed(Villager villager) {
        return Jobs.isGuard(villager) && !villager.isBaby() && !villager.getMainHandItem().isEmpty() && !villager.isSleeping();
    }

    /** From the arms to the grip of the weapon. */
    private void moveToGrip(PoseStack pose) {
        arms.translateToHand(pose);
        Draw.turn(pose, Axis.XP, -90);
        Draw.turn(pose, Axis.YP, 180);
        pose.translate(1 / 16F, 2 / 16F, -10 / 16F);
    }

    // The game first notes down what everyone looks like, and only draws them later. Older versions do it all at once.
    //? if >=26.1 {
    public record Armed(ItemStackRenderState weapon, float swing, boolean isFighting) {
    }

    // Set for villagers who look different from others.
    public record Look(boolean isElder, @Nullable Armed armed) {
    }

    // What is known about someone while they are drawn.
    public interface Holder {
        @Nullable Look bellstead$getLook();

        void bellstead$setLook(@Nullable Look look);
    }

    static @Nullable Armed armed(VillagerRenderState state) {
        Look look = ((Holder) state).bellstead$getLook();
        return look == null ? null : look.armed;
    }

    public static boolean isArmed(VillagerRenderState state) {
        return armed(state) != null;
    }

    public static void extract(Villager villager, VillagerRenderState state, float partialTicks) {
        Armed armed = null;
        if (isArmed(villager)) {
            ItemStackRenderState weapon = new ItemStackRenderState();
            Minecraft.getInstance().getItemModelResolver().updateForLiving(weapon, villager.getMainHandItem(), ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, villager);
            //? if >=26.3 {
            float swing = villager.getSwingAnimation(partialTicks);
            //?} else {
            /*float swing = villager.getAttackAnim(partialTicks);
            *///?}
            armed = new Armed(weapon, swing, villager.isAggressive());
            // Or else it would also be shown on top of the crossed arms.
            state.heldItem.clear();
        }
        boolean isElder = isElder(villager);
        ((Holder) state).bellstead$setLook(isElder || armed != null ? new Look(isElder, armed) : null);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, VillagerRenderState state, float yRot, float xRot) {
        Look look = ((Holder) state).bellstead$getLook();
        if (look == null || state.isInvisible) {
            return;
        }
        if (look.isElder) {
            renderColoredCutoutModel(getParentModel(), ELDER_TEXTURE, pose, collector, light, state, WHITE, 1);
        }
        Armed armed = look.armed;
        if (armed != null) {
            renderColoredCutoutModel(arms, ARMS_TEXTURE, pose, collector, light, state, WHITE, 1);
            pose.pushPose();
            arms.setupAnim(state);
            moveToGrip(pose);
            armed.weapon().submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
    }
    //?} else {
    /*@Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Villager villager, float walked, float speed, float partialTicks,
            float age, float headYaw, float headPitch) {
        if (villager.isInvisible()) {
            return;
        }
        if (isElder(villager)) {
            draw(getParentModel(), ELDER_TEXTURE, pose, buffers, light, villager);
        }
        if (isArmed(villager)) {
            arms.attackTime = villager.getAttackAnim(partialTicks);
            arms.setupAnim(villager, walked, speed, age, headYaw, headPitch);
            draw(arms, ARMS_TEXTURE, pose, buffers, light, villager);
            pose.pushPose();
            moveToGrip(pose);
            Minecraft.getInstance().gameRenderer.itemInHandRenderer.renderItem(villager, villager.getMainHandItem(),
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, pose, buffers, light);
            pose.popPose();
        }
    }

    private static void draw(net.minecraft.client.model.EntityModel<Villager> model, Identifier texture, PoseStack pose, MultiBufferSource buffers, int light, Villager villager) {
        //? if >=1.21 {
        renderColoredCutoutModel(model, texture, pose, buffers, light, villager, WHITE);
        //?} else {
        /^renderColoredCutoutModel(model, texture, pose, buffers, light, villager, 1, 1, 1);
        ^///?}
    }
    *///?}
}
