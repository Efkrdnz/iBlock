package io.github.efkrdnz.blocknpc;

import io.github.efkrdnz.blocknpc.server.Npc;
import io.github.efkrdnz.blocknpc.server.NpcServer;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Util;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * An NPC's body. Who it is, whose it is and what it is doing is its {@link Npc}, which also
 * exists while the body's chunk is not loaded, so it can still text and call from far away.
 */
public class NpcEntity extends PathAwareEntity {
    /** What it does with its phone; the phone is in its hand unless NONE. */
    public enum Pose {
        NONE, TEXTING, CALL, VIDEO, PHOTO
    }

    private static final TrackedData<Integer> POSE_ID = DataTracker.registerData(NpcEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Optional<UUID>> NPC_ID = DataTracker.registerData(NpcEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
    private static final Pose[] POSES = Pose.values();
    private static final float LOOK_RANGE = 12.0F;

    /** Who it keeps looking at (during a call or a photo); null to look at whoever is near. */
    @Nullable
    private Entity watching;

    public NpcEntity(EntityType<? extends NpcEntity> type, World world) {
        super(type, world);
        setPersistent();
        setCustomNameVisible(true);
        setEquipmentDropChance(EquipmentSlot.MAINHAND, 0);
        if (getNavigation() instanceof MobNavigation navigation) {
            navigation.setCanPathThroughDoors(true);
            navigation.setCanEnterOpenDoors(true);
        }
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new LookAtEntityGoal(this, PlayerEntity.class, LOOK_RANGE, 1.0F));
        goalSelector.add(2, new WanderAroundFarGoal(this, 0.8) {
            @Override
            public boolean canStart() {
                Npc npc = npc();
                return npc != null && npc.wandering() && super.canStart();
            }

            @Override
            public boolean shouldContinue() {
                Npc npc = npc();
                return npc != null && npc.wandering() && super.shouldContinue();
            }
        });
        goalSelector.add(3, new LookAroundGoal(this));
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(POSE_ID, 0);
        builder.add(NPC_ID, Optional.empty());
    }

    /** Whose body this is: the NPC's id on the phone. */
    public UUID npcId() {
        return dataTracker.get(NPC_ID).orElse(Util.NIL_UUID);
    }

    public void setNpc(UUID id) {
        dataTracker.set(NPC_ID, Optional.of(id));
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putUuid("npc", npcId());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.containsUuid("npc")) {
            setNpc(nbt.getUuid("npc"));
        }
    }

    @Nullable
    private Npc npc() {
        Npc npc = NpcServer.get(npcId());
        return npc != null && npc.isBody(getUuid()) ? npc : null;
    }

    public Pose phonePose() {
        return POSES[Math.floorMod(dataTracker.get(POSE_ID), POSES.length)];
    }

    /** Takes the phone out, or puts it away. */
    public void setPhonePose(Pose pose) {
        if (phonePose() != pose) {
            dataTracker.set(POSE_ID, pose.ordinal());
            equipStack(EquipmentSlot.MAINHAND, pose == Pose.NONE ? ItemStack.EMPTY : new ItemStack(PhoneItems.PHONE));
        }
    }

    public void watch(@Nullable Entity target) {
        watching = target;
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (npc() == null) {
            discard(); // It was removed, or got a new body, while this one's chunk was not loaded.
            return;
        }
        if (watching != null && !watching.isRemoved() && watching.getWorld() == getWorld()) {
            getLookControl().lookAt(watching, 30.0F, getMaxLookPitchChange());
            if (getNavigation().isIdle()) {
                // Turn all of it, not just the head.
                setBodyYaw(getHeadYaw());
            }
        }
    }

    /** Nothing hurts them but /kill and the void, so a creeper can't end your friendship. */
    @Override
    public boolean damage(DamageSource source, float amount) {
        return source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.damage(source, amount);
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && getWorld() instanceof ServerWorld world) {
            NpcServer.bodyGone(world.getServer(), npcId(), getUuid());
        }
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }
}
