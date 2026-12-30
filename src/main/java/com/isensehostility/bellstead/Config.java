package com.isensehostility.bellstead;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings, kept in {@code config/bellstead.toml}. The file is read again whenever it changes, so there is no need to restart.
 * Every loader has its own way of doing this, but one of our own keeps the file the same for all of them.
 */
public final class Config {
    private static final List<Setting> SETTINGS = new ArrayList<>();

    private static final Setting SHOW_NAMES = yesNo("showNames", true,
            "Whether villagers get a name you can see by looking at them. Names given with a name tag are always kept.");
    private static final Setting VILLAGE_RADIUS = number("villageRadius", 96, 16, 192,
            "How many blocks from its bell a village reaches. Beds and villagers beyond this are ignored.");
    private static final Setting VILLAGERS_ADD_BEDS = yesNo("villagersAddBeds", true,
            "Whether families add beds to their own house when they need one and there is floor space for it.",
            "Only happens in houses that generated with the village, and never where a player has placed a bed.");
    private static final Setting VILLAGERS_ADD_CHESTS = yesNo("villagersAddChests", true,
            "Whether families put a chest in their own house to keep their food and goods in.",
            "Same rules as for beds. Without a chest they still have belongings, but nobody can get at them.");
    private static final Setting VILLAGERS_WORK = yesNo("villagersWork", true,
            "Whether farmers and the unemployed work all of the village's fields, fishermen go fishing, and both bring home what they get.",
            "If this is off they follow the base game.");
    private static final Setting VILLAGERS_TRADE = yesNo("villagersTrade", true,
            "Whether villagers hold a market at the bell every afternoon, where they buy food and goods from each other for emeralds.",
            "They also eat from what they have at home every day. If this is off they give each other food for free, as in the base game.");
    private static final Setting TRADES_USE_REAL_STOCK = yesNo("tradesUseRealStock", true,
            "Whether trading with a villager uses what their family has: you are paid from their savings, and what you pay goes into",
            "their chest. If this is off, villagers never run out of emeralds. Villagers you keep locked up always trade as in the base game.");
    private static final Setting VILLAGERS_COURT = yesNo("villagersCourt", true,
            "Whether single villagers spend some time together over a few days before they get married.",
            "If this is off they become a couple as soon as there is a house for two.");
    private static final Setting CHILDREN_NEED_FOOD = yesNo("childrenNeedFood", true,
            "Whether couples need to have food for the coming days at home before they have a child.",
            "If this is off they only need the 6 loaves of bread they need in the base game.");
    private static final Setting VILLAGERS_BUILD = yesNo("villagersBuild", true,
            "Whether villagers without a house of their own build one, in the style of their village and within its boundary.",
            "They only build on untouched land, and never change anything that a player has made.",
            "Also needs the game rule that lets mobs change blocks.");
    private static final Setting MAX_POPULATION = number("maxPopulation", 60, 0, 1000,
            "Villages with at least this many people build no more houses, which keeps them from growing without end.");
    private static final Setting MAX_FLOORS = number("maxFloors", 3, 1, 3,
            "When there is no land left, villagers put more floors on houses that players have not changed. This is how many",
            "homes there can be on top of each other. With 1, all houses stay as they are.");
    private static final Setting MAX_GUARDS = number("maxGuards", 4, 0, 50,
            "How many guards a village has at the most. They are people without a trade, and there is about one for every ten grown-ups.",
            "They keep watch at night and fight monsters. With 0 there are none.");
    private static final Setting REPUTATION = yesNo("reputation", true,
            "Whether villages remember what players do. Trading, gifts, and fighting monsters make friends, who pay less and get presents.",
            "Hurting people and being seen stealing from their chests makes enemies, who pay more, and in the end get attacked by guards.");
    private static final Setting LIFESPAN = number("lifespan", 80, 0, 100000,
            "How old villagers get on average, where every day counts as a year and children grow up at 18. When someone dies of old age,",
            "a jobless villager takes over their work and their trades. Villagers you have named with a name tag do not get older.",
            "With 0 nobody ever gets old, and otherwise the least is 40.");
    private static final Setting DAYS_BETWEEN_NEWCOMERS = number("daysBetweenNewcomers", 3, 0, 1000,
            "When a house of the village stands empty and there is enough food, people from elsewhere come to live there.",
            "This is how many days that takes on average. With 0 nobody ever comes.");
    private static final Setting VILLAGERS_MOVE_AWAY = yesNo("villagersMoveAway", true,
            "Whether people who cannot get a house in a village that is full leave for another village you have been to, if that has a house for them.",
            "Those with a trade of their own, and those you have named, stay.");
    private static final Setting VILLAGE_NEWS = yesNo("villageNews", true,
            "Whether players in a village are told in the chat when someone moves in or away, or dies of old age.");

    /** One line of the file. Yes and no are kept as 1 and 0. */
    static final class Setting {
        final String name;
        final int standard;
        final int least;
        final int most;
        final boolean isYesNo;
        final String[] comment;
        volatile int value;

        private Setting(String name, int standard, int least, int most, boolean isYesNo, String... comment) {
            this.name = name;
            this.standard = standard;
            this.least = least;
            this.most = most;
            this.isYesNo = isYesNo;
            this.comment = comment;
            value = standard;
            SETTINGS.add(this);
        }

        private String write(int number) {
            return isYesNo ? String.valueOf(number != 0) : String.valueOf(number);
        }

