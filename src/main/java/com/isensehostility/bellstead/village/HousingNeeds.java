package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;

/** Works out who needs a house that is not there yet, to be asked after {@link HousingPlanner} has handed out what there is. */
final class HousingNeeds {
    /** New houses are for starting a family in, so they have room for two and a child. */
    static final int FAMILY = 3;

    /**
     * People who are going to live together.
     *
     * @param people their ids, children included
     * @param size   how many they are
     * @param wanted how many they would like to have room for
     */
    record Need(List<Integer> people, int size, int wanted, BlockPos near) {
        private static Need of(List<Resident> people, boolean isCouple) {
            Resident adult = people.stream().filter(r -> r.adult).findFirst().orElse(people.get(0));
            return new Need(people.stream().map(r -> r.id).toList(), people.size(), Math.max(FAMILY, people.size() + (isCouple ? 1 : 0)), adult.anchor);
        }
    }

    private HousingNeeds() {
    }

    /** The most pressing first: families, then couples who cannot marry yet, then people on their own. */
    static List<Need> of(Village village, long now) {
        List<Need> needs = new ArrayList<>();
        List<Household> homeless = village.households.values().stream().filter(h -> h.house == Resident.NONE).toList();
        homeless.stream().map(h -> sleepers(village, h)).filter(people -> people.size() > 1 && people.stream().anyMatch(r -> r.adult))
                .sorted(Comparator.comparingInt((List<Resident> people) -> -people.size()))
                .forEach(people -> needs.add(Need.of(people, people.stream().anyMatch(r -> r.partner != Resident.NONE))));
        for (Courtship courtship : village.courtships) {
            Resident a = village.residents.get(courtship.a);
            Resident b = village.residents.get(courtship.b);
            if (courtship.isEngaged() && a != null && b != null && Matchmaker.isLooking(village, a, now) && Matchmaker.isLooking(village, b, now)) {
                List<Resident> people = Stream.of(Stream.of(a, b), village.dependents(a).stream(), village.dependents(b).stream())
                        .flatMap(part -> part).distinct().toList();
                needs.add(Need.of(people, true));
            }
        }
        // Someone who is seeing somebody will need a house for two before long, so there is no point in building one now.
        homeless.stream().map(h -> sleepers(village, h)).filter(people -> people.size() == 1 && people.get(0).adult)
                .map(people -> people.get(0)).filter(r -> village.courtshipOf(r) == null)
                .sorted(Comparator.comparing((Resident r) -> r.bed != null).thenComparingInt(r -> r.id))
                .forEach(r -> needs.add(Need.of(List.of(r), false)));
        needs.removeIf(need -> village.buildings.stream().anyMatch(b -> need.people.stream().anyMatch(b.meantFor::contains)));
        return needs;
    }

    private static List<Resident> sleepers(Village village, Household household) {
        return village.members(household).stream().filter(Resident::needsBed).toList();
    }
}
