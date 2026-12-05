package dev.fieldframe.forge.compat;

import java.nio.file.Path;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

/**
 * Railcraft's Coke Oven recipes replaced with Fieldframe's coal coke recipes. They ship as the built-in datapack
 * "mod/fieldframe:packs/railcraft_coke" at the top of the pack order, so the same recipe ids win over Railcraft's own
 * whatever order the mods load in. Added only when Railcraft is present.
 */
public final class RailcraftCokePack {
    public static void init(IEventBus modBus) {
        if (ModList.get().isLoaded("railcraft")) {
            modBus.addListener(RailcraftCokePack::packs);
        }
    }

    private static void packs(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        var file = ModList.get().getModFileById("fieldframe");
        if (file == null) {
            return;
        }
        Path path = file.getFile().findResource("packs/railcraft_coke");
        Pack pack = Pack.readMetaAndCreate("mod/fieldframe:packs/railcraft_coke",
            Component.literal("Fieldframe: Railcraft Coke Oven recipes"), true,
            name -> new PathPackResources(name, path, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) {
            event.addRepositorySource(add -> add.accept(pack));
        }
    }

    private RailcraftCokePack() {}
}
