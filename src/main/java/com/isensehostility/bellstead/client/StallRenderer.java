package com.isensehostility.bellstead.client;

import java.util.List;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.work.Stall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

//? if >=26.1 {
import java.util.stream.Stream;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
*///?}

/** Draws a market stall from block and item models: a counter with goods on it, under a striped awning. */
//? if >=26.1 {
public final class StallRenderer extends EntityRenderer<Stall, StallRenderer.State> {
//?} else {
/*public final class StallRenderer extends EntityRenderer<Stall> {
*///?}
    private static final int STRIPES = 5;
    private static final int MOST_COPIES = 4;
    private static final float WIDTH = 2;
    private static final float COUNTER_TOP = 0.95F;
    private static final float POST_HEIGHT = 2.3F;
    private static final float POST_SIDE = 0.86F;
    private static final float AWNING_DEPTH = 1.5F;
    private static final float AWNING_TILT = 14;
    /** The stall unfolds when it appears. */
    private static final float TIME_TO_UNFOLD = 6;

    /** What a stall is put together from. Every part is drawn where the pose is at. */
    private interface Parts {
        void post();

        void board();

        void cloth(boolean isWhite);

        void goods(int which);

        /** Whether these stand on the counter like blocks, rather than lying on it. */
        boolean areBulky(int which);
    }

    //? if >=26.1 {
    private static final BlockDisplayContext CONTEXT = BlockDisplayContext.create();

    static final class State extends EntityRenderState {
        final BlockModelRenderState post = new BlockModelRenderState();
        final BlockModelRenderState board = new BlockModelRenderState();
        final BlockModelRenderState cloth = new BlockModelRenderState();
        final BlockModelRenderState white = new BlockModelRenderState();
        final List<ItemStackRenderState> goods = Stream.generate(ItemStackRenderState::new).limit(Stall.GOODS_SHOWN).toList();
        final int[] copies = new int[Stall.GOODS_SHOWN];
        float yaw;
        float unfolded;
    }

    private final BlockModelResolver blocks;
    private final ItemModelResolver items;

    public StallRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockModelResolver();
        items = context.getItemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    //? if >=26.3 {
    @Override
    protected AABB getBoundingBoxForCulling(Stall stall, float partialTicks) {
        return super.getBoundingBoxForCulling(stall, partialTicks).inflate(0.5, 0, 0.5).expandTowards(0, 2, 0);
    }
    //?} else {
    /*@Override
    protected AABB getBoundingBoxForCulling(Stall stall) {
        return super.getBoundingBoxForCulling(stall).inflate(0.5, 0, 0.5).expandTowards(0, 2, 0);
    }
    *///?}

    @Override
    public void extractRenderState(Stall stall, State state, float partialTicks) {
        super.extractRenderState(stall, state, partialTicks);
        state.yaw = stall.getYRot();
        state.unfolded = unfolded(stall, partialTicks);
        blocks.update(state.post, stall.wood(), CONTEXT);
        blocks.update(state.board, Blocks.BARREL.defaultBlockState(), CONTEXT);
        blocks.update(state.cloth, carpet(stall.color()).defaultBlockState(), CONTEXT);
        blocks.update(state.white, carpet(DyeColor.WHITE).defaultBlockState(), CONTEXT);
        List<ItemStack> goods = stall.goods();
        for (int i = 0; i < Stall.GOODS_SHOWN; i++) {
            items.updateForNonLiving(state.goods.get(i), goods.get(i), ItemDisplayContext.FIXED, stall);
            state.copies[i] = copies(goods.get(i));
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, pose, collector, camera);
        draw(state.yaw, state.unfolded, state.copies, pose, new Parts() {
            private void block(BlockModelRenderState model) {
                model.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            }

            @Override
            public void post() {
                block(state.post);
            }

            @Override
            public void board() {
                block(state.board);
            }

            @Override
            public void cloth(boolean isWhite) {
                block(isWhite ? state.white : state.cloth);
            }

            @Override
            public void goods(int which) {
                state.goods.get(which).submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            }

            @Override
            public boolean areBulky(int which) {
                return state.goods.get(which).usesBlockLight();
            }
        });
    }
    //?} else {
    /*private final BlockRenderDispatcher blocks;
    private final ItemRenderer items;

    public StallRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
        items = context.getItemRenderer();
    }

    @Override
    public Identifier getTextureLocation(Stall stall) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(Stall stall, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(stall, yaw, partialTicks, pose, buffers, light);
        List<ItemStack> goods = stall.goods();
        int[] copies = goods.stream().mapToInt(StallRenderer::copies).toArray();
        draw(stall.getYRot(), unfolded(stall, partialTicks), copies, pose, new Parts() {
            private void block(BlockState state) {
                blocks.renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            }

            @Override
            public void post() {
                block(stall.wood());
            }

            @Override
            public void board() {
                block(Blocks.BARREL.defaultBlockState());
            }

            @Override
            public void cloth(boolean isWhite) {
                block(carpet(isWhite ? DyeColor.WHITE : stall.color()).defaultBlockState());
            }

            @Override
            public void goods(int which) {
                items.renderStatic(goods.get(which), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, stall.level(), stall.getId());
            }

            @Override
            public boolean areBulky(int which) {
                return items.getModel(goods.get(which), stall.level(), null, stall.getId()).usesBlockLight();
            }
        });
    }
    *///?}

