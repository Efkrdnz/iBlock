package io.github.efkrdnz.blocktech.block;

import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** A security camera: where its head points, and whether it sends motion alerts. */
public class SecurityCameraBlockEntity extends DeviceBlockEntity {
    private float yaw;
    private float pitch;
    private boolean aimed;
    private boolean alerts = true;

    public SecurityCameraBlockEntity(BlockPos pos, BlockState state) {
        super(TechBlocks.SECURITY_CAMERA_ENTITY, pos, state);
    }

    public Direction facing() {
        return getCachedState().get(Properties.FACING);
    }

    public float yaw() {
        return aimed ? yaw : CameraMount.defaultYaw(facing());
    }

    public float pitch() {
        return aimed ? pitch : CameraMount.defaultPitch(facing());
    }

    /** Turns the head, within what its mount allows. */
    public void aim(float yaw, float pitch) {
        this.yaw = CameraMount.clampYaw(facing(), yaw);
        this.pitch = CameraMount.clampPitch(facing(), pitch);
        this.aimed = true;
        changed();
    }

    public Vec3d lens() {
        return CameraMount.lens(pos, yaw(), pitch());
    }

    public boolean alerts() {
        return alerts;
    }

    public void setAlerts(boolean alerts) {
        this.alerts = alerts;
        changed();
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        super.writeNbt(nbt, lookup);
        if (aimed) {
            nbt.putFloat("yaw", yaw);
            nbt.putFloat("pitch", pitch);
        }
        nbt.putBoolean("alerts", alerts);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        super.readNbt(nbt, lookup);
        aimed = nbt.contains("yaw");
        yaw = nbt.getFloat("yaw");
        pitch = nbt.getFloat("pitch");
        alerts = !nbt.contains("alerts") || nbt.getBoolean("alerts");
    }
}
