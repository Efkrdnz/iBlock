package io.github.efkrdnz.blockphone.item;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

public class PhoneItem extends Item {
    /**
     * Opens the phone screen. Set by the client entrypoint, so this common class never touches
     * client-only code; on a dedicated server it stays a no-op.
     */
    public static Runnable clientOpener = () -> {
    };

    public PhoneItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient()) {
            clientOpener.run();
        }
        return TypedActionResult.success(stack, world.isClient());
    }
}
