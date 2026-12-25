package dev.fieldframe.neoforge.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * Frame Bolt: use on the side of a chassis that touches another chassis to bolt them into one machine (shared
 * storages, tanks and RF); sneak-use to take a chassis out again. The chassis block handles the use
 * (see {@code BoltLinks}).
 */
public final class FrameBoltItem extends Item {
    public FrameBoltItem(Properties props) {
        super(props);
    }

    /** Sneak-use on a chassis goes to the chassis (sneaking normally skips the block). */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, net.minecraft.world.level.LevelReader level, net.minecraft.core.BlockPos pos,
            net.minecraft.world.entity.player.Player player) {
        return level.getBlockState(pos).getBlock() instanceof dev.fieldframe.neoforge.chassis.ChassisBlock;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tip, TooltipFlag flag) {
        tip.accept(Component.translatable("item.fieldframe.frame_bolt.desc1").withStyle(ChatFormatting.GRAY));
        tip.accept(Component.translatable("item.fieldframe.frame_bolt.desc2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
