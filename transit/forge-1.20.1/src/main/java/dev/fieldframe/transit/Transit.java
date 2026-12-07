package dev.fieldframe.transit;

import com.mojang.logging.LogUtils;
import dev.fieldframe.forge.api.FieldframeForgeApi;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Fieldframe Transit: powered travel tubes on Fieldframe's public API. Glass tubes, laid in curves between straight nodes,
 * carry players and mobs between two Tube Mouths; a Tube Drive module on a chassis next to the entrance pays for each trip in RF. There is no stress
 * system. Tubes carry living things only: never items, fluids or power (Fieldframe has no transport network).
 */
@Mod(Transit.MOD_ID)
public final class Transit {
    public static final String MOD_ID = "fieldframe_transit";
    public static final Logger LOG = LogUtils.getLogger();

    public Transit() {
        IEventBus bus = net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        TrContent.register(bus);
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, TransitConfig.SPEC);
        FieldframeForgeApi.onRegisterModules(TubeDrive::register);
        FieldframeForgeApi.onRegisterModules(StopPanel::register);
        TubeTravel.init();

    }
}
