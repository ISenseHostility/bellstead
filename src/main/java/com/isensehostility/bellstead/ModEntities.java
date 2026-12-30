package com.isensehostility.bellstead;

import java.util.function.BiConsumer;

import com.isensehostility.bellstead.work.Bobber;
import com.isensehostility.bellstead.work.Stall;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final Identifier BOBBER_ID = Bellstead.id("bobber");
    public static final Identifier STALL_ID = Bellstead.id("stall");
    public static EntityType<Bobber> BOBBER;
    public static EntityType<Stall> STALL;

    private ModEntities() {
    }

    public static void register(BiConsumer<Identifier, EntityType<?>> registry) {
        BOBBER = add(registry, BOBBER_ID, EntityType.Builder.<Bobber>of(Bobber::new, MobCategory.MISC).noSave().noSummon()
                .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(1));
        STALL = add(registry, STALL_ID, EntityType.Builder.<Stall>of(Stall::new, MobCategory.MISC).noSave().noSummon()
                .sized(2, 1).clientTrackingRange(6).updateInterval(20));
    }

    private static <T extends Entity> EntityType<T> add(BiConsumer<Identifier, EntityType<?>> registry, Identifier id, EntityType.Builder<T> builder) {
        //? if >=1.21.3 {
        EntityType<T> type = builder.noLootTable().build(ResourceKey.create(Registries.ENTITY_TYPE, id));
        //?} else {
        /*EntityType<T> type = builder.build(id.toString());
        *///?}
        registry.accept(id, type);
        return type;
    }
}
