package com.isensehostility.bellstead.village;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.isensehostility.bellstead.Game;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(StartGame.class)
class OldSavesTest {
    private static final int MINECRAFT_1_20_1 = 3465;
    /** What items look like in there, the way 1.20.1 saves them. */
    private static final String VILLAGES = """
            {"next_id": 1, "villages": [{"id": 0, "name": "Oakham", "households": [{"id": 3, "name": "Fenwick", "house": 5,
              "carried": [{"id": "minecraft:emerald", "Count": 7}, {"id": "minecraft:iron_axe", "Count": 1, "tag": {"Damage": 9}}],
              "wares": [{"item": "minecraft:scute", "count": 2, "last_day": 8}]}]}],
             "journeys": [{"from": "Ashford", "to": 0, "household": {"id": 1, "name": "Tinker", "carried": [{"id": "minecraft:bread", "Count": 12}]},
              "people": [{"entity": {"Xp": 30, "Inventory": [{"id": "minecraft:emerald", "Count": 13}]}}]}]}""";

    private static Dynamic<?> first(Dynamic<?> parent, String list) {
        return parent.get(list).asStream().findFirst().orElseThrow();
    }

    private static int count(Dynamic<?> stack) {
        return stack.get(Game.dataVersion() == MINECRAFT_1_20_1 ? "Count" : "count").asInt(0);
    }

    private static Dynamic<Tag> update(int from) {
        Dynamic<Tag> saved = new Dynamic<>(JsonOps.INSTANCE, JsonParser.parseString(VILLAGES)).convert(NbtOps.INSTANCE);
        return OldSaves.update(DataFixers.getDataFixer(), saved, from, Game.dataVersion());
    }

    @Test
    void familiesKeepWhatTheyHaveInANewerVersionOfTheGame() {
        Dynamic<?> village = first(update(MINECRAFT_1_20_1), "villages");
        Dynamic<?> family = first(village, "households");
        assertEquals(7, count(first(family, "carried")));
        Dynamic<?> axe = family.get("carried").asStream().skip(1).findFirst().orElseThrow();
        assertEquals(9, (Game.dataVersion() == MINECRAFT_1_20_1 ? axe.get("tag").get("Damage") : axe.get("components").get("minecraft:damage")).asInt(0));
        // It got another name in 1.20.5.
        assertEquals(Game.dataVersion() == MINECRAFT_1_20_1 ? "minecraft:scute" : "minecraft:turtle_scute", first(family, "wares").get("item").asString(""));
        assertEquals("Oakham", village.get("name").asString(""));
        assertEquals(5, family.get("house").asInt(0));
    }

    @Test
    void travellersArriveWithEverythingTheyHad() {
        Dynamic<?> journey = first(update(MINECRAFT_1_20_1), "journeys");
        assertEquals("Ashford", journey.get("from").asString(""));
        assertEquals(12, count(first(journey.get("household").orElseEmptyMap(), "carried")));
        Dynamic<?> traveller = first(journey, "people").get("entity").orElseEmptyMap();
        assertEquals(13, count(first(traveller, "Inventory")));
        assertEquals(30, traveller.get("Xp").asInt(0));
        assertTrue(traveller.get("id").result().isEmpty());
    }
}
