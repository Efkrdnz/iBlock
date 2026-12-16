package io.github.efkrdnz.maidlink.server;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.setting.SettingReader;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.maidlink.MaidLink;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * Everything a maid knows about herself and her surroundings, as JSON for the phone. The
 * phone turns it into words for the AI. Item, block and entity names go as ids, so the phone
 * shows them in its own language.
 */
public final class MaidContext {
    /** How far she looks for creatures and players. */
    static final double SIGHT = 16;
    /** How far she looks for blocks worth mentioning, each way. */
    static final int BLOCK_RADIUS = 6;
    /** Ground and filler that isn't worth mentioning. */
    private static final Set<Block> BORING = Set.of(Blocks.AIR, Blocks.CAVE_AIR, Blocks.VOID_AIR, Blocks.STONE,
            Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.DEEPSLATE, Blocks.SAND, Blocks.GRAVEL, Blocks.NETHERRACK,
            Blocks.WATER, Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE,
            Blocks.TUFF, Blocks.SANDSTONE, Blocks.SNOW, Blocks.BEDROCK, Blocks.END_STONE, Blocks.COARSE_DIRT,
            Blocks.ROOTED_DIRT, Blocks.CLAY, Blocks.MOSS_CARPET, Blocks.FERN, Blocks.LARGE_FERN, Blocks.SEAGRASS,
            Blocks.TALL_SEAGRASS, Blocks.KELP, Blocks.KELP_PLANT, Blocks.SNOW_BLOCK, Blocks.CALCITE,
            Blocks.DRIPSTONE_BLOCK, Blocks.SOUL_SAND, Blocks.SOUL_SOIL, Blocks.BASALT, Blocks.BLACKSTONE,
            Blocks.MAGMA_BLOCK, Blocks.LAVA, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.RED_SAND, Blocks.TERRACOTTA,
            Blocks.ICE, Blocks.PACKED_ICE, Blocks.MUD);

    private MaidContext() {
    }

    /**
     * A snapshot of this maid for her owner's phone. {@code language} is the phone's (such as
     * "en_us"), for her character sheet.
     */
    public static JsonObject snapshot(EntityMaid maid, @Nullable ServerPlayerEntity owner, String language) {
        ServerWorld world = (ServerWorld) maid.getWorld();
        BlockPos pos = maid.getBlockPos();
        JsonObject json = new JsonObject();
        json.addProperty("id", maid.getUuidAsString());
        json.addProperty("name", maid.getName().getString());
        json.addProperty("model", maid.getModelId());
        json.addProperty("live", true);
        json.addProperty("seenAt", System.currentTimeMillis());

        // What she's doing.
        json.addProperty("task", maid.getTask().getUid().toString());
        json.addProperty("schedule", maid.getSchedule().name().toLowerCase(java.util.Locale.ROOT));
        json.addProperty("sitting", maid.isMaidInSittingPose());
        json.addProperty("home", maid.isHomeModeEnable());
        json.addProperty("pickup", maid.isPickup());
        json.addProperty("sleeping", maid.isSleeping());
        json.addProperty("health", round(maid.getHealth()));
        json.addProperty("maxHealth", round(maid.getMaxHealth()));
        json.addProperty("favorability", maid.getFavorability());
        json.addProperty("experience", maid.getExperience());
        json.addProperty("onFire", maid.isOnFire());
        json.addProperty("inWater", maid.isTouchingWater());
        json.addProperty("riding", maid.getVehicle() == null ? ""
                : Registries.ENTITY_TYPE.getId(maid.getVehicle().getType()).toString());

        // Where she is.
        json.addProperty("dim", world.getRegistryKey().getValue().toString());
        json.addProperty("x", pos.getX());
        json.addProperty("y", pos.getY());
        json.addProperty("z", pos.getZ());
        json.addProperty("biome", world.getBiome(pos).getKey().map(k -> k.getValue().toString()).orElse(""));
        json.addProperty("time", world.getTimeOfDay() % 24_000);
        json.addProperty("day", world.getTimeOfDay() / 24_000 + 1);
        json.addProperty("raining", world.isRaining());
        json.addProperty("thunder", world.isThundering());
        json.addProperty("light", world.getLightLevel(pos));
        json.addProperty("sky", world.isSkyVisible(pos.up()));
        if (owner != null) {
            JsonObject you = new JsonObject();
            boolean sameWorld = owner.getWorld() == world;
            you.addProperty("sameDim", sameWorld);
            you.addProperty("name", owner.getGameProfile().getName());
            if (sameWorld) {
                Vec3d to = maid.getPos().subtract(owner.getPos());
                you.addProperty("distance", (int) Math.round(to.length()));
                // Which way she is from the owner, and the owner from her.
                you.addProperty("maidIs", compass(to.x, to.z));
                you.addProperty("canSee", maid.canSee(owner));
            } else {
                you.addProperty("dim", owner.getWorld().getRegistryKey().getValue().toString());
            }
            you.addProperty("health", round(owner.getHealth()));
            you.addProperty("maxHealth", round(owner.getMaxHealth()));
            you.addProperty("food", owner.getHungerManager().getFoodLevel());
            json.add("owner", you);
        }

        // What she has.
        json.add("hands", stacks(List.of(maid.getMainHandStack(), maid.getOffHandStack())));
        List<ItemStack> armor = new ArrayList<>();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            armor.add(maid.getEquippedStack(slot));
        }
        json.add("armor", stacks(armor));
        json.add("baubles", stacks(list(maid.getMaidBauble().getSlots(), maid.getMaidBauble()::getStackInSlot)));
        int slots = maid.getAvailableBackpackInv().getSlots();
        List<ItemStack> backpack = list(slots, maid.getAvailableBackpackInv()::getStackInSlot);
        json.addProperty("slotsUsed", backpack.stream().filter(s -> !s.isEmpty()).count());
        json.addProperty("slotsTotal", slots);
        json.add("inventory", merged(backpack));

