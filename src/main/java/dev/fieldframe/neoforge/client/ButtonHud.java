package dev.fieldframe.neoforge.client;

import dev.fieldframe.api.module.ButtonLabel;
import dev.fieldframe.neoforge.chassis.ChassisBlock;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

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

    private static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CROSSHAIR, Identifier.fromNamespaceAndPath("fieldframe", "button_label"), ButtonHud::draw);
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

    private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.hud.isHidden() || mc.gui.screen() != null || ModList.get().isLoaded("jade")) {
            return;
        }
        ButtonLabel l = looked();
        if (l == null) {
            return;
        }
        int y = g.guiHeight() / 2 + 8;
        for (String line : wrap(mc.font, text(l).getString(), g.guiWidth() / 2 - 14)) {
            g.text(mc.font, line, g.guiWidth() / 2 + 10, y, 0xFFE0E0E0, true);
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
