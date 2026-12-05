package dev.fieldframe.neoforge.test;

import dev.fieldframe.neoforge.chassis.FieldKitRuntime;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.resources.Identifier;
import top.theillusivec4.curios.api.CuriosApi;


public final class CuriosKitCheck {
    private CuriosKitCheck() {
    }


    public static void kitWornInCuriosBelt(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack kit = new ItemStack(FfContent.FIELD_KIT.get());
        h.assertTrue(kit.is(TagKey.create(Registries.ITEM, Identifier.parse("curios:belt"))), "Field Kit is not tagged curios:belt");
        var inv = CuriosApi.getCuriosInventory(p).orElse(null);
        h.assertTrue(inv != null, "mock player has no Curios inventory");
        var playerSlots = CuriosApi.getPlayerSlots(h.getLevel()).keySet();
        h.assertTrue(playerSlots.contains("belt"), "belt is not a player slot type; player slots " + playerSlots);
        h.assertTrue(playerSlots.contains("hook"), "hook is not a player slot type; player slots " + playerSlots);
        if (inv.getStacksHandler("belt").isEmpty()) {
            inv.reset();
        }
        h.assertTrue(inv.getStacksHandler("belt").isPresent(), "mock player has no belt slot even after reset; has " + inv.getCurios().keySet());
        h.assertTrue(FieldKitRuntime.firstCarried(p).isEmpty(), "kit found before it was worn");
        inv.setEquippedCurio("belt", 0, kit);
        ItemStack found = FieldKitRuntime.firstCarried(p);
        h.assertTrue(!found.isEmpty() && found.is(FfContent.FIELD_KIT.get()), "worn kit not found in the belt slot");
        h.succeed();
    }
}
