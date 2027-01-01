package com.isensehostility.bellstead;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

import com.mojang.serialization.DataResult;

import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

//? if >=1.20.5 {
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtAccounter;
//?}
import net.minecraft.world.food.FoodProperties;

/** What is written differently in other versions of the game, so that the rest of the code can be the same for all of them. */
public final class Game {
    public static final ResourceKey<PoiType> BED = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, vanilla("home"));
    public static final ResourceKey<PoiType> BELL = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, vanilla("meeting"));

    /** What the strength of guards was called on 1.20.1. */
    private static final String OLD_ARMOUR = "8f1a5e0c-7f43-4a53-9d2b-1f5cf2c0a6b1";
    private static final String OLD_HEALTH = "8f1a5e0c-7f43-4a53-9d2b-1f5cf2c0a6b2";

    private Game() {
    }

    public static int clamp(int value, int least, int most) {
        return Math.max(least, Math.min(most, value));
    }

    public static float clamp(float value, float least, float most) {
        return Math.max(least, Math.min(most, value));
    }

    public static double clamp(double value, double least, double most) {
        return Math.max(least, Math.min(most, value));
    }

    public static <T> T orThrow(DataResult<T> result) {
        //? if >=1.20.5 {
        return result.getOrThrow();
        //?} else {
        /*return result.getOrThrow(false, problem -> {
        });
        *///?}
    }

    /** Whatever can be read of something that was saved. Losing a part of it is better than losing everything. */
    public static <T> T orPartly(DataResult<T> result) {
        return result.resultOrPartial(problem -> Bellstead.LOGGER.error("Could not read all that was saved: {}", problem)).orElseThrow();
    }

    /** Divides and rounds up. */
    public static int dividedUp(int a, int b) {
        return (a + b - 1) / b;
    }

    /** Why this work, which is done by now, did not succeed. */
    public static @Nullable Throwable problem(CompletableFuture<?> work) {
        return work.handle((result, problem) -> problem).join();
    }

    // The world

    /** How many ticks the days so far have had. */
    public static long clock(Level level) {
        //? if >=26.1 {
        return level.getOverworldClockTime();
        //?} else {
        /*return level.getDayTime();
        *///?}
    }

    public static int bottom(LevelHeightAccessor level) {
        //? if >=1.21.3 {
        return level.getMinY();
        //?} else {
        /*return level.getMinBuildHeight();
        *///?}
    }

    /** The height of the first block above the world. */
    public static int top(LevelHeightAccessor level) {
        return bottom(level) + level.getHeight();
    }

    public static boolean mayMobsChangeBlocks(ServerLevel level) {
        //? if >=1.21.11 {
        return level.getGameRules().get(GameRules.MOB_GRIEFING);
        //?} else {
        /*return level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        *///?}
    }

    public static ChunkPos chunkAt(BlockPos pos) {
        return new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** Everything up to this far away, along the edges of blocks, starting with the closest. */
    public static Iterable<BlockPos> around(BlockPos center, int distance) {
        //? if >=26.3 {
        return BlockPos.withinManhattan(center, distance);
        //?} else {
        /*return BlockPos.withinManhattan(center, distance, distance, distance);
        *///?}
    }

    /** How far apart they are along the axis where they are farthest apart. */
    public static int apart(BlockPos a, BlockPos b) {
        return Math.max(Math.abs(a.getX() - b.getX()), Math.max(Math.abs(a.getY() - b.getY()), Math.abs(a.getZ() - b.getZ())));
    }

    public static StructureTemplateManager templates(ServerLevel level) {
        //? if >=26.3 {
        return level.getStructureTemplateManager();
        //?} else {
        /*return level.getStructureManager();
        *///?}
    }

    /** The village that came with the world and has a building here, or null if there is none. */
    public static @Nullable StructureStart originalVillage(ServerLevel level, BlockPos pos) {
        StructureStart village = level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE);
        //? if >=26.4 {
        /*return village;
        *///?} else {
        return village.isValid() ? village : null;
        //?}
    }

    public static @Nullable Identifier idOf(ServerLevel level, Structure structure) {
        //? if >=1.21.3 {
        return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(structure);
        //?} else {
        /*return level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure);
        *///?}
    }

    /** The name of something in the base game. */
    public static Identifier vanilla(String path) {
        //? if >=1.21 {
        return Identifier.withDefaultNamespace(path);
        //?} else {
        /*return new Identifier(path);
        *///?}
    }

    public static Identifier idOf(ResourceKey<?> key) {
        //? if >=1.21.11 {
        return key.identifier();
        //?} else {
        /*return key.location();
        *///?}
    }

    public static boolean isLantern(BlockState state) {
        //? if >=1.21.9 {
        return state.is(BlockTags.LANTERNS);
        //?} else {
        /*return state.is(Blocks.LANTERN) || state.is(Blocks.SOUL_LANTERN);
        *///?}
    }

    /** Things that are put somewhere rather than built, such as boats and paintings. */
    public static boolean isPutDown(Entity entity) {
        //? if >=1.20.5 {
        return entity instanceof net.minecraft.world.entity.vehicle.VehicleEntity || entity instanceof net.minecraft.world.entity.decoration.BlockAttachedEntity;
        //?} else {
        /*return entity instanceof net.minecraft.world.entity.vehicle.AbstractMinecart || entity instanceof net.minecraft.world.entity.vehicle.Boat
                || entity instanceof net.minecraft.world.entity.decoration.HangingEntity;
        *///?}
    }

    /** Whether a shovel would turn this into a path. */
    public static boolean canBecomePath(BlockState state) {
        //? if >=26.3 {
        return state.is(BlockTags.TURNS_INTO_DIRT_PATH);
        //?} else {
        /*return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.MYCELIUM) || state.is(Blocks.ROOTED_DIRT);
        *///?}
    }

    /** What it sounds like to put this down. */
    public static @Nullable SoundEvent placingSound(ServerLevel level, BlockState state) {
        //? if >=26.4 {
        /*return state.getSounds(level).placeSound().map(net.minecraft.core.Holder::value).orElse(null);
        *///?} else {
        return state.getSoundType().getPlaceSound();
        //?}
    }

    /** What it sounds like to take this away. */
    public static @Nullable SoundEvent breakingSound(ServerLevel level, BlockState state) {
        //? if >=26.4 {
        /*return state.getSounds(level).breakSound().map(net.minecraft.core.Holder::value).orElse(null);
        *///?} else {
        return state.getSoundType().getBreakSound();
        //?}
    }

    //? if >=1.21 {
    public static LootTable loot(ServerLevel level, ResourceKey<LootTable> table) {
        return level.getServer().reloadableRegistries().getLootTable(table);
    }
    //?} else {
    /*public static LootTable loot(ServerLevel level, Identifier table) {
        return level.getServer().getLootData().getLootTable(table);
    }
    *///?}

    /** Tells how old something that was saved is. Every version of the game has a higher number than the one before. */
    public static int dataVersion() {
        //? if >=1.21.6 {
        return SharedConstants.getCurrentVersion().dataVersion().version();
        //?} else {
        /*return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        *///?}
    }

    public static CompoundTag read(Path file) throws IOException {
        //? if >=1.20.5 {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        //?} else {
        /*return NbtIo.readCompressed(file.toFile());
        *///?}
    }

    public static String text(CompoundTag tag, String key, String otherwise) {
        //? if >=1.21.5 {
        return tag.getStringOr(key, otherwise);
        //?} else {
        /*return tag.contains(key) ? tag.getString(key) : otherwise;
        *///?}
    }

    // Items

    public static List<ItemStack> stacks(Container container) {
        List<ItemStack> stacks = new ArrayList<>(container.getContainerSize());
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            stacks.add(container.getItem(slot));
        }
        return stacks;
    }

    public static boolean isSame(ItemStack a, ItemStack b) {
        //? if >=1.20.5 {
        return ItemStack.isSameItemSameComponents(a, b);
        //?} else {
        /*return ItemStack.isSameItemSameTags(a, b);
        *///?}
    }

    /** How many of these fit in one slot. */
    public static int mostPerSlot(Container container, ItemStack stack) {
        return Math.min(container.getMaxStackSize(), stack.getMaxStackSize());
    }

    /** How filling this is for a villager who wants to have a child, going by what the base game says. */
    public static int villagerFood(ItemStack stack) {
        //? if >=26.3 {
        net.minecraft.world.food.VillagerFood food = stack.get(DataComponents.VILLAGER_FOOD);
        return food == null ? 0 : food.nutrition();
        //?} else {
        /*return net.minecraft.world.entity.npc.villager.Villager.FOOD_POINTS.getOrDefault(stack.getItem(), 0);
        *///?}
    }

    /** How filling this is for a player. */
    public static int playerFood(ItemStack stack) {
        //? if >=1.20.5 {
        FoodProperties food = stack.get(DataComponents.FOOD);
        return food == null ? 0 : food.nutrition();
        //?} else {
        /*FoodProperties food = stack.getItem().getFoodProperties();
        return food == null ? 0 : food.getNutrition();
        *///?}
    }

    /** Makes a fishing rod look like its line is in the water. */
    public static void showAsCast(ItemStack rod) {
        //? if >=26.1 {
        rod.set(DataComponents.ITEM_MODEL, Bellstead.id("fishing_rod_cast"));
        //?} elif >=1.20.5 {
        /*net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, rod, tag -> tag.putBoolean(CAST, true));
        *///?} else {
        /*rod.getOrCreateTag().putBoolean(CAST, true);
        *///?}
    }

    //? if <26.1 {
    /*private static final String CAST = "bellstead_cast";

    public static boolean isShownAsCast(ItemStack rod) {
        //? if >=1.20.5 {
        return rod.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).contains(CAST);
        //?} else {
        /^return rod.hasTag() && rod.getTag().contains(CAST);
        ^///?}
    }
    *///?}

    public static MerchantOffers copy(MerchantOffers trades) {
        //? if >=1.20.5 {
        return trades.copy();
        //?} else {
        /*return new MerchantOffers(trades.createTag());
        *///?}
    }

    // Everyone

    /** Gives a guard more health or armour than others have. Returns whether that is new. */
    public static boolean strengthen(LivingEntity who, boolean isArmour, double amount) {
        //? if >=1.20.5 {
        Identifier name = Bellstead.id("guard");
        var instance = who.getAttribute(isArmour ? Attributes.ARMOR : Attributes.MAX_HEALTH);
        AttributeModifier before = instance == null ? null : instance.getModifier(name);
        if (instance == null || (before == null ? 0 : before.amount()) == amount) {
            return false;
        }
        if (amount == 0) {
            instance.removeModifier(name);
        } else {
            instance.addOrReplacePermanentModifier(new AttributeModifier(name, amount, AttributeModifier.Operation.ADD_VALUE));
        }
        //?} else {
        /*java.util.UUID name = java.util.UUID.fromString(isArmour ? OLD_ARMOUR : OLD_HEALTH);
        var instance = who.getAttribute(isArmour ? Attributes.ARMOR : Attributes.MAX_HEALTH);
        AttributeModifier before = instance == null ? null : instance.getModifier(name);
        if (instance == null || (before == null ? 0 : before.getAmount()) == amount) {
            return false;
        }
        instance.removeModifier(name);
        if (amount != 0) {
            instance.addPermanentModifier(new AttributeModifier(name, Bellstead.MODID + ":guard", amount, AttributeModifier.Operation.ADDITION));
        }
        *///?}
        return true;
    }

    /** Guards who come from 1.20.1 keep their strength under its new name. They may have got that as well by now, and do not need both. */
    public static void renameOldStrength(LivingEntity who) {
        //? if >=1.20.5 {
        for (boolean isArmour : new boolean[] { true, false }) {
            Identifier oldName = vanilla(isArmour ? OLD_ARMOUR : OLD_HEALTH);
            var instance = who.getAttribute(isArmour ? Attributes.ARMOR : Attributes.MAX_HEALTH);
            AttributeModifier old = instance == null ? null : instance.getModifier(oldName);
            if (old != null) {
                if (instance.getModifier(Bellstead.id("guard")) == null) {
                    strengthen(who, isArmour, old.amount());
                }
                instance.removeModifier(oldName);
            }
        }
        //?}
    }

    public static void say(LivingEntity who, SoundEvent sound) {
        //? if >=1.20.5 {
        who.makeSound(sound);
        //?} else {
        /*who.playSound(sound, 1, who.getVoicePitch());
        *///?}
    }

    /** Newer versions insist on getting their own kind of check for a command. */
    public static Predicate<CommandSourceStack> operatorsOnly() {
        //? if >=26.4 {
        /*return Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS);
        *///?} elif >=1.21.11 {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
        //?} else {
        /*return source -> source.hasPermission(2);
        *///?}
    }

    public static boolean is(Entity entity, TagKey<EntityType<?>> kind) {
        //? if >=26.1 {
        return entity.is(kind);
        //?} else {
        /*return entity.getType().is(kind);
        *///?}
    }

    /** Whether this is only for show, and is lost when they die. */
    public static boolean neverDrops(Mob mob, EquipmentSlot slot) {
        //? if >=1.21.5 {
        return mob.getDropChances().byEquipment(slot) == 0;
        //?} else {
        /*return ((com.isensehostility.bellstead.mixin.MobAccessor) mob).bellstead$getDropChance(slot) == 0;
        *///?}
    }

    public static ServerLevel level(ServerPlayer player) {
        //? if >=1.21.6 {
        return player.level();
        //?} else {
        /*return player.serverLevel();
        *///?}
    }

    /** Shows a message above the hotbar. */
    public static void tell(ServerPlayer player, Component message) {
        //? if >=26.1 {
        player.sendOverlayMessage(message);
        //?} else {
        /*player.displayClientMessage(message, true);
        *///?}
    }

    /** Where this player gets up again after dying, if that is in this dimension. */
    public static @Nullable BlockPos spawnOf(ServerPlayer player, ServerLevel level) {
        //? if >=26.1 {
        ServerPlayer.RespawnConfig config = player.getRespawnConfig();
        return config == null || config.respawnData().dimension() != level.dimension() ? null : config.respawnData().pos();
        //?} else {
        /*return player.getRespawnDimension() == level.dimension() ? player.getRespawnPosition() : null;
        *///?}
    }

    /** Makes someone, without adding them to the world yet. */
    public static <T extends Entity> T create(EntityType<T> type, ServerLevel level, Vec3 position, float yaw) {
        //? if >=1.21.3 {
        T entity = type.create(level, EntitySpawnReason.EVENT);
        //?} else {
        /*T entity = type.create(level);
        *///?}
        place(entity, position, yaw);
        return entity;
    }

    /** Puts an entity somewhere at once, rather than letting it glide there. */
    public static void place(Entity entity, Vec3 position, float yaw) {
        //? if >=1.21.5 {
        entity.snapTo(position, yaw, 0);
        //?} else {
        /*entity.moveTo(position.x, position.y, position.z, yaw, 0);
        *///?}
    }

    /** Everything there is to know about someone, except for what kind of being they are. */
    public static CompoundTag save(Entity entity) {
        //? if >=1.21.6 {
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
        //?} else {
        /*return entity.saveWithoutId(new CompoundTag());
        *///?}
    }

    public static <T extends Entity> T load(EntityType<T> type, CompoundTag saved, ServerLevel level, Vec3 position) {
        T entity = create(type, level, position, 0);
        //? if >=1.21.6 {
        entity.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), saved));
        //?} else {
        /*entity.load(saved);
        *///?}
        place(entity, position, 0);
        return entity;
    }

    public static void drop(ServerLevel level, Entity from, ItemStack stack) {
        //? if >=1.21.3 {
        from.spawnAtLocation(level, stack);
        //?} else {
        /*from.spawnAtLocation(stack);
        *///?}
    }

    public static boolean hurt(ServerLevel level, LivingEntity victim, DamageSource source, float damage) {
        //? if >=1.21.3 {
        return victim.hurtServer(level, source, damage);
        //?} else {
        /*return victim.hurt(source, damage);
        *///?}
    }

    /** Hits someone with whatever is in the main hand. */
    public static void strike(ServerLevel level, Mob attacker, Entity victim) {
        //? if >=26.3 {
        attacker.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        //?} else {
        /*attacker.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        *///?}
        //? if >=1.21.3 {
        attacker.doHurtTarget(level, victim);
        //?} else {
        /*attacker.doHurtTarget(victim);
        *///?}
    }
}
