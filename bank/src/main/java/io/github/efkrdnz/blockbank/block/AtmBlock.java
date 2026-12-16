package io.github.efkrdnz.blockbank.block;

import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.block.BlockState;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * A cash machine: right-click to pay emeralds into your account or take them out. The screen
 * is client-side; the server checks that the player really stands at an ATM for every request.
 */
public class AtmBlock extends HorizontalFacingBlock {
    public static final MapCodec<AtmBlock> CODEC = createCodec(AtmBlock::new);
    /** How close (in blocks) a player must be to use an ATM. */
    public static final double REACH = 6.0;

    /** Opens the ATM screen. Set by the client entrypoint; a no-op on a dedicated server. */
    public static Consumer<BlockPos> clientOpener = pos -> {
    };

    public AtmBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState().with(FACING, net.minecraft.util.math.Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalFacingBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<net.minecraft.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (world.isClient()) {
            clientOpener.accept(pos.toImmutable());
        }
        return ActionResult.success(world.isClient());
    }
}
