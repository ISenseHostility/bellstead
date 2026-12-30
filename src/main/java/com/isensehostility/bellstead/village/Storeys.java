package com.isensehostility.bellstead.village;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.isensehostility.bellstead.Game;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jspecify.annotations.Nullable;

/**
 * How to put more floors on one of the game's houses. The roof goes up, the walls go on below it the way they are on the floor
 * underneath, and a flight of stairs outside leads to a door upstairs. So each floor is a home of its own.
 *
 * <p>Positions are those of the original design. Some of the stairs can lie outside its box.
 */
final class Storeys {
    /** From one floor to the next: three blocks of space, and what people walk on. */
    static final int HEIGHT = 4;
    static final int MOST_FLOORS = 3;
    private static final int SPACE = HEIGHT - 1;
    private static final int HEADROOM = 2;
    /** How far a roof may stick out. */
    private static final int LONGEST_EAVES = 2;
    private static final int HIGHEST_ROOF = 10;
    private static final int SMALLEST_ROOM = 6;
    private static final int LONGEST_GALLERY = 8;
    private static final int BED_SPOTS_TO_COMPARE = 6;

    /** Which way the stairs to the first floor go. The rest follows from that. */
    record Flight(BlockPos door, Direction up) {
        static final Codec<Flight> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("door").forGetter(Flight::door),
                Direction.CODEC.fieldOf("up").forGetter(Flight::up)).apply(i, Flight::new));
    }

    /**
     * @param steps   where the stairs are, from the ground in front of the first one to the landing at the door, seen from above
     * @param gallery the way from the door below to the first step, if that does not start right there
     */
    private record Route(Flight flight, Direction outside, List<BlockPos> steps, List<BlockPos> gallery) {
        BlockPos landing() {
            return steps.get(steps.size() - 1);
        }

        Stream<BlockPos> cells() {
            return Stream.concat(gallery.stream(), steps.stream());
        }
    }

    private record Materials(Block floor, Block stairs, Block slab, Block post, Block door, Block path) {
        static Materials of(String design) {
            return design.contains("/desert/") ? new Materials(Blocks.SMOOTH_SANDSTONE, Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.SANDSTONE_WALL, Blocks.JUNGLE_DOOR, Blocks.SMOOTH_SANDSTONE)
                    : design.contains("/savanna/") ? new Materials(Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.ACACIA_DOOR, Blocks.DIRT_PATH)
                    : design.contains("/snowy/") || design.contains("/taiga/") ? new Materials(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_DOOR, Blocks.DIRT_PATH)
                    : new Materials(Blocks.OAK_PLANKS, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_FENCE, Blocks.OAK_DOOR, Blocks.DIRT_PATH);
        }
    }

    /** A design with a number of floors. */
    private record Tall(Map<BlockPos, BlockState> blocks, List<Route> routes, int people) {
    }

    private final HouseDesign design;
    private final Map<BlockPos, BlockState> base;
    private final Materials materials;
    /** The height at which people have their feet on what is now the highest floor. */
    private final int feet;
    /** Everything from here on belongs to the roof. */
    private final int cut;
    /** Seen from above, all at height 0. */
    private final Set<BlockPos> walls = new HashSet<>();
    private final Set<BlockPos> interior = new HashSet<>();
    private final Set<BlockPos> roof = new HashSet<>();
    /** Chimneys and posts, which have to grow along. */
    private final Map<BlockPos, BlockState> columns = new HashMap<>();
    /** Right outside the doors, and up to what height people need the space there. */
    private final Map<BlockPos, Integer> doorsteps = new HashMap<>();
    private final BlockState plainWall;
    private final BlockState window;
    private final Block bed;

    /** Null if this house cannot have another floor. */
    static @Nullable Storeys of(HouseDesign design) {
        try {
            return new Storeys(design);
        } catch (Unsuitable e) {
            return null;
        }
    }

    private static final class Unsuitable extends Exception {
        Unsuitable(String reason) {
            super(reason, null, false, false);
        }
    }

    private Storeys(HouseDesign design) throws Unsuitable {
        this.design = design;
        this.base = design.blocks();
        this.materials = Materials.of(design.id.getPath());
        BlockPos highestBed = base.entrySet().stream().filter(e -> isHeadOfBed(e.getValue())).map(Map.Entry::getKey)
                .max(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparing(Comparator.naturalOrder())).orElseThrow(() -> new Unsuitable("no bed"));
        this.feet = highestBed.getY();
        this.bed = at(highestBed).getBlock();
        findWalls(highestBed);
        this.cut = feet + (hasThreeLayersOfWall() ? SPACE : SPACE - 1);
        this.plainWall = mostCommon(walls.stream().flatMap(wall -> Stream.of(at(wall, feet), at(wall, feet + 1)))
                .filter(state -> isFull(state) && !state.is(BlockTags.LOGS)).toList(), walls.stream().map(wall -> at(wall, feet)).filter(Storeys::isFull).toList());
        this.window = walls.stream().map(wall -> at(wall, feet + 1)).filter(state -> state.getBlock() instanceof IronBarsBlock).findFirst()
                .map(state -> state.getBlock().defaultBlockState()).orElse(plainWall);
        findRoof();
        findColumns();
        findDoorsteps();
    }

    private static BlockState mostCommon(List<BlockState> states, List<BlockState> otherwise) throws Unsuitable {
        List<BlockState> all = states.isEmpty() ? otherwise : states;
        return all.stream().collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting())).entrySet().stream()
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElseThrow(() -> new Unsuitable("no walls"));
    }

    /** The cells of the room, seen from above. */
    Set<BlockPos> interior() {
        return Collections.unmodifiableSet(interior);
    }

    int feet() {
        return feet;
    }

    // What the house is like now

    private BlockState at(BlockPos pos) {
        return base.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    private BlockState at(BlockPos cell, int y) {
        return at(cell.atY(y));
    }

    private static boolean isHeadOfBed(BlockState state) {
        return state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    /** Torches, signs, shutters, plants: what hangs on a house or stands around it, and can go if it is in the way. */
    static boolean isLoose(BlockState state) {
        return state.isAir() || NaturalBlocks.isGrowth(state) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.FLOWER_POTS) || Game.isLantern(state) || state.is(BlockTags.CLIMBABLE)
                || state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    /** Keeps the weather out. Flowerpots stand in holes in the wall in desert villages. */
    private static boolean isWall(BlockState state) {
        return state.is(BlockTags.FLOWER_POTS) || !isLoose(state) && !state.is(BlockTags.FENCES) && !state.is(BlockTags.FENCE_GATES) && !state.is(BlockTags.WALLS);
    }

    private static boolean isFull(BlockState state) {
        return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static Stream<BlockPos> sides(BlockPos cell) {
        return Direction.Plane.HORIZONTAL.stream().map(cell::relative);
    }

    private static Stream<BlockPos> around(BlockPos cell) {
        return BlockPos.betweenClosedStream(cell.offset(-1, 0, -1), cell.offset(1, 0, 1)).map(BlockPos::immutable).filter(other -> !other.equals(cell));
    }

    private boolean isInBody(BlockPos cell) {
        return walls.contains(cell) || interior.contains(cell);
    }

    /** At eye level, everything that cannot be reached from outside is part of the house. */
    private void findWalls(BlockPos bed) throws Unsuitable {
        if (base.keySet().stream().anyMatch(pos -> pos.getY() > feet + HIGHEST_ROOF && !isLoose(at(pos)))) {
            throw new Unsuitable("a tower already");
        }
        int eyes = feet + 1;
        Set<BlockPos> outside = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(new BlockPos(-1, 0, -1)));
        outside.add(queue.peek());
        while (!queue.isEmpty()) {
            sides(queue.poll()).filter(cell -> cell.getX() >= -1 && cell.getZ() >= -1 && cell.getX() <= design.size.getX() && cell.getZ() <= design.size.getZ())
                    .filter(cell -> !isWall(at(cell, eyes)) && outside.add(cell)).forEach(queue::add);
        }
        BlockPos start = bed.atY(0);
        if (outside.contains(start)) {
            throw new Unsuitable("open walls");
        }
        interior.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            sides(queue.poll()).filter(cell -> !outside.contains(cell)).forEach(cell -> {
                BlockState state = at(cell, eyes);
                if (isFull(state) || isWall(state) && sides(cell).anyMatch(outside::contains)) {
                    walls.add(cell);
                } else if (interior.add(cell)) {
                    queue.add(cell);
                }
            });
        }
        // The corners.
        for (BlockPos cell : List.copyOf(interior)) {
            around(cell).filter(corner -> !interior.contains(corner) && !outside.contains(corner)).forEach(walls::add);
        }
        if (interior.size() < SMALLEST_ROOM) {
            throw new Unsuitable("too small");
        }
        if (walls.stream().anyMatch(wall -> !isWall(at(wall, feet)))) {
            throw new Unsuitable("slanting walls");
        }
        if (interior.stream().anyMatch(cell -> base.keySet().stream().anyMatch(pos -> pos.atY(0).equals(cell) && pos.getY() >= feet && at(pos).is(BlockTags.CLIMBABLE)))) {
            throw new Unsuitable("has an attic");
        }
    }

    private boolean hasThreeLayersOfWall() {
        int top = feet + SPACE - 1;
        return walls.stream().allMatch(wall -> isWall(at(wall, top))) && interior.stream().allMatch(cell -> isLoose(at(cell, top)) || !isLoose(at(cell, top - 1)))
                && walls.stream().flatMap(Storeys::around).noneMatch(cell -> !isInBody(cell) && !isLoose(at(cell, top)) && isLoose(at(cell, top - 1)));
    }

    /** What is over the house, and the parts of the roof that stick out. */
    private void findRoof() throws Unsuitable {
        Stream.of(walls, interior).flatMap(Set::stream).forEach(roof::add);
        walls.stream().flatMap(Storeys::around).forEach(roof::add);
        Set<BlockPos> beyond = base.entrySet().stream().filter(e -> e.getKey().getY() >= cut && !isLoose(e.getValue()) && !roof.contains(e.getKey().atY(0)))
                .map(Map.Entry::getKey).collect(Collectors.toSet());
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        base.keySet().stream().filter(pos -> pos.getY() >= cut && !isLoose(at(pos)) && roof.contains(pos.atY(0))).forEach(queue::add);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (beyond.remove(next)) {
                    BlockPos cell = next.atY(0);
                    if (!isLoose(at(cell, cut - 1)) || walls.stream().noneMatch(wall -> Game.apart(wall, cell) <= LONGEST_EAVES)) {
                        throw new Unsuitable("part of something larger");
                    }
                    roof.add(cell);
                    queue.add(next);
                }
            }
        }
    }

    private void findColumns() {
        for (BlockPos cell : roof) {
            BlockState below = at(cell, cut - 1);
            boolean goesOn = !isLoose(below) && !isLoose(at(cell, cut)) && (!interior.contains(cell) || below.getBlock() == at(cell, cut).getBlock());
            if (!walls.contains(cell) && goesOn) {
                columns.put(cell, below);
            }
        }
        interior.removeAll(columns.keySet());
    }

    private void findDoorsteps() {
        doorsteps.put(design.front.atY(0), design.ground + HEADROOM);
        base.forEach((pos, state) -> {
            if (state.is(BlockTags.DOORS)) {
                sides(pos.atY(0)).filter(cell -> !isInBody(cell)).forEach(cell -> doorsteps.merge(cell, pos.getY() + 1, Math::max));
            }
        });
    }

    // Stairs

    /** The height of the floor of one of the new storeys, counting from 2. */
    private int floorOf(int storey) {
        return feet + SPACE + HEIGHT * (storey - 2);
    }

    /** All the ways to put up the first flight of stairs, the best ones first. */
    List<Flight> flights() {
        int rise = floorOf(2) + 1 - design.ground;
        return routes(2, rise).filter(route -> route.steps.stream().skip(1).allMatch(cell -> isFreeFrom(cell, design.ground)) && isClearOfDoors(route.steps))
                .sorted(Comparator.comparingInt(this::awkwardness).thenComparing(route -> route.flight.door).thenComparing(route -> route.flight.up))
                .map(Route::flight).toList();
    }

    private Stream<Route> routes(int storey, int rise) {
        return walls.stream().flatMap(wall -> Direction.Plane.HORIZONTAL.stream()
                .filter(outside -> interior.contains(wall.relative(outside.getOpposite())) && !isInBody(wall.relative(outside)))
                .flatMap(outside -> Stream.of(outside.getClockWise(), outside.getCounterClockWise())
                        .map(up -> route(new Flight(wall.atY(floorOf(storey) + 1), up), outside, rise))));
    }

    private static Route route(Flight flight, Direction outside, int rise) {
        BlockPos landing = flight.door.atY(0).relative(outside);
        List<BlockPos> steps = new ArrayList<>();
        for (int i = rise; i >= 0; i--) {
            steps.add(landing.relative(flight.up, -i));
        }
        return new Route(flight, outside, steps, List.of());
    }

    private @Nullable Route firstRoute(Flight flight) {
        int rise = floorOf(2) + 1 - design.ground;
        return routes(2, rise).filter(route -> route.flight.equals(flight)).findFirst().orElse(null);
    }

    /** Whether nothing that stays is in the way, from this height up to where the roof was. */
    private boolean isFreeFrom(BlockPos cell, int bottom) {
        if (isInBody(cell) || columns.containsKey(cell)) {
            return false;
        }
        for (int y = bottom; y < cut; y++) {
            if (!isLoose(at(cell, y))) {
                return false;
            }
        }
        return true;
    }

    private boolean isClearOfDoors(List<BlockPos> steps) {
        BlockPos start = steps.get(0);
        if (isInBody(start) || !isLoose(at(start, design.ground)) || !isLoose(at(start, design.ground + 1))) {
            return false;
        }
        for (int i = 1; i < steps.size(); i++) {
            if (design.ground + i - 1 < doorsteps.getOrDefault(steps.get(i), 0)) {
                return false;
            }
        }
        return true;
    }

    private int awkwardness(Route route) {
        int score = 0;
        for (BlockPos cell : route.steps) {
            score += doorsteps.containsKey(cell) ? 4 : 0;
            score += isNextToWall(cell) ? 0 : 1;
        }
        return score + (doorsteps.containsKey(route.landing().relative(route.outside)) || doorsteps.containsKey(route.landing()) ? 3 : 0);
    }

    /** From one landing on to the next floor, round the corner if need be. */
    private @Nullable Route nextRoute(List<Route> routes) {
        int storey = routes.size() + 2;
        Set<BlockPos> used = routes.stream().flatMap(Route::cells).collect(Collectors.toSet());
        BlockPos start = routes.get(routes.size() - 1).landing();
        Map<BlockPos, BlockPos> cameFrom = new LinkedHashMap<>();
        cameFrom.put(start, start);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            BlockPos cell = queue.poll();
            sides(cell).filter(next -> !cameFrom.containsKey(next) && !used.contains(next) && isFreeFrom(next, cut) && isBesideHouse(next))
                    .forEach(next -> {
                        cameFrom.put(next, cell);
                        queue.add(next);
                    });
        }
        return routes(storey, HEIGHT).filter(route -> cameFrom.containsKey(route.steps.get(0)))
                .map(route -> {
                    List<BlockPos> gallery = new ArrayList<>();
                    for (BlockPos cell = route.steps.get(0); !cell.equals(start); cell = cameFrom.get(cell)) {
                        gallery.add(0, cell);
                    }
                    return new Route(route.flight, route.outside, route.steps, gallery);
                })
                .filter(route -> route.gallery.size() <= LONGEST_GALLERY)
                .filter(route -> route.steps.stream().skip(1).allMatch(cell -> !used.contains(cell) && !route.gallery.contains(cell) && isFreeFrom(cell, cut)))
                .min(Comparator.<Route>comparingInt(route -> route.gallery.size()).thenComparingInt(this::awkwardness)
                        .thenComparing(route -> route.flight.door).thenComparing(route -> route.flight.up)).orElse(null);
    }

    /** Beside the house, or where its corner would be if it was not cut off. */
    private boolean isBesideHouse(BlockPos cell) {
        boolean isWithinReach = walls.stream().anyMatch(wall -> wall.getX() <= cell.getX() + 1) && walls.stream().anyMatch(wall -> wall.getX() >= cell.getX() - 1)
                && walls.stream().anyMatch(wall -> wall.getZ() <= cell.getZ() + 1) && walls.stream().anyMatch(wall -> wall.getZ() >= cell.getZ() - 1);
        return isWithinReach && walls.stream().anyMatch(wall -> Game.apart(wall, cell) <= 2);
    }

    private boolean isNextToWall(BlockPos cell) {
        return sides(cell).anyMatch(walls::contains);
    }

    // Putting it together

    /** Null if there is no way to have this many floors with the stairs starting like this. */
    @Nullable HouseDesign build(int floors, Flight flight) {
        Tall before = new Tall(base, List.of(), 0);
        for (int storey = 2; ; storey++) {
            Route route = storey == 2 ? firstRoute(flight) : nextRoute(before.routes);
            if (route == null) {
                return null;
            }
            Tall tall = addStorey(before, storey, route);
            if (storey == floors) {
                return tall.people == 0 ? null : finish(before, tall, floors, flight);
            }
            before = tall;
        }
    }

    private Tall addStorey(Tall below, int storey, Route route) {
        int floor = floorOf(storey);
        int bottom = cut + HEIGHT * (storey - 2);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        below.blocks.forEach((pos, state) -> blocks.put(pos.getY() >= bottom && roof.contains(pos.atY(0)) ? pos.above(HEIGHT) : pos, state));
        for (int y = bottom; y < bottom + HEIGHT; y++) {
            for (BlockPos wall : walls) {
                blocks.put(wall.atY(y), y < floor ? solidWall(wall) : y == floor ? edgeOfFloor(wall) : wallUpstairs(wall, y - floor - 1));
            }
            for (BlockPos cell : interior) {
                blocks.put(cell.atY(y), y == floor ? materials.floor.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
            for (Map.Entry<BlockPos, BlockState> column : columns.entrySet()) {
                blocks.put(column.getKey().atY(y), column.getValue());
            }
        }
        List<Route> routes = Stream.concat(below.routes.stream(), Stream.of(route)).toList();
        addStairs(blocks, storey, route);
        for (int i = 1; i <= storey; i++) {
            addLight(blocks, i, i == 1 ? null : routes.get(i - 2));
        }
        return new Tall(blocks, routes, addBed(blocks, storey, routes));
    }

    private BlockState solidWall(BlockPos wall) {
        BlockState state = at(wall, feet);
        return isFull(state) ? state : isFull(at(wall, feet + 1)) ? at(wall, feet + 1) : plainWall;
    }

    /** Posts in the corners go on through, and the floor shows between them. */
    private BlockState edgeOfFloor(BlockPos wall) {
        return at(wall, feet).is(BlockTags.LOGS) && at(wall, feet + 1).is(BlockTags.LOGS) ? at(wall, feet)
                : plainWall.is(BlockTags.SNOW) || plainWall.is(BlockTags.ICE) ? plainWall : materials.floor.defaultBlockState();
    }

    private BlockState wallUpstairs(BlockPos wall, int layer) {
        BlockState state = at(wall, feet + layer);
        if (state.is(BlockTags.DOORS)) {
            return layer == 0 || !(window.getBlock() instanceof IronBarsBlock) ? plainWall : windowAt(wall);
        }
        return isWall(state) ? state : solidWall(wall);
    }

    private BlockState windowAt(BlockPos wall) {
        BlockState state = window;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), walls.contains(wall.relative(side)));
        }
        return state.setValue(CrossCollisionBlock.WATERLOGGED, false);
    }

    private void addStairs(Map<BlockPos, BlockState> blocks, int storey, Route route) {
        int floor = floorOf(storey);
        int last = route.steps.size() - 1;
        int start = floor + 1 - last;
        BlockState slab = materials.slab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        // Whatever hangs on the wall here has to go.
        route.steps.stream().skip(1).forEach(cell -> clearLoose(blocks, cell, storey == 2 ? design.ground : start - 1, floor + SPACE));
        for (BlockPos cell : route.gallery) {
            clearLoose(blocks, cell, start - 1, start + HEADROOM);
            blocks.put(cell.atY(start - 1), slab);
            if (!isNextToWall(cell)) {
                addPost(blocks, cell, start - 2);
            }
        }
        if (storey == 2) {
            blocks.put(route.steps.get(0).atY(design.ground - 1), materials.path.defaultBlockState());
        }
        for (int i = 1; i < last; i++) {
            blocks.put(route.steps.get(i).atY(start + i - 1), materials.stairs.defaultBlockState().setValue(StairBlock.FACING, route.flight.up));
        }
        blocks.put(route.landing().atY(floor), slab);
        addPost(blocks, route.landing(), floor - 1);
        BlockPos door = route.flight.door;
        Block kind = walls.stream().map(wall -> at(wall, feet)).filter(state -> state.is(BlockTags.DOORS)).map(BlockState::getBlock).findFirst().orElse(materials.door);
        BlockState half = kind.defaultBlockState().setValue(DoorBlock.FACING, route.outside.getOpposite());
        blocks.put(door, half.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        blocks.put(door.above(), half.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos overDoor = route.landing().atY(door.getY() + HEADROOM);
        if (isFull(blocks.getOrDefault(door.above(HEADROOM), Blocks.AIR.defaultBlockState())) && blocks.getOrDefault(overDoor, Blocks.AIR.defaultBlockState()).isAir()) {
            blocks.put(overDoor, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, route.outside));
        }
    }

    private static void clearLoose(Map<BlockPos, BlockState> blocks, BlockPos cell, int from, int to) {
        for (int y = from; y <= to; y++) {
            if (blocks.containsKey(cell.atY(y)) && isLoose(blocks.get(cell.atY(y)))) {
                blocks.put(cell.atY(y), Blocks.AIR.defaultBlockState());
            }
        }
    }

    /** Down to the ground, unless that would be in front of a door or something else is there. */
    private void addPost(Map<BlockPos, BlockState> blocks, BlockPos cell, int top) {
        if (doorsteps.containsKey(cell) || !isFreeFrom(cell, design.ground)) {
            return;
        }
        for (int y = design.ground; y <= top; y++) {
            if (!isLoose(blocks.getOrDefault(cell.atY(y), Blocks.AIR.defaultBlockState()))) {
                return;
            }
        }
        for (int y = design.ground; y <= top; y++) {
            blocks.put(cell.atY(y), materials.post.defaultBlockState());
        }
    }

    /** Monsters appear in the dark, and the lamps downstairs may just have gone up with the roof. */
    private void addLight(Map<BlockPos, BlockState> blocks, int storey, @Nullable Route route) {
        int bottom = storey == 1 ? feet : floorOf(storey) + 1;
        int top = blocks.keySet().stream().mapToInt(BlockPos::getY).max().orElse(bottom);
        for (BlockPos cell : interior) {
            for (int y = bottom; y <= top; y++) {
                BlockState state = blocks.getOrDefault(cell.atY(y), Blocks.AIR.defaultBlockState());
                if (state.getLightEmission() > 0) {
                    return;
                }
                if (isFull(state)) {
                    break;
                }
            }
        }
        List<BlockPos> doors = route == null ? walls.stream().filter(wall -> at(wall, feet).is(BlockTags.DOORS)).toList() : List.of(route.flight.door.atY(0));
        for (int y : new int[] { bottom + 2, bottom + 1 }) {
            int height = y;
            Map<BlockPos, Direction> spots = new HashMap<>();
            for (BlockPos cell : interior) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos wall = cell.relative(side);
                    if (walls.contains(wall) && !doors.contains(wall) && blocks.getOrDefault(cell.atY(y), Blocks.AIR.defaultBlockState()).isAir()
                            && blocks.containsKey(wall.atY(y)) && isFull(blocks.get(wall.atY(y)))) {
                        spots.putIfAbsent(cell.atY(y), side.getOpposite());
                    }
                }
            }
            BlockPos best = spots.keySet().stream().max(Comparator.<BlockPos>comparingDouble(spot -> doors.stream().mapToDouble(door -> door.atY(height).distSqr(spot)).min().orElse(0))
                    .thenComparing(Comparator.naturalOrder())).orElse(null);
            if (best != null) {
                blocks.put(best, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, spots.get(best)));
                return;
            }
        }
    }

    /** Puts the first bed where it leaves the most room for others. Returns how many people can live here in the end. */
    private int addBed(Map<BlockPos, BlockState> blocks, int storey, List<Route> routes) {
        int y = floorOf(storey) + 1;
        BlockPos inFrontOfDoor = routes.get(routes.size() - 1).flight.door.relative(routes.get(routes.size() - 1).outside.getOpposite());
        record Spot(BlockPos foot, Direction facing, long wallsBeside) {
            BlockPos head() {
                return foot.relative(facing);
            }
        }
        List<Spot> spots = new ArrayList<>();
        for (BlockPos cell : interior) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockPos head = cell.relative(facing);
                boolean isReachable = Stream.of(head.relative(facing), head.relative(facing.getClockWise()), head.relative(facing.getCounterClockWise()),
                        cell.relative(facing.getClockWise()), cell.relative(facing.getCounterClockWise())).anyMatch(interior::contains);
                if (interior.contains(head) && isReachable && !cell.atY(y).equals(inFrontOfDoor) && !head.atY(y).equals(inFrontOfDoor)) {
                    spots.add(new Spot(cell.atY(y), facing, Stream.concat(sides(cell), sides(head)).filter(walls::contains).count()));
                }
            }
        }
        spots.sort(Comparator.<Spot>comparingLong(spot -> -spot.wallsBeside).thenComparing(Spot::foot).thenComparing(Spot::facing));
        HouseDesign.Plan plan = new HouseDesign.Plan(blocks, design.size, design.ground, doorways(routes));
        Spot best = null;
        int most = 0;
        for (Spot spot : spots.subList(0, Math.min(BED_SPOTS_TO_COMPARE, spots.size()))) {
            place(blocks, spot.foot, spot.facing);
            int people = Collections.max(HouseScanner.homesIn(plan, List.of(spot.head())));
            blocks.put(spot.foot, Blocks.AIR.defaultBlockState());
            blocks.put(spot.head(), Blocks.AIR.defaultBlockState());
            if (people > most) {
                best = spot;
                most = people;
            }
            if (most == Furnisher.MAX_BEDS) {
                break;
            }
        }
        if (best != null) {
            place(blocks, best.foot, best.facing);
        }
        return most;
    }

    private void place(Map<BlockPos, BlockState> blocks, BlockPos foot, Direction facing) {
        BlockState state = bed.defaultBlockState().setValue(BedBlock.FACING, facing);
        blocks.put(foot, state.setValue(BedBlock.PART, BedPart.FOOT));
        blocks.put(foot.relative(facing), state.setValue(BedBlock.PART, BedPart.HEAD));
    }

    private static Set<BlockPos> doorways(List<Route> routes) {
        return routes.stream().flatMap(route -> Stream.of(route.flight.door, route.flight.door.above())).collect(Collectors.toSet());
    }

    /** Works out what to do to get from one design to the other. */
    private HouseDesign finish(Tall before, Tall after, int floors, Flight flight) {
        int floor = floorOf(floors);
        Set<BlockPos> newFloor = Stream.of(walls, interior).flatMap(Set::stream).map(cell -> cell.atY(floor)).collect(Collectors.toSet());
        Set<BlockPos> roomToClear = interior.stream().flatMap(cell -> Stream.of(cell.atY(floor + 1), cell.atY(floor + 2), cell.atY(floor + 3))).collect(Collectors.toSet());
        return HouseDesign.taller(design, floors, flight, floor, after.routes.get(0).steps.get(0).atY(design.ground), doorways(after.routes),
                before.blocks, after.blocks, newFloor, roomToClear, after.people);
    }
}
