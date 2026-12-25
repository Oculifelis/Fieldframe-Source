package dev.fieldframe.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.fieldframe.core.endertech.ExchangerMode;
import dev.fieldframe.core.endertech.ExchangerPanel;
import dev.fieldframe.core.endertech.ExchangerSettings;
import dev.fieldframe.neoforge.feature.ItemEnergy;
import dev.fieldframe.neoforge.feature.endertech.ExchangerItem;
import dev.fieldframe.neoforge.network.FfNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** Exchanger settings, opened from the held tool. Every change goes to the server as a settings action. */
public final class ExchangerScreen extends Screen {
    private int left, top;

    public ExchangerScreen() {
        super(Component.translatable("fieldframe.exchanger.screen"));
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getMainHandItem().getItem() instanceof ExchangerItem) {
            mc.gui.setScreen(new ExchangerScreen());
        }
    }

    private static ItemStack tool() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
    }

    @Override
    protected void init() {
        left = (width - ExchangerPanel.W) / 2;
        top = (height - ExchangerPanel.H) / 2;
    }

    @Override
    public void tick() {
        if (!(tool().getItem() instanceof ExchangerItem)) {
            onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private ExchangerPanel.View view(ItemStack stack) {
        ExchangerItem ex = (ExchangerItem) stack.getItem();
        ExchangerSettings.Store st = ExchangerItem.store(stack);
        BlockState src = ExchangerItem.source(stack);
        ExchangerMode mode = ExchangerItem.mode(stack);
        boolean[] opts = new boolean[ExchangerSettings.OPTIONS.length];
        List<String> on = new ArrayList<>();
        int pct = ExchangerSettings.fuzzyPct(st);
        for (int i = 0; i < opts.length; i++) {
            String key = ExchangerSettings.OPTIONS[i];
            opts[i] = ExchangerSettings.option(st, key);
            if (opts[i]) {
                on.add(i == 1 ? Component.translatable("fieldframe.exchanger.opt.fuzzy_pct", pct).getString()
                        : Component.translatable("fieldframe.exchanger.opt." + key).getString());
            }
        }
        String[] labels = {
                stack.getHoverName().getString(),
                Component.translatable("fieldframe.exchanger.label.block").getString(),
                Component.translatable("fieldframe.exchanger.label.range").getString(),
                Component.translatable("fieldframe.exchanger.label.mode").getString(),
                Component.translatable("fieldframe.exchanger.label.options").getString(),
                src == null ? Component.translatable("fieldframe.exchanger.none").getString() : src.getBlock().getName().getString(),
                ExchangerItem.modeName(mode).getString(),
                Component.translatable("fieldframe.exchanger.max", ExchangerItem.sizeText(ExchangerSettings.maxRadius(st, ex.tier()))).getString(),
        };
        String summary = on.isEmpty() ? Component.translatable("fieldframe.exchanger.no_options").getString() : String.join(", ", on);
        double energy = ex.capacity() < 0 ? 1 : (double) ItemEnergy.get(stack) / ex.capacity();
        return new ExchangerPanel.View(labels, ExchangerItem.sizeText(ExchangerItem.radius(stack)), mode, opts, pct, energy, summary);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        super.extractRenderState(g, mx, my, pt);
        ItemStack stack = tool();
        if (!(stack.getItem() instanceof ExchangerItem)) {
            return;
        }
        ExchangerPanel.draw(new ExchangerPanel.Canvas() {
            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
                g.fill(x0, y0, x1, y1, argb);
            }

            @Override
            public void text(int x, int y, String s, int argb) {
                g.text(font, s, x, y, argb, true);
            }

            @Override
            public int width(String s) {
                return font.width(s);
            }
        }, left, top, view(stack), mx, my);
        g.item(stack, left + ExchangerPanel.TOOL_ICON[0], top + ExchangerPanel.TOOL_ICON[1]);
        BlockState src = ExchangerItem.source(stack);
        if (src != null) {
            g.item(new ItemStack(src.getBlock()), left + ExchangerPanel.BLOCK_ICON[0], top + ExchangerPanel.BLOCK_ICON[1]);
        }
        String hint = ExchangerPanel.hintAt(mx - left, my - top);
        if (hint != null) {
            g.setTooltipForNextFrame(font, Component.translatable(hint), mx, my);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        int a = ExchangerPanel.actionAt((int) mx - left, (int) my - top);
        if (a == ExchangerPanel.FUZZY_BOX) {
            FfNetwork.FeatureKey.send(ExchangerPanel.fuzzyAction(ExchangerSettings.fuzzyPct(ExchangerItem.store(tool())), button == InputConstants.MOUSE_BUTTON_LEFT));
            click();
            return true;
        }
        if (a != Integer.MIN_VALUE && button == InputConstants.MOUSE_BUTTON_LEFT) {
            FfNetwork.FeatureKey.send(a);
            click();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int a = ExchangerPanel.actionAt((int) mx - left, (int) my - top);
        if (sy == 0) {
            return false;
        }
        if (a == ExchangerPanel.FUZZY_BOX) {
            FfNetwork.FeatureKey.send(ExchangerPanel.fuzzyAction(ExchangerSettings.fuzzyPct(ExchangerItem.store(tool())), sy > 0));
            return true;
        }
        int rx = (int) mx - left, ry = (int) my - top;
        if (ry >= 50 && ry < 66 && rx >= 60 && rx < 144) {
            FfNetwork.FeatureKey.send(sy > 0 ? ExchangerSettings.RADIUS_UP : ExchangerSettings.RADIUS_DOWN);
            return true;
        }
        if (ry >= 71 && ry < 87 && rx >= 60 && rx < 162) {
            FfNetwork.FeatureKey.send(sy > 0 ? ExchangerSettings.MODE_NEXT : ExchangerSettings.MODE_PREV);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (FfClient.EXCHANGER_SCREEN.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
