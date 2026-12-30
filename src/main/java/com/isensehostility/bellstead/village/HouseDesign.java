package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.mixin.StructureTemplateAccessor;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * One of the houses the game generates villages with, turned a certain way, as something to build block by block.
 * Positions are relative to the lowest corner of the box around it.
 */
public final class HouseDesign {
    private static final String ENTRANCE = "minecraft:building_entrance";
    /** Designs that go deeper than this are meant for slopes. */
    private static final int DEEPEST = 2;
    private static final Map<Key, Optional<HouseDesign>> LOADED = new ConcurrentHashMap<>();
    private static final Map<String, List<Identifier>> BY_STYLE = new ConcurrentHashMap<>();

    private record Key(Identifier id, Rotation rotation, int floors, Storeys.@Nullable Flight flight) {
    }

    /**
     * One thing to do.
     *
     * @param state  what to put there, or null to take away anything that is in the way
     * @param rest   the other half of a door or bed
     * @param before what the house has there now, if it is being changed. Nothing else may be taken away, except for nature
     */
    record Step(BlockPos pos, @Nullable BlockState state, @Nullable Step rest, @Nullable BlockState before) {
        Step(BlockPos pos, @Nullable BlockState state, @Nullable Step rest) {
            this(pos, state, rest, null);
        }
    }

    final Identifier id;
    final Rotation rotation;
    /** How many homes there are on top of each other. Houses the way the game has them count as one. */
    final int floors;
    /** How the stairs outside go, if there are any. */
    final Storeys.@Nullable Flight flight;
    /** Where the corner of the design without extra floors is. The stairs can stick out of its box. */
    final BlockPos shift;
    /** From this height on, what is built is a new home. */
    final int newFrom;
    /** Front doors of the homes upstairs. */
    final Set<BlockPos> doorways;
    final Vec3i size;
    /** The height at which someone standing in front of the door has their feet. */
    final int ground;
    /** Where that is. Just outside the box. */
    final BlockPos front;
    /** How many people can live here once the family has put in a chest and all the beds that fit. */
    final int beds;
    final int amountOfBlocks;
    final int stepsToClear;
    final List<Step> steps;
    private final Map<BlockPos, BlockState> blocks;

    private @Nullable Optional<Storeys> storeys;

    private HouseDesign(Identifier id, Rotation rotation, Vec3i size, Map<BlockPos, BlockState> blocks, BlockPos entrance, Direction side) {
        this.id = id;
        this.rotation = rotation;
        this.floors = 1;
        this.flight = null;
        this.shift = BlockPos.ZERO;
        this.newFrom = 0;
        this.doorways = Set.of();
        this.size = size;
        this.ground = entrance.getY();
        this.front = entrance.relative(side);
        this.blocks = blocks;
        List<BlockPos> heads = blocks.entrySet().stream()
                .filter(e -> e.getValue().getBlock() instanceof BedBlock && e.getValue().getValue(BedBlock.PART) == BedPart.HEAD)
                .map(Map.Entry::getKey).sorted().toList();
        this.beds = heads.isEmpty() ? 0 : Collections.max(HouseScanner.homesIn(new Plan(blocks, size, ground, doorways), heads));
        this.steps = plan();
        this.stepsToClear = (int) steps.stream().filter(step -> step.state == null).count();
        this.amountOfBlocks = steps.size() - stepsToClear;
    }

    private HouseDesign(HouseDesign original, int floors, Storeys.Flight flight, int newFrom, BlockPos front, Set<BlockPos> doorways, BlockPos shift, Vec3i size,
            Map<BlockPos, BlockState> blocks, Function<HouseDesign, List<Step>> steps, int beds) {
        this.id = original.id;
        this.rotation = original.rotation;
        this.ground = original.ground;
        this.floors = floors;
        this.flight = flight;
        this.newFrom = newFrom;
        this.front = front;
        this.doorways = doorways;
        this.shift = shift;
        this.size = size;
        this.blocks = blocks;
        this.beds = beds;
        this.steps = steps.apply(this);
        this.stepsToClear = 0;
        this.amountOfBlocks = this.steps.size();
    }

