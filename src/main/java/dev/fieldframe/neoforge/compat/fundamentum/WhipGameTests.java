package dev.fieldframe.neoforge.compat.fundamentum;

import com.fundamentum.whip.WhipDefinition;
import com.fundamentum.whip.Whips;
import com.mojang.authlib.GameProfile;
import dev.fieldframe.neoforge.feature.FeatureContent;
import dev.fieldframe.neoforge.feature.ItemEnergy;
import dev.fieldframe.neoforge.feature.endertech.PadBlockEntity;
import dev.fieldframe.neoforge.item.ChargedGearItem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

/** Fieldframe's required-library gear checks run in every GameTest suite. */
public final class WhipGameTests {
    private WhipGameTests() {}

    /**
     * Both whips are Fundamentum whips with their own reach; a charged swing pays its RF and is charged, an empty one
     * swings unpaid without going below zero; a charge pad fills a whip lying on it.
     */
    public static void whipsPayPerSwingAndCharge(GameTestHelper h) {
        ItemStack arc = new ItemStack(FieldWhips.ARC_WHIP.get()), tesla = new ItemStack(FieldWhips.TESLA_WHIP.get());
        WhipDefinition a = Whips.definition(arc), t = Whips.definition(tesla);
        h.assertTrue(a != null && t != null, "both are whips");
        h.assertTrue(t.tuning.length() > a.tuning.length() && t.tuning.damage() > a.tuning.damage(), "tier 2 reaches further and hits harder");

        FakePlayer fp = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[ff-whip-test]"));
        ChargedGearItem item = FieldWhips.TESLA_WHIP.get();
        ItemStack held = item.charged();
        fp.setItemInHand(InteractionHand.MAIN_HAND, held);
        h.assertTrue(Whips.swing(fp), "charged swing starts");
        h.assertTrue(FieldWhips.paid(fp), "charged swing is paid");
        h.assertValueEqual(ItemEnergy.get(fp.getMainHandItem()), (long) (item.charge().capacity() - item.charge().perUse()), "RF after one swing");
        Whips.end(fp);
        h.assertFalse(FieldWhips.paid(fp), "paid flag clears when the swing ends");

        fp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FieldWhips.ARC_WHIP.get()));
        h.assertTrue(Whips.swing(fp), "empty whip still swings");
        h.assertFalse(FieldWhips.paid(fp), "empty swing is unpaid");
        h.assertValueEqual(ItemEnergy.get(fp.getMainHandItem()), 0L, "RF stays at zero");
        Whips.end(fp);

        BlockPos pad = new BlockPos(3, 1, 3);
        h.setBlock(pad, FeatureContent.PADS.get(1).get().defaultBlockState()); // charge_pad_resonant
        PadBlockEntity be = h.getBlockEntity(pad, PadBlockEntity.class);
        be.buffer().receive(100_000, false);
        ItemEntity ie = new ItemEntity(h.getLevel(), h.absolutePos(pad).getX() + 0.5, h.absolutePos(pad).getY() + 1.2,
                h.absolutePos(pad).getZ() + 0.5, new ItemStack(FieldWhips.ARC_WHIP.get()));
        ie.setNoPickUpDelay();
        h.getLevel().addFreshEntity(ie);
        h.succeedWhen(() -> {
            long e = ItemEnergy.get(ie.getItem());
            h.assertTrue(e > 0 && e + be.buffer().stored() == 100_000, "pad charges the whip, conserved: whip " + e + " pad " + be.buffer().stored());
        });
    }

    /** The Graviton Hook's data loads as a three-hook Fundamentum hook with its own texture, and it starts with no field. */
    public static void gravitonHookIsAFundamentumHook(GameTestHelper h) {
        com.fundamentum.hook.Hooks.Def def = com.fundamentum.hook.Hooks.def(new ItemStack(FieldHooks.GRAVITON_HOOK.get()));
        h.assertTrue(def != null, "graviton_hook has a hook definition");
        h.assertValueEqual(def.count(), 3, "hooks out at once");
        h.assertTrue(def.texture() != null && def.texture().getNamespace().equals("fieldframe"), "own hook texture");
        FakePlayer fp = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[ff-hook-test]"));
        h.assertFalse(FieldHooks.floating(fp), "no field without a latched hook");
        h.succeed();
    }

    /** The gear recipes always load, and the Tesla upgrade keeps the Arc Whip's charge, name and custom data. */
    public static void gearRecipesKeepUpgradeState(GameTestHelper h) {
        var level = h.getLevel();
        ItemStack arc = FieldWhips.ARC_WHIP.get().charged();
        arc.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Retained whip"));
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, arc,
                tag -> tag.putString("upgrade_test", "retained"));
        long energy = ItemEnergy.get(arc);
        h.assertTrue(energy > 0, "source whip is charged");
        var kit = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("fieldframe", "reinforced_upgrade_kit"));
        h.assertTrue(kit != null && kit != net.minecraft.world.item.Items.AIR, "upgrade kit is registered");
        java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(kit));
        grid.set(8, arc);
        var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid);
        var recipe = level.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, level);
        h.assertTrue(recipe.isPresent(), "tesla_whip upgrade recipe loads and matches");
        ItemStack result = recipe.get().value().assemble(input);
        h.assertTrue(result.is(FieldWhips.TESLA_WHIP.get()), "upgrade makes a Tesla Whip");
        h.assertValueEqual(ItemEnergy.get(result), energy, "upgrade retains RF");
        h.assertValueEqual(result.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                arc.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "upgrade retains the name");
        h.assertValueEqual(result.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA),
                arc.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA), "upgrade retains custom data");
        h.assertTrue(arc.is(FieldWhips.ARC_WHIP.get()), "craft preview does not change the source");
        for (String name : new String[] {"arc_whip", "graviton_hook"}) {
            boolean found = level.getServer().getRecipeManager().getRecipes().stream()
                    .anyMatch(r -> r.id().identifier().getPath().equals("crafting/" + name));
            h.assertTrue(found, name + " recipe loads without an optional-mod condition");
        }
        h.succeed();
    }
}
