package io.github.efkrdnz.blocktech.block;

import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;

/** A printer: sheets of paper and ink loaded into it. Each printed map uses one of each. */
public class PrinterBlockEntity extends DeviceBlockEntity {
    public static final int MAX_PAPER = 64;
    public static final int MAX_INK = 64;
    /** Prints one ink sac (or black dye) is good for. */
    public static final int INK_PER_ITEM = 8;

    private int paper;
    private int ink;

    public PrinterBlockEntity(BlockPos pos, BlockState state) {
        super(TechBlocks.PRINTER_ENTITY, pos, state);
    }

    public int paper() {
        return paper;
    }

    public int ink() {
        return ink;
    }

    /** Adds paper, as much as fits; returns how many sheets were taken. */
    public int addPaper(int sheets) {
        int taken = Math.max(0, Math.min(sheets, MAX_PAPER - paper));
        paper += taken;
        changed();
        return taken;
    }

    /** Adds ink items, as many as fit; returns how many items were taken. */
    public int addInk(int items) {
        int taken = Math.max(0, Math.min(items, (MAX_INK - ink) / INK_PER_ITEM));
        ink += taken * INK_PER_ITEM;
        changed();
        return taken;
    }

    /** Uses supplies for {@code pages} maps; false, changing nothing, if there aren't enough. */
    public boolean use(int pages) {
        if (paper < pages || ink < pages) {
            return false;
        }
        paper -= pages;
        ink -= pages;
        changed();
        return true;
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        super.writeNbt(nbt, lookup);
        nbt.putInt("paper", paper);
        nbt.putInt("ink", ink);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        super.readNbt(nbt, lookup);
        paper = nbt.getInt("paper");
        ink = nbt.getInt("ink");
    }
}
