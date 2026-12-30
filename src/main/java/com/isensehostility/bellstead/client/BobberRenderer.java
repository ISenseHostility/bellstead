package com.isensehostility.bellstead.client;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.work.Bobber;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

//? if >=26.1 {
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.FishingHookRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
//?} else {
/*import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
*///?}

/** Draws a villager's bobber and the line to their rod, looking the same as a player's. */
//? if >=26.1 {
public final class BobberRenderer extends EntityRenderer<Bobber, FishingHookRenderState> {
//?} else {
/*public final class BobberRenderer extends EntityRenderer<Bobber> {
*///?}
    //? if >=26.1 {
    private static final Identifier TEXTURE = Game.vanilla("textures/entity/fishing/fishing_hook.png");
    //?} else {
    /*private static final Identifier TEXTURE = Game.vanilla("textures/entity/fishing_hook.png");
    *///?}
    //? if >=26.1 {
    private static final RenderType BOBBER = RenderTypes.entityCutoutCull(TEXTURE);
    //?} else {
    /*private static final RenderType BOBBER = RenderType.entityCutout(TEXTURE);
    *///?}
    private static final int LINE_PIECES = 16;
    private static final float LINE_START = 0.25F;

    public BobberRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    //? if >=26.1 {
    @Override
    public FishingHookRenderState createRenderState() {
        return new FishingHookRenderState();
    }

    @Override
    public void extractRenderState(Bobber bobber, FishingHookRenderState state, float partialTicks) {
        super.extractRenderState(bobber, state, partialTicks);
        state.y += bob(bobber, partialTicks);
        Villager owner = bobber.owner();
        state.lineOriginOffset = owner == null ? Vec3.ZERO : Bobber.rodTip(owner, partialTicks).subtract(state.x, state.y + LINE_START, state.z);
    }

    @Override
    public void submit(FishingHookRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.scale(0.5F, 0.5F, 0.5F);
        Draw.turn(pose, camera.orientation);
        collector.submitCustomGeometry(pose, BOBBER, (at, buffer) -> bobber(at, buffer, state.lightCoords));
        pose.popPose();
        Vec3 to = state.lineOriginOffset;
        if (to != Vec3.ZERO) {
            //? if >=26.2 {
            float width = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
            //?} else {
            /*float width = Minecraft.getInstance().getWindow().getAppropriateLineWidth();
            *///?}
            collector.submitCustomGeometry(pose, RenderTypes.lines(), (at, buffer) -> line(at, buffer, to, width));
        }
        super.submit(state, pose, collector, camera);
    }
    //?} else {
    /*@Override
    public Identifier getTextureLocation(Bobber bobber) {
        return TEXTURE;
    }

    @Override
    public void render(Bobber bobber, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
        double bob = bob(bobber, partialTicks);
        pose.pushPose();
        pose.translate(0, bob, 0);
        pose.pushPose();
        pose.scale(0.5F, 0.5F, 0.5F);
        Draw.turn(pose, entityRenderDispatcher.cameraOrientation());
        //? if <1.21 {
        /^Draw.turn(pose, Axis.YP, 180);
        ^///?}
        bobber(pose.last(), buffers.getBuffer(BOBBER), light);
        pose.popPose();
        Villager owner = bobber.owner();
        if (owner != null) {
            Vec3 from = new Vec3(Mth.lerp(partialTicks, bobber.xo, bobber.getX()), Mth.lerp(partialTicks, bobber.yo, bobber.getY()) + bob + LINE_START,
                    Mth.lerp(partialTicks, bobber.zo, bobber.getZ()));
            line(pose.last(), buffers.getBuffer(RenderType.lines()), Bobber.rodTip(owner, partialTicks).subtract(from), 0);
        }
        pose.popPose();
        super.render(bobber, yaw, partialTicks, pose, buffers, light);
    }
    *///?}

    /** Once it floats it bobs gently, and gets pulled under by a bite. */
    private static double bob(Bobber bobber, float partialTicks) {
        double time = bobber.tickCount + partialTicks;
        return !bobber.isFloating() ? 0 : bobber.isBiting() ? -0.2 + 0.08 * Math.sin(time * 1.3) : 0.03 * Math.sin(time * 0.12);
    }

    private static void bobber(PoseStack.Pose at, VertexConsumer buffer, int light) {
        Draw.corner(buffer, at, light, 0, 0);
        Draw.corner(buffer, at, light, 1, 0);
        Draw.corner(buffer, at, light, 1, 1);
        Draw.corner(buffer, at, light, 0, 1);
    }

    private static void line(PoseStack.Pose at, VertexConsumer buffer, Vec3 to, float width) {
        for (int i = 0; i < LINE_PIECES; i++) {
            Vec3 a = alongLine(to, (double) i / LINE_PIECES);
            Vec3 b = alongLine(to, (double) (i + 1) / LINE_PIECES);
            Vec3 direction = b.subtract(a).normalize();
            Draw.lineEnd(buffer, at, a, direction, width);
            Draw.lineEnd(buffer, at, b, direction, width);
        }
    }

    /** The line sags a little between bobber and rod. */
    private static Vec3 alongLine(Vec3 to, double way) {
        return new Vec3(to.x * way, to.y * (way * way + way) / 2 + LINE_START, to.z * way);
    }
}
