package com.isensehostility.bellstead.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** What is written differently about drawing in other versions of the game. */
final class Draw {
    private static final int BLACK = 0xFF000000;

    private Draw() {
    }

    static void turn(PoseStack pose, Axis axis, float degrees) {
        //? if >=26.3 {
        pose.rotateDegrees(axis, degrees);
        //?} else {
        /*pose.mulPose(axis.rotationDegrees(degrees));
        *///?}
    }

    static void turn(PoseStack pose, Quaternionf way) {
        //? if >=26.3 {
        pose.rotate(way);
        //?} else {
        /*pose.mulPose(way);
        *///?}
    }

    /** The corner of a picture that is one block wide and high, and centered. */
    static void corner(VertexConsumer buffer, PoseStack.Pose at, int light, int x, int y) {
        //? if >=1.21 {
        buffer.addVertex(at, x - 0.5F, y - 0.5F, 0).setColor(-1).setUv(x, 1 - y).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(at, 0, 1, 0);
        //?} else {
        /*buffer.vertex(at.pose(), x - 0.5F, y - 0.5F, 0).color(-1).uv(x, 1 - y).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(at.normal(), 0, 1, 0).endVertex();
        *///?}
    }

    /** One end of a black line. Only newer versions want to know how wide it is. */
    static void lineEnd(VertexConsumer buffer, PoseStack.Pose at, Vec3 end, Vec3 direction, float width) {
        float x = (float) end.x;
        float y = (float) end.y;
        float z = (float) end.z;
        float toX = (float) direction.x;
        float toY = (float) direction.y;
        float toZ = (float) direction.z;
        //? if >=26.1 {
        buffer.addVertex(at, x, y, z).setColor(BLACK).setNormal(at, toX, toY, toZ).setLineWidth(width);
        //?} elif >=1.21 {
        /*buffer.addVertex(at, x, y, z).setColor(BLACK).setNormal(at, toX, toY, toZ);
        *///?} else {
        /*buffer.vertex(at.pose(), x, y, z).color(BLACK).normal(at.normal(), toX, toY, toZ).endVertex();
        *///?}
    }
}
