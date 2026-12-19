package dev.fieldframe.frameworks.compat.jade;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.fieldframe.frameworks.FrameCoreBlock;
import dev.fieldframe.frameworks.FrameCoreEntity;
import dev.fieldframe.frameworks.Frameworks;
import dev.fieldframe.frameworks.GantryControllerBlock;
import dev.fieldframe.frameworks.GantryControllerEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.List;

/**
 * Jade integration (loaded by Jade only). The Gantry Controller and the Frame Core show the same lines their right-click
 * report prints: formed size, program and status for the gantry; size, storage, Starcore, Arc Furnace and Foundry state
 * for the frame. The server encodes those lines as translation keys and arguments and the client rebuilds them, so they
 * show in the player's own language.
 */
@WailaPlugin(Frameworks.MOD_ID)
public final class FrameworksJadePlugin implements IWailaPlugin {
    static final ResourceLocation GANTRY = ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, "gantry");
    static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, "frame");
    static final ResourceLocation GANTRY_DATA = ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, "gantry_data");
    static final ResourceLocation FRAME_DATA = ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, "frame_data");

    @Override
    public void register(IWailaCommonRegistration r) {
        r.registerBlockDataProvider(Data.GANTRY, GantryControllerEntity.class);
        r.registerBlockDataProvider(Data.FRAME, FrameCoreEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration r) {
        r.registerBlockComponent(Lines.GANTRY, GantryControllerBlock.class);
        r.registerBlockComponent(Lines.FRAME, FrameCoreBlock.class);
    }

    /** Server side: the report lines, sent to the client (Jade 1.21.6+ needs separate data and client providers). */
    enum Data implements IServerDataProvider<BlockAccessor> {
        GANTRY(GANTRY_DATA), FRAME(FRAME_DATA);

        private final ResourceLocation uid;

        Data(ResourceLocation uid) {
            this.uid = uid;
        }

        @Override
        public ResourceLocation getUid() {
            return uid;
        }

        @Override
        public void appendServerData(CompoundTag tag, BlockAccessor a) {
            List<Component> lines = a.getBlockEntity() instanceof GantryControllerEntity g ? g.describeLines()
                    : a.getBlockEntity() instanceof FrameCoreEntity f ? f.describeLines() : List.of();
            JsonArray out = new JsonArray();
            lines.forEach(l -> out.add(LineCodec.encode(l)));
            tag.putString("ff_lines", out.toString());
        }
    }

    /** Client side: rebuilds the lines sent by {@link Data}. */
    enum Lines implements IBlockComponentProvider {
        GANTRY(FrameworksJadePlugin.GANTRY), FRAME(FrameworksJadePlugin.FRAME);

        private final ResourceLocation uid;

        Lines(ResourceLocation uid) {
            this.uid = uid;
        }

        @Override
        public ResourceLocation getUid() {
            return uid;
        }

        @Override
        public void appendTooltip(ITooltip t, BlockAccessor a, IPluginConfig config) {
            String raw = a.getServerData().getString("ff_lines");
            if (raw.isEmpty()) {
                return;
            }
            for (JsonElement e : JsonParser.parseString(raw).getAsJsonArray()) {
                Object line = LineCodec.decode(e);
                t.add(line instanceof Component c ? c : Component.literal(line.toString()));
            }
        }
    }
}
