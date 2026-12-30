package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.ModEntities;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

//? if >=1.21.5 {
import net.minecraft.world.entity.InterpolationHandler;
//?}
//? if >=26.3 {
import net.minecraft.world.entity.LinearInterpolationHandler;
//?}
//? if >=1.21.6 {
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
//?} else {
/*import net.minecraft.nbt.CompoundTag;
*///?}

/** The end of a villager's fishing line. The vanilla one only works for players. */
public final class Bobber extends Entity {
    private static final EntityDataAccessor<Integer> DATA_OWNER = SynchedEntityData.defineId(Bobber.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_BITING = SynchedEntityData.defineId(Bobber.class, EntityDataSerializers.BOOLEAN);
    private static final int FLIGHT_TICKS = 14;
    private static final int LONGEST_LIFE = 1200;
    private static final double FARTHEST_FROM_OWNER = 12;
    /** Where the tip of the rod is, seen from the villager holding it in their folded arms. */
    private static final double TIP_FORWARD = 0.4;
    private static final double TIP_LEFT = 0.2;
    private static final double TIP_UP = 1.43;

    private Vec3 start = Vec3.ZERO;
    private Vec3 target = Vec3.ZERO;

    public Bobber(EntityType<? extends Bobber> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static Bobber cast(ServerLevel level, Villager owner, Vec3 target) {
        Bobber bobber = new Bobber(ModEntities.BOBBER, level);
        bobber.entityData.set(DATA_OWNER, owner.getId());
        bobber.start = rodTip(owner, 1);
        bobber.target = target;
        bobber.setPos(bobber.start);
        level.addFreshEntity(bobber);
        return bobber;
    }

    public static Vec3 rodTip(Villager owner, float partialTicks) {
        double yaw = Math.toRadians(net.minecraft.util.Mth.rotLerp(partialTicks, owner.yBodyRotO, owner.yBodyRot));
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        return owner.getPosition(partialTicks).add(cos * TIP_LEFT - sin * TIP_FORWARD, TIP_UP, sin * TIP_LEFT + cos * TIP_FORWARD);
    }

    public @Nullable Villager owner() {
        return level().getEntity(entityData.get(DATA_OWNER)) instanceof Villager villager ? villager : null;
    }

    public boolean isBiting() {
        return entityData.get(DATA_BITING);
    }

    /** Whether it has landed and is floating, rather than still flying through the air. */
    public boolean isFloating() {
        return tickCount > FLIGHT_TICKS;
    }

    void bite() {
        entityData.set(DATA_BITING, true);
        playSound(SoundEvents.FISHING_BOBBER_SPLASH, 0.25F, 1 + (random.nextFloat() - random.nextFloat()) * 0.4F);
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.BUBBLE, getX(), getY() + 0.1, getZ(), 6, 0.25, 0, 0.25, 0.2);
            level.sendParticles(ParticleTypes.FISHING, getX(), getY() + 0.1, getZ(), 6, 0.25, 0, 0.25, 0.2);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            //? if >=1.21.5 && <26.3 {
            /*interpolation.interpolate();
            *///?}
            return;
        }
        Villager owner = owner();
        if (owner == null || !owner.isAlive() || tickCount > LONGEST_LIFE || !owner.closerThan(this, FARTHEST_FROM_OWNER)) {
            discard();
            return;
        }
        if (tickCount <= FLIGHT_TICKS) {
            double way = (double) tickCount / FLIGHT_TICKS;
            setPos(start.lerp(target, way).add(0, 4 * way * (1 - way), 0));
            if (tickCount == FLIGHT_TICKS) {
                level.sendParticles(ParticleTypes.SPLASH, target.x, target.y + 0.1, target.z, 5, 0.1, 0, 0.1, 0);
            }
        }
    }

    // Glides to where the server says it is. Older versions do that for every entity.
    //? if >=26.3 {
    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this);
    }
    //?} elif >=1.21.5 {
    /*private final InterpolationHandler interpolation = new InterpolationHandler(this);

    @Override
    public InterpolationHandler getInterpolation() {
        return interpolation;
    }
    *///?}

    @Override
    //? if >=1.20.5 {
    protected void defineSynchedData(SynchedEntityData.Builder entityData) {
    //?} else {
    /*protected void defineSynchedData() {
    *///?}
        entityData.define(DATA_OWNER, 0);
        entityData.define(DATA_BITING, false);
    }

    @Override
    //? if >=1.21.3 {
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
    //?} else {
    /*public boolean hurt(DamageSource source, float damage) {
    *///?}
        return false;
    }

    @Override
    //? if >=1.21.6 {
    protected void readAdditionalSaveData(ValueInput input) {
    //?} else {
    /*protected void readAdditionalSaveData(CompoundTag input) {
    *///?}
    }

    @Override
    //? if >=1.21.6 {
    protected void addAdditionalSaveData(ValueOutput output) {
    //?} else {
    /*protected void addAdditionalSaveData(CompoundTag output) {
    *///?}
    }
}
