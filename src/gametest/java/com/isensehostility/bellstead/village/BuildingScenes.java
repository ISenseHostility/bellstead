package com.isensehostility.bellstead.village;

import static com.isensehostility.bellstead.village.MarketScenes.householdOf;
import static com.isensehostility.bellstead.village.MarketScenes.person;
import static com.isensehostility.bellstead.village.VillageScenes.check;
import static com.isensehostility.bellstead.village.VillageScenes.prepare;
import static com.isensehostility.bellstead.village.VillageScenes.resident;
import static com.isensehostility.bellstead.village.VillageScenes.village;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.scene.Protection;
import com.isensehostility.bellstead.scene.Scenes;
import com.isensehostility.bellstead.scene.Stage;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** New houses: which designs there are, where they go, and people building them. */
final class BuildingScenes {
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "snowy", "taiga");

    private static final BlockPos BELL = new BlockPos(20, -1, 20);
    private static final int GROUND = -2;
    private static final int WORK_TIME = 2100;

    private BuildingScenes() {
    }

    /** Puts up every design at once, and looks whether people can get in and use all the beds. */
    static void allDesignsAreLivable(Stage helper) {
        prepare(helper);
        ServerLevel level = helper.getLevel();
        Villager walker = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
        List<String> problems = new ArrayList<>();
        helper.runAfterDelay(20, () -> {
            for (String style : STYLES) {
                Map<Integer, List<String>> bySize = new TreeMap<>();
                for (Identifier id : HouseDesign.idsOf(level, style)) {
                    for (Rotation rotation : Rotation.values()) {
                        HouseDesign design = HouseDesign.get(level, id, rotation);
                        if (design == null) {
                            continue;
                        }
                        String name = id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
                        if (rotation == Rotation.NONE) {
                            bySize.computeIfAbsent(design.beds, b -> new ArrayList<>()).add(name + " " + design.size.toShortString() + " g" + design.ground + " s" + design.steps.size());
                        }
                        String problem = tryOut(helper, walker, design);
                        if (problem != null) {
                            problems.add(name + " " + rotation + ": " + problem);
                        }
                    }
                }
                LogUtils.getLogger().info("Designs for {}: {}", style, bySize);
                check(helper, bySize.keySet().stream().anyMatch(beds -> beds >= 3), "no family homes for " + style);
            }
            check(helper, problems.isEmpty(), problems.size() + " problems: " + problems);
            helper.succeed();
        });
    }

    /** With two and three floors, and all the ways the stairs can go: everyone still gets to their bed, and each floor is a home of its own. */
    static void tallerDesignsAreLivable(Stage helper, Rotation rotation) {
        prepare(helper);
        ServerLevel level = helper.getLevel();
        Villager walker = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
        List<String> problems = new ArrayList<>();
        helper.runAfterDelay(20, () -> {
            for (String style : STYLES) {
                for (Identifier id : HouseDesign.idsOf(level, style)) {
                    HouseDesign original = HouseDesign.get(level, id, rotation);
                    String problem = original == null ? null : tryOut(helper, walker, original);
                    if (problem != null) {
                        problems.add(id.getPath() + " " + rotation + ": " + problem);
                    }
                }
                Map<String, String> possible = new TreeMap<>();
                for (Identifier id : HouseDesign.idsOf(level, style)) {
                    HouseDesign original = HouseDesign.get(level, id, rotation);
                    if (original == null) {
                        continue;
                    }
                    String name = id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
                    List<Storeys.Flight> flights = original.storeys() == null ? List.of() : original.storeys().flights();
                    StringBuilder summary = new StringBuilder();
                    for (int floors = 2; floors <= Storeys.MOST_FLOORS; floors++) {
                        List<Integer> people = new ArrayList<>();
                        for (Storeys.Flight flight : flights) {
                            HouseDesign design = HouseDesign.get(level, id, rotation, floors, flight);
                            if (design == null) {
                                continue;
                            }
                            people.add(design.beds);
                            String problem = tryOut(helper, walker, design);
                            if (problem != null) {
                                problems.add(name + " " + rotation + " with " + floors + " floors, " + flight + ": " + problem);
                            }
                        }
                        summary.append(floors).append(" floors ").append(people).append(' ');
                    }
                    possible.put(name, summary.toString());
                }
                LogUtils.getLogger().info("Taller designs for {}: {}", style, possible);
                check(helper, possible.values().stream().filter(s -> s.contains(" floors [2") || s.contains(" floors [3") || s.contains(" floors [4")).count() >= 2, "hardly any for " + style);
            }
            check(helper, problems.isEmpty(), problems.size() + " problems: " + problems);
            helper.succeed();
        });
    }

    private static String tryOut(Stage helper, Villager walker, HouseDesign design) {
        ServerLevel level = helper.getLevel();
        BlockPos corner = helper.absolutePos(new BlockPos(12, 1, 12)).below(design.ground);
        Map<BlockPos, BlockState> before = new TreeMap<>();
        Set<BlockPos> heads = new HashSet<>();
        design.blocks().forEach((relative, state) -> {
            BlockPos pos = corner.offset(relative);
            if (pos.getY() < Game.bottom(level)) {
                return;
            }
            before.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD) {
                heads.add(pos);
            }
        });
        String problem = null;
        BlockPos oldFront = HouseDesign.get(level, design.id, design.rotation).front.offset(design.shift);
        for (BlockPos head : heads) {
            boolean isUpstairs = design.doorways.stream().anyMatch(door -> corner.getY() + door.getY() <= head.getY());
            BlockPos front = corner.offset(isUpstairs ? design.front : oldFront);
            walker.getNavigation().stop();
            walker.teleportTo(front.getX() + 0.5, front.getY(), front.getZ() + 0.5);
            walker.setOnGround(true);
            Path path = walker.getNavigation().createPath(head, 1);
            // Villagers get into bed from up to 2 blocks away. The path itself always stops short of a solid block.
            if (path == null || path.getEndNode() == null || !path.getEndNode().asBlockPos().closerThan(head, 2)) {
                problem = "cannot reach the bed at " + head.subtract(corner).toShortString() + " from " + front.subtract(corner).toShortString()
                        + (path == null ? " no path" : " ends at " + (path.getEndNode() == null ? "-" : path.getEndNode().asBlockPos().subtract(corner).toShortString()));
            }
            // Out of bed on either side, and then out of the house.
            Direction side = level.getBlockState(head).getValue(BedBlock.FACING).getClockWise();
            for (Direction looking : List.of(side, side.getOpposite())) {
                walker.setYRot(looking.toYRot());
                walker.startSleeping(head);
                walker.stopSleeping();
                walker.setOnGround(true);
                Path out = walker.getNavigation().createPath(front, 1);
                if (out == null || !out.canReach()) {
                    problem = "cannot leave from " + walker.blockPosition().subtract(corner).toShortString() + " after a night in the bed at " + head.subtract(corner).toShortString();
                }
            }
        }
        Surroundings surroundings = new Surroundings.InWorld(level, design.doorways.stream().map(corner::offset).collect(Collectors.toSet()));
        List<Integer> homes = HouseScanner.homesIn(surroundings, heads);
        Set<BlockPos> newBeds = heads.stream().filter(head -> head.getY() >= corner.getY() + design.newFrom).collect(Collectors.toSet());
        int real = Collections.max(HouseScanner.homesIn(surroundings, newBeds));
        if (real != design.beds || homes.size() < design.floors) {
            problem = (problem == null ? "" : problem + ", ") + "planned for " + design.beds + " but holds " + real + " in " + homes;
        }
        before.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        return problem;
    }

    /** Keeps the whole village loaded, as it is when players are around, and keeps people at work. */
    private static void keepGoing(Stage helper, Runnable everyTick) {
        keepGoing(helper, new boolean[1], everyTick);
    }

    private static void keepGoing(Stage helper, boolean[] isNight, Runnable everyTick) {
        ServerLevel level = helper.getLevel();
        ChunkPos center = Game.chunkAt(helper.absolutePos(BELL));
        ChunkPos.rangeClosed(center, 7).forEach(chunk -> Scenes.force(level, chunk, true));
        helper.setTime(WORK_TIME);
        helper.onEachTick(() -> {
            if (!isNight[0] && Market.timeOfDay(level) > WORK_TIME + 3000) {
                helper.setTime(WORK_TIME);
            }
            everyTick.run();
        });
    }

    private static void oldVillage(Stage helper) {
        ServerLevel level = helper.getLevel();
        // Open up the stage, so that everything is level as far as the village reaches, and lay out a street.
        BlockPos.betweenClosedStream(-3, GROUND, -3, 43, 60, 43).filter(pos -> pos.getX() < 0 || pos.getZ() < 0 || pos.getX() >= 40 || pos.getZ() >= 40)
                .filter(pos -> helper.getBlockState(pos).is(Blocks.BARRIER)).forEach(pos -> helper.setBlock(pos, Blocks.AIR));
        for (int x = -2; x < 42; x++) {
            for (int z = -2; z < 42; z++) {
                helper.setBlock(x, 0, z, Blocks.AIR);
                helper.setBlock(x, -1, z, Blocks.AIR);
            }
        }
        for (int x = -20; x < 60; x++) {
            for (int z = -20; z < 60; z++) {
                helper.setBlock(x, GROUND, z, z == BELL.getZ() && x > BELL.getX() + 1 ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK);
            }
        }
        VillagesData.getOrCreate(level).found(helper.absolutePos(BELL), level.getGameTime() - 100000, level.getRandom());
        helper.setBlock(BELL, Blocks.BELL);
    }

    /** Makes the village look for a place to build right away, and not go by what it saw before. */
    private static void lookAgain(Stage helper) {
        village(helper).plotSearch = null;
        village(helper).nextPlotSearch = 0;
    }

    private static Building site(Stage helper) {
        check(helper, !village(helper).buildings.isEmpty(), "nobody has started building, search " + village(helper).plotSearch + ", next " + (village(helper).nextPlotSearch - helper.getLevel().getGameTime())
                + ", needs " + HousingNeeds.of(village(helper), helper.getLevel().getGameTime()) + ", full " + village(helper).isFull());
        return village(helper).buildings.get(0);
    }

    /** Everything within the village, to compare with later. */
    private static Map<BlockPos, BlockState> snapshot(Stage helper) {
        ServerLevel level = helper.getLevel();
        BlockPos bell = helper.absolutePos(BELL);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(bell.offset(-96, -4, -96), bell.offset(96, 12, 96))) {
            blocks.put(pos.immutable(), level.getBlockState(pos));
        }
        return blocks;
    }

    /** A couple without a house build one, move in, and leave everything alone that is not theirs. */
    static void homelessBuildAHouse(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        Villager a = person(helper, 14, 14, Jobs.MASON);
        Villager b = person(helper, 16, 14, Jobs.LIBRARIAN);
        Map<BlockPos, BlockState> before = new HashMap<>();
        BlockPos[] keepsake = new BlockPos[1];
        boolean[] seen = new boolean[2];
        keepGoing(helper, () -> {
            VillagesData data = VillagesData.get(helper.getLevel());
            if (data != null && data.find(a.getUUID()) != null) {
                seen[0] |= resident(helper, a).task() == Resident.Task.BUILDING && !a.getMainHandItem().isEmpty();
                seen[1] |= resident(helper, b).task() == Resident.Task.BUILDING && !b.getMainHandItem().isEmpty();
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    resident(helper, a);
                    resident(helper, b);
                })
                .thenExecute(() -> {
                    village(helper).marry(resident(helper, a), resident(helper, b));
                    before.putAll(snapshot(helper));
                })
                .thenWaitUntil(() -> {
                    Building site = site(helper);
                    if (keepsake[0] == null) {
                        // A player puts something down where a wall is going to be.
                        HouseDesign design = HouseDesign.get(helper.getLevel(), site.design, site.rotation);
                        HouseDesign.Step last = design.steps.stream().filter(step -> step.state() != null && step.state().isCollisionShapeFullBlock(helper.getLevel(), BlockPos.ZERO)
                                && step.pos().getY() > design.ground).reduce((x, y) -> y).orElseThrow();
                        keepsake[0] = site.corner.offset(last.pos());
                        helper.getLevel().setBlockAndUpdate(keepsake[0], Blocks.GOLD_BLOCK.defaultBlockState());
                    }
                    check(helper, site.progress() >= 30, "not much built yet: " + site.progress());
                })
                .thenExecute(() -> {
                    Building site = site(helper);
                    check(helper, HouseDesign.get(helper.getLevel(), site.design, site.rotation).beds >= 3,
                            "no room for a child in " + site.design + " for " + site.meantFor);
                    check(helper, Vec3.atLowerCornerOf(village(helper).center).distanceTo(Vec3.atLowerCornerOf(site.box().getCenter())) > 18, "right in the middle of the village");
                    check(helper, householdOf(helper, a).house() == Resident.NONE, "moved into half a house");
                })
                .thenWaitUntil(() -> check(helper, site(helper).finished, "not finished: " + site(helper).stepsDone + " of " + site(helper).steps))
                .thenWaitUntil(() -> {
                    check(helper, householdOf(helper, a).house() != Resident.NONE, "did not move in");
                    House home = village(helper).house(householdOf(helper, a).house());
                    check(helper, site(helper).contains(home.position()), "moved in elsewhere");
                    check(helper, home.ownedByVillage, "may not furnish their own house");
                    check(helper, resident(helper, a).bed() != null && resident(helper, b).bed() != null, "a bed is missing");
                    check(helper, home.chest() != null, "no chest yet");
                })
                .thenExecute(() -> {
                    Building site = site(helper);
                    check(helper, seen[0] && seen[1], "they did not both work on it");
                    check(helper, site.meantFor.isEmpty(), "still waiting for them to move in");
                    check(helper, !site.path.isEmpty(), "no path to the street");
                    site.path.forEach(pos -> check(helper, helper.getLevel().getBlockState(pos).is(Blocks.DIRT_PATH), "path not finished"));
                    check(helper, helper.getLevel().getBlockState(keepsake[0]).is(Blocks.GOLD_BLOCK), "a player's block was replaced");
                    snapshot(helper).forEach((pos, state) -> {
                        BlockState old = before.get(pos);
                        boolean grassOnly = Stage.isGrassOrDirt(state) && Stage.isGrassOrDirt(old);
                        if (state != old && !grassOnly) {
                            check(helper, NaturalBlocks.isNatural(old), "replaced " + old + " at " + pos.toShortString());
                            boolean belongs = site.contains(pos) || site.path.contains(pos) || site.path.contains(pos.below())
                                    || site.contains(pos.atY(site.corner.getY())) && pos.getY() < site.corner.getY();
                            check(helper, belongs, "changed " + old + " to " + state + " outside the plot at " + pos.toShortString());
                        }
                    });
                }).thenSucceed();
    }

    /** Where players have built or dug nothing is built, and if that leaves no place then people do without. */
    static void nothingIsBuiltOnPlayerLand(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        ServerLevel level = helper.getLevel();
        person(helper, 14, 14, Jobs.MASON);
        BoundingBox lawn = leaveOnly(helper, 26, -60, 27);
        keepGoing(helper, () -> {
        });
        helper.startSequence()
                .thenWaitUntil(() -> site(helper))
                .thenExecute(() -> {
                    BoundingBox box = site(helper).box();
                    check(helper, box.minX() >= lawn.minX() + 4 && box.maxX() <= lawn.maxX() - 4 && box.minZ() >= lawn.minZ() + 4 && box.maxZ() <= lawn.maxZ() - 4,
                            "built on or right next to a player's land: " + box);
                    check(helper, !village(helper).isFull(), "full even though there was room");
                    village(helper).buildings.clear();
                    BlockPos.betweenClosed(lawn.minX(), 0, lawn.minZ(), lawn.maxX(), 0, lawn.maxZ()).forEach(pos -> {
                        if (pos.getX() % 5 == 0 && pos.getZ() % 5 == 0) {
                            VillageManager.onGroundChangedByPlayer(level, pos);
                        }
                    });
                })
                .thenWaitUntil(() -> check(helper, village(helper).isFull(), "has not noticed that there is no room"))
                .thenExecute(() -> check(helper, village(helper).buildings.isEmpty(), "building anyway")).thenSucceed();
    }

    /** Puts up a house that the villagers built earlier, and makes the rest of the village a player's. So there is no room for another one. */
    private static Building onlyHouse(Stage helper, String name, Rotation rotation) {
        ServerLevel level = helper.getLevel();
        HouseDesign design = HouseDesign.get(level, Game.vanilla("village/plains/houses/" + name), rotation);
        BoundingBox field = leaveOnly(helper, 22, 2, Math.max(design.size.getX(), design.size.getZ()) + 4);
        BlockPos corner = new BlockPos(field.minX() + 2, field.minY() - design.ground, field.minZ() + 2);
        design.blocks().forEach((pos, state) -> level.setBlock(corner.offset(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        Village village = village(helper);
        Building building = new Building(village.newId(), design.id, rotation, corner, design.size, corner.offset(design.front), List.of(), List.of(),
                design.steps.size(), design.stepsToClear, design.steps.size(), level.getGameTime(), true, Optional.empty());
        village.buildings.add(building);
        village.lastSeenBeds = Set.of();
        village.lastScan = 0;
        return building;
    }

    /** Between the walls of some houses and the posts outside is a nook without a way out, right behind a corner with a bed. */
    static void nobodyGetsUpBehindAWall(Stage helper) {
        prepare(helper);
        ServerLevel level = helper.getLevel();
        HouseDesign design = HouseDesign.get(level, Game.vanilla("village/savanna/houses/savanna_small_house_5"), Rotation.NONE);
        BlockPos corner = helper.absolutePos(new BlockPos(12, 1, 12)).below(design.ground);
        design.blocks().forEach((pos, state) -> level.setBlock(corner.offset(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        // In each corner of the room, as when a couple puts a second bed there.
        List<String> trapped = new ArrayList<>();
        Villager sleeper = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
        BlockPos middle = corner.offset(3, 1, 3);
        Set<BlockPos> room = Set.of(middle, middle.north(), middle.south(), middle.east(), middle.west(), middle.north().east(), middle.north().west(), middle.south().east(),
                middle.south().west());
        helper.runAfterDelay(20, () -> {
            room.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
            boolean gameWouldGetItWrong = false;
            for (BlockPos foot : room) {
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    BlockPos head = foot.relative(facing);
                    if (!room.contains(head)) {
                        continue;
                    }
                    //? if >=26.2 {
                    Block orangeBed = Blocks.BED.orange();
                    //?} else {
                    /*Block orangeBed = Blocks.ORANGE_BED;
                    *///?}
                    BlockState bed = orangeBed.defaultBlockState().setValue(BedBlock.FACING, facing);
                    level.setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    for (Direction looking : Direction.Plane.HORIZONTAL) {
                        gameWouldGetItWrong |= BedBlock.findStandUpPosition(EntityTypes.VILLAGER, level, head, facing, looking.toYRot())
                                .filter(spot -> !room.contains(BlockPos.containing(spot))).isPresent();
                        sleeper.startSleeping(head);
                        sleeper.setYRot(looking.toYRot());
                        sleeper.stopSleeping();
                        if (!room.contains(sleeper.blockPosition())) {
                            trapped.add(sleeper.blockPosition().subtract(corner).toShortString() + " from " + head.subtract(corner).toShortString() + " " + facing);
                        }
                    }
                    level.setBlock(head, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    level.setBlock(foot, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            check(helper, gameWouldGetItWrong, "this house has no such nook any more, so this tests nothing");
            check(helper, trapped.isEmpty(), "got up outside: " + trapped);
            helper.succeed();
        });
    }

    /** In a full village a couple gets a home on top of someone else's, who hardly notices. And then another couple on top of that. */
    static void fullVillagesBuildUpwards(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        ServerLevel level = helper.getLevel();
        Villager a = person(helper, 14, 14, Jobs.MASON);
        Villager b = person(helper, 16, 14, Jobs.LIBRARIAN);
        List<Villager> upstairs = new ArrayList<>();
        Building[] below = new Building[1];
        BlockPos[] bed = new BlockPos[1];
        int[] house = new int[1];
        boolean[] isNight = new boolean[1];
        Map<BlockPos, BlockState> before = new HashMap<>();
        String[] trouble = new String[1];
        keepGoing(helper, isNight, () -> {
            if (bed[0] != null && trouble[0] == null) {
                House home = village(helper).house(householdOf(helper, a).house());
                trouble[0] = home == null || home.id != house[0] ? "those who live there lost their home" : !home.sheltered() ? "those who live there have no roof over their heads"
                        : !bed[0].equals(resident(helper, a).bed()) ? "someone lost their bed" : !home.ownedByVillage ? "they may not furnish it any more" : null;
            }
        });
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> {
                    resident(helper, a);
                    resident(helper, b);
                })
                .thenExecute(() -> {
                    village(helper).marry(resident(helper, a), resident(helper, b));
                    below[0] = onlyHouse(helper, "plains_small_house_1", Rotation.CLOCKWISE_90);
                })
                .thenWaitUntil(() -> {
                    House home = village(helper).house(householdOf(helper, a).house());
                    check(helper, home != null && home.ownedByVillage && home.chest() != null && home.beds().size() == 2, "not settled in yet");
                    check(helper, resident(helper, a).bed() != null && resident(helper, b).bed() != null, "a bed is missing");
                    bed[0] = resident(helper, a).bed();
                    house[0] = home.id;
                });
        for (int i = 0; i < 2; i++) {
            int storey = i + 2;
            sequence.thenExecute(() -> {
                        upstairs.clear();
                        upstairs.add(person(helper, 14, 24, Jobs.NONE));
                        upstairs.add(person(helper, 16, 24, Jobs.CLERIC));
                    })
                    .thenWaitUntil(() -> upstairs.forEach(villager -> resident(helper, villager)))
                    .thenExecute(() -> {
                        village(helper).marry(resident(helper, upstairs.get(0)), resident(helper, upstairs.get(1)));
                        lookAgain(helper);
                        before.putAll(snapshot(helper));
                    })
                    .thenWaitUntil(() -> check(helper, village(helper).buildings.get(village(helper).buildings.size() - 1).floors() == storey, "nobody has started on floor " + storey + ", full: " + village(helper).isFull()))
                    .thenWaitUntil(() -> check(helper, village(helper).buildings.get(village(helper).buildings.size() - 1).progress() >= 40, "not half built yet"))
                    .thenExecute(() -> {
                        // What happens when the game is closed and opened again.
                        Building site = village(helper).buildings.remove(village(helper).buildings.size() - 1);
                        village(helper).buildings.add(Game.orThrow(Building.CODEC.parse(JsonOps.INSTANCE, Game.orThrow(Building.CODEC.encodeStart(JsonOps.INSTANCE, site)))));
                        HouseDesign.forgetAll();
                    })
                    .thenWaitUntil(() -> {
                        check(helper, trouble[0] == null, "" + trouble[0]);
                        Building site = village(helper).buildings.get(village(helper).buildings.size() - 1);
                        check(helper, site.finished, "floor " + storey + " is not finished: " + site.stepsDone + " of " + site.steps);
                    })
                    .thenWaitUntil(() -> {
                        Building site = village(helper).buildings.get(village(helper).buildings.size() - 1);
                        for (Villager villager : upstairs) {
                            Resident resident = resident(helper, villager);
                            House home = village(helper).house(householdOf(helper, villager).house());
                            check(helper, home != null && site.isInNewHome(home.position()), "did not move in on floor " + storey);
                            check(helper, resident.bed() != null && home.beds().contains(resident.bed()), "no bed on floor " + storey);
                        }
                    })
                    .thenExecute(() -> {
                        Building site = village(helper).buildings.get(village(helper).buildings.size() - 1);
                        check(helper, trouble[0] == null, "" + trouble[0]);
                        check(helper, village(helper).buildings.size() == 1, "counts as several buildings");
                        HouseDesign design = HouseDesign.get(level, site.design, site.rotation, storey, site.flight());
                        design.blocks().forEach((pos, state) -> check(helper, Storeys.isLoose(state) || state.is(BlockTags.BEDS) || UpwardSearch.isSame(state, level.getBlockState(site.corner.offset(pos))),
                                "forgot " + state + " at " + pos.toShortString() + ", there is " + level.getBlockState(site.corner.offset(pos))));
                        snapshot(helper).forEach((pos, state) -> {
                            BlockState old = before.get(pos);
                            boolean isGround = NaturalBlocks.isGround(state) && NaturalBlocks.isGround(old);
                            check(helper, state == old || isGround || site.contains(pos) || state.is(Blocks.DIRT_PATH), "changed " + old + " to " + state + " elsewhere at " + pos.toShortString());
                            boolean isOldHome = pos.getY() < site.corner.getY() + site.upstairs.from() && below[0].contains(pos) && old.isCollisionShapeFullBlock(level, pos);
                            check(helper, !isOldHome || state == old || isGround, "changed the home below: " + old + " to " + state);
                        });
                        isNight[0] = true;
                        helper.setTime(13000);
                    })
                    .thenWaitUntil(() -> Stream.concat(Stream.of(a, b), upstairs.stream()).forEach(villager ->
                            check(helper, villager.isSleeping() && villager.getSleepingPos().get().equals(resident(helper, villager).bed()), "someone is not in bed: "
                                    + villager.blockPosition().subtract(resident(helper, villager).bed()).toShortString() + " from " + resident(helper, villager).bed().subtract(below[0].corner).toShortString() + VillageScenes.whatKeeps(helper, villager))))
                    .thenExecute(() -> {
                        isNight[0] = false;
                        helper.setTime(WORK_TIME);
                    })
                    .thenWaitUntil(() -> check(helper, upstairs.stream().noneMatch(Villager::isSleeping) && upstairs.stream().allMatch(villager -> villager.blockPosition().getY() <= village(helper).center.getY() + 1),
                            "nobody comes down any more"));
        }
        sequence.thenExecute(() -> check(helper, village(helper).houses.size() == 3, "not three homes but " + village(helper).houses.size())).thenSucceed();
    }

    /** Whoever has changed something about a house, or left something in it, can count on it staying as it is. */
    static void changedHousesStayAsTheyAre(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        ServerLevel level = helper.getLevel();
        person(helper, 14, 14, Jobs.MASON);
        Villager owner = person(helper, 16, 14, Jobs.CLERIC);
        Villager partner = person(helper, 18, 14, Jobs.FLETCHER);
        Building[] house = new Building[1];
        BlockPos[] place = new BlockPos[1];
        BlockState[] original = new BlockState[1];
        Entity[] thing = new Entity[1];
        keepGoing(helper, () -> {
        });
        Runnable searchAgain = () -> {
            village(helper).isFull = false;
            lookAgain(helper);
        };
        Runnable isLeftAlone = () -> {
            check(helper, village(helper).isFull(), "has not noticed that there is no room, needs " + HousingNeeds.of(village(helper), level.getGameTime()));
            check(helper, village(helper).buildings.size() == 1, "building on top of a changed house");
        };
        helper.startSequence()
                .thenWaitUntil(() -> {
                    resident(helper, owner);
                    resident(helper, partner);
                })
                .thenExecute(() -> {
                    village(helper).marry(resident(helper, owner), resident(helper, partner));
                    house[0] = onlyHouse(helper, "plains_small_house_7", Rotation.NONE);
                    // A gold block in the wall.
                    HouseDesign design = HouseDesign.get(level, house[0].design, house[0].rotation);
                    BlockPos inWall = design.blocks().entrySet().stream().filter(e -> e.getValue().is(Blocks.COBBLESTONE) && e.getKey().getY() == design.ground + 1).map(Map.Entry::getKey).min(Comparator.naturalOrder()).orElseThrow();
                    place[0] = house[0].corner.offset(inWall);
                    original[0] = level.getBlockState(place[0]);
                    level.setBlockAndUpdate(place[0], Blocks.GOLD_BLOCK.defaultBlockState());
                })
                .thenWaitUntil(() -> check(helper, householdOf(helper, owner).house() != Resident.NONE, "no house yet"))
                .thenExecute(searchAgain).thenIdle(20).thenWaitUntil(isLeftAlone)
                .thenExecute(() -> {
                    level.setBlockAndUpdate(place[0], original[0]);
                    // A furnace inside.
                    place[0] = village(helper).houses.values().iterator().next().position();
                    place[0] = BlockPos.betweenClosedStream(place[0].offset(-3, 0, -3), place[0].offset(3, 0, 3)).map(BlockPos::immutable)
                            .filter(pos -> level.getBlockState(pos).isAir() && !level.canSeeSky(pos) && level.getBlockState(pos.below()).is(Blocks.OAK_PLANKS)
                                    && level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()).findFirst().orElseThrow();
                    level.setBlockAndUpdate(place[0], Blocks.SMOKER.defaultBlockState());
                    searchAgain.run();
                }).thenIdle(20).thenWaitUntil(isLeftAlone)
                .thenExecute(() -> {
                    level.setBlockAndUpdate(place[0], Blocks.AIR.defaultBlockState());
                    // A lantern on top of the roof.
                    BoundingBox box = house[0].box();
                    place[0] = BlockPos.betweenClosedStream(box).map(BlockPos::immutable).filter(pos -> !level.getBlockState(pos).isAir())
                            .max(Comparator.comparingInt(BlockPos::getY)).orElseThrow().above();
                    level.setBlockAndUpdate(place[0], Blocks.LANTERN.defaultBlockState());
                    searchAgain.run();
                }).thenIdle(20).thenWaitUntil(isLeftAlone)
                .thenExecute(() -> {
                    level.setBlockAndUpdate(place[0], Blocks.AIR.defaultBlockState());
                    thing[0] = EntityTypes.ARMOR_STAND.spawn(level, house[0].front, EntitySpawnReason.COMMAND);
                    searchAgain.run();
                }).thenIdle(20).thenWaitUntil(isLeftAlone)
                .thenExecute(() -> {
                    thing[0].discard();
                    VillageManager.onGroundChangedByPlayer(level, house[0].corner.offset(1, 0, 1));
                    searchAgain.run();
                }).thenIdle(20).thenWaitUntil(isLeftAlone)
                .thenExecute(() -> {
                    village(helper).playerGround.clear();
                    leaveOnly(helper, 22, 2, 12);
                    searchAgain.run();
                })
                .thenWaitUntil(() -> check(helper, village(helper).buildings.size() == 2 && village(helper).buildings.get(village(helper).buildings.size() - 1).isExtension(), "still left alone: full " + village(helper).isFull()))
                .thenExecute(() -> {
                    // Someone else could do with a home too, but not in the very same place.
                    person(helper, 14, 24, Jobs.CLERIC);
                    person(helper, 14, 26, Jobs.ARMORER);
                    village(helper).buildings.get(village(helper).buildings.size() - 1).lastWork -= 80000;
                    lookAgain(helper);
                })
                .thenIdle(400)
                .thenExecute(() -> check(helper, village(helper).buildings.size() == 2, "two extensions on the same house")).thenSucceed();
    }

    /** Someone who has given up on getting home looks for a bed themselves. A new home is not theirs to take. */
    static void newHomesAreKeptForTheirBuilders(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        Villager stuck = person(helper, 26, 24, Jobs.NONE);
        Villager builder = person(helper, 6, 6, Jobs.MASON);
        Building[] house = new Building[1];
        keepGoing(helper, () -> {
            if (house[0] != null) {
                // Neither of them can get home for now.
                for (Villager villager : List.of(stuck, builder)) {
                    // The game only looks for beds that are not too far away, so nobody gets to stroll off.
                    BlockPos front = house[0].front;
                    if (!villager.blockPosition().closerThan(front, 20)) {
                        villager.teleportTo(front.getX() + 0.5, front.getY(), front.getZ() + 0.5);
                    }
                    resident(helper, villager).stuckAt = villager.blockPosition();
                }
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    resident(helper, stuck);
                    resident(helper, builder);
                })
                .thenExecute(() -> {
                    house[0] = onlyHouse(helper, "plains_small_house_1", Rotation.NONE);
                    house[0].meantFor.add(resident(helper, builder).id);
                })
                .thenWaitUntil(() -> check(helper, !village(helper).houses.isEmpty(), "no house yet"))
                .thenIdle(400)
                .thenExecute(() -> {
                    check(helper, resident(helper, stuck).bed() == null && !stuck.getBrain().hasMemoryValue(MemoryModuleType.HOME), "took a bed in someone else's new home");
                    house[0].meantFor.clear();
                })
                .thenWaitUntil(() -> check(helper, stuck.getBrain().hasMemoryValue(MemoryModuleType.HOME) || builder.getBrain().hasMemoryValue(MemoryModuleType.HOME), "nobody takes it even though it is free"))
                .thenSucceed();
    }

    /** If another mod does not allow it, then the house stays as it is, and nobody loses their home over it. */
    static void protectedHousesStayAsTheyAre(Stage helper) {
        if (!Protection.EXISTS) {
            helper.succeed();
            return;
        }
        prepare(helper);
        oldVillage(helper);
        person(helper, 14, 14, Jobs.MASON);
        Villager owner = person(helper, 16, 14, Jobs.CLERIC);
        Villager partner = person(helper, 18, 14, Jobs.FLETCHER);
        Protection protection = new Protection(helper);
        Building[] house = new Building[1];
        Map<BlockPos, BlockState> before = new HashMap<>();
        keepGoing(helper, () -> {
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    resident(helper, owner);
                    resident(helper, partner);
                })
                .thenExecute(() -> {
                    village(helper).marry(resident(helper, owner), resident(helper, partner));
                    house[0] = onlyHouse(helper, "plains_small_house_7", Rotation.NONE);
                    protection.start();
                })
                .thenWaitUntil(() -> check(helper, householdOf(helper, owner).house() != Resident.NONE, "no house yet"))
                .thenExecute(() -> lookAgain(helper))
                .thenWaitUntil(() -> check(helper, village(helper).buildings.size() == 2, "has not started, full " + village(helper).isFull()))
                .thenExecute(() -> before.putAll(snapshot(helper)))
                .thenWaitUntil(() -> check(helper, protection.refused > 0, "nobody has tried to build"))
                .thenExecute(() -> {
                    check(helper, village(helper).buildings.equals(List.of(house[0])), "did not give up, or forgot about the house");
                    lookAgain(helper);
                })
                .thenIdle(20)
                .thenWaitUntil(() -> check(helper, village(helper).isFull(), "has not noticed that there is no room"))
                .thenExecute(() -> {
                    protection.stop();
                    check(helper, protection.refused == 1, "tried again and again");
                    check(helper, village(helper).buildings.equals(List.of(house[0])), "building again");
                    check(helper, householdOf(helper, owner).house() != Resident.NONE, "the owners lost their home");
                    BoundingBox box = house[0].box();
                    snapshot(helper).forEach((pos, state) -> check(helper, state == before.get(pos) || !box.isInside(pos) || state.is(BlockTags.BEDS) || state.is(Blocks.CHEST) || state.is(BlockTags.DOORS),
                            "changed " + before.get(pos) + " to " + state));
                }).thenSucceed();
    }

    /** Marks everything as a player's except for one field. */
    private static BoundingBox leaveOnly(Stage helper, int x, int z, int size) {
        BlockPos bell = helper.absolutePos(BELL);
        BoundingBox field = new BoundingBox(bell.getX() + x, bell.getY(), bell.getZ() + z, bell.getX() + x + size - 1, bell.getY(), bell.getZ() + z + size - 1);
        for (BlockPos pos : BlockPos.betweenClosed(bell.offset(-96, 0, -96), bell.offset(96, 0, 96))) {
            if (!field.isInside(pos)) {
                VillageManager.onGroundChangedByPlayer(helper.getLevel(), pos);
            }
        }
        return field;
    }

    /** A meadow with a fence around it belongs to somebody, even if they put it there before the mod kept track of such things. */
    static void fencedLandIsLeftAlone(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        person(helper, 14, 14, Jobs.MASON);
        BoundingBox meadow = leaveOnly(helper, 22, -60, 30);
        List<BlockPos> fence = BlockPos.betweenClosedStream(meadow).filter(pos -> pos.getX() == meadow.minX() || pos.getX() == meadow.maxX()
                || pos.getZ() == meadow.minZ() || pos.getZ() == meadow.maxZ()).map(BlockPos::immutable).toList();
        fence.forEach(pos -> helper.getLevel().setBlock(pos, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS));
        helper.getLevel().setBlock(meadow.getCenter().atY(meadow.minY()).west(meadow.getXSpan() / 2), Blocks.OAK_FENCE_GATE.defaultBlockState(), Block.UPDATE_CLIENTS);
        keepGoing(helper, () -> {
        });
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).isFull(), "has not noticed that there is no room"))
                .thenExecute(() -> {
                    check(helper, village(helper).buildings.isEmpty(), "building in a meadow with a fence");
                    fence.forEach(pos -> helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
                    lookAgain(helper);
                })
                .thenWaitUntil(() -> check(helper, meadow.isInside(site(helper).front.atY(meadow.minY())), "built elsewhere"))
                .thenSucceed();
    }

    /** Another mod can say no, for example because the land has been claimed. Then nothing more is built there. */
    static void protectedLandIsRespected(Stage helper) {
        if (!Protection.EXISTS) {
            helper.succeed();
            return;
        }
        prepare(helper);
        oldVillage(helper);
        person(helper, 14, 14, Jobs.MASON);
        BlockPos[] firstPlot = new BlockPos[1];
        Protection protection = new Protection(helper);
        protection.start();
        Map<BlockPos, BlockState> before = new HashMap<>();
        keepGoing(helper, () -> {
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    firstPlot[0] = site(helper).corner;
                    before.putAll(snapshot(helper));
                })
                .thenWaitUntil(() -> check(helper, protection.refused > 0, "nobody has tried to build"))
                .thenExecute(() -> {
                    protection.stop();
                    check(helper, village(helper).buildings.isEmpty(), "did not give up");
                    check(helper, protection.refused == 1, "tried again and again");
                    snapshot(helper).forEach((pos, state) -> check(helper, before.get(pos) == state || Stage.isGrassOrDirt(before.get(pos)),
                            "changed " + before.get(pos) + " to " + state));
                })
                .thenWaitUntil(() -> check(helper, !site(helper).corner.closerThan(firstPlot[0], 6), "tried again in the same place"))
                .thenSucceed();
    }

    /** A building site that nobody can get to must not keep the village from building elsewhere, and it still gets finished later on. */
    static void unreachableSitesAreGivenUp(Stage helper) {
        prepare(helper);
        oldVillage(helper);
        person(helper, 14, 14, Jobs.MASON);
        List<BlockPos> pen = BlockPos.betweenClosedStream(12, GROUND + 1, 12, 16, GROUND + 3, 16)
                .filter(pos -> pos.getX() == 12 || pos.getX() == 16 || pos.getZ() == 12 || pos.getZ() == 16).map(BlockPos::immutable).toList();
        pen.forEach(pos -> helper.setBlock(pos, Blocks.BARRIER));
        keepGoing(helper, () -> {
        });
        Building[] first = new Building[1];
        long[] started = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> first[0] = site(helper))
                .thenIdle(200)
                .thenExecute(() -> started[0] = first[0].lastWork)
                .thenIdle(2000)
                .thenExecute(() -> {
                    check(helper, first[0].lastWork == started[0], "built from inside a pen");
                    check(helper, village(helper).buildings.size() == 1, "started another one right away");
                    first[0].lastWork -= 72000;
                })
                .thenWaitUntil(() -> check(helper, village(helper).buildings.size() == 2, "still waiting for the first one"))
                .thenExecute(() -> {
                    check(helper, first[0].meantFor.isEmpty() && !village(helper).buildings.get(village(helper).buildings.size() - 1).meantFor.isEmpty(), "still counting on the first one");
                    check(helper, !first[0].box().intersects(village(helper).buildings.get(village(helper).buildings.size() - 1).box()), "in the same place");
                    pen.forEach(pos -> helper.setBlock(pos, Blocks.AIR));
                })
                .thenWaitUntil(() -> check(helper, village(helper).buildings.get(village(helper).buildings.size() - 1).finished, "not finished"))
                .thenWaitUntil(() -> check(helper, first[0].lastWork > started[0] && first[0].stepsDone > 100, "left the first one as it was"))
                .thenSucceed();
    }
}
