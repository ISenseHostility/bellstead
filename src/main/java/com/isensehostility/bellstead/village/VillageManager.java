package com.isensehostility.bellstead.village;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.jspecify.annotations.Nullable;

/** Connects village data to the running game: notices villagers and houses, and makes villagers use their own beds. */
public final class VillageManager {
    private static final int TICK_INTERVAL = 40;
    /** Time between seeing a village for the first time and settling it, so that more than its edge is loaded. */
    private static final int SETTLING_TICKS = 200;
    private static final int BED_CHECK_INTERVAL = 200;
    static final int FULL_SCAN_INTERVAL = 1200;
    private static final int PLAN_INTERVAL = 1200;
    private static final int BELL_SEARCH_RANGE = 64;
    /** How far past the village edge, and for how long, a villager must be to count as having moved away. */
    private static final int AWAY_MARGIN = 32;
    private static final int AWAY_TICKS = 1200;
    private static final int FAILED_NIGHTS_BEFORE_GIVING_UP = 3;
    private static final int UNSTUCK_DISTANCE = 16;
    private static final long AVOID_HOUSE_TICKS = 2 * 24000L;
    /** Partners further apart than this do not go looking for each other to have a child. */
    private static final double PARTNER_RANGE = 16;
    private static final long TIME_BETWEEN_NEW_BEDS = 24000L;
    private static final long TIME_BETWEEN_NEW_CHESTS = 24000L;

    /** When each villager currently outside their village was first seen there. */
    private static final Map<UUID, Long> AWAY_SINCE = new HashMap<>();
    /** The bed each villager was last sent to, to tell "gave up walking there" apart from "never had one". */
    private static final Map<UUID, BlockPos> LAST_GIVEN = new HashMap<>();

