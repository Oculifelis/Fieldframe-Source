package dev.fieldframe.frameworks;

import dev.fieldframe.api.id.FfId;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** Tags that decide what the Starcore burns. Defaults ship in data; packs can add or replace entries. */
public final class FwTags {
    public static final TagKey<Item> STARCORE_FUEL_DUST = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, "starcore_fuel_dust"));
    public static final TagKey<Fluid> STARCORE_FUEL = TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, "starcore_fuel"));

    private FwTags() {}

    public static boolean fuelDust(FfId id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()))
                .map(i -> new ItemStack(i).is(STARCORE_FUEL_DUST)).orElse(false);
    }

    public static boolean fuel(FfId id) {
        return BuiltInRegistries.FLUID.getOptional(ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()))
                .map(f -> f.defaultFluidState().is(STARCORE_FUEL)).orElse(false);
    }
}
