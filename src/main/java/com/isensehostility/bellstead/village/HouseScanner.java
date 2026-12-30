package com.isensehostility.bellstead.village;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import com.isensehostility.bellstead.Game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Finds houses by starting at each bed and spreading through the space around it, staying under a roof. Beds reached
 * from one another share a house. Going by the roof rather than by walls means open doorways do not leak outside.
 */
public final class HouseScanner {
    /** Beyond this many blocks of floor space it is a cave or a hall, not a house. */
    private static final int MAX_ROOM = 3000;
    /** Beds further below the surface than this belong to a dungeon. Trial chambers have beds and lie under villages. */
    private static final int MAX_DEPTH = 32;
    /** Beds with no usable room around them are grouped when they are this close together. */
    private static final int LOOSE_BED_GAP = 3;

    private final Surroundings surroundings;

    private HouseScanner(Surroundings surroundings) {
        this.surroundings = surroundings;
    }

    /** All beds of a village in chunks that are loaded right now. Never loads chunks. */
    static Set<BlockPos> loadedBeds(ServerLevel level, VillagesData data, Village village, int radius) {
        Set<BlockPos> beds = new HashSet<>();
        PoiManager pois = level.getPoiManager();
        ChunkPos.rangeClosed(Game.chunkAt(village.center), (radius >> 4) + 1)
                .filter(chunk -> isLoaded(level, chunk.getMinBlockX(), chunk.getMinBlockZ()))
                .flatMap(chunk -> pois.getInChunk(type -> type.is(Game.BED), chunk, PoiManager.Occupancy.ANY))
                .map(PoiRecord::getPos)
                .filter(pos -> data.villageAt(pos, radius) == village)
                .filter(pos -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - pos.getY() <= MAX_DEPTH)
                .forEach(beds::add);
        return beds;
    }

    /** Brings the village's list of houses up to date. Houses in unloaded chunks are left as they were. */
    static void update(ServerLevel level, Village village, Set<BlockPos> loadedBeds) {
        List<House> unloaded = new ArrayList<>();
        Map<Integer, House> previous = village.houses;
        List<House> replaced = new ArrayList<>();
        Set<BlockPos> toScan = new HashSet<>(loadedBeds);
        for (House house : previous.values()) {
            if (house.beds().stream().allMatch(bed -> isLoaded(level, bed.getX(), bed.getZ()))) {
                replaced.add(house);
            } else {
                unloaded.add(house);
                house.beds().forEach(toScan::remove);
            }
        }

        previous.clear();
        unloaded.forEach(house -> previous.put(house.id, house));
        for (Found found : new HouseScanner(Surroundings.of(level, village)).findHouses(toScan)) {
            House old = replaced.stream().filter(house -> !previous.containsKey(house.id))
                    .filter(house -> house.beds().stream().anyMatch(found.beds::contains))
                    .max((a, b) -> Long.compare(overlap(a, found), overlap(b, found))).orElse(null);
            House house = old == null
                    ? new House(village.newId(), found.beds, found.sheltered)
                    : old.withBeds(found.beds, found.sheltered);
            if (found.room != null && isVillageOwned(level, village, found.beds)) {
                house.ownedByVillage = true;
                house.spareRoom = Furnisher.spaceForBeds(level, found.room, found.beds);
            }
            previous.put(house.id, house);
        }
        replaced.stream().filter(house -> !previous.containsKey(house.id)).forEach(house -> Stores.clearOut(level, village, house));
        village.needsPlan = true;
    }

    /** Whether villagers may add furniture: the building came with the village or was built by villagers, and no player has moved in. */
    private static boolean isVillageOwned(ServerLevel level, Village village, List<BlockPos> beds) {
        return beds.stream().allMatch(bed -> !village.playerBeds.contains(bed)
                && (village.isBuiltByVillagers(bed) || Game.originalVillage(level, bed) != null))
                && level.getServer().getPlayerList().getPlayers().stream().map(player -> Game.spawnOf(player, level))
                        .noneMatch(spawn -> spawn != null && beds.stream().anyMatch(bed -> bed.closerThan(spawn, 2)));
    }

