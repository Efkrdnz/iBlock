package io.github.efkrdnz.blocktech.server;

import io.github.efkrdnz.blocktech.block.PrinterBlock;
import io.github.efkrdnz.blocktech.net.TechPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.MapColor;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Turns pictures into maps. The phone already converted the photo to map colours, one
 * 128 × 128 tile per map; here they become locked maps, which show the picture in the hand
 * and in item frames, and come out of the front of the printer.
 */
public final class Printing {
    private Printing() {
    }

    /** Whether every byte is a colour a map can show (not transparent, a real colour). */
    public static boolean validColors(byte[] colors) {
        if (colors.length != TechPayloads.TILE_BYTES) {
            return false;
        }
        for (byte b : colors) {
            int id = (b & 0xFF) >> 2;
            if (id == 0 || MapColor.get(id).id != id) {
                return false;
            }
        }
        return true;
    }

    /** Makes one map per tile, in reading order (left to right, top to bottom). */
    public static List<ItemStack> makeMaps(ServerWorld world, byte[][] tiles, int cols, int rows) {
        List<ItemStack> maps = new ArrayList<>();
        for (int i = 0; i < tiles.length; i++) {
            MapIdComponent id = world.increaseAndGetMapId();
            MapState state = MapState.of((byte) 0, true, world.getRegistryKey());
            System.arraycopy(tiles[i], 0, state.colors, 0, TechPayloads.TILE_BYTES);
            state.markDirty();
            world.putMapState(id, state);
            ItemStack stack = new ItemStack(Items.FILLED_MAP);
            stack.set(DataComponentTypes.MAP_ID, id);
            Text name = tiles.length == 1 ? Text.translatable("tech.blocktech.print.photo")
                    : Text.translatable("tech.blocktech.print.piece", piece(i, cols, rows));
            stack.set(DataComponentTypes.ITEM_NAME, name);
            maps.add(stack);
        }
        return maps;
    }

    /** "top left", "bottom right"... so a poster is easy to put together in item frames. */
    private static Text piece(int index, int cols, int rows) {
        int col = index % cols;
        int row = index / cols;
        String vertical = rows == 1 ? "" : row == 0 ? "top" : "bottom";
        String horizontal = cols == 1 ? "" : col == 0 ? "left" : "right";
        String key = vertical.isEmpty() ? horizontal : horizontal.isEmpty() ? vertical : vertical + "_" + horizontal;
        return Text.translatable("tech.blocktech.print.piece." + key);
    }

    /** Drops the prints out of the printer's front, gently. */
    public static void eject(ServerWorld world, BlockPos printer, Direction facing, List<ItemStack> prints) {
        Vec3d out = Vec3d.ofCenter(printer).add(facing.getOffsetX() * 0.6, -0.2, facing.getOffsetZ() * 0.6);
        for (ItemStack print : prints) {
            ItemEntity item = new ItemEntity(world, out.x, out.y, out.z, print,
                    facing.getOffsetX() * 0.08, 0.05, facing.getOffsetZ() * 0.08);
            item.setToDefaultPickupDelay();
            world.spawnEntity(item);
        }
    }

    public static Direction facing(ServerWorld world, BlockPos printer) {
        return world.getBlockState(printer).get(PrinterBlock.FACING);
    }
}
