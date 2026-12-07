package dev.fieldframe.transit;

import dev.fieldframe.api.FieldframeRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Transit.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TransitKubeChecks {
    private TransitKubeChecks() {}

    @GameTest(template = "tube_line", timeoutTicks = 40)
    public static void scriptsChangeRecipesTagsAndDriveTuning(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        helper.assertTrue(recipes.byKey(ResourceLocation.fromNamespaceAndPath(Transit.MOD_ID, "transit_tube")).isEmpty(), "original tube recipe removed");
        var added = recipes.byKey(ResourceLocation.fromNamespaceAndPath("kubejs", "transit_tube_test")).orElseThrow();
        ItemStack result = added.value().getResultItem(helper.getLevel().registryAccess());
        helper.assertTrue(result.is(TrContent.TUBE_ITEM.get()) && result.getCount() == 2, "replacement recipe returns two tubes");
        var tag = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("kubejs", "transit_test"));
        helper.assertTrue(new ItemStack(TrContent.TUBE_ITEM.get()).is(tag), "script item tag contains the tube");
        double cost = FieldframeRegistry.tunable(FieldframeRegistry.module(TubeDrive.ID), "rf_per_trip");
        helper.assertTrue(cost == 500.0, "script changed Tube Drive cost to 500, got " + cost);
        Transit.LOG.info("TRANSIT KUBEJS PASS: recipe removal, replacement, item tag and drive tuning");
        helper.succeed();
    }
}
