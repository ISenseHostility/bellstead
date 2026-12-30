package com.isensehostility.bellstead.scene;

import com.isensehostility.bellstead.Game;

import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where a scene plays: a piece of flat land, with positions counted from its corner. */
public final class Stage {
    public static final int WIDTH = 40;
    public static final int HEIGHT = 16;

    private final ServerLevel level;
    private final BlockPos corner;
    private final List<Sequence> sequences = new ArrayList<>();
    private final List<Runnable> everyTick = new ArrayList<>();
    private int tick;
    private boolean isDone;

    Stage(ServerLevel level, BlockPos corner) {
        this.level = level;
        this.corner = corner;
    }

    /** Keeps everyone on the stage, with a floor and walls nobody can see. */
    void encase() {
        BlockPos.betweenClosed(-1, -1, -1, WIDTH, HEIGHT, WIDTH).forEach(pos -> {
            if (pos.getY() == -1 || pos.getX() == -1 || pos.getX() == WIDTH || pos.getZ() == -1 || pos.getZ() == WIDTH) {
                level.setBlock(absolutePos(pos), Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        });
    }

    void play() {
        tick++;
        everyTick.forEach(Runnable::run);
        sequences.forEach(Sequence::play);
    }

    boolean isDone() {
        return isDone;
    }

    /** What it is waiting for. */
    String whatIsMissing() {
        return sequences.stream().map(sequence -> String.valueOf(sequence.missing)).findFirst().orElse("never finished");
    }

    // What happens when

    public void succeed() {
        isDone = true;
    }

    public void fail(String message) {
        throw new SceneException(message);
    }

    public void assertTrue(boolean condition, String message) {
        if (!condition) {
            fail(message);
        }
    }

    public int getTick() {
        return tick;
    }

    public void onEachTick(Runnable action) {
        everyTick.add(action);
    }

    public void runAfterDelay(int ticks, Runnable action) {
        startSequence().thenExecuteAfter(ticks, action);
    }

    public Sequence startSequence() {
        Sequence sequence = new Sequence();
        sequences.add(sequence);
        return sequence;
    }

    /** One thing after another. */
    public final class Sequence {
        private final List<Runnable> steps = new ArrayList<>();
        private int next;
        private int since = tick;
        private String missing;

        private void play() {
            while (next < steps.size()) {
                missing = null;
                steps.get(next).run();
                if (missing != null) {
                    return;
                }
                next++;
                since = tick;
            }
        }

        public Sequence thenExecute(Runnable action) {
            steps.add(action);
            return this;
        }

        public Sequence thenWaitUntil(Runnable condition) {
            steps.add(() -> {
                try {
                    condition.run();
                } catch (SceneException e) {
                    missing = String.valueOf(e.getMessage());
                }
            });
            return this;
        }

        public Sequence thenExecuteAfter(int ticks, Runnable action) {
            steps.add(() -> {
                if (tick < since + ticks) {
                    missing = "waiting";
                } else {
                    action.run();
                }
            });
            return this;
        }

        public Sequence thenExecuteFor(int ticks, Runnable action) {
            steps.add(() -> {
                if (tick < since + ticks) {
                    action.run();
                    missing = "going on";
                }
            });
            return this;
        }

        public Sequence thenIdle(int ticks) {
            return thenExecuteAfter(ticks, () -> {
            });
        }

        public void thenSucceed() {
            steps.add(Stage.this::succeed);
        }
    }

    // The place

    public ServerLevel getLevel() {
        return level;
    }

    public void setTime(long time) {
        //? if >=26.1 {
        level.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), time);
        //?} else {
        /*level.setDayTime(time);
        *///?}
    }

    public AABB getBounds() {
        return new AABB(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + WIDTH, corner.getY() + HEIGHT, corner.getZ() + WIDTH);
    }

    public BlockPos absolutePos(BlockPos pos) {
        return corner.offset(pos);
    }

    public BlockPos relativePos(BlockPos pos) {
        return pos.subtract(corner);
    }

    public Vec3 absoluteVec(Vec3 position) {
        return position.add(corner.getX(), corner.getY(), corner.getZ());
    }

    public BlockState getBlockState(BlockPos pos) {
        return level.getBlockState(absolutePos(pos));
    }

