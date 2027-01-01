// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.entity.SlotAccess;
import net.neoforged.neoforge.common.ItemAbilities;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import org.glavo.mcmod.pufferfish.PufferfishLevel;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.glavo.mcmod.pufferfish.RadiantNightVision;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Folding spear that can stay open without occupying the holder's use action.
@NotNullByDefault
public final class PufferfishUmbrellaItem extends Item {
    /// Only active presses have an entry. The integrated server never touches client prediction.
    private static final Map<UUID, Boolean> SERVER_OPENED_ON_PRESS = new HashMap<>();
    /// The local client's current press, absent after cancellation or release.
    private static @Nullable Boolean clientOpenedOnPress;

    /// Skin identity including dye and copper finish.
    public final PufferfishVariant variant;

    /// Creates the base stack for a skin.
    public PufferfishUmbrellaItem(PufferfishVariant variant) {
        super(properties(variant.material()));
        this.variant = variant;
    }

    /// Material durability before inherited skin bonuses.
    private static Properties properties(PufferfishMaterial material) {
        var properties = new Properties().durability(switch (material) {
            case NORMAL -> 260;
            case COPPER -> 320;
            case GOLDEN -> 120;
            case IRON, REDSTONE -> 460;
            case AMETHYST -> 680;
            case DIAMOND, STURDY, SCULK -> 1561;
            case NETHERITE, RADIANT, VOID -> 2031;
            case HEAVY -> 2600;
        });
        return material.protect(properties);
    }

    /// Reads the persistent position, independent of which hand is in use.
    public static boolean isEffectivelyOpen(LivingEntity holder, ItemStack stack) {
        return stack.getItem() instanceof PufferfishUmbrellaItem && PufferfishUmbrellaConfig.enabled()
                && PufferfishUmbrellaState.of(stack).open();
    }

