package io.github.efkrdnz.blocktech.block;

import com.mojang.serialization.MapCodec;
import io.github.efkrdnz.blocktech.server.TechData;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * A printer. Right-click it with paper or ink (ink sacs or black dye) to load it, and print
 * photos to it from the phone's Print app, from anywhere. Prints come out of the front.
 */
public class PrinterBlock extends BlockWithEntity {
    public static final MapCodec<PrinterBlock> CODEC = createCodec(PrinterBlock::new);
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.createCuboidShape(1, 0, 1, 15, 9, 15);

    public PrinterBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    protected BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new PrinterBlockEntity(pos, state);
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        Devices.placed(world, pos, placer, TechData.Type.PRINTER);
    }

    @Override
    protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        Devices.removed(state, world, pos, newState);
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    @Override
    protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos, PlayerEntity player,
                                             Hand hand, BlockHitResult hit) {
        boolean paper = stack.isOf(Items.PAPER);
        boolean ink = stack.isOf(Items.INK_SAC) || stack.isOf(Items.BLACK_DYE);
        if (!paper && !ink) {
            return ItemActionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!world.isClient() && world.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            int taken = paper ? printer.addPaper(stack.getCount()) : printer.addInk(stack.getCount());
            if (taken > 0) {
                stack.decrementUnlessCreative(taken, player);
                world.playSound(null, pos, SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.BLOCKS, 1f, 1f);
            }
            showStatus(player, printer);
        }
        return ItemActionResult.success(world.isClient());
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (!world.isClient() && world.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            showStatus(player, printer);
        }
        return ActionResult.success(world.isClient());
    }

    private static void showStatus(PlayerEntity player, PrinterBlockEntity printer) {
        player.sendMessage(Text.translatable("tech.blocktech.printer_status", printer.name(), printer.paper(),
                PrinterBlockEntity.MAX_PAPER, printer.ink(), PrinterBlockEntity.MAX_INK), true);
    }
}
