package dev.fieldframe.forge.chassis;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * The fake player a Mob Grinder attacks with: always fully charged, with its weapon's attribute modifiers applied
 * while it swings (a fake player never ticks, so held-item modifiers are applied by hand).
 */
final class GrinderPlayer extends net.minecraftforge.common.util.FakePlayer {
    private static final Map<ServerLevel, Map<UUID, GrinderPlayer>> CACHE = new WeakHashMap<>();

    Predicate<Entity> mayHit = e -> true;

    private GrinderPlayer(ServerLevel level, GameProfile profile) {
        super(level, profile);
    }

    static synchronized GrinderPlayer get(ServerLevel level, UUID owner) {
        return CACHE.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(owner,
                o -> new GrinderPlayer(level, new GameProfile(o, "[Fieldframe]")));
    }

    /** The level is closing: its players point back at it, so they would keep it in memory. */
    static synchronized void forget(net.minecraft.world.level.LevelAccessor level) {
        CACHE.remove(level);
    }

    /** Which creatures the swing under way may touch; a sweeping weapon passes over its allies. */
    @Override
    public boolean isAlliedTo(Entity other) {
        return !mayHit.test(other) || super.isAlliedTo(other);
    }

    /** Weapons that strike an area by their own means are stopped here. */
    static void damage(net.minecraftforge.event.entity.living.LivingAttackEvent e) {
        if (e.getSource().getEntity() instanceof GrinderPlayer gp && !gp.mayHit.test(e.getEntity())) {
            e.setCanceled(true);
        }
    }

    /** A full-strength swing. */
    void charge() {
        attackStrengthTicker = 1000;
    }

    /** Adds or removes the held weapon's attribute modifiers (attack damage and speed). */
    void weaponModifiers(ItemStack stack, boolean add) {
        if (stack.isEmpty()) {
            return;
        }
        var mods = stack.getAttributeModifiers(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        if (add) {
            getAttributes().addTransientAttributeModifiers(mods);
        } else {
            getAttributes().removeAttributeModifiers(mods);
        }
    }
}
