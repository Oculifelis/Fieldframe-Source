package dev.fieldframe.frameworks.compat.bees;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client side of the alveary: its screen, and what a module does in the item tooltip. */
public final class AlvearyClient {
    private AlvearyClient() {
    }

    public static void init(IEventBus bus) {
        bus.addListener((RegisterMenuScreensEvent e) -> e.register(Alveary.MENU.get(), AlvearyScreen::new));
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            AlvearyModule m = Alveary.module(e.getItemStack());
            if (m != null) {
                e.getToolTip().add(Component.translatable("fieldframe_frameworks.alveary.module").withStyle(ChatFormatting.GOLD));
                e.getToolTip().addAll(m.lines());
            }
        });
    }
}