    /**
     * The same house with another floor. Its steps change what is there now into what it is going to be.
     *
     * @param newFloor    goes in first, so that those who live below keep a roof over their heads
     * @param roomToClear where branches may be in the way
     */
    static HouseDesign taller(HouseDesign original, int floors, Storeys.Flight flight, int newFrom, BlockPos front, Set<BlockPos> doorways, Map<BlockPos, BlockState> before,
            Map<BlockPos, BlockState> after, Set<BlockPos> newFloor, Set<BlockPos> roomToClear, int beds) {
        BlockPos.MutableBlockPos min = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos max = new BlockPos.MutableBlockPos(original.size.getX() - 1, original.size.getY() - 1, original.size.getZ() - 1);
        after.keySet().forEach(pos -> {
            min.set(Math.min(min.getX(), pos.getX()), 0, Math.min(min.getZ(), pos.getZ()));
            max.set(Math.max(max.getX(), pos.getX()), Math.max(max.getY(), pos.getY()), Math.max(max.getZ(), pos.getZ()));
        });
        BlockPos shift = min.immutable().multiply(-1);
        return new HouseDesign(original, floors, flight, newFrom, front.offset(shift), moved(doorways, shift), shift, max.subtract(min).offset(1, 1, 1),
                moved(after, shift), design -> design.planChanges(moved(before, shift), moved(newFloor, shift), moved(roomToClear, shift)), beds);
    }

    private static Set<BlockPos> moved(Set<BlockPos> positions, BlockPos shift) {
        return positions.stream().map(pos -> pos.offset(shift)).collect(Collectors.toUnmodifiableSet());
    }

    private static Map<BlockPos, BlockState> moved(Map<BlockPos, BlockState> blocks, BlockPos shift) {
        return blocks.entrySet().stream().collect(Collectors.toMap(e -> e.getKey().offset(shift), Map.Entry::getValue));
    }

    Map<BlockPos, BlockState> blocks() {
        return blocks;
    }

    /** How to put more floors on this house, or null if that is not possible. */
    synchronized @Nullable Storeys storeys() {
        if (storeys == null) {
            storeys = Optional.ofNullable(Storeys.of(this));
        }
        return storeys.orElse(null);
    }

    /** What kind of village this is, in the words the game uses for its designs. */
    static String styleOf(ServerLevel level, BlockPos center) {
        StructureStart village = Game.originalVillage(level, center);
        if (village != null) {
            Identifier key = Game.idOf(level, village.getStructure());
            if (key != null && key.getPath().startsWith("village_")) {
                String style = key.getPath().substring("village_".length());
                if (!idsOf(level, style).isEmpty()) {
                    return style;
                }
            }
        }
        String clothes = Jobs.clothesOf(level, center).unwrapKey().map(key -> Game.idOf(key).getPath()).orElse("");
        return switch (clothes) {
            case "snow" -> "snowy";
            case "desert", "savanna", "taiga" -> clothes;
            default -> "plains";
        };
    }

    static List<Identifier> idsOf(ServerLevel level, String style) {
        String folder = "village/" + style + "/houses/";
        return BY_STYLE.computeIfAbsent(style, s -> Game.templates(level).listTemplates()
                .filter(id -> id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && id.getPath().startsWith(folder)).sorted().toList());
    }

    static void forgetAll() {
        LOADED.clear();
        BY_STYLE.clear();
    }

    /** Null if there is no such design, or it is not simply a house for people to live in. Can be called from any thread. */
    static @Nullable HouseDesign get(ServerLevel level, Identifier id, Rotation rotation) {
        Key key = new Key(id, rotation, 1, null);
        Optional<HouseDesign> known = LOADED.get(key);
        if (known == null) {
            known = Game.templates(level).get(id).map(template -> read(level, id, template, rotation));
            LOADED.put(key, known);
        }
        return known.orElse(null);
    }

    /** One of these houses with more floors, or null if it cannot have them. Can be called from any thread. */
    static @Nullable HouseDesign get(ServerLevel level, Identifier id, Rotation rotation, int floors, Storeys.@Nullable Flight flight) {
        HouseDesign original = get(level, id, rotation);
        if (floors <= 1 || flight == null || original == null) {
            return original;
        }
        Key key = new Key(id, rotation, floors, flight);
        Optional<HouseDesign> known = LOADED.get(key);
        if (known == null) {
            Storeys storeys = original.storeys();
            known = Optional.ofNullable(storeys == null ? null : storeys.build(floors, flight));
            LOADED.put(key, known);
        }
        return known.orElse(null);
    }