    private static float unfolded(Stall stall, float partialTicks) {
        return Game.clamp((stall.age() + partialTicks) / TIME_TO_UNFOLD, 0.05F, 1);
    }

    private static int copies(ItemStack stack) {
        return stack.isEmpty() ? 0 : Math.min(MOST_COPIES, 1 + Mth.log2(stack.getCount()) / 2);
    }

    private static Block carpet(DyeColor color) {
        //? if >=26.2 {
        return Blocks.CARPET.pick(color);
        //?} else {
        /*return net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getOptional(Game.vanilla(color.getName() + "_carpet")).orElseThrow();
        *///?}
    }

    private static void draw(float yaw, float unfolded, int[] copies, PoseStack pose, Parts parts) {
        pose.pushPose();
        // From here on the counter runs along x, with customers at positive z.
        Draw.turn(pose, Axis.YP, -yaw);
        pose.scale(unfolded, unfolded, unfolded);
        for (int side = -1; side <= 1; side += 2) {
            for (int end = -1; end <= 1; end += 2) {
                // Just short of the cloth, which would otherwise be pierced by the corners.
                float height = POST_HEIGHT - 0.05F - 0.5F * AWNING_DEPTH * end * Mth.sin(AWNING_TILT * Mth.DEG_TO_RAD);
                fit(pose, side * POST_SIDE - 0.25F, 0, end * 0.36F - 0.25F, 0.5F, height, 0.5F, parts::post);
            }
        }
        fit(pose, -WIDTH / 2, 0.1F, -0.32F, WIDTH / 2, COUNTER_TOP - 0.1F, 0.64F, parts::board);
        fit(pose, 0, 0.1F, -0.32F, WIDTH / 2, COUNTER_TOP - 0.1F, 0.64F, parts::board);
        awning(pose, parts);
        for (int i = 0; i < Stall.GOODS_SHOWN; i++) {
            goods(i, copies[i], (i - 1) * 0.6F, pose, parts);
        }
        pose.popPose();
    }

    private static void awning(PoseStack pose, Parts parts) {
        pose.pushPose();
        pose.translate(0, POST_HEIGHT, 0);
        Draw.turn(pose, Axis.XP, AWNING_TILT);
        float stripe = (WIDTH + 0.3F) / STRIPES;
        for (int i = 0; i < STRIPES; i++) {
            boolean isWhite = i % 2 != 0;
            float x = -(WIDTH + 0.3F) / 2 + i * stripe;
            fit(pose, x, 0, -AWNING_DEPTH / 2, stripe, 1, AWNING_DEPTH, () -> parts.cloth(isWhite));
            // The edge hanging down at the front.
            pose.pushPose();
            pose.translate(x, 0.06F, AWNING_DEPTH / 2);
            Draw.turn(pose, Axis.XP, 90 - AWNING_TILT);
            fit(pose, 0, 0, 0, stripe, 1, 0.25F, () -> parts.cloth(isWhite));
            pose.popPose();
        }
        pose.popPose();
    }

    private static void goods(int which, int copies, float x, PoseStack pose, Parts parts) {
        for (int i = 0; i < copies; i++) {
            pose.pushPose();
            if (parts.areBulky(which)) {
                pose.translate(x + (i % 2 == 0 ? -0.1F : 0.12F) * (copies - 1), COUNTER_TOP + 0.13F, (i / 2) * 0.2F - 0.05F);
                pose.scale(0.5F, 0.5F, 0.5F);
            } else {
                // Lying flat, a little askew and on top of each other.
                pose.translate(x + (i % 2 == 0 ? -0.04F : 0.05F) * (copies - 1), COUNTER_TOP + 0.02F + 0.03F * i, 0.02F * i);
                Draw.turn(pose, Axis.YP, 25 * i - 20);
                Draw.turn(pose, Axis.XP, 90);
                pose.scale(0.85F, 0.85F, 0.85F);
            }
            parts.goods(which);
            pose.popPose();
        }
    }

    /** Draws something that is one block wide, high and deep with other measurements. */
    private static void fit(PoseStack pose, float x, float y, float z, float width, float height, float depth, Runnable part) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(width, height, depth);
        part.run();
        pose.popPose();
    }
}
