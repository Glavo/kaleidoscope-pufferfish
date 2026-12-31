// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.entity.PufferfishBoat;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-side protections, safe movement, and short-lived breath cloud facade for the void pufferfish relic.
@NotNullByDefault
public final class VoidPufferfishBehavior {
    /// Static hooks only.
    private VoidPufferfishBehavior() {}

    /// Drops active breath clouds belonging to an unloaded server level.
    public static void clearLevel(ServerLevel level) {
        VoidRiftManager.clearLevel(level);
    }

    /// Clears all static anchor, breath-cloud and dodge caches on server stop.
    public static void clearAll() {
        VoidRescueHandler.clearAll();
        VoidRiftManager.clearAll();
        VoidCombatActions.clearAll();
    }

    /// Registers passive protections and server ticks.
    public static void register() {
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::protect);
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::pearl);
        NeoForge.EVENT_BUS.addListener(VoidCombatActions::dodge);
        NeoForge.EVENT_BUS.addListener(VoidRescueHandler::tick);
        NeoForge.EVENT_BUS.addListener(VoidRiftManager::clouds);
    }

    /// Only the fish and its flail reserve the last point of durability.
    public static boolean exhausted(ItemStack stack) {
        return PufferfishItems.isVoid(stack) && PufferfishItems.isWeapon(stack)
                && stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage() - 1;
    }

    /// Caps a single wear event, including multi-point enchantment wear.
    public static int limitWear(ItemStack stack, int amount) {
        return Math.min(amount, Math.max(0, stack.getMaxDamage() - stack.getDamageValue() - 1));
    }

    /// Protects relic drops against environmental destruction and masked wearers against dragon breath.
    private static void protect(EntityInvulnerabilityCheckEvent event) {
        var source = event.getSource();
        if (event.getEntity() instanceof ItemEntity drop && PufferfishItems.isVoid(drop.getItem())
                && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.CACTUS))) {
            event.setInvulnerable(true);
        } else if (source.is(DamageTypes.DRAGON_BREATH) && event.getEntity() instanceof LivingEntity living && affinity(living)) {
            event.setInvulnerable(true);
        }
    }

    /// Masks prevent only the pearl's damage, preserving its normal teleport.
    private static void pearl(EntityTeleportEvent.EnderPearl event) {
        if (affinity(event.getPlayer())) event.setAttackDamage(0);
    }

    /// Checks the two wearable masks and a cat's body armor.
    private static boolean affinity(LivingEntity living) {
        var head = living.getItemBySlot(EquipmentSlot.HEAD);
        return head.is(PufferfishItems.VOID.get()) || head.getItem() instanceof ArmorItem && PufferfishItems.isVoid(head)
                || living instanceof Cat cat && PufferfishItems.isVoid(cat.getBodyArmorItem());
    }

    /// Counts only worn skin armor, never a fish worn in the helmet slot.
    static boolean armored(Player player) {
        return PufferfishArmor.countEquipped(player, PufferfishMaterial.VOID) >= 2;
    }

    /// Tests whether a living wearer has an active rescue source.
    static boolean equipped(LivingEntity wearer) {
        if (wearer instanceof Cat cat) return PufferfishItems.isVoid(cat.getBodyArmorItem());
        if (!(wearer instanceof Player player) || player.isSpectator()) return false;
        return activeFish(player.getMainHandItem()) || activeFish(player.getOffhandItem())
                || activeFish(player.getItemBySlot(EquipmentSlot.HEAD)) || armored(player)
                || PufferfishUmbrellaBehavior.hasOpen(player, PufferfishMaterial.VOID);
    }

    /// A spent relic keeps its passive defenses but cannot open portals.
    static boolean activeFish(ItemStack stack) {
        return stack.is(PufferfishItems.VOID.get()) && !exhausted(stack);
    }

    /// Checks the actual vehicle loadout at the moment of rescue.
    static boolean vehicle(Entity entity) {
        return entity instanceof PufferfishBoat boat && boat.material() == PufferfishMaterial.VOID
                || entity instanceof PufferfishBalloon balloon && activeFish(balloon.balloonFishReadOnly())
                || entity instanceof PufferfishChariot chariot && chariot.hasVoidWheel();
    }

    /// Applies a direct hit bonus only to melee and flail strikes.
    static void hit(ItemStack stack, LivingEntity target, Entity owner, boolean thrown) {
        VoidCombatActions.hit(stack, target, owner, thrown);
    }

    /// Starts six pulses without holding a chunk or the attacker's entity alive.
    static void rift(ServerLevel level, Vec3 point, Entity owner) {
        VoidRiftManager.rift(level, point, owner);
    }

    /// Relocates a display to a supported air block, preserving all fish components.
    static void blinkDisplay(ServerLevel level, Player player, BlockPos origin, BlockState state, ItemStack fish) {
        VoidCombatActions.blinkDisplay(level, player, origin, state, fish);
    }

    /// Occasionally sidesteps an opponent without crossing a sumo boundary.
    public static void sidestep(ServerLevel level, Pufferfish fish, Entity opponent, Vec3 center, double radius) {
        VoidCombatActions.sidestep(level, fish, opponent, center, radius);
    }

    /// Rejoins a handler before vanilla can break an overstretched lead.
    public static void follow(ServerLevel level, Pufferfish fish, Player player) {
        VoidCombatActions.follow(level, fish, player);
    }

    /// Sends a close attacker away from the shield and leaves a retaliatory rift.
    static void repel(ServerLevel level, LivingEntity defender, LivingEntity attacker) {
        VoidCombatActions.repel(level, defender, attacker);
    }

    /// Performs a short directional step with the same path checks as a full umbrella thrust.
    public static void umbrellaStep(ServerLevel level, Player player, Vec3 direction) {
        var start = player.position();
        var end = VoidRescueHandler.umbrellaAdvance(level, player, direction.multiply(1, 0, 1).normalize(), 2.5);
        if (start.equals(end)) return;
        VoidRescueHandler.trail(level, start.add(0, 0.8, 0), end.add(0, 0.8, 0));
        VoidRescueHandler.teleport(level, player, end);
    }

    /// Blinks along the attack line. The original strike already damaged its target.
    public static void thrust(ServerLevel level, Player player, LivingEntity struck) {
        VoidCombatActions.thrust(level, player, struck);
    }

    /// Moves a boosted chariot past low obstacles and rams hostile mobs along the swept path.
    public static void charge(ServerLevel level, PufferfishChariot chariot) {
        VoidCombatActions.charge(level, chariot);
    }
}