        /** Falls back to the standard value if this makes no sense, and to the nearest one allowed if it is too much or too little. */
        private int read(String text) {
            if (isYesNo) {
                return text.equalsIgnoreCase("true") ? 1 : text.equalsIgnoreCase("false") ? 0 : standard;
            }
            try {
                return (int) Math.max(least, Math.min(most, Long.parseLong(text)));
            } catch (NumberFormatException e) {
                return standard;
            }
        }
    }

    private static Path file;
    private static FileTime lastChange;

    private Config() {
    }

    private static Setting yesNo(String name, boolean standard, String... comment) {
        return new Setting(name, standard ? 1 : 0, 0, 1, true, comment);
    }

    private static Setting number(String name, int standard, int least, int most, String... comment) {
        return new Setting(name, standard, least, most, false, comment);
    }

    /** Reads the settings from this folder, and writes a file with all of them if there is none yet. */
    static void load(Path folder) {
        file = folder.resolve(Bellstead.MODID + ".toml");
        // What the mod was called until version 0.7.0.
        Path before = folder.resolve("dynamicvillages-local.toml");
        if (!Files.exists(file) && Files.exists(before)) {
            apply(before);
        }
        reload();
    }

    /** Called now and then to find out if someone has edited the file. */
    public static void reload() {
        if (file == null) {
            return;
        }
        try {
            if (Files.exists(file)) {
                FileTime change = Files.getLastModifiedTime(file);
                if (change.equals(lastChange)) {
                    return;
                }
                apply(file);
            }
            // Adds what a new version of the mod came with, and repairs what could not be read.
            String text = write();
            if (!Files.exists(file) || !Files.readString(file).equals(text)) {
                Files.createDirectories(file.getParent());
                Path draft = file.resolveSibling(file.getFileName() + ".new");
                Files.writeString(draft, text);
                Files.move(draft, file, StandardCopyOption.REPLACE_EXISTING);
            }
            lastChange = Files.getLastModifiedTime(file);
        } catch (IOException e) {
            Bellstead.LOGGER.error("Could not read or write {}", file, e);
        }
    }

    private static void apply(Path from) {
        try {
            Map<String, String> found = parse(Files.readAllLines(from));
            SETTINGS.forEach(setting -> setting.value = found.containsKey(setting.name) ? setting.read(found.get(setting.name)) : setting.standard);
        } catch (IOException e) {
            Bellstead.LOGGER.error("Could not read {}", from, e);
        }
    }

    static Map<String, String> parse(List<String> lines) {
        Map<String, String> found = new HashMap<>();
        for (String line : lines) {
            String text = line.contains("#") ? line.substring(0, line.indexOf('#')) : line;
            int equals = text.indexOf('=');
            if (equals > 0) {
                found.put(text.substring(0, equals).strip(), text.substring(equals + 1).strip());
            }
        }
        return found;
    }

    static String write() {
        StringBuilder text = new StringBuilder();
        for (Setting setting : SETTINGS) {
            for (String line : setting.comment) {
                text.append("# ").append(line).append('\n');
            }
            text.append("# Default: ").append(setting.write(setting.standard));
            if (!setting.isYesNo) {
                text.append(", from ").append(setting.least).append(" to ").append(setting.most);
            }
            text.append('\n').append(setting.name).append(" = ").append(setting.write(setting.value)).append("\n\n");
        }
        return text.toString();
    }

    /** Changes a setting until the file is read again. */
    public static void set(String name, int value) {
        SETTINGS.stream().filter(setting -> setting.name.equals(name)).findFirst().orElseThrow().value = value;
    }

    public static boolean showNames() {
        return SHOW_NAMES.value != 0;
    }

    public static boolean villagersAddBeds() {
        return VILLAGERS_ADD_BEDS.value != 0;
    }

    public static boolean villagersAddChests() {
        return VILLAGERS_ADD_CHESTS.value != 0;
    }

    public static boolean villagersWork() {
        return VILLAGERS_WORK.value != 0;
    }

    public static boolean villagersTrade() {
        return VILLAGERS_TRADE.value != 0;
    }

    public static boolean tradesUseRealStock() {
        return TRADES_USE_REAL_STOCK.value != 0;
    }

    public static boolean villagersCourt() {
        return VILLAGERS_COURT.value != 0;
    }

    public static boolean childrenNeedFood() {
        return CHILDREN_NEED_FOOD.value != 0;
    }

    public static boolean villagersBuild() {
        return VILLAGERS_BUILD.value != 0;
    }

    public static int maxPopulation() {
        return MAX_POPULATION.value;
    }

    public static int maxFloors() {
        return MAX_FLOORS.value;
    }

    public static boolean reputation() {
        return REPUTATION.value != 0;
    }

    public static int maxGuards() {
        return MAX_GUARDS.value;
    }

    /** How old villagers get on average, or 0 if they do not grow old. */
    public static int lifespan() {
        return LIFESPAN.value;
    }

    /** How many days it takes on average before someone comes to live in an empty house, or 0 if nobody does. */
    public static int daysBetweenNewcomers() {
        return DAYS_BETWEEN_NEWCOMERS.value;
    }

    public static boolean villagersMoveAway() {
        return VILLAGERS_MOVE_AWAY.value != 0;
    }

    public static boolean villageNews() {
        return VILLAGE_NEWS.value != 0;
    }

    public static int villageRadius() {
        return VILLAGE_RADIUS.value;
    }
}
