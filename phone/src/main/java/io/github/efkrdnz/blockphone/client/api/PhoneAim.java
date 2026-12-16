package io.github.efkrdnz.blockphone.client.api;

import io.github.efkrdnz.blockphone.item.PhoneItems;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * Pointing the phone at something: the arm holding it lowers and reaches out towards a point
 * in the world, in first person and on the player model that others see. Add-ons decide who
 * points where (a hacker at their target, say) by registering an {@link Aimer}; the phone eases
 * in and out of the pose. Only players holding a phone point it.
 */
public final class PhoneAim {
    /** Says where a player is pointing their phone. */
    public interface Aimer {
        /** The point {@code player} is pointing their phone at, or null for none. */
        @Nullable
        Vec3d aim(PlayerEntity player);

        /**
         * Paints the screen of the phone in your hand while you point it, filling {@code w} by
         * {@code h}; false to leave the screen as it is.
         */
        default boolean paintScreen(DrawContext ctx, int w, int h) {
            return false;
        }
    }

    /** Ticks to ease all the way in or out. */
    private static final float EASE_TICKS = 6;

    private static final List<Aimer> aimers = new ArrayList<>();
    /** Per player: the point, and how far into the pose (now and last tick). */
    private static final Int2ObjectOpenHashMap<State> states = new Int2ObjectOpenHashMap<>();

    private static final class State {
        Vec3d point;
        float amount;
        float last;
        @Nullable
        Aimer by;

        State(Vec3d point) {
            this.point = point;
        }
    }

    private PhoneAim() {
    }

    public static void register(Aimer aimer) {
        aimers.add(aimer);
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client));
    }

    private static void tick(MinecraftClient client) {
        if (client.world == null) {
            states.clear();
            return;
        }
        for (PlayerEntity player : client.world.getPlayers()) {
            Vec3d point = null;
            Aimer by = null;
            if (holdsPhone(player)) {
                for (Aimer aimer : aimers) {
                    point = aimer.aim(player);
                    if (point != null) {
                        by = aimer;
                        break;
                    }
                }
            }
            State state = states.get(player.getId());
            if (state == null) {
                if (point == null) {
                    continue;
                }
                state = new State(point);
                states.put(player.getId(), state);
            }
            state.last = state.amount;
            if (point != null) {
                state.point = point; // When it ends, the arm lowers from where it last pointed.
                state.by = by;
            }
            state.amount = MathHelper.clamp(state.amount + (point != null ? 1 : -1) / EASE_TICKS, 0, 1);
        }
        states.int2ObjectEntrySet().removeIf(e -> e.getValue().amount <= 0 && e.getValue().last <= 0
                || client.world.getEntityById(e.getIntKey()) == null);
    }

    private static boolean holdsPhone(PlayerEntity player) {
        return player.getMainHandStack().isOf(PhoneItems.PHONE) || player.getOffHandStack().isOf(PhoneItems.PHONE);
    }

    /** How far {@code entity} is into pointing their phone, 0 to 1, eased. */
    public static float amount(LivingEntity entity, float tickDelta) {
        State state = states.get(entity.getId());
        if (state == null) {
            return 0;
        }
        float t = MathHelper.lerp(tickDelta, state.last, state.amount);
        return t * t * (3 - 2 * t);
    }

    /** Where {@code entity} points (or last pointed) their phone, or null. */
    @Nullable
    public static Vec3d point(LivingEntity entity) {
        State state = states.get(entity.getId());
        return state == null ? null : state.point;
    }

    /**
     * Where the point is, as seen from {@code entity}'s eyes: {yaw, pitch} in degrees, relative
     * to where they look (positive yaw to the right, positive pitch downwards).
     */
    public static float[] relative(LivingEntity entity, Vec3d point, float tickDelta, boolean fromBody) {
        Vec3d eye = entity.getCameraPosVec(tickDelta);
        Vec3d to = point.subtract(eye);
        float yaw = (float) (MathHelper.atan2(to.z, to.x) * MathHelper.DEGREES_PER_RADIAN) - 90.0F;
        float pitch = (float) -(MathHelper.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * MathHelper.DEGREES_PER_RADIAN);
        float lookYaw = fromBody ? MathHelper.lerp(tickDelta, entity.prevBodyYaw, entity.bodyYaw) : entity.getYaw(tickDelta);
        float lookPitch = fromBody ? 0 : entity.getPitch(tickDelta);
        return new float[] {MathHelper.wrapDegrees(yaw - lookYaw), pitch - lookPitch};
    }

    /** Lets the aimer that has you pointing paint your phone's screen. True if it did. */
    public static boolean paintScreen(PlayerEntity you, DrawContext ctx, int w, int h) {
        State state = states.get(you.getId());
        return state != null && state.amount > 0 && state.by != null && state.by.paintScreen(ctx, w, h);
    }
}
