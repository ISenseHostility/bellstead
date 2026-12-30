package com.isensehostility.bellstead;

import java.util.function.BiConsumer;

import com.google.common.collect.ImmutableSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;

/** What villagers do for a living. Everything about professions that differs between versions of the game is in here. */
public final class Jobs {
    public static final ResourceKey<VillagerProfession> NONE = vanilla("none");
    public static final ResourceKey<VillagerProfession> NITWIT = vanilla("nitwit");
    public static final ResourceKey<VillagerProfession> ARMORER = vanilla("armorer");
    public static final ResourceKey<VillagerProfession> CLERIC = vanilla("cleric");
    public static final ResourceKey<VillagerProfession> FARMER = vanilla("farmer");
    public static final ResourceKey<VillagerProfession> FISHERMAN = vanilla("fisherman");
    public static final ResourceKey<VillagerProfession> FLETCHER = vanilla("fletcher");
    public static final ResourceKey<VillagerProfession> LEATHERWORKER = vanilla("leatherworker");
    public static final ResourceKey<VillagerProfession> LIBRARIAN = vanilla("librarian");
    public static final ResourceKey<VillagerProfession> MASON = vanilla("mason");
    public static final ResourceKey<VillagerProfession> WEAPONSMITH = vanilla("weaponsmith");
    /** Has no workplace and nothing to sell. The village decides who takes this up. */
    public static final ResourceKey<VillagerProfession> GUARD = ResourceKey.create(Registries.VILLAGER_PROFESSION, Bellstead.id("guard"));

    private Jobs() {
    }

    private static ResourceKey<VillagerProfession> vanilla(String name) {
        return ResourceKey.create(Registries.VILLAGER_PROFESSION, Game.vanilla(name));
    }

    public static void register(BiConsumer<Identifier, VillagerProfession> registry) {
        //? if >=1.21.5 {
        registry.accept(Bellstead.id("guard"), new VillagerProfession(Component.translatable("entity.bellstead.villager.guard"), type -> false, type -> false,
                ImmutableSet.of(), ImmutableSet.of(), SoundEvents.VILLAGER_WORK_WEAPONSMITH, it.unimi.dsi.fastutil.ints.Int2ObjectMaps.emptyMap()));
        //?} else {
        /*registry.accept(Bellstead.id("guard"), new VillagerProfession("guard", type -> false, type -> false,
                ImmutableSet.of(), ImmutableSet.of(), SoundEvents.VILLAGER_WORK_WEAPONSMITH));
        *///?}
    }

    public static Holder<VillagerProfession> of(Villager villager) {
        //? if >=1.21.5 {
        return villager.getVillagerData().profession();
        //?} else {
        /*return BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(villager.getVillagerData().getProfession());
        *///?}
    }

    public static boolean is(Villager villager, ResourceKey<VillagerProfession> job) {
        return of(villager).is(job);
    }

    public static boolean isGuard(Villager villager) {
        return is(villager, GUARD);
    }

    /** Whether they have learned a trade. */
    public static boolean hasTrade(Villager villager) {
        return !is(villager, NONE) && !is(villager, NITWIT);
    }

    /** From novice, 1, to master, 5. */
    public static int level(Villager villager) {
        //? if >=1.21.5 {
        return villager.getVillagerData().level();
        //?} else {
        /*return villager.getVillagerData().getLevel();
        *///?}
    }

    public static Component name(Villager villager) {
        Holder<VillagerProfession> job = of(villager);
        //? if >=1.21.5 {
        return job.value().name();
        //?} else {
        /*Identifier id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(job.value());
        return Component.translatable("entity." + (id.getNamespace().equals("minecraft") ? "minecraft" : id.getNamespace()) + ".villager." + id.getPath());
        *///?}
    }

    public static void set(Villager villager, ResourceKey<VillagerProfession> job, int level) {
        //? if >=1.21.3 {
        set(villager, BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(job), level);
        //?} else {
        /*set(villager, BuiltInRegistries.VILLAGER_PROFESSION.getHolderOrThrow(job), level);
        *///?}
    }

    public static void set(Villager villager, Holder<VillagerProfession> job, int level) {
        //? if >=1.21.5 {
        villager.setVillagerData(villager.getVillagerData().withProfession(job).withLevel(level));
        //?} else {
        /*villager.setVillagerData(villager.getVillagerData().setProfession(job.value()).setLevel(level));
        *///?}
    }

    /** Which part of the world their clothes are from. */
    public static Holder<VillagerType> clothes(Villager villager) {
        //? if >=1.21.5 {
        return villager.getVillagerData().type();
        //?} else {
        /*return BuiltInRegistries.VILLAGER_TYPE.wrapAsHolder(villager.getVillagerData().getType());
        *///?}
    }

    /** What people wear who come from here. */
    public static Holder<VillagerType> clothesOf(ServerLevel level, BlockPos pos) {
        //? if >=1.21.5 {
        return BuiltInRegistries.VILLAGER_TYPE.getOrThrow(VillagerType.byBiome(level.getBiome(pos)));
        //?} else {
        /*return BuiltInRegistries.VILLAGER_TYPE.wrapAsHolder(VillagerType.byBiome(level.getBiome(pos)));
        *///?}
    }

    public static void setClothes(Villager villager, Holder<VillagerType> clothes) {
        //? if >=1.21.5 {
        villager.setVillagerData(villager.getVillagerData().withType(clothes));
        //? if >=26.2 {
        // Or else the game picks other ones when they arrive.
        villager.setVillagerDataFinalized(true);
        //?}
        //?} else {
        /*villager.setVillagerData(villager.getVillagerData().setType(clothes.value()));
        *///?}
    }
}
