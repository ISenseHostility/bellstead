package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/** Decides who takes an interest in whom. Works only on {@link Village} data. */
final class Matchmaker {
    /** How long a widowed villager waits before looking for a new partner. */
    static final long MOURNING_TICKS = 3 * 24000L;
    /** People born in the village only look at others who grew up around the same time, in years of a day each. */
    static final int MOST_AGE_DIFFERENCE = 4;
    /** Those who came from elsewhere are less particular, because there are only so many of them. */
    static final int MOST_AGE_DIFFERENCE_OF_SETTLERS = 15;
    /** Two people who live out of each other's reach forget about each other after this many days. */
    static final int GIVE_UP_AFTER_MISSED_DAYS = 5;

    private Matchmaker() {
    }

    /** Adults without a partner, whether they live alone, still with their parents, or with children of their own. */
    static boolean isLooking(Village village, Resident resident, long now) {
        return resident.needsBed() && resident.adult && resident.partner == Resident.NONE && village.households.containsKey(resident.household)
                && (resident.widowedAt < 0 || now - resident.widowedAt >= MOURNING_TICKS);
    }

    static boolean suit(Village village, Resident a, Resident b) {
        return areStrangers(village, a, b) && areSameGeneration(a, b);
    }

    /** People who grew up under one roof are family, whoever their parents were. */
    static boolean areStrangers(Village village, Resident a, Resident b) {
        return a != b && a.household != b.household && !village.related(a, b);
    }

    private static boolean areSameGeneration(Resident a, Resident b) {
        return Math.abs(a.age - b.age) <= (a.bornAt < 0 && b.bornAt < 0 ? MOST_AGE_DIFFERENCE_OF_SETTLERS : MOST_AGE_DIFFERENCE);
    }

    static void update(Village village, long now, long today, RandomSource random) {
        if (village.lastCourtingDay != today) {
            // Only days that the village has seen from beginning to end count as missed.
            if (village.lastCourtingDay == today - 1) {
                village.courtships.forEach(c -> c.missedDays = c.haveMetOn(today - 1) ? 0 : c.missedDays + 1);
            }
            village.lastCourtingDay = today;
        }
        village.courtships.removeIf(c -> isOver(village, c));

        List<Resident> singles = new ArrayList<>(village.residents.values().stream()
                .filter(r -> isLooking(village, r, now) && village.courtshipOf(r) == null).toList());
        while (!singles.isEmpty()) {
            Resident one = singles.remove(random.nextInt(singles.size()));
            Resident other = choose(village, one, singles, random);
            if (other != null) {
                singles.remove(other);
                village.courtships.add(new Courtship(one.id, other.id));
            }
        }
    }

    /** Someone who spends their days nearby, but not always the very nearest. */
    private static @Nullable Resident choose(Village village, Resident one, List<Resident> others, RandomSource random) {
        record Option(Resident resident, double distance) {
        }
        return others.stream().filter(other -> suit(village, one, other))
                .map(other -> new Option(other, (8 + Math.sqrt(other.anchor.distSqr(one.anchor))) * (0.3 + random.nextDouble())))
                .min(Comparator.comparingDouble(Option::distance)).map(Option::resident).orElse(null);
    }

    private static boolean isOver(Village village, Courtship courtship) {
        return courtship.missedDays >= GIVE_UP_AFTER_MISSED_DAYS || isUnavailable(village.residents.get(courtship.a)) || isUnavailable(village.residents.get(courtship.b));
    }

    /** Not for someone who is a zombie or locked up for now, since that may pass. */
    private static boolean isUnavailable(@Nullable Resident resident) {
        return resident == null || !resident.isPresent() || !resident.adult || resident.partner != Resident.NONE;
    }
}