        JsonArray effects = new JsonArray();
        for (StatusEffectInstance effect : maid.getStatusEffects()) {
            JsonObject e = new JsonObject();
            e.addProperty("id", effect.getEffectType().getIdAsString());
            e.addProperty("level", effect.getAmplifier() + 1);
            e.addProperty("seconds", effect.isInfinite() ? -1 : effect.getDuration() / 20);
            effects.add(e);
        }
        json.add("effects", effects);

        json.add("nearby", nearby(maid, world));
        json.add("blocks", blocks(world, pos));

        String persona = persona(maid, language);
        if (!persona.isEmpty()) {
            json.addProperty("persona", persona);
        }
        return json;
    }

    /** Her character sheet from Touhou Little Maid, for her model, if it has one. */
    static String persona(EntityMaid maid, String language) {
        try {
            return SettingReader.getSetting(maid.getModelId())
                    .map(setting -> setting.getSetting(maid, language))
                    .orElse("");
        } catch (Throwable e) {
            // A different Touhou Little Maid version: carry on without it.
            MaidLink.LOGGER.debug("No character sheet for {}", maid.getModelId(), e);
            return "";
        }
    }

    private static JsonObject nearby(EntityMaid maid, ServerWorld world) {
        Box area = maid.getBoundingBox().expand(SIGHT);
        Map<String, int[]> hostile = new LinkedHashMap<>();
        Map<String, int[]> animals = new LinkedHashMap<>();
        Map<String, int[]> items = new LinkedHashMap<>();
        JsonArray players = new JsonArray();
        JsonArray maids = new JsonArray();
        for (Entity entity : world.getOtherEntities(maid, area)) {
            int distance = (int) Math.round(entity.distanceTo(maid));
            if (distance > SIGHT) {
                continue;
            }
            String type = Registries.ENTITY_TYPE.getId(entity.getType()).toString();
            if (entity instanceof PlayerEntity player) {
                if (!player.isSpectator()) {
                    players.add(player.getGameProfile().getName());
                }
            } else if (entity instanceof EntityMaid other) {
                maids.add(other.getName().getString());
            } else if (entity instanceof Monster) {
                count(hostile, type, distance);
            } else if (entity instanceof PassiveEntity || entity instanceof LivingEntity) {
                count(animals, type, distance);
            } else if (entity instanceof ItemEntity item) {
                count(items, Registries.ITEM.getId(item.getStack().getItem()).toString(), distance);
            }
        }
        JsonObject json = new JsonObject();
        json.add("hostile", counts(hostile));
        json.add("creatures", counts(animals));
        json.add("items", counts(items));
        json.add("players", players);
        json.add("maids", maids);
        return json;
    }

    private static void count(Map<String, int[]> map, String type, int distance) {
        int[] entry = map.computeIfAbsent(type, k -> new int[]{0, Integer.MAX_VALUE});
        entry[0]++;
        entry[1] = Math.min(entry[1], distance);
    }

    private static JsonArray counts(Map<String, int[]> map) {
        JsonArray out = new JsonArray();
        map.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[1]))
                .limit(8)
                .forEach(e -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("id", e.getKey());
                    o.addProperty("count", e.getValue()[0]);
                    o.addProperty("nearest", e.getValue()[1]);
                    out.add(o);
                });
        return out;
    }

    /** Blocks worth mentioning around her: chests, beds, crops (and whether they're ripe), ores... */
    private static JsonArray blocks(ServerWorld world, BlockPos center) {
        Map<String, int[]> found = new LinkedHashMap<>();
        int ripe = 0;
        int growing = 0;
        for (BlockPos pos : BlockPos.iterate(center.add(-BLOCK_RADIUS, -3, -BLOCK_RADIUS),
                center.add(BLOCK_RADIUS, 3, BLOCK_RADIUS))) {
            BlockState state = world.getBlockState(pos);
            Block block = state.getBlock();
            if (BORING.contains(block) || state.isIn(net.minecraft.registry.tag.BlockTags.LEAVES)
                    || state.isIn(net.minecraft.registry.tag.BlockTags.LOGS)
                    || state.isIn(net.minecraft.registry.tag.BlockTags.FLOWERS)) {
                continue;
            }
            if (block instanceof CropBlock crop) {
                if (crop.isMature(state)) {
                    ripe++;
                } else {
                    growing++;
                }
            }
            int distance = (int) Math.round(Math.sqrt(pos.getSquaredDistance(center)));
            count(found, Registries.BLOCK.getId(block).toString(), distance);
        }
        JsonArray out = new JsonArray();
        found.entrySet().stream()
                // Rare things first: a chest matters more than the hundredth plank.
                .sorted(Comparator.comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[0])
                        .thenComparingInt(e -> e.getValue()[1]))
                .limit(14)
                .forEach(e -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("id", e.getKey());
                    o.addProperty("count", e.getValue()[0]);
                    o.addProperty("nearest", e.getValue()[1]);
                    out.add(o);
                });
        if (ripe + growing > 0) {
            JsonObject crops = new JsonObject();
            crops.addProperty("id", "maidlink:crops");
            crops.addProperty("ripe", ripe);
            crops.addProperty("growing", growing);
            out.add(crops);
        }
        return out;
    }

    private static List<ItemStack> list(int slots, IntFunction<ItemStack> get) {
        List<ItemStack> out = new ArrayList<>(slots);
        for (int i = 0; i < slots; i++) {
            out.add(get.apply(i));
        }
        return out;
    }

    /** Each stack as {id, count, name if renamed}; empty slots left out. */
    private static JsonArray stacks(List<ItemStack> stacks) {
        JsonArray out = new JsonArray();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                out.add(stack(stack, stack.getCount()));
            }
        }
        return out;
    }

    /** The same items added up: "64 + 30 wheat" is "94 wheat". Renamed items stay apart. */
    private static JsonArray merged(List<ItemStack> stacks) {
        Map<String, Object[]> totals = new LinkedHashMap<>();
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            Text name = stack.get(DataComponentTypes.CUSTOM_NAME);
            String key = Registries.ITEM.getId(stack.getItem()) + (name == null ? "" : "|" + name.getString());
            Object[] entry = totals.computeIfAbsent(key, k -> new Object[]{stack, 0});
            entry[1] = (int) entry[1] + stack.getCount();
        }
        JsonArray out = new JsonArray();
        for (Object[] entry : totals.values()) {
            out.add(stack((ItemStack) entry[0], (int) entry[1]));
        }
        return out;
    }

    private static JsonObject stack(ItemStack stack, int count) {
        JsonObject o = new JsonObject();
        o.addProperty("id", Registries.ITEM.getId(stack.getItem()).toString());
        o.addProperty("count", count);
        Text name = stack.get(DataComponentTypes.CUSTOM_NAME);
        if (name != null) {
            o.addProperty("name", name.getString());
        }
        if (stack.isDamageable() && stack.getMaxDamage() > 0) {
            o.addProperty("durability", Math.round(100f * (stack.getMaxDamage() - stack.getDamage()) / stack.getMaxDamage()));
        }
        return o;
    }

    /** "north", "south-east"...: the way to go along (dx, dz). North is -z. */
    static String compass(double dx, double dz) {
        if (dx * dx + dz * dz < 4) {
            return "here";
        }
        double angle = Math.toDegrees(Math.atan2(dx, -dz));
        String[] names = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return names[(int) Math.floorMod(Math.round(angle / 45), 8)];
    }

    private static double round(float value) {
        return Math.round(value * 10) / 10.0;
    }
}