    public void setBlock(BlockPos pos, BlockState state) {
        level.setBlock(absolutePos(pos), state, Block.UPDATE_ALL);
    }

    public void setBlock(BlockPos pos, Block block) {
        setBlock(pos, block.defaultBlockState());
    }

    public void setBlock(int x, int y, int z, BlockState state) {
        setBlock(new BlockPos(x, y, z), state);
    }

    public void setBlock(int x, int y, int z, Block block) {
        setBlock(new BlockPos(x, y, z), block.defaultBlockState());
    }

    public void destroyBlock(BlockPos pos) {
        level.destroyBlock(absolutePos(pos), false);
    }

    // Who is there

    public <E extends Entity> E spawn(EntityType<E> type, BlockPos pos) {
        E entity = Game.create(type, level, Vec3.atBottomCenterOf(absolutePos(pos)), 0);
        if (entity instanceof Mob mob) {
            mob.setPersistenceRequired();
        }
        level.addFreshEntity(entity);
        return entity;
    }

    public <E extends Entity> List<E> spawn(EntityType<E> type, BlockPos pos, int amount) {
        return IntStream.range(0, amount).mapToObj(i -> spawn(type, pos)).toList();
    }

    /** Someone who only stands there. */
    public <E extends Mob> E spawnWithNoFreeWill(EntityType<E> type, BlockPos pos) {
        E mob = spawn(type, pos);
        mob.removeFreeWill();
        return mob;
    }

    public <E extends Entity> List<E> getEntities(EntityType<E> type) {
        return level.getEntities(type, getBounds(), Entity::isAlive);
    }

    public <E extends Entity> E findOneEntity(EntityType<E> type) {
        List<E> found = getEntities(type);
        assertTrue(found.size() == 1, "expected one " + type.getDescription().getString() + " but there are " + found.size());
        return found.get(0);
    }

    /** Someone to talk to villagers, who is not really in the world. */
    public Player makeMockPlayer() {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "scene-player");
        //? if >=1.21.6 {
        return new Player(level, profile) {
            @Override
            public GameType gameMode() {
                return GameType.SURVIVAL;
            }

            @Override
            public boolean isClientAuthoritative() {
                return false;
            }
        };
        //?} else {
        /*return new Player(level, corner, 0, profile) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        *///?}
    }

    public void hurt(LivingEntity who, DamageSource source, float amount) {
        Game.hurt(level, who, source, amount);
    }

    public void kill(LivingEntity who) {
        //? if >=1.21.3 {
        who.kill(level);
        //?} else {
        /*who.kill();
        *///?}
    }

    public static boolean sit(Entity who, Entity on) {
        //? if >=1.21.9 {
        return who.startRiding(on, true, true);
        //?} else {
        /*return who.startRiding(on, true);
        *///?}
    }

    public void talk(Player player, Entity to) {
        //? if >=26.1 {
        player.interactOn(to, InteractionHand.MAIN_HAND, to.position());
        //?} else {
        /*player.interactOn(to, InteractionHand.MAIN_HAND);
        *///?}
    }

    /** What a zombie does to villagers it catches. */
    public void infect(Zombie zombie, Villager villager) {
        //? if >=1.21.3 {
        zombie.convertVillagerToZombieVillager(level, villager);
        //?} else {
        /*villager.convertTo(EntityType.ZOMBIE_VILLAGER, false);
        *///?}
    }

    // What there is

    public static MerchantOffer offer(Item cost, int amount, ItemStack result, int maxUses, int xp) {
        //? if >=1.20.5 {
        return new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(cost, amount), java.util.Optional.empty(), result, maxUses, xp, 0.05F);
        //?} else {
        /*return new MerchantOffer(new ItemStack(cost, amount), result, maxUses, xp, 0.05F);
        *///?}
    }

    public static boolean isGrassOrDirt(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM);
    }

    public DynamicOps<JsonElement> json() {
        return ops(JsonOps.INSTANCE);
    }

    public <T> DynamicOps<T> ops(DynamicOps<T> format) {
        //? if >=1.20.5 {
        return level.registryAccess().createSerializationContext(format);
        //?} else {
        /*return net.minecraft.resources.RegistryOps.create(format, level.registryAccess());
        *///?}
    }
}
