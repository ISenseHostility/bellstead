package com.isensehostility.bellstead.village;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.isensehostility.bellstead.Game;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;

/** What a village thinks of each player, from -100 to 100. */
public final class Reputation {
    private static final int LIMIT = 100;
    /** Small favours add up to no more than this in a day, so that friendship takes some time. */
    static final int MOST_PER_DAY = 12;
    /** Grudges wear off by this much every day. A good name stays. */
    private static final int FORGIVEN_PER_DAY = 2;

    public enum Level {
        HATED(-LIMIT), DISLIKED(-59), NEUTRAL(-19), LIKED(20), HONOURED(60);

        private final int from;

        Level(int from) {
            this.from = from;
        }

        static Level of(int points) {
            Level level = HATED;
            for (Level next : values()) {
                level = points >= next.from ? next : level;
            }
            return level;
        }

        /** What prices are multiplied by, as a difference from the usual, in percent. */
        public int surcharge() {
            return switch (this) {
                case HATED, DISLIKED -> 25;
                case NEUTRAL -> 0;
                case LIKED -> -10;
                case HONOURED -> -20;
            };
        }
    }

    private static final class Standing {
        static final Codec<Standing> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("points").forGetter(s -> s.points),
                Codec.LONG.optionalFieldOf("day", -1L).forGetter(s -> s.day),
                Codec.INT.optionalFieldOf("earned", 0).forGetter(s -> s.earned),
                Codec.LONG.optionalFieldOf("present_day", -1L).forGetter(s -> s.presentDay)).apply(i, Standing::new));

        int points;
        /** The last day on which they did the village a small favour, and what they earned with that. */
        long day;
        int earned;
        /** The last day on which they were given something. */
        long presentDay;

        Standing(int points, long day, int earned, long presentDay) {
            this.points = points;
            this.day = day;
            this.earned = earned;
            this.presentDay = presentDay;
        }
    }

    static final Codec<Reputation> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Standing.CODEC).xmap(Reputation::new, r -> r.standings);

    private final Map<UUID, Standing> standings;

    Reputation() {
        this(Map.of());
    }

    private Reputation(Map<UUID, Standing> standings) {
        this.standings = new HashMap<>(standings);
    }

    Reputation copy() {
        return new Reputation(standings);
    }

    public int points(UUID player) {
        Standing standing = standings.get(player);
        return standing == null ? 0 : standing.points;
    }

    public Level level(UUID player) {
        return Level.of(points(player));
    }

    /** Something people remember. Returns whether they think of the player differently now. */
    boolean change(UUID player, int points) {
        Standing standing = standingOf(player);
        Level before = Level.of(standing.points);
        standing.points = Game.clamp(standing.points + points, -LIMIT, LIMIT);
        return before != Level.of(standing.points);
    }

    /** A small favour, such as buying something. */
    boolean earn(UUID player, int points, long today) {
        Standing standing = standingOf(player);
        if (standing.day != today) {
            standing.day = today;
            standing.earned = 0;
        }
        int counted = Math.min(points, MOST_PER_DAY - standing.earned);
        standing.earned += counted;
        return change(player, counted);
    }

    /** They consider it settled, for now. */
    void settle(UUID player) {
        Standing standing = standingOf(player);
        standing.points = Math.max(standing.points, Level.DISLIKED.from + 9);
    }

    void forgive() {
        standings.values().stream().filter(s -> s.points < 0).forEach(s -> s.points = Math.min(0, s.points + FORGIVEN_PER_DAY));
    }

    boolean hasHadPresent(UUID player, long today) {
        return standingOf(player).presentDay == today;
    }

    void givePresent(UUID player, long today) {
        standingOf(player).presentDay = today;
    }

    private Standing standingOf(UUID player) {
        return standings.computeIfAbsent(player, id -> new Standing(0, -1, 0, -1));
    }
}