    /// Only the actively held canopy spins, even if both hands contain identical umbrellas.
    public static boolean isSpinning(LivingEntity holder, ItemStack stack) {
        return holder.isUsingItem() && holder.getUseItem() == stack && isEffectivelyOpen(holder, stack)
                && holder.getTicksUsingItem() >= PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.SPIN_HOLD_TICKS);
    }

    /// Returns the handling profile of this skin.
    public PufferfishUmbrellaStyle style() {
        return PufferfishUmbrellaStyle.of(variant.material());
    }

    /// Reads the inherited skin tier.
    public static int tier(ItemStack stack) {
        return stack.getOrDefault(PufferfishPlease.SKIN_LEVEL.get(), PufferfishLevel.LEVEL_0).number();
    }

    /// Unmodified attack power of a folded canopy, including inherited skin tier.
    double baseDamage(ItemStack stack) {
        return switch (variant.material()) {
            case NORMAL, COPPER -> 5.0;
            case GOLDEN -> 5.5;
            case IRON, REDSTONE -> 6.0;
            case AMETHYST -> 6.5;
            case DIAMOND, STURDY, SCULK -> 7.5;
            case NETHERITE, RADIANT, VOID -> 8.5;
            case HEAVY -> 10.5;
        } + tier(stack) * 0.15;
    }

    /// Exchanges thrust reach for a shorter sweeping attack while open.
    public static void attributes(ItemAttributeModifierEvent event) {
        var stack = event.getItemStack();
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item) || !PufferfishUmbrellaConfig.enabled()) return;
        boolean open = PufferfishUmbrellaState.of(stack).open();
        double speed = switch (item.variant.material()) {
            case NORMAL, COPPER -> 1.90;
            case GOLDEN -> 2.10;
            case IRON, REDSTONE, AMETHYST -> 1.85;
            case HEAVY -> 1.15;
            default -> 1.80;
        };
        double total = item.baseDamage(stack) * (open ? (item.style() == PufferfishUmbrellaStyle.TITAN ? 0.60 : 0.55) : 1.0);
        event.addModifier(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID,
                total - 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        event.addModifier(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID,
                speed - 4, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        if (!open) event.addModifier(Attributes.ENTITY_INTERACTION_RANGE,
                new AttributeModifier(PufferfishPlease.id("umbrella_reach"),
                        PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.REACH), AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);
    }

    /// Opens immediately and lets vanilla own the press until release or interruption.
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!PufferfishUmbrellaConfig.enabled() || player.isSpectator()) return InteractionResultHolder.pass(stack);
        if (player.isUsingItem()) return InteractionResultHolder.fail(stack);
        var state = PufferfishUmbrellaState.of(stack);
        player.startUsingItem(hand);
        if (!player.isUsingItem() || player.getUsedItemHand() != hand) return InteractionResultHolder.fail(stack);
        if (level.isClientSide()) clientOpenedOnPress = !state.open();
        else SERVER_OPENED_ON_PRESS.put(player.getUUID(), !state.open());
        if (!state.open()) {
            new PufferfishUmbrellaState(true, state.lightningChargeTicks()).store(stack);
            PufferfishUmbrellaCombat.open(player, stack);
            onToggle(level, player, true);
        }
        return InteractionResultHolder.consume(stack);
    }

    /// Changes the copper finish without losing wear, enchantments or canopy state.
    public static ItemStack copper(ItemStack stack, int index) {
        return stack.transmuteCopy(PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.COPPER.get(index)).get(), 1);
    }

    /// Right-clicking the inventory slot with an axe removes wax or one oxidation stage.
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack tool, Slot slot, ClickAction action,
                                            Player player, SlotAccess carried) {
        if (action != ClickAction.SECONDARY || variant.copperIndex() < 1 || !slot.allowModification(player)
                || !tool.canPerformAction(variant.waxed() ? ItemAbilities.AXE_WAX_OFF : ItemAbilities.AXE_SCRAPE)) return false;
        slot.setByPlayer(copper(stack, variant.waxed() ? variant.oxidation() : variant.oxidation() - 1));
        if (player.level() instanceof net.minecraft.server.level.ServerLevel server) {
            tool.hurtAndBreak(1, server, player, item -> {});
            server.playSound(null, player.blockPosition(), variant.waxed() ? SoundEvents.AXE_WAX_OFF : SoundEvents.AXE_SCRAPE,
                    SoundSource.PLAYERS, 1, 1);
        }
        return true;
    }

    /// Charge expires even when the umbrella is stowed.
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity owner, int slot, boolean selected) {
        if (level.isClientSide()) return;
        var state = PufferfishUmbrellaState.of(stack);
        if (state.lightningChargeTicks() > 0) {
            new PufferfishUmbrellaState(state.open(), state.lightningChargeTicks() - 1).store(stack);
        }
    }

    /// Component-only changes should not lower a held umbrella.
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !newStack.is(this);
    }

    /// Holds until release.
    @Override
    public int getUseDuration(ItemStack stack, LivingEntity holder) {
        return 72000;
    }

    /// Vanilla decrements the remaining duration after this hook.
    @Override
    public void onUseTick(Level level, LivingEntity holder, ItemStack stack, int remaining) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || !(holder instanceof Player player)
                || player.isSpectator() || !isEffectivelyOpen(holder, stack)) return;
        int held = getUseDuration(stack, holder) - remaining + 1;
        if (held >= PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.SPIN_HOLD_TICKS)) {
            PufferfishUmbrellaSpin.tick(server, player, stack, this, held);
        }
    }

    /// A tap folds only a canopy that was open before this press began.
    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity holder, int remaining) {
        if (!(holder instanceof Player player) || !isEffectivelyOpen(holder, stack)) return;
        @Nullable Boolean opened = level.isClientSide() ? clientOpenedOnPress : SERVER_OPENED_ON_PRESS.remove(player.getUUID());
        if (level.isClientSide()) clientOpenedOnPress = null;
        if (opened == null) return;
        int held = getUseDuration(stack, holder) - remaining;
        if (held >= PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.SPIN_HOLD_TICKS)) {
            if (level instanceof net.minecraft.server.level.ServerLevel server && player.isAlive() && !player.isSpectator()) {
                PufferfishUmbrellaSpin.release(server, player, stack, this, held);
            }
        } else if (!opened) {
            new PufferfishUmbrellaState(false, PufferfishUmbrellaState.of(stack).lightningChargeTicks()).store(stack);
            PufferfishUmbrellaCombat.close(player, stack);
            onToggle(level, player, false);
        }
    }

    /// Interrupted use never counts as a tap or charged release.
    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int count) {
        if (entity.level().isClientSide()) {
            if (entity instanceof Player player && player.isLocalPlayer()) clientOpenedOnPress = null;
        } else SERVER_OPENED_ON_PRESS.remove(entity.getUUID());
    }

    /// Discards interrupted presses on logout.
    static void forget(Player player) {
        SERVER_OPENED_ON_PRESS.remove(player.getUUID());
    }

    /// Clears transient state when the logical server stops.
    static void clearPresses() {
        SERVER_OPENED_ON_PRESS.clear();
    }

    /// Updates radiant vision and broadcasts the frame sound on each canopy transition.
    private void onToggle(Level level, LivingEntity holder, boolean opening) {
        if (level.isClientSide()) return;
        if (variant.material() == PufferfishMaterial.RADIANT) RadiantNightVision.refresh(holder);
        var frame = switch (style()) {
            case RANGER -> opening ? SoundEvents.BAMBOO_WOOD_PLACE : SoundEvents.BAMBOO_WOOD_STEP;
            case TITAN -> opening ? SoundEvents.ARMOR_EQUIP_IRON.value() : SoundEvents.CHAIN_PLACE;
            case PHANTOM -> opening ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.AMETHYST_CLUSTER_STEP;
        };
        level.playSound(null, holder.blockPosition(), frame, SoundSource.PLAYERS,
                opening ? 0.48F : 0.32F, opening ? 1.24F : 0.91F);
        if (style() == PufferfishUmbrellaStyle.RANGER) {
            level.playSound(null, holder.blockPosition(), SoundEvents.BOOK_PAGE_TURN,
                    SoundSource.PLAYERS, 0.38F, opening ? 1.15F : 0.87F);
        }
    }

    /// A closed heavy spear can smash while falling.
    boolean smashing(ItemStack stack, LivingEntity attacker) {
        return variant.material() == PufferfishMaterial.HEAVY && PufferfishUmbrellaConfig.enabled()
                && !isEffectivelyOpen(attacker, stack) && attacker.fallDistance > 1.5F && !attacker.isFallFlying();
    }

    /// Uses the heavy fish damage curve including Density.
    @Override
    public float getAttackDamageBonus(Entity target, float damage, net.minecraft.world.damagesource.DamageSource source) {
        if (source.getDirectEntity() instanceof LivingEntity attacker && smashing(attacker.getMainHandItem(), attacker)) {
            return org.glavo.mcmod.pufferfish.PufferfishCombat.smashBonus(attacker.getMainHandItem(), attacker.fallDistance);
        }
        return 0;
    }

    /// A fully drawn heavy umbrella can break a shield on its opening push.
    @Override
    public boolean canDisableShield(ItemStack stack, ItemStack shield, LivingEntity entity, LivingEntity attacker) {
        return style() == PufferfishUmbrellaStyle.TITAN && PufferfishUmbrellaConfig.enabled()
                && attacker instanceof Player player && player.level() instanceof net.minecraft.server.level.ServerLevel
                && UmbrellaChain.of(player).select(player, this, false) == PufferfishUmbrellaMove.COMBO_1;
    }

    /// Allows post-hit durability consumption.
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (smashing(stack, attacker)) org.glavo.mcmod.pufferfish.PufferfishCombat.smashHit(attacker, target);
        return true;
    }

    /// Successful melee hits cost one point.
    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (smashing(stack, attacker)) attacker.resetFallDistance();
        stack.hurtAndBreak(1, attacker, EquipmentSlot.MAINHAND);
    }

    /// Gold retains its higher enchantability.
    @Override
    public int getEnchantmentValue() {
        return variant.material() == PufferfishMaterial.GOLDEN ? 22 : 14;
    }

    /// Restricts anvil applications to spear, canopy and durability enchantments.
    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return enchantment.is(Enchantments.SHARPNESS) || enchantment.is(Enchantments.SMITE)
                || enchantment.is(Enchantments.BANE_OF_ARTHROPODS) || enchantment.is(Enchantments.IMPALING)
                || enchantment.is(Enchantments.KNOCKBACK) || enchantment.is(Enchantments.UNBREAKING)
                || enchantment.is(Enchantments.MENDING) || enchantment.is(Enchantments.VANISHING_CURSE)
                || enchantment.is(Enchantments.THORNS) || variant.material() == PufferfishMaterial.HEAVY
                && (enchantment.is(Enchantments.DENSITY) || enchantment.is(Enchantments.WIND_BURST));
    }

    /// Uses the same allowlist at the enchanting table, subject to vanilla availability.
    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return supportsEnchantment(stack, enchantment);
    }
}
