package io.github.efkrdnz.blocktech.block;

import com.mojang.serialization.MapCodec;
import io.github.efkrdnz.blocktech.server.TechData;
import java.util.EnumMap;
import java.util.Map;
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
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * A security camera. It is fixed to the face it was placed against (FACING points away from
 * it): a wall, the floor or the ceiling, and that decides how far it can turn.
 */
public class SecurityCameraBlock extends BlockWithEntity {
    public static final MapCodec<SecurityCameraBlock> CODEC = createCodec(SecurityCameraBlock::new);
    public static final DirectionProperty FACING = Properties.FACING;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        VoxelShape head = Block.createCuboidShape(4, 4, 4, 12, 12, 12);
        SHAPES.put(Direction.NORTH, VoxelShapes.union(head, Block.createCuboidShape(5, 5, 12, 11, 11, 16)));
        SHAPES.put(Direction.SOUTH, VoxelShapes.union(head, Block.createCuboidShape(5, 5, 0, 11, 11, 4)));
        SHAPES.put(Direction.WEST, VoxelShapes.union(head, Block.createCuboidShape(12, 5, 5, 16, 11, 11)));
        SHAPES.put(Direction.EAST, VoxelShapes.union(head, Block.createCuboidShape(0, 5, 5, 4, 11, 11)));
        SHAPES.put(Direction.UP, VoxelShapes.union(head, Block.createCuboidShape(5, 0, 5, 11, 4, 11)));
        SHAPES.put(Direction.DOWN, VoxelShapes.union(head, Block.createCuboidShape(5, 12, 5, 11, 16, 11)));
    }

    public SecurityCameraBlock(Settings settings) {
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
        return getDefaultState().with(FACING, ctx.getSide());
    }

    @Override
    protected BlockRenderType getRenderType(BlockState state) {
        // The mount is a normal model; the head that turns is drawn by the block entity renderer.
        return BlockRenderType.MODEL;
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPES.get(state.get(FACING));
    }

    @Nullable
    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SecurityCameraBlockEntity(pos, state);
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        Devices.placed(world, pos, placer, TechData.Type.CAMERA);
    }

    @Override
    protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        Devices.removed(state, world, pos, newState);
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (!world.isClient() && !Devices.notYours(world, pos, player)
                && world.getBlockEntity(pos) instanceof SecurityCameraBlockEntity camera) {
            player.sendMessage(Text.translatable("tech.blocktech.camera_hint", camera.name()), true);
        }
        return ActionResult.success(world.isClient());
    }
}
