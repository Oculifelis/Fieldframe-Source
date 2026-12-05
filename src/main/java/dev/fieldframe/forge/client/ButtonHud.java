package dev.fieldframe.forge.client;

import dev.fieldframe.api.module.ButtonLabel;
import dev.fieldframe.forge.chassis.ChassisBlock;
import dev.fieldframe.forge.chassis.ChassisBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

/**
 * While the crosshair is on a module button, a small label beside it says what the button is (a line break in the
 * translated text starts a second line). Hidden when Jade is loaded; its tooltip shows the same text.
 */
public final class ButtonHud {
    private ButtonHud() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(ButtonHud::layers);
    }

    private static void layers(RegisterGuiOverlaysEvent e) {
        e.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "button_label", ButtonHud::draw);
    }

    /** The label under the crosshair, or null. */
    public static ButtonLabel looked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !(mc.level.getBlockEntity(hit.getBlockPos()) instanceof ChassisBlockEntity be)) {
            return null;
        }
        int b = ChassisBlock.buttonAt(hit.getBlockPos(), be, hit);
        return b < 0 ? null : be.buttonLabel(ChassisBlock.localFace(be, hit.getDirection()), b);
    }

    public static Component text(ButtonLabel l) {
        return Component.translatable(l.key(), l.args().toArray());
    }

    private static void draw(ForgeGui gui, GuiGraphics g, float partialTick, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || ModList.get().isLoaded("jade")) {
            return;
        }
        ButtonLabel l = looked();
        if (l == null) {
            return;
        }
        int y = h / 2 + 8;
        for (String line : wrap(mc.font, text(l).getString(), w / 2 - 14)) {
            g.drawString(mc.font, line, w / 2 + 10, y, 0xFFE0E0E0, true);
            y += 10;
        }
    }

    /** Splits {@code s} at its newlines and wraps each line to {@code max} pixels, so a long label stays on screen. */
    static java.util.List<String> wrap(net.minecraft.client.gui.Font font, String s, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String para : s.split("\n")) {
            String line = "";
            for (String word : para.split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && font.width(next) > max) {
                    out.add(line);
                    line = word;
                } else {
                    line = next;
                }
            }
            out.add(line);
        }
        return out;
    }
}
