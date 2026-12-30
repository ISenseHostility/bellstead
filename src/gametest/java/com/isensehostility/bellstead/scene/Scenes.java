package com.isensehostility.bellstead.scene;

import org.spongepowered.asm.mixin.MixinEnvironment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.village.VillageScenes;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.gamerules.GameRules;
import org.slf4j.Logger;

/**
 * Plays all scenes one after another on an ordinary server, as fast as it goes, and then stops it. This is the same for every version
 * and every loader, unlike the test servers they come with.
 */
public final class Scenes {
    /** Which scenes to play, as a regular expression. Without this nothing happens. */
    private static final String ONLY = System.getProperty("bellstead.scenes");
    /** Plays every scene this many times, to find out about things that rarely go wrong. */
    private static final int REPEATS = Integer.getInteger("bellstead.repeats", 1);
    /** Far enough apart to never be part of the same village. */
    private static final int DISTANCE = 1024;
    /** A little above the ground of a flat world, so that a scene can also have something below it. */
    private static final int GROUND = -58;
    private static final long LONGEST_WAIT_FOR_LAND = 60_000_000_000L;
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Deque<Scene> TO_PLAY = new ArrayDeque<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static int played;
    private static int failed;
    private static long waitingSince;
    private static Scene scene;
    private static Stage stage;
    private static boolean hasBegun;

    private Scenes() {
    }

    public static boolean isOn() {
        return ONLY != null;
    }

    /** Whether the server is done starting, so that nobody has to wait between ticks anymore. */
    public static boolean areUnderWay() {
        return played > 0;
    }

    /** Between ticks. Land is made by other threads, which take a moment. */
    public static void rest() {
        if (!hasBegun) {
            LockSupport.parkNanos(200_000);
        }
    }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (scene == null && played == 0) {
            // Or else a hook that does not work would only be noticed once it is needed.
            MixinEnvironment.getCurrentEnvironment().audit();
            IntStream.range(0, REPEATS).forEach(i -> VillageScenes.SCENES.stream().filter(s -> s.name().matches(ONLY)).forEach(TO_PLAY::add));
            //? if >=1.21.11 {
            level.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            //?} else {
            /*level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            *///?}
        }
        if (scene == null) {
            if (TO_PLAY.isEmpty()) {
                finish();
                return;
            }
            scene = TO_PLAY.poll();
            stage = new Stage(level, new BlockPos(DISTANCE * ++played, GROUND, 0));
            hasBegun = false;
            waitingSince = System.nanoTime();
            hold(level, true);
        }
        try {
            if (!hasBegun) {
                if (!isLandReady(level)) {
                    stage.assertTrue(System.nanoTime() - waitingSince < LONGEST_WAIT_FOR_LAND, "the land never loads");
                    return;
                }
                hasBegun = true;
                stage.encase();
                scene.play().accept(stage);
            } else {
                stage.play();
            }
            if (stage.isDone()) {
                end(level, null);
            } else if (stage.getTick() > scene.maxTicks()) {
                end(level, "took too long: " + stage.whatIsMissing());
            }
        } catch (SceneException e) {
            end(level, e.getMessage());
        } catch (RuntimeException | Error e) {
            LOGGER.error("Scene {} broke", scene.name(), e);
            end(level, e.toString());
        }
    }

    private static List<ChunkPos> land() {
        ChunkPos from = Game.chunkAt(stage.absolutePos(BlockPos.ZERO));
        ChunkPos to = Game.chunkAt(stage.absolutePos(new BlockPos(Stage.WIDTH - 1, 0, Stage.WIDTH - 1)));
        return ChunkPos.rangeClosed(from, to).toList();
    }

    private static void hold(ServerLevel level, boolean on) {
        land().forEach(chunk -> force(level, chunk, on));
    }

    public static void force(ServerLevel level, ChunkPos chunk, boolean on) {
        BlockPos corner = chunk.getWorldPosition();
        level.setChunkForced(corner.getX() >> 4, corner.getZ() >> 4, on);
    }

    private static boolean isLandReady(ServerLevel level) {
        return land().stream().allMatch(chunk -> level.isPositionEntityTicking(chunk.getWorldPosition()) && level.areEntitiesLoaded(pack(chunk)));
    }

    private static long pack(ChunkPos chunk) {
        //? if >=26.1 {
        return chunk.pack();
        //?} else {
        /*return chunk.toLong();
        *///?}
    }

    private static void end(ServerLevel level, String problem) {
        String result = (problem == null ? "passed " : "FAILED ") + scene.name() + " after " + stage.getTick() + " ticks" + (problem == null ? "" : ": " + problem);
        RESULTS.add(result);
        LOGGER.info("SCENE {}", result);
        if (problem != null) {
            failed++;
        }
        // Nobody walks on into the next scene.
        List<Entity> everyone = new ArrayList<>();
        level.getAllEntities().forEach(everyone::add);
        everyone.forEach(Entity::discard);
        hold(level, false);
        scene = null;
    }

    private static void finish() {
        String summary = "ALL SCENES DONE: " + (played - failed) + " passed, " + failed + " failed";
        LOGGER.info(summary);
        RESULTS.add(summary);
        try {
            Files.write(Path.of("scenes.txt"), RESULTS);
        } catch (IOException e) {
            LOGGER.error("Could not write the results", e);
        }
        Runtime.getRuntime().halt(failed == 0 && played > 0 ? 0 : 1);
    }
}