    private static @Nullable HouseDesign read(ServerLevel level, Identifier id, StructureTemplate template, Rotation rotation) {
        List<StructureTemplate.Palette> palettes = ((StructureTemplateAccessor) template).bellstead$getPalettes();
        if (palettes.isEmpty()) {
            return null;
        }
        HolderLookup.RegistryLookup<net.minecraft.world.level.block.Block> lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        BlockPos entrance = null;
        Direction side = null;
        for (StructureTemplate.StructureBlockInfo info : palettes.get(0).blocks()) {
            BlockState state = info.state();
            BlockPos pos = turn(info.pos(), template.getSize(), rotation);
            if (PoiTypes.forState(state).filter(poi -> poi.is(PoiTypeTags.ACQUIRABLE_JOB_SITE)).isPresent()) {
                return null;
            }
            if (state.is(Blocks.JIGSAW)) {
                String name = info.nbt() == null ? "" : Game.text(info.nbt(), "name", "");
                if (name.equals(ENTRANCE) && entrance == null) {
                    entrance = pos;
                    side = rotation.rotate(JigsawBlock.getFrontFacing(state));
                }
                state = info.nbt() == null ? Blocks.AIR.defaultBlockState() : parse(lookup, Game.text(info.nbt(), "final_state", "minecraft:air"));
            }
            // A chest here would hold the loot that is meant for whoever discovers a village. Families bring their own.
            if (!state.is(Blocks.STRUCTURE_VOID) && !state.is(Blocks.STRUCTURE_BLOCK) && !state.is(Blocks.CHEST)) {
                blocks.put(pos, state.rotate(rotation));
            }
        }
        if (entrance == null || side.getAxis().isVertical() || entrance.getY() > DEEPEST) {
            return null;
        }
        HouseDesign design = new HouseDesign(id, rotation, template.getSize(rotation), blocks, entrance, side);
        return design.beds == 0 ? null : design;
    }

    private static BlockState parse(HolderLookup<net.minecraft.world.level.block.Block> lookup, String state) {
        try {
            return BlockStateParser.parseForBlock(lookup, state, true).blockState();
        } catch (CommandSyntaxException e) {
            return Blocks.AIR.defaultBlockState();
        }
    }

    private static BlockPos turn(BlockPos pos, Vec3i size, Rotation rotation) {
        int x = pos.getX();
        int z = pos.getZ();
        int right = size.getX() - 1;
        int bottom = size.getZ() - 1;
        return switch (rotation) {
            case NONE -> pos.immutable();
            case CLOCKWISE_90 -> new BlockPos(bottom - z, pos.getY(), x);
            case CLOCKWISE_180 -> new BlockPos(right - x, pos.getY(), bottom - z);
            case COUNTERCLOCKWISE_90 -> new BlockPos(z, pos.getY(), right - x);
        };
    }

    boolean isLowestInColumn(BlockPos pos) {
        for (int y = 0; y < pos.getY(); y++) {
            BlockState below = blocks.get(pos.atY(y));
            if (below != null && !below.isAir()) {
                return false;
            }
        }
        return true;
    }

    /** Clears the plot, then builds from the ground up, and puts in what hangs or stands on something else last. */
    private List<Step> plan() {
        List<Step> result = new ArrayList<>();
        Predicate<BlockPos> isAboveGround = pos -> pos.getY() >= ground;
        blocks.entrySet().stream().filter(e -> e.getValue().isAir() && isAboveGround.test(e.getKey())).map(Map.Entry::getKey)
                .sorted(Comparator.comparingInt((BlockPos pos) -> -pos.getY()).thenComparing(this::alongTheWalls))
                .forEach(pos -> result.add(new Step(pos, null, null)));
        result.addAll(planBlocks(blocks, Map.of()));
        return List.copyOf(result);
    }

