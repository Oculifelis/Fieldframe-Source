package dev.fieldframe.forge.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** The configurator/wrench. All behaviour is in {@code ChassisBlock#use} so it is validated server-side. */
public final class ConfiguratorItem extends Item {
    public ConfiguratorItem(Properties props) {
        super(props);
    }

    /** Sneak-use on a chassis goes to the chassis (sneaking normally skips the block). */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, net.minecraft.world.level.LevelReader level, net.minecraft.core.BlockPos pos,
            net.minecraft.world.entity.player.Player player) {
        return level.getBlockState(pos).getBlock() instanceof dev.fieldframe.forge.chassis.ChassisBlock;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.fieldframe.configurator.desc1").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("item.fieldframe.configurator.desc2").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("item.fieldframe.configurator.desc3").withStyle(ChatFormatting.GRAY));
    }
}
