package dev.fieldframe.forge.feature.endertech;

import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.core.endertech.EnderTechRules;
import dev.fieldframe.core.endertech.ExchangerMode;
import dev.fieldframe.core.endertech.ExchangerSettings;
import dev.fieldframe.forge.adapter.Dirs;
import dev.fieldframe.forge.feature.ItemEnergy;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.ICapabilityProvider;

import java.util.List;

/**
 * Exchanger (EnderTech): sneak-use a block to choose the replacement, use a block to swap matching blocks in growing
 * rings on that face, shaped by the tool's mode. Settings live on the tool ({@link ExchangerSettings}). RF from the tool, replacement blocks from the inventory, drops back into it.
 */
public final class ExchangerItem extends Item {
    private final EnderTechRules.Tier tier;

    public ExchangerItem(EnderTechRules.Tier tier, Properties p) {
        super(p.stacksTo(1));
        this.tier = tier;
    }

    public EnderTechRules.Tier tier() {
        return tier;
    }

    public long capacity() {
        return tier.creative() ? -1 : tier.capacity;
    }

    @Override
    public ICapabilityProvider initCapabilities(ItemStack stack, CompoundTag nbt) {
        return ItemEnergy.provider(stack, capacity(), tier.receivePerTick);
    }

    public static BlockState source(ItemStack stack) {
        net.minecraft.nbt.CompoundTag t = ItemEnergy.data(stack);
        if (!t.contains("source")) {
            return null;
        }
        return NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), t.getCompound("source"));
    }

    /** The tool's settings as a {@link ExchangerSettings.Store} (reads a fresh copy each call). */
    public static ExchangerSettings.Store store(ItemStack stack) {
        return new ExchangerSettings.Store() {
            @Override
            public boolean has(String key) {
                return ItemEnergy.data(stack).contains(key);
            }

            @Override
            public int get(String key, int def) {
                net.minecraft.nbt.CompoundTag t = ItemEnergy.data(stack);
                return t.contains(key) ? t.getInt(key) : def;
            }

            @Override
            public void put(String key, int value) {
                ItemEnergy.editData(stack, t -> t.putInt(key, value));
            }
        };
    }

    public static EnderTechRules.Tier tierOf(ItemStack stack) {
        return stack.getItem() instanceof ExchangerItem ex ? ex.tier : EnderTechRules.Tier.REDSTONE;
    }

    public static int radius(ItemStack stack) {
        return ExchangerSettings.radius(store(stack), tierOf(stack));
    }

    public static ExchangerMode mode(ItemStack stack) {
        return ExchangerSettings.mode(store(stack), tierOf(stack));
    }

    /** Settings actions from keys and the screen ({@link ExchangerSettings}). Returns the new radius. */
    public static int adjustRadius(ItemStack stack, int action) {
        ExchangerSettings.Store st = store(stack);
        ExchangerSettings.stamp(st, tierOf(stack));
        ExchangerSettings.apply(st, tierOf(stack), action);
        return radius(stack);
    }

    public static void setRadius(ItemStack stack, int r) {
        int max = ExchangerSettings.maxRadius(store(stack), tierOf(stack));
        ItemEnergy.editData(stack, t -> t.putInt(ExchangerSettings.RADIUS, Math.max(1, Math.min(max, r))));
    }

    /** Action-bar line describing what {@code action} just changed. */
    public static Component feedback(ItemStack stack, int action) {
        ExchangerSettings.Store st = store(stack);
        if (action >= ExchangerSettings.OPTION_BASE && action < ExchangerSettings.OPTION_BASE + ExchangerSettings.OPTIONS.length) {
            String key = ExchangerSettings.OPTIONS[action - ExchangerSettings.OPTION_BASE];
            return Component.translatable("fieldframe.exchanger.option_set", Component.translatable("fieldframe.exchanger.opt." + key),
                    Component.translatable(ExchangerSettings.option(st, key) ? "fieldframe.exchanger.on" : "fieldframe.exchanger.off"));
        }
        if (action == ExchangerSettings.MODE_NEXT || action == ExchangerSettings.MODE_PREV) {
            return Component.translatable("fieldframe.exchanger.mode", modeName(mode(stack)));
        }
        if (action >= ExchangerSettings.FUZZY_SET_BASE) {
            return Component.translatable("fieldframe.exchanger.fuzzy_set", ExchangerSettings.fuzzyPct(st));
        }
        return Component.translatable("fieldframe.exchanger.range", sizeText(radius(stack)));
    }

    public static Component modeName(ExchangerMode m) {
        return Component.translatable("fieldframe.exchanger.mode." + m.key);
    }

    public static String sizeText(int radius) {
        int n = ExchangerSettings.size(radius);
        return n + "x" + n;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, net.minecraft.world.entity.Entity holder, int slot, boolean selected) {
        if (!level.isClientSide && level.getGameTime() % 20 == 0 && ExchangerSettings.stale(store(stack), tier)) {
            ExchangerSettings.stamp(store(stack), tier);
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (level.isClientSide || !(ctx.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = ctx.getItemInHand();
        BlockState clicked = level.getBlockState(ctx.getClickedPos());
        if (player.isShiftKeyDown()) {
            if (ExchangerService.selectable(level, ctx.getClickedPos(), clicked, tier)) {
                ItemEnergy.editData(stack, t -> t.put("source", NbtUtils.writeBlockState(ExchangerService.itemState(clicked))));
                player.displayClientMessage(Component.translatable("fieldframe.exchanger.source_set", clicked.getBlock().getName()), true);
            } else {
                player.displayClientMessage(Component.translatable("fieldframe.exchanger.not_selectable"), true);
            }
            return InteractionResult.CONSUME;
        }
        BlockState source = source(stack);
        if (source == null) {
            player.displayClientMessage(Component.translatable("fieldframe.exchanger.no_source"), true);
            return InteractionResult.FAIL;
        }
        if (ExchangerService.itemState(source) == null) {
            player.displayClientMessage(Component.translatable("fieldframe.exchanger.not_selectable"), true);
            return InteractionResult.FAIL;
        }
        WorldDir normal = Dirs.toWorld(ctx.getClickedFace());
        ExchangerSettings.Store st = store(stack);
        ExchangerSettings.stamp(st, tier);
        ExchangerService.Options opts = new ExchangerService.Options(mode(stack), Dirs.toWorld(player.getDirection()),
                ExchangerSettings.option(st, ExchangerSettings.DIRECTIONAL),
                ExchangerSettings.option(st, ExchangerSettings.FUZZY) ? ExchangerSettings.fuzzyPct(st) : 100,
                ExchangerSettings.option(st, ExchangerSettings.DROP), ExchangerSettings.option(st, ExchangerSettings.VOID));
        ExchangerService.queue(player, ctx.getHand(), ctx.getClickedPos(), normal, clicked, source, radius(stack), opts);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(tier.creative()
                ? Component.translatable("fieldframe.energy.infinite").withStyle(ChatFormatting.GRAY)
                : Component.translatable("fieldframe.energy.stored", ItemEnergy.get(stack), tier.capacity).withStyle(ChatFormatting.GRAY));
        BlockState src = source(stack);
        ExchangerSettings.Store st = store(stack);
        tip.add(Component.translatable("fieldframe.exchanger.source",
                src == null ? Component.translatable("fieldframe.exchanger.none") : src.getBlock().getName()).withStyle(ChatFormatting.GREEN));
        tip.add(Component.translatable("fieldframe.exchanger.range_max", sizeText(radius(stack)),
                sizeText(ExchangerSettings.maxRadius(st, tier))).withStyle(ChatFormatting.GREEN));
        tip.add(Component.translatable("fieldframe.exchanger.mode", modeName(mode(stack))).withStyle(ChatFormatting.GREEN));
        List<Component> on = new java.util.ArrayList<>();
        for (String o : ExchangerSettings.OPTIONS) {
            if (ExchangerSettings.option(st, o)) {
                on.add(o.equals(ExchangerSettings.FUZZY)
                        ? Component.translatable("fieldframe.exchanger.opt.fuzzy_pct", ExchangerSettings.fuzzyPct(st))
                        : Component.translatable("fieldframe.exchanger.opt." + o));
            }
        }
        net.minecraft.network.chat.MutableComponent list = Component.empty();
        for (int i = 0; i < on.size(); i++) {
            list.append(i == 0 ? Component.empty() : Component.literal(", ")).append(on.get(i));
        }
        tip.add(Component.translatable("fieldframe.exchanger.options",
                on.isEmpty() ? Component.translatable("fieldframe.exchanger.none") : list).withStyle(ChatFormatting.GREEN));
        tip.add(Component.translatable("fieldframe.exchanger.hint").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return !tier.creative();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return (int) Math.round(13.0 * ItemEnergy.get(stack) / tier.capacity);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x2FB9A6;
    }
}