    private VillageManager() {
    }

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % TICK_INTERVAL != 0) {
            VillagesData found = VillagesData.get(level);
            if (found != null) {
                found.villages().forEach(village -> Construction.search(level, found, village, now));
            }
            return;
        }
        for (Villager villager : level.getEntities(EntityTypeTest.forClass(Villager.class), v -> v.isAlive() && !v.isNoAi())) {
            VillagesData data = VillagesData.get(level);
            VillagesData.Entry entry = data == null ? null : data.find(villager.getUUID());
            if (entry == null) {
                enroll(level, villager, now);
            } else {
                observe(level, data, entry, villager, now);
            }
        }
        VillagesData data = VillagesData.get(level);
        if (data == null) {
            return;
        }
        for (Village village : List.copyOf(data.villages())) {
            if (level.getChunkSource().getChunkNow(village.center.getX() >> 4, village.center.getZ() >> 4) != null) {
                tickVillage(level, data, village, now);
            }
        }
        for (Village village : data.villages()) {
            for (Resident resident : village.residents.values()) {
                if (resident.status == Resident.Status.ALIVE && isSettled(village, now)
                        && level.getEntity(resident.entityId) instanceof Villager villager && villager.isAlive()) {
                    syncBed(level, village, resident, villager, now);
                    syncName(village, resident, villager);
                }
            }
        }
    }

    public static void reset() {
        HouseDesign.forgetAll();
        Deeds.reset();
        VillagesData.reset();
        AWAY_SINCE.clear();
        LAST_GIVEN.clear();
    }

    private static boolean isSettled(Village village, long now) {
        return now - village.foundedAt >= SETTLING_TICKS;
    }

    // Villages

    private static void tickVillage(ServerLevel level, VillagesData data, Village village, long now) {
        if (!isSettled(village, now)) {
            return;
        }
        if (village.lastScan == 0 || now - village.lastScan >= BED_CHECK_INTERVAL) {
            checkBell(level, data, village);
            Set<BlockPos> beds = HouseScanner.loadedBeds(level, data, village, Config.villageRadius());
            // Walls and doors can change without any bed moving, so look again now and then regardless.
            if (!beds.equals(village.lastSeenBeds) || now / FULL_SCAN_INTERVAL != village.lastScan / FULL_SCAN_INTERVAL) {
                rescan(level, data, village, beds);
            }
            village.lastScan = now;
            village.playerBeds.removeIf(bed -> level.isLoaded(bed) && !(level.getBlockState(bed).getBlock() instanceof BedBlock));
            village.forgetOldRecords(now);
        }
        Ages.update(level, village);
        if (village.needsPlan || now - village.lastPlan >= PLAN_INTERVAL) {
            plan(level, village, now);
        }
        if (!village.isBeingFounded(now)) {
            Construction.update(level, village, now);
        }
        if (Config.villagersAddBeds()) {
            for (House house : List.copyOf(village.houses.values())) {
                if (house.spareRoom > 0 && now - house.bedAddedAt >= TIME_BETWEEN_NEW_BEDS && wantsBed(level, village, house)) {
                    addBed(level, village, house, now);
                }
            }
        }
        Stores.update(level, village, now);
        Upkeep.update(level, village);
        Migration.update(level, data, village, now);
        Deeds.update(level, village);
        data.setDirty();
        if (Config.villagersAddChests()) {
            // At most one at a time, since comparing places for a chest takes a while.
            village.houses.values().stream().filter(house -> wantsChest(village, house, now)).findFirst()
                    .ifPresent(house -> addChest(level, village, house, now));
        }
    }

    private static boolean wantsChest(Village village, House house, long now) {
        return house.ownedByVillage && house.chest == null && now - house.chestLostAt >= TIME_BETWEEN_NEW_CHESTS
                && village.households.values().stream().anyMatch(h -> h.house == house.id);
    }

    private static void addChest(ServerLevel level, Village village, House house, long now) {
        int people = village.households.values().stream().filter(h -> h.house == house.id).mapToInt(h -> h.members.size()).sum();
        LongSet room = HouseScanner.room(Surroundings.of(level, village), house.position());
        house.chest = room == null ? null : Furnisher.addChest(level, room, house.beds(), people + 1);
        if (house.chest == null) {
            // Someone may be standing in the way, or there is no space at all. Either way, try again another day.
            house.chestLostAt = now;
        } else {
            // There is less room for beds now.
            village.lastSeenBeds = Set.of();
            village.lastScan = 0;
        }
    }

    /** Whether someone in the house has no bed, or a couple there is ready for a child and has nowhere to put it. */
    private static boolean wantsBed(ServerLevel level, Village village, House house) {
        if (HousingPlanner.shortOfBeds(village, house) != null) {
            return true;
        }
        return village.households.values().stream().filter(h -> h.house == house.id)
                .anyMatch(h -> ChildPlan.of(level, village, h).state() == ChildPlan.State.READY
                        && village.members(h).stream().allMatch(r -> HousingPlanner.bedForChild(village, r) == null));
    }

    private static void addBed(ServerLevel level, Village village, House house, long now) {
        LongSet room = HouseScanner.room(Surroundings.of(level, village), house.position());
        if (room != null && Furnisher.addBed(level, room, house.beds())) {
            house.bedAddedAt = now;
            // The game registers the new bed later this tick, so pick it up next time round.
            village.lastScan = 0;
        }
    }

    /** A player placed this bed or sleeps in it, so villagers must leave the house around it as it is. */
    public static void onBedClaimedByPlayer(ServerLevel level, BlockPos head) {
        VillagesData data = VillagesData.get(level);
        Village village = data == null ? null : data.villageAt(head, Config.villageRadius());
        if (village != null) {
            village.playerBeds.add(head.immutable());
            for (House house : village.houses.values()) {
                if (house.beds().contains(head)) {
                    house.ownedByVillage = false;
                    house.spareRoom = 0;
                }
            }
            data.setDirty();
        }
    }

    /** A player has built or dug here, so villagers will not put a house on it. */
    public static void onGroundChangedByPlayer(ServerLevel level, BlockPos pos) {
        VillagesData data = VillagesData.get(level);
        Village village = data == null ? null : data.villageAt(pos, Config.villageRadius());
        if (village != null && village.playerGround.mark(pos)) {
            data.setDirty();
        }
    }

    private static void rescan(ServerLevel level, VillagesData data, Village village, Set<BlockPos> beds) {
        HouseScanner.update(level, village, beds);
        village.lastSeenBeds = beds;
        village.fields = HouseScanner.villageFields(level, data, village, Config.villageRadius());
    }

    /** Looks at every house again and works out who lives where, without waiting for the usual interval. */
    public static void refresh(ServerLevel level, Village village) {
        VillagesData data = VillagesData.getOrCreate(level);
        rescan(level, data, village, HouseScanner.loadedBeds(level, data, village, Config.villageRadius()));
        plan(level, village, level.getGameTime());
        data.setDirty();
    }

    private static void plan(ServerLevel level, Village village, long now) {
        boolean courting = Config.villagersCourt() && !village.isBeingFounded(now);
        for (Household family : HousingPlanner.plan(village, now, courting)) {
            if (courting) {
                celebrate(level, village, family);
            }
        }
        if (courting) {
            Matchmaker.update(village, now, Market.day(level), level.getRandom());
        } else {
            village.courtships.clear();
        }
        Stores.giveShares(level, village);
        Guards.update(level, village);
    }

    private static void celebrate(ServerLevel level, Village village, Household family) {
        for (Resident resident : village.members(family)) {
            if (resident.partner != Resident.NONE && level.getEntity(resident.entityId) instanceof Villager villager) {
                level.broadcastEntityEvent(villager, EntityEvent.LOVE_HEARTS);
            }
        }
        // Only the sound, because really ringing it makes everyone run for cover.
        level.playSound(null, village.center, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2, 1);
    }

    /** Follows the bell if it was moved, and drops villages with neither a bell nor anyone left. */
    private static void checkBell(ServerLevel level, VillagesData data, Village village) {
        PoiManager pois = level.getPoiManager();
        if (pois.existsAtPosition(Game.BELL, village.center)) {
            return;
        }
        BlockPos bell = findBell(level, village.center);
        if (bell != null && data.villageAt(bell, Config.villageRadius()) == village) {
            village.center = bell.immutable();
        } else if (bell == null && village.residents.values().stream().noneMatch(Resident::isPresent)) {
            data.disband(village);
        }
    }

    private static @Nullable BlockPos findBell(ServerLevel level, BlockPos near) {
        return level.getPoiManager().findClosest(type -> type.is(Game.BELL), near, BELL_SEARCH_RANGE,
                PoiManager.Occupancy.ANY).orElse(null);
    }

    // Villagers

    private static void enroll(ServerLevel level, Villager villager, long now) {
        BlockPos pos = villager.blockPosition();
        VillagesData data = VillagesData.get(level);
        Village village = data == null ? null : data.villageAt(pos, Config.villageRadius());
        if (village == null) {
            // Searching for a bell is the costly part, so villagers in the wild take turns.
            if ((now / TICK_INTERVAL + villager.getId()) % 5 != 0) {
                return;
            }
            BlockPos bell = findBell(level, pos);
            if (bell == null || data != null && data.villageAt(bell, Config.villageRadius()) != null) {
                return;
            }
            data = VillagesData.getOrCreate(level);
            village = data.found(bell, now, level.getRandom());
        }
        Resident former = null;
        for (Village other : data.villages()) {
            for (Resident resident : other.residents.values()) {
                if (resident.entityId.equals(villager.getUUID()) && (former == null || other == village)) {
                    former = resident;
                }
            }
        }
        Resident resident;
        if (former != null && village.residents.get(former.id) == former) {
            village.restore(former);
            resident = former;
        } else {
            Resident.Name name = former != null ? former.name
                    : new Resident.Name(Names.given(village, level.getRandom()), Names.family(village, level.getRandom()));
            resident = village.addResident(villager.getUUID(), name, pos);
        }
        resident.adult = !villager.isBaby();
        if (former == null && villager.isBaby()) {
            resident.bornAt = now - (villager.getAge() - AgeableMob.BABY_START_AGE);
        }
        data.track(village, resident);
    }

    private static void observe(ServerLevel level, VillagesData data, VillagesData.Entry entry, Villager villager, long now) {
        Resident resident = entry.resident();
        Village village = entry.village();
        if (resident.adult == villager.isBaby()) {
            resident.adult = !villager.isBaby();
            village.needsPlan = true;
        }
        villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(site -> site.dimension() == level.dimension())
                .ifPresent(site -> resident.anchor = site.pos());

        double limit = Config.villageRadius() + AWAY_MARGIN;
        double dx = villager.getX() - village.center.getX();
        double dz = villager.getZ() - village.center.getZ();
        if (dx * dx + dz * dz <= limit * limit) {
            AWAY_SINCE.remove(villager.getUUID());
        } else if (now - AWAY_SINCE.computeIfAbsent(villager.getUUID(), id -> now) >= AWAY_TICKS) {
            AWAY_SINCE.remove(villager.getUUID());
            releaseBed(villager);
            data.lose(entry, Resident.Status.GONE, now);
        }
    }

    /** Called when a villager or zombie villager is removed from the world for any reason, including unloading. */
    public static void onRemoved(ServerLevel level, Entity entity) {
        VillagesData data = VillagesData.get(level);
        VillagesData.Entry entry = data == null ? null : data.find(entity.getUUID());
        Entity.RemovalReason reason = entity.getRemovalReason();
        if (entry == null || reason == null) {
            return;
        }
        AWAY_SINCE.remove(entity.getUUID());
        LAST_GIVEN.remove(entity.getUUID());
        if (reason == Entity.RemovalReason.KILLED) {
            leaveThings(entry, entity);
            data.lose(entry, Resident.Status.DEAD, level.getGameTime());
        } else if (reason.shouldDestroy() || reason == Entity.RemovalReason.CHANGED_DIMENSION) {
            data.lose(entry, Resident.Status.GONE, level.getGameTime());
        }
    }

    /** What someone had on them is not lost to their family. */
    private static void leaveThings(VillagesData.Entry entry, Entity entity) {
        Household household = entry.village().household(entry.resident().household);
        if (household != null && entity instanceof Villager villager) {
            Goods.move(villager.getInventory(), household.carried, stack -> true);
        }
    }

    /** A villager turned into a zombie villager, or was cured. Either way they are still the same person. */
    public static void onConverted(ServerLevel level, Entity before, Entity after, boolean cured) {
        VillagesData data = VillagesData.get(level);
        VillagesData.Entry entry = data == null ? null : data.find(before.getUUID());
        if (entry != null) {
            leaveThings(entry, before);
            data.changeEntity(entry, after.getUUID(), cured ? Resident.Status.ALIVE : Resident.Status.INFECTED);
        }
    }

    private static void syncName(Village village, Resident resident, Villager villager) {
        Component custom = villager.getCustomName();
        String current = custom == null ? "" : custom.getString();
        if (!current.isEmpty() && !current.equals(resident.name.shown())) {
            resident.name = new Resident.Name(current, resident.name.family(), current, true);
            return;
        }
        String wanted = resident.name.byPlayer() ? current : Config.showNames() ? resident.name.full() : "";
        if (!wanted.equals(current)) {
            villager.setCustomName(wanted.isEmpty() ? null : Component.literal(wanted));
            resident.name = resident.name.withShown(wanted);
        }
    }

    // Beds

    /** Points a villager at the bed the planner gave them. */
    private static void syncBed(ServerLevel level, Village village, Resident resident, Villager villager, long now) {
        Brain<Villager> brain = villager.getBrain();
        BlockPos current = brain.getMemory(MemoryModuleType.HOME).filter(home -> home.dimension() == level.dimension())
                .map(GlobalPos::pos).orElse(null);
        if (resident.stuckAt != null) {
            if (villager.blockPosition().closerThan(resident.stuckAt, UNSTUCK_DISTANCE)) {
                BlockPos chosen = current == null ? resident.bed : current;
                if (chosen != null && village.isPromisedToOthers(chosen, resident)) {
                    releaseBed(villager);
                    resident.bed = null;
                    village.needsPlan = true;
                    return;
                }
                if (current != null && !current.equals(resident.bed)) {
                    resident.bed = current;
                    village.needsPlan = true;
                }
                return;
            }
            resident.stuckAt = null;
            resident.failedNights = 0;
            village.needsPlan = true;
            return;
        }
        if (villager.isSleeping()) {
            resident.failedNights = 0;
            return;
        }
        if (resident.bed == null) {
            releaseBed(villager);
            return;
        }
        if (current == null && brain.hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE) && !isInUse(level, resident.bed)
                && resident.bed.equals(LAST_GIVEN.get(villager.getUUID())) && ++resident.failedNights >= FAILED_NIGHTS_BEFORE_GIVING_UP) {
            giveUpOnBed(village, resident, villager, now);
            return;
        }
        if (!resident.bed.equals(current)) {
            releaseBed(villager);
            brain.setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), resident.bed));
            LAST_GIVEN.put(villager.getUUID(), resident.bed);
        }
        claim(level, resident.bed);
    }

    private static void giveUpOnBed(Village village, Resident resident, Villager villager, long now) {
        House house = village.houseWithBed(resident.bed);
        // If everyone in the house has the same trouble the house is at fault, otherwise it is just this villager.
        if (house != null && village.residents.values().stream()
                .filter(r -> r.bed != null && house.beds().contains(r.bed)).allMatch(r -> r.failedNights > 0)) {
            house.avoidUntil = now + AVOID_HOUSE_TICKS;
        }
        resident.bed = null;
        resident.stuckAt = villager.blockPosition();
        village.needsPlan = true;
    }

    private static void releaseBed(Villager villager) {
        if (villager.getBrain().hasMemoryValue(MemoryModuleType.HOME)) {
            villager.releasePoi(MemoryModuleType.HOME);
            villager.getBrain().eraseMemory(MemoryModuleType.HOME);
        }
    }

    /** Marks a bed as taken in vanilla's own bookkeeping, so that villagers from outside the village leave it alone. */
    private static void claim(ServerLevel level, BlockPos bed) {
        level.getPoiManager().take(type -> type.is(Game.BED), (type, pos) -> pos.equals(bed), bed, 1);
    }

    private static boolean isInUse(ServerLevel level, BlockPos bed) {
        BlockState state = level.getBlockState(bed);
        return state.hasProperty(BedBlock.OCCUPIED) && state.getValue(BedBlock.OCCUPIED);
    }

    /** Whether villagers who look for a bed themselves may have this one. Those who build a home get to live in it. */
    public static boolean isBedForAnyone(ServerLevel level, BlockPos bed) {
        VillagesData data = VillagesData.get(level);
        Village village = data == null ? null : data.villageAt(bed, Config.villageRadius());
        return village == null || !village.isPromisedToOthers(bed, null);
    }

    /** Whether this villager's bed is chosen by the village, in which case they must not pick one themselves. */
    public static boolean managesBedOf(ServerLevel level, Entity entity) {
        VillagesData.Entry entry = entryOf(level, entity);
        return entry != null && entry.resident().stuckAt == null && isSettled(entry.village(), level.getGameTime());
    }

    private static VillagesData.@Nullable Entry entryOf(ServerLevel level, Entity entity) {
        VillagesData data = VillagesData.get(level);
        return data == null ? null : data.find(entity.getUUID());
    }

    // Children

    /**
     * Villagers look for the nearest hungry-enough neighbour to have a child with. This swaps that neighbour for the
     * villager's own partner, or calls it off if they have none nearby, no bed to spare at home, or not enough food.
     */
    public static void redirectToPartner(ServerLevel level, Villager villager) {
        Brain<Villager> brain = villager.getBrain();
        AgeableMob target = brain.getMemory(MemoryModuleType.BREED_TARGET).orElse(null);
        VillagesData.Entry entry = entryOf(level, villager);
        if (target == null || entry == null && entryOf(level, target) == null) {
            return;
        }
        Resident partner = entry == null ? null : entry.village().residents.get(entry.resident().partner);
        if (partner != null && partner.status == Resident.Status.ALIVE
                && level.getEntity(partner.entityId) instanceof Villager spouse && spouse.isAlive()
                && spouse.closerThan(villager, PARTNER_RANGE)
                && HousingPlanner.bedForChild(entry.village(), entry.resident()) != null
                && ChildPlan.of(level, entry.village(), entry.village().household(partner.household)).state() == ChildPlan.State.READY) {
            if (spouse != target) {
                brain.setMemory(MemoryModuleType.BREED_TARGET, spouse);
            }
        } else {
            brain.eraseMemory(MemoryModuleType.BREED_TARGET);
        }
    }

    /**
     * Claims a bed for a baby about to be born.
     *
     * @return null if the parent belongs to no village and vanilla should decide
     */
    public static @Nullable Optional<BlockPos> claimBedForChild(ServerLevel level, Villager parent) {
        VillagesData.Entry entry = entryOf(level, parent);
        if (entry == null) {
            return null;
        }
        BlockPos bed = HousingPlanner.bedForChild(entry.village(), entry.resident());
        if (bed == null || !level.getPoiManager().existsAtPosition(Game.BED, bed)) {
            return Optional.empty();
        }
        claim(level, bed);
        return Optional.of(bed);
    }

    public static void onBorn(ServerLevel level, Villager parentA, Villager parentB, Villager child) {
        VillagesData data = VillagesData.get(level);
        VillagesData.Entry a = entryOf(level, parentA);
        VillagesData.Entry b = entryOf(level, parentB);
        if (a == null || b == null || a.village() != b.village() || a.village().household(a.resident().household) == null) {
            return;
        }
        String name = Names.given(a.village(), level.getRandom());
        BlockPos bed = HousingPlanner.bedForChild(a.village(), a.resident());
        Resident resident = a.village().addChild(child.getUUID(), name, a.resident(), b.resident(), level.getGameTime());
        for (Resident lodger : a.village().residents.values()) {
            if (bed != null && bed.equals(lodger.bed)) {
                lodger.bed = null;
            }
        }
        resident.bed = bed;
        data.track(a.village(), resident);
    }
}
