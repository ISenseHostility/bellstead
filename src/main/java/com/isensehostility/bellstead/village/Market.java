package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.isensehostility.bellstead.Game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * One day's market around the bell: who has something to sell, where the stalls are and who is out shopping. None of it is
 * saved, since the goods and emeralds themselves are always with someone.
 */
public final class Market {
    /** Times of day. The base game has villagers meet at the bell from 9000 to 11000. */
    public static final int GET_READY = 8000;
    public static final int CLOSES = 10900;
    private static final int FEWEST_STALLS = 3;
    private static final int MOST_STALLS = 8;
    private static final int PEOPLE_PER_STALL = 2;

    /** Someone who came to sell. The lowest rank gets a stall first. */
    private record Seller(int resident, int rank) {
    }

    /** The errands one member of a family does for all of them. */
    public static final class Shopper {
        public final int resident;
        /** How much more food the family would like to have at home. */
        public int foodWanted;
        /** What they are prepared to spend on other things. */
        public int toSpend;
        public boolean hadGift;

        Shopper(int resident) {
            this.resident = resident;
        }

        public boolean isDone() {
            return foodWanted <= 0 && toSpend <= 0;
        }
    }

    /**
     * A place for a stall: three blocks wide, with the seller behind the counter and the customer in front of it.
     *
     * @param front the direction the counter faces
     */
    public record Place(BlockPos counter, Direction front) {
        public BlockPos behind() {
            return counter.relative(front.getOpposite());
        }

        public BlockPos before() {
            return counter.relative(front);
        }

        public List<BlockPos> ground() {
            List<BlockPos> ground = new ArrayList<>();
            for (int along = -1; along <= 1; along++) {
                for (int across = -1; across <= 1; across++) {
                    ground.add(counter.relative(front, along).relative(front.getClockWise(), across));
                }
            }
            return ground;
        }
    }

    public static final class Stall {
        public final int resident;
        public final Place place;
        /** How many stalls were opened before this one today. */
        public final int number;
        /** Until when the seller is sure to be there. */
        public long attendedUntil;
        /** The customer being served. */
        public int customer = Resident.NONE;
        public long servedUntil;

        Stall(int resident, Place place, int number) {
            this.resident = resident;
            this.place = place;
            this.number = number;
        }
    }

    final long day;
    private final Set<Integer> ready = new HashSet<>();
    private final Map<Integer, Seller> sellers = new LinkedHashMap<>();
    private final Map<Integer, Stall> stalls = new LinkedHashMap<>();
    private final Map<Integer, Shopper> shoppers = new HashMap<>();
    private int opened;
    private int sales;
    private int turnover;

    Market(long day) {
        this.day = day;
    }

    public static long day(Level level) {
        return Math.floorDiv(Game.clock(level), 24000L);
    }

    public static int timeOfDay(Level level) {
        return (int) Math.floorMod(Game.clock(level), 24000L);
    }

    public static Market today(Level level, Village village) {
        return village.market(day(level));
    }

    /** Whether this villager has been home to fetch goods and money. */
    public boolean isReady(Resident resident) {
        return ready.contains(resident.id);
    }

    public void ready(Resident resident) {
        ready.add(resident.id);
    }

    /** Asks for a stall. Those with the lowest rank go first. */
    public void wantsToSell(Resident resident, int rank) {
        sellers.put(resident.id, new Seller(resident.id, rank));
    }

    /** Whether there is a stall left for this villager, now that everyone who is ready has asked. */
    public boolean mayOpenStall(Resident resident, int population) {
        Seller seller = sellers.get(resident.id);
        if (seller == null || stalls.containsKey(resident.id)) {
            return seller != null;
        }
        int left = Game.clamp(population / PEOPLE_PER_STALL, FEWEST_STALLS, MOST_STALLS) - stalls.size();
        return sellers.values().stream().filter(s -> !stalls.containsKey(s.resident)).sorted(Comparator.comparingInt(Seller::rank))
                .limit(Math.max(0, left)).anyMatch(s -> s == seller);
    }

    /** This villager has nothing left to sell, or nowhere to sell it, so someone else can have their stall. */
    public void stopsSelling(Resident resident) {
        sellers.remove(resident.id);
        stalls.remove(resident.id);
    }

    public Stall openStall(Resident resident, Place place) {
        Stall stall = new Stall(resident.id, place, opened++);
        stalls.put(resident.id, stall);
        return stall;
    }

    public @Nullable Stall stallOf(Resident resident) {
        return stalls.get(resident.id);
    }

    public Collection<Stall> stalls() {
        return stalls.values();
    }

    public Shopper sendShopping(Household household, Resident resident) {
        Shopper shopper = new Shopper(resident.id);
        shoppers.put(household.id, shopper);
        return shopper;
    }

    public @Nullable Shopper shopper(Resident resident) {
        Shopper shopper = shoppers.get(resident.household);
        return shopper != null && shopper.resident == resident.id ? shopper : null;
    }

    public void sold(int price) {
        sales++;
        turnover += price;
    }

    public int sales() {
        return sales;
    }

    /** How many emeralds changed hands. */
    public int turnover() {
        return turnover;
    }
}