    /** Farmland that generated as part of the village, in chunks that are loaded right now. */
    static List<BlockPos> villageFields(ServerLevel level, VillagesData data, Village village, int radius) {
        List<BlockPos> fields = new ArrayList<>();
        ChunkPos.rangeClosed(Game.chunkAt(village.center), (radius >> 4) + 1).forEach(chunkPos -> {
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.getMinBlockX() >> 4, chunkPos.getMinBlockZ() >> 4);
            if (chunk == null) {
                return;
            }
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                LevelChunkSection section = chunk.getSection(i);
                // Looks only at which kinds of block occur here, which rules out nearly every section.
                if (!section.maybeHas(HouseScanner::isFarmland)) {
                    continue;
                }
                BlockPos corner = chunkPos.getBlockAt(0, SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), 0);
                for (int cell = 0; cell < 4096; cell++) {
                    int x = cell & 15;
                    int y = cell >> 8;
                    int z = cell >> 4 & 15;
                    BlockPos pos = corner.offset(x, y, z);
                    if (isFarmland(section.getBlockState(x, y, z)) && data.villageAt(pos, radius) == village
                            && Game.originalVillage(level, pos) != null) {
                        fields.add(pos);
                    }
                }
            }
        });
        return fields;
    }

    public static boolean isFarmland(BlockState state) {
        return state.getBlock() instanceof FarmlandBlock;
    }

    private static long overlap(House house, Found found) {
        return house.beds().stream().filter(found.beds::contains).count();
    }

    /** For a building that is still a plan: how many people each home in it has room for. Usually there is just one. */
    static List<Integer> homesIn(Surroundings plan, Collection<BlockPos> beds) {
        return new HouseScanner(plan).findHouses(beds).stream()
                .map(found -> found.room == null ? found.beds.size() : Furnisher.peopleOnceFurnished(plan, found.room, found.beds)).toList();
    }

    private record Found(List<BlockPos> beds, boolean sheltered, @Nullable LongSet room) {
    }

    private List<Found> findHouses(Collection<BlockPos> beds) {
        List<Found> houses = new ArrayList<>();
        Set<BlockPos> remaining = new HashSet<>(beds);
        Set<BlockPos> outdoors = new HashSet<>();
        Set<BlockPos> inHalls = new HashSet<>();
        for (BlockPos bed : beds) {
            if (!remaining.contains(bed)) {
                continue;
            }
            if (!surroundings.isUnderRoof(bed)) {
                remaining.remove(bed);
                outdoors.add(bed);
                continue;
            }
            LongSet room = room(surroundings, bed);
            if (room == null) {
                remaining.remove(bed);
                inHalls.add(bed);
                continue;
            }
            List<BlockPos> together = remaining.stream().filter(other -> room.contains(other.asLong())).toList();
            together.forEach(remaining::remove);
            houses.add(new Found(together, true, room));
        }
        cluster(outdoors).forEach(group -> houses.add(new Found(group, false, null)));
        cluster(inHalls).forEach(group -> houses.add(new Found(group, true, null)));
        return houses;
    }

    private static List<List<BlockPos>> cluster(Set<BlockPos> beds) {
        List<List<BlockPos>> groups = new ArrayList<>();
        while (!beds.isEmpty()) {
            List<BlockPos> group = new ArrayList<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(beds.iterator().next()));
            beds.remove(queue.peek());
            while (!queue.isEmpty()) {
                BlockPos bed = queue.poll();
                group.add(bed);
                List<BlockPos> near = beds.stream().filter(other -> other.closerThan(bed, LOOSE_BED_GAP + 0.5)).toList();
                near.forEach(beds::remove);
                queue.addAll(near);
            }
            groups.add(group);
        }
        return groups;
    }

    /** Every open space reachable from a bed without leaving the roof or going to the neighbours, or null if there is no end to it. */
    static @Nullable LongSet room(Surroundings surroundings, BlockPos bed) {
        LongSet seen = new LongOpenHashSet();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(bed.asLong());
        queue.add(bed);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (!seen.contains(next.asLong()) && surroundings.isKnown(next) && surroundings.isUnderRoof(next)
                        && !surroundings.isFrontDoor(next) && isOpen(surroundings, next)) {
                    seen.add(next.asLong());
                    queue.add(next);
                    if (seen.size() > MAX_ROOM) {
                        return null;
                    }
                }
            }
        }
        return seen;
    }

    static boolean isOpen(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(BlockTags.BEDS) || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.CLIMBABLE) || state.is(BlockTags.WOOL_CARPETS)
                || state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isLoaded(ServerLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        return chunk != null;
    }
}
