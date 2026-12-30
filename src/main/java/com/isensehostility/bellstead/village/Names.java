package com.isensehostility.bellstead.village;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import net.minecraft.util.RandomSource;

/** Picks names, avoiding ones already in use nearby while there are fresh ones left. */
final class Names {
    private static final List<String> GIVEN = List.of(
            "Alder", "Ansel", "Arlen", "Ash", "Aspen", "Avery", "Bay", "Bellamy", "Birch", "Blair", "Bram", "Briar", "Brook",
            "Cedar", "Clem", "Corin", "Dale", "Darby", "Devin", "Eden", "Ellis", "Ember", "Emery", "Fern", "Finch", "Finley",
            "Flint", "Gale", "Garnet", "Hadley", "Harper", "Haven", "Hazel", "Hollis", "Indigo", "Ivo", "Jory", "Juniper",
            "Kit", "Lark", "Laurel", "Linden", "Marlow", "Merle", "Mica", "Moss", "Nell", "Oakley", "Olive", "Perrin",
            "Pip", "Quill", "Reed", "Remy", "Robin", "Rowan", "Rue", "Rusty", "Sable", "Sage", "Sorrel", "Tamsin", "Tarn",
            "Teagan", "Thistle", "Tobin", "Vale", "Wick", "Willow", "Wren", "Yarrow", "Zephyr");
    private static final List<String> FAMILY = List.of(
            "Appleby", "Ashdown", "Barrow", "Beckett", "Birchwood", "Blackwell", "Bramble", "Brewer", "Bridger", "Burrows",
            "Carter", "Chandler", "Cobble", "Cooper", "Copperfield", "Croft", "Dunmore", "Emberly", "Fairweather", "Fenwick",
            "Fielding", "Fletcher", "Garrick", "Goodwin", "Granger", "Greenhill", "Hale", "Harrow", "Hartley", "Hawthorne",
            "Hearth", "Holloway", "Kettle", "Lockwood", "Longacre", "Marsh", "Mason", "Mead", "Millbrook", "Miller", "Nettle",
            "Oakes", "Orchard", "Pickett", "Potter", "Quarry", "Redfern", "Ridgeway", "Rushworth", "Sawyer", "Shepherd",
            "Stonebridge", "Tanner", "Thatcher", "Thorne", "Tinker", "Underhill", "Wainwright", "Weaver", "Whitlock",
            "Winterbourne", "Woodrow", "Yardley");
    private static final List<String> PLACE_START = List.of(
            "Alder", "Amber", "Ash", "Barley", "Birch", "Black", "Bramble", "Bright", "Cinder", "Clover", "Copper", "Crow",
            "Deep", "Elder", "Fair", "Fern", "Fox", "Frost", "Gold", "Green", "Hazel", "High", "Honey", "Iron", "Kings", "Lark",
            "Long", "Maple", "Mill", "Moss", "Oak", "Raven", "Red", "Rose", "Silver", "Stone", "Thorn", "Willow", "Winter", "Wolf");
    private static final List<String> PLACE_END = List.of(
            "barrow", "bridge", "brook", "bury", "cross", "dale", "fell", "field", "ford", "gate", "ham", "haven", "hollow",
            "marsh", "mere", "mill", "moor", "reach", "rest", "stead", "ton", "vale", "water", "well", "wick", "wood");

    private Names() {
    }

    static String given(Village village, RandomSource random) {
        return pick(GIVEN, village.residents.values().stream().filter(Resident::isPresent).map(r -> r.name.given())
                .collect(Collectors.toSet()), random);
    }

    static String family(Village village, RandomSource random) {
        return pick(FAMILY, village.households.values().stream().map(h -> h.name).collect(Collectors.toSet()), random);
    }

    static String village(Set<String> used, RandomSource random) {
        String name = "";
        for (int attempt = 0; attempt < 50; attempt++) {
            String end = PLACE_END.get(random.nextInt(PLACE_END.size()));
            name = PLACE_START.get(random.nextInt(PLACE_START.size())) + end;
            if (!used.contains(name)) {
                break;
            }
        }
        return name;
    }

    private static String pick(List<String> pool, Set<String> used, RandomSource random) {
        List<String> fresh = pool.stream().filter(name -> !used.contains(name)).toList();
        List<String> from = fresh.isEmpty() ? pool : fresh;
        return from.get(random.nextInt(from.size()));
    }
}