    private List<Step> planBlocks(Map<BlockPos, BlockState> wanted, Map<BlockPos, BlockState> before) {
        List<Step> result = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int stage = i;
            wanted.entrySet().stream().filter(e -> !e.getValue().isAir() && stage(e.getValue()) == stage && !isSecondHalf(e.getValue()))
                    .sorted(Comparator.comparingInt((Map.Entry<BlockPos, BlockState> e) -> e.getKey().getY())
                            .thenComparing(Map.Entry::getKey, this::alongTheWalls))
                    .forEach(e -> result.add(new Step(e.getKey(), e.getValue(), secondHalf(e.getKey(), e.getValue(), before), before.get(e.getKey()))));
        }
        return result;
    }

    /** Closes the ceiling, takes down the roof, and then builds everything from the new floor up. */
    private List<Step> planChanges(Map<BlockPos, BlockState> before, Set<BlockPos> newFloor, Set<BlockPos> roomToClear) {
        BlockState air = Blocks.AIR.defaultBlockState();
        Map<BlockPos, BlockState> toPlace = new HashMap<>();
        Map<BlockPos, BlockState> ceiling = new HashMap<>();
        blocks.forEach((pos, state) -> {
            if (state != before.getOrDefault(pos, air)) {
                (newFloor.contains(pos) ? ceiling : toPlace).put(pos, state);
            }
        });
        List<Step> result = new ArrayList<>(planBlocks(ceiling, before));
        before.entrySet().stream().filter(e -> !e.getValue().isAir() && !newFloor.contains(e.getKey()) && blocks.getOrDefault(e.getKey(), air) != e.getValue())
                .sorted(Comparator.comparing((Map.Entry<BlockPos, BlockState> e) -> stage(e.getValue()) == 0)
                        .thenComparingInt(e -> -e.getKey().getY()).thenComparing(Map.Entry::getKey, this::alongTheWalls))
                .forEach(e -> result.add(new Step(e.getKey(), null, null, e.getValue())));
        roomToClear.stream().sorted(Comparator.comparingInt((BlockPos pos) -> -pos.getY()).thenComparing(this::alongTheWalls))
                .forEach(pos -> result.add(new Step(pos, null, null, before.get(pos))));
        result.addAll(planBlocks(toPlace, before));
        return List.copyOf(result);
    }

    /** Going round, starting with the outer walls. */
    private int alongTheWalls(BlockPos a, BlockPos b) {
        // Always in the same order, so that work can go on where it stopped after a restart.
        return Comparator.comparingInt(this::distanceToEdge).thenComparingDouble(this::angle).thenComparing(pos -> floors > 1 ? pos : BlockPos.ZERO).compare(a, b);
    }

    private int distanceToEdge(BlockPos pos) {
        return Math.min(Math.min(pos.getX(), size.getX() - 1 - pos.getX()), Math.min(pos.getZ(), size.getZ() - 1 - pos.getZ()));
    }

    private double angle(BlockPos pos) {
        return Math.atan2(pos.getZ() - (size.getZ() - 1) / 2.0, pos.getX() - (size.getX() - 1) / 2.0);
    }

    /** The house only counts as one when it has beds, so they go in last of all. */
    private static int stage(BlockState state) {
        if (state.is(BlockTags.BEDS)) {
            return 2;
        }
        boolean needsSupport = state.is(BlockTags.DOORS) || state.getBlock() instanceof LadderBlock || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.FLOWER_POTS) || Game.isLantern(state) || state.is(Blocks.SNOW)
                || state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        return needsSupport ? 1 : 0;
    }

    private static boolean isSecondHalf(BlockState state) {
        return state.hasProperty(DoorBlock.HALF) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                || state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    private @Nullable Step secondHalf(BlockPos pos, BlockState state, Map<BlockPos, BlockState> before) {
        BlockPos other = state.hasProperty(DoorBlock.HALF) ? pos.above()
                : state.getBlock() instanceof BedBlock ? pos.relative(state.getValue(BedBlock.FACING)) : null;
        BlockState half = other == null ? null : blocks.get(other);
        return half == null || half.getBlock() != state.getBlock() ? null : new Step(other, half, null, before.get(other));
    }

    /** What the finished house looks like, standing on level ground. */
    static final class Plan implements Surroundings {
        private final Map<BlockPos, BlockState> blocks;
        private final Vec3i size;
        private final int ground;
        private final Set<BlockPos> doorways;
        private final Map<Long, Integer> tops = new HashMap<>();
        private int height;

        Plan(Map<BlockPos, BlockState> blocks, Vec3i size, int ground, Set<BlockPos> doorways) {
            this.blocks = blocks;
            this.size = size;
            this.ground = ground;
            this.doorways = doorways;
            blocks.forEach((pos, state) -> {
                height = Math.max(height, pos.getY() + 1);
                if (!state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() && !state.is(BlockTags.LEAVES)) {
                    tops.merge(column(pos), pos.getY(), Math::max);
                }
            });
        }

        private static long column(BlockPos pos) {
            return pos.atY(0).asLong();
        }

        @Override
        public boolean isUnderRoof(BlockPos pos) {
            return tops.getOrDefault(column(pos), ground - 1) > pos.getY();
        }

        @Override
        public boolean isFrontDoor(BlockPos pos) {
            return doorways.contains(pos);
        }

        @Override
        public boolean isKnown(BlockPos pos) {
            return pos.getX() >= -1 && pos.getZ() >= -1 && pos.getX() <= size.getX() && pos.getZ() <= size.getZ();
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            BlockState state = blocks.get(pos);
            return state != null ? state : pos.getY() < ground ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public int getHeight() {
            return height + 1;
        }

        @Override
        //? if >=1.21.3 {
        public int getMinY() {
        //?} else {
        /*public int getMinBuildHeight() {
        *///?}
            return -1;
        }
    }
}
