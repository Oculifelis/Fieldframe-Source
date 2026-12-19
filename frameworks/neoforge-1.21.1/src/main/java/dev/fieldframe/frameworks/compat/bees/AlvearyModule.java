package dev.fieldframe.frameworks.compat.bees;

import com.accbdd.complicated_bees.bees.BeeHousingModifier;
import com.accbdd.complicated_bees.bees.gene.enums.EnumTolerance;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * What an item does in an alveary module slot. Read from the {@code fieldframe_frameworks:alveary_module} item data map,
 * so packs can add, change or remove modules:
 * <pre>{ "values": { "mymod:hot_rock": { "temperature": 2, "productivity": 0.9 } } }</pre>
 * Temperature and humidity shift the hive's climate by whole steps (-5..5). Lifespan, productivity, territory and
 * mutation multiply the queen's numbers. Sky lets bees work under a roof, rain in rain, sleep at night.
 */
public record AlvearyModule(int temperature, int humidity, float lifespan, float productivity, float territory,
                            float mutation, boolean sky, boolean rain, boolean sleep) {
    public static final Codec<AlvearyModule> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(-5, 5).optionalFieldOf("temperature", 0).forGetter(AlvearyModule::temperature),
            Codec.intRange(-5, 5).optionalFieldOf("humidity", 0).forGetter(AlvearyModule::humidity),
            Codec.floatRange(0, 64).optionalFieldOf("lifespan", 1f).forGetter(AlvearyModule::lifespan),
            Codec.floatRange(0, 64).optionalFieldOf("productivity", 1f).forGetter(AlvearyModule::productivity),
            Codec.floatRange(0, 64).optionalFieldOf("territory", 1f).forGetter(AlvearyModule::territory),
            Codec.floatRange(0, 64).optionalFieldOf("mutation", 1f).forGetter(AlvearyModule::mutation),
            Codec.BOOL.optionalFieldOf("sky", false).forGetter(AlvearyModule::sky),
            Codec.BOOL.optionalFieldOf("rain", false).forGetter(AlvearyModule::rain),
            Codec.BOOL.optionalFieldOf("sleep", false).forGetter(AlvearyModule::sleep)
    ).apply(i, AlvearyModule::new));

    private static EnumTolerance step(int n) {
        if (n == 0) {
            return EnumTolerance.NONE;
        }
        return EnumTolerance.valueOf((n > 0 ? "UP_" : "DOWN_") + Math.abs(n));
    }

    public BeeHousingModifier modifier() {
        return new BeeHousingModifier(step(temperature), step(humidity), lifespan, productivity, territory, mutation, sky, rain, sleep);
    }

    /** Tooltip lines for a module item. */
    public List<Component> lines() {
        List<Component> out = new ArrayList<>();
        String k = "fieldframe_frameworks.alveary.module.";
        if (temperature != 0) {
            out.add(Component.translatable(k + "temperature", signed(temperature)).withStyle(ChatFormatting.GRAY));
        }
        if (humidity != 0) {
            out.add(Component.translatable(k + "humidity", signed(humidity)).withStyle(ChatFormatting.GRAY));
        }
        times(out, k + "lifespan", lifespan);
        times(out, k + "productivity", productivity);
        times(out, k + "territory", territory);
        times(out, k + "mutation", mutation);
        if (sky) {
            out.add(Component.translatable(k + "sky").withStyle(ChatFormatting.GRAY));
        }
        if (rain) {
            out.add(Component.translatable(k + "rain").withStyle(ChatFormatting.GRAY));
        }
        if (sleep) {
            out.add(Component.translatable(k + "sleep").withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    private static String signed(int n) {
        return n > 0 ? "+" + n : Integer.toString(n);
    }

    private static void times(List<Component> out, String key, float f) {
        if (f != 1f) {
            out.add(Component.translatable(key, String.format("%.2f", f)).withStyle(ChatFormatting.GRAY));
        }
    }
}
