package dev.fieldframe.frameworks.compat.bees;

import com.accbdd.complicated_bees.bees.GeneticHelper;
import com.accbdd.complicated_bees.bees.gene.GeneLifespan;
import com.accbdd.complicated_bees.bees.gene.enums.EnumLifespan;
import com.accbdd.complicated_bees.item.BeeItem;
import com.accbdd.complicated_bees.port.PortGui;
import com.accbdd.complicated_bees.util.enums.EnumErrorCodes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/** The alveary core's screen, drawn in Fieldframe's blueprint style: a dark grid panel with steel-edged slots. */
public final class AlvearyScreen extends AbstractContainerScreen<AlvearyMenu> {
    private static final int EDGE = 0xFF0B1014;
    private static final int PAPER = 0xFF1E2A33;
    private static final int GRID = 0xFF2C3C48;
    private static final int STEEL = 0xFF5B6770;
    private static final int SLOT = 0xFF121A20;
    private static final int INK = 0xFFD8E4EA;
    private static final int INK_DIM = 0xFF8FA3AF;
    private static final int BAR_X = 16, BAR_Y = 22, BAR_H = 52;

    public AlvearyScreen(AlvearyMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, AlvearyMenu.WIDTH, AlvearyMenu.HEIGHT);
        this.inventoryLabelY = AlvearyMenu.INV_Y - 11;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) {
        super.extractBackground(g, mx, my, partial);
        int x = leftPos;
        int y = topPos;
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, EDGE);
        g.fill(x, y, x + imageWidth, y + imageHeight, PAPER);
        for (int gx = 8; gx < imageWidth; gx += 8) {
            g.fill(x + gx, y, x + gx + 1, y + imageHeight, GRID);
        }
        for (int gy = 8; gy < imageHeight; gy += 8) {
            g.fill(x, y + gy, x + imageWidth, y + gy + 1, GRID);
        }
        g.fill(x, y, x + imageWidth, y + 1, STEEL);
        g.fill(x, y + imageHeight - 1, x + imageWidth, y + imageHeight, STEEL);
        g.fill(x, y, x + 1, y + imageHeight, STEEL);
        g.fill(x + imageWidth - 1, y, x + imageWidth, y + imageHeight, STEEL);
        for (Slot s : menu.slots) {
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, STEEL);
            g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, SLOT);
        }
        statusBar(g, x + BAR_X, y + BAR_Y);
    }

    /** Queen's life left (green), breeding progress (gold) or a problem (red), like the apiary's bar. */
    private void statusBar(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + 4, y + BAR_H + 1, STEEL);
        g.fill(x, y, x + 3, y + BAR_H, SLOT);
        if (menu.hasQueen()) {
            int code = menu.getData().get(2);
            boolean error = code > 0 && code != EnumErrorCodes.ECSTATIC.value;
            if (error) {
                g.fill(x, y, x + 3, y + BAR_H, 0xFFC0392B);
                return;
            }
            int life = ((EnumLifespan) GeneticHelper.getChromosome(menu.getQueen(), true).getGene(GeneLifespan.ID).get()).value;
            int used = scaled(BeeItem.getAge(menu.getQueen()), life);
            g.fill(x, y + used, x + 3, y + BAR_H, code == EnumErrorCodes.ECSTATIC.value ? 0xFFE3B341 : 0xFF5BBF4A);
        } else if (menu.isBreeding()) {
            int done = scaled(menu.getData().get(0), menu.getData().get(1));
            g.fill(x, y + BAR_H - done, x + 3, y + BAR_H, 0xFFE3B341);
        } else if (menu.hasQueue()) {
            g.fill(x, y, x + 3, y + BAR_H, 0xFFC0392B);
        }
    }

    private static int scaled(float progress, float max) {
        return max > 0 && progress > 0 ? Math.min(BAR_H, (int) (progress * BAR_H / max)) : 0;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(font, title, titleLabelX, titleLabelY, INK, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, INK_DIM, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        super.extractRenderState(g, mx, my, partial);
        int rx = mx - leftPos;
        int ry = my - topPos;
        if (menu.hasQueen() && rx >= BAR_X - 1 && rx <= BAR_X + 4 && ry >= BAR_Y - 1 && ry <= BAR_Y + BAR_H) {
            int flags = menu.getData().get(2);
            if (flags > 0) {
                List<Component> lines = new ArrayList<>();
                for (EnumErrorCodes c : EnumErrorCodes.values()) {
                    if ((flags & c.value) != 0) {
                        lines.add(c.detailGetter.apply(menu.getQueen(), menu.getConditions()));
                    }
                }
                PortGui.tooltip(g, font, lines, mx, my);
            } else {
                PortGui.tooltip(g, font, Component.translatable("gui.complicated_bees.error.none"), mx, my);
            }
        }
    }
}
