package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(StartGame.class)
class BuildingTest {
    private static final BlockPos CORNER = new BlockPos(100, 63, 200);
    private static final BlockPos STAIRS = new BlockPos(99, 64, 206);

    /** A house of three floors with the front doors of the upper ones at 68 and 72. The new one starts at 72. */
    private static Building threeFloors(boolean finished) {
        return building(finished, Optional.of(new Building.Upstairs(3, new Storeys.Flight(new BlockPos(1, 5, 2), Direction.NORTH), 9,
                List.of(new BlockPos(101, 68, 202), new BlockPos(101, 69, 202), new BlockPos(105, 72, 202), new BlockPos(105, 73, 202)))));
    }

    private static Building building(boolean finished, Optional<Building.Upstairs> upstairs) {
        return new Building(7, Game.vanilla("village/plains/houses/plains_small_house_1"), Rotation.CLOCKWISE_90,
                CORNER, new Vec3i(9, 18, 9), STAIRS, List.of(), List.of(3, 4), 300, 100, 180, 5000, finished, upstairs);
    }

    @Test
    void onlyTheTopFloorIsNew() {
        Building building = threeFloors(false);
        assertFalse(building.isInNewHome(new BlockPos(103, 64, 203)));
        assertFalse(building.isInNewHome(new BlockPos(103, 71, 203)));
        assertTrue(building.isInNewHome(new BlockPos(103, 72, 203)));
        assertFalse(building.isInNewHome(new BlockPos(120, 72, 203)));
        assertTrue(building(false, Optional.empty()).isInNewHome(new BlockPos(103, 64, 203)));
    }

    @Test
    void thoseUpstairsTakeTheStairs() {
        Village village = new Village(0, "Testham", BlockPos.ZERO, 0);
        village.buildings.add(threeFloors(true));
        assertNull(Building.stairsTo(village, new BlockPos(103, 64, 203)));
        assertEquals(STAIRS, Building.stairsTo(village, new BlockPos(103, 68, 203)));
        assertEquals(STAIRS, Building.stairsTo(village, new BlockPos(103, 72, 203)));
        assertNull(Building.stairsTo(village, new BlockPos(120, 72, 203)));
        village.buildings.set(0, building(true, Optional.empty()));
        assertNull(Building.stairsTo(village, new BlockPos(103, 68, 203)));
    }

    @Test
    void extensionsAreSaved() {
        Building building = threeFloors(false);
        JsonElement saved = Game.orThrow(Building.CODEC.encodeStart(JsonOps.INSTANCE, building));
        Building loaded = Game.orThrow(Building.CODEC.parse(JsonOps.INSTANCE, saved));
        assertEquals(building.upstairs, loaded.upstairs);
        assertTrue(loaded.isExtension());
        assertEquals(3, loaded.floors());
        assertEquals(40, loaded.progress());
        assertEquals(saved, Game.orThrow(Building.CODEC.encodeStart(JsonOps.INSTANCE, loaded)));
    }

    /** Buildings from before there were any with more than one floor. */
    @Test
    void olderBuildingsHaveOneFloor() {
        JsonElement saved = Game.orThrow(Building.CODEC.encodeStart(JsonOps.INSTANCE, building(true, Optional.empty())));
        assertFalse(saved.getAsJsonObject().has("upstairs"));
        Building loaded = Game.orThrow(Building.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(saved.toString())));
        assertFalse(loaded.isExtension());
        assertEquals(1, loaded.floors());
        assertNull(loaded.flight());
    }
}
