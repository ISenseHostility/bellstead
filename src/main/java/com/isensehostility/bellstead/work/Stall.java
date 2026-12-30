package com.isensehostility.bellstead.work;

import java.util.List;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.village.Market;

import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

//? if >=1.21.6 {
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
//?} else {
/*import net.minecraft.nbt.CompoundTag;
*///?}

/**
 * A market stall. It is not made of blocks, so it never changes the world: it is there while its owner is selling, and is
 * never saved.
 */
public final class Stall extends Entity {
    public static final int GOODS_SHOWN = 3;
    private static final EntityDataAccessor<Integer> DATA_SELLER = SynchedEntityData.defineId(Stall.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_COLOR = SynchedEntityData.defineId(Stall.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockState> DATA_WOOD = SynchedEntityData.defineId(Stall.class, EntityDataSerializers.BLOCK_STATE);
    private static final List<EntityDataAccessor<ItemStack>> DATA_GOODS = List.of(
            SynchedEntityData.defineId(Stall.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(Stall.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(Stall.class, EntityDataSerializers.ITEM_STACK));
    /** How long the stall waits for a seller who walked off. */
    private static final int LONGEST_BREAK = 600;
    private static final double HALF_WIDTH = 1;
    private static final double HALF_DEPTH = 0.4;
    private static final double COUNTER_HEIGHT = 1;

    private long keepUntil;
    private int ageWhenSeen;

    public Stall(EntityType<? extends Stall> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static Stall setUp(ServerLevel level, Villager seller, Market.Place place, DyeColor color, BlockState wood) {
        Stall stall = new Stall(ModEntities.STALL, level);
        stall.entityData.set(DATA_SELLER, seller.getId());
        stall.entityData.set(DATA_COLOR, color.getId());
        stall.entityData.set(DATA_WOOD, wood);
        BlockState ground = level.getBlockState(place.counter().below());
        double height = ground.getCollisionShape(level, place.counter().below()).max(Direction.Axis.Y);
        Game.place(stall, Vec3.atBottomCenterOf(place.counter()).add(0, Math.min(height, 1) - 1, 0), place.front().toYRot());
        stall.keep(level.getGameTime());
        level.addFreshEntity(stall);
        stall.playSound(Game.placingSound(level, wood), 0.7F, 0.9F);
        return stall;
    }

    void keep(long now) {
        keepUntil = now + LONGEST_BREAK;
    }

    void takeDown() {
        if (level() instanceof ServerLevel level) {
            playSound(Game.breakingSound(level, wood()), 0.5F, 0.9F);
        }
        discard();
    }

    void show(List<ItemStack> goods) {
        for (int i = 0; i < GOODS_SHOWN; i++) {
            ItemStack stack = i < goods.size() ? goods.get(i) : ItemStack.EMPTY;
            if (!ItemStack.matches(entityData.get(DATA_GOODS.get(i)), stack)) {
                entityData.set(DATA_GOODS.get(i), stack.copy());
            }
        }
    }

    public List<ItemStack> goods() {
        return DATA_GOODS.stream().map(entityData::get).toList();
    }

    public DyeColor color() {
        return DyeColor.byId(entityData.get(DATA_COLOR));
    }

    /** The fence that holds up the roof. */
    public BlockState wood() {
        return entityData.get(DATA_WOOD);
    }

    public @Nullable Villager seller() {
        return level().getEntity(entityData.get(DATA_SELLER)) instanceof Villager villager ? villager : null;
    }

    /** How long it has been standing here, also for those who only just came into sight of it. */
    public int age() {
        return ageWhenSeen + tickCount;
    }

    //? if >=1.21 {
    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity tracker) {
        return new ClientboundAddEntityPacket(this, tracker, tickCount);
    }
    //?} else {
    /*@Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return new ClientboundAddEntityPacket(this, tickCount);
    }
    *///?}

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        ageWhenSeen = packet.getData();
    }

    @Override
    public void tick() {
        super.tick();
        // The game works out the box before it knows which way the stall faces.
        setBoundingBox(makeBoundingBox());
        if (level() instanceof ServerLevel level) {
            Villager seller = seller();
            if (seller == null || !seller.isAlive() || level.getGameTime() > keepUntil || Market.timeOfDay(level) > Market.CLOSES
                    || Market.timeOfDay(level) < Market.GET_READY) {
                takeDown();
            }
        }
    }

    @Override
    //? if >=26.1 {
    protected AABB makeBoundingBox(Vec3 position) {
    //?} else {
    /*protected AABB makeBoundingBox() {
        Vec3 position = position();
    *///?}
        boolean alongX = Direction.fromYRot(getYRot()).getAxis() == Direction.Axis.Z;
        double x = alongX ? HALF_WIDTH : HALF_DEPTH;
        double z = alongX ? HALF_DEPTH : HALF_WIDTH;
        return new AABB(position.x - x, position.y, position.z - z, position.x + x, position.y + COUNTER_HEIGHT, position.z + z);
    }

    /** Players cannot walk through the counter. Everyone else can, because they would not find a way around it. */
    public static boolean isInTheWayOf(@Nullable Entity other) {
        return other instanceof Player;
    }

    // Older versions do not say who wants to know. There, a mixin asks.
    //? if >=26.1 {
    @Override
    public boolean canBeCollidedWith(@Nullable Entity other) {
        return isInTheWayOf(other);
    }
    //?} else {
    /*@Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(0.5, 0, 0.5).expandTowards(0, 2, 0);
    }
    *///?}

    @Override
    public boolean isPickable() {
        return true;
    }

    /** Using the stall is the same as talking to whoever is behind it. */
    @Override
    //? if >=26.1 {
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        Villager seller = seller();
        return seller == null || !seller.closerThan(this, 3) ? InteractionResult.PASS : seller.interact(player, hand, location);
    }
    //?} else {
    /*public InteractionResult interact(Player player, InteractionHand hand) {
        Villager seller = seller();
        return seller == null || !seller.closerThan(this, 3) ? InteractionResult.PASS : seller.interact(player, hand);
    }
    *///?}

    @Override
    public boolean skipAttackInteraction(Entity source) {
        return true;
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
    //? if >=1.20.5 {
    protected void defineSynchedData(SynchedEntityData.Builder entityData) {
    //?} else {
    /*protected void defineSynchedData() {
    *///?}
        entityData.define(DATA_SELLER, 0);
        entityData.define(DATA_COLOR, 0);
        entityData.define(DATA_WOOD, Blocks.OAK_FENCE.defaultBlockState());
        DATA_GOODS.forEach(goods -> entityData.define(goods, ItemStack.EMPTY));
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
