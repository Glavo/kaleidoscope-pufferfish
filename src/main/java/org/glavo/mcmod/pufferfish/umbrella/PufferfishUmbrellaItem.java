// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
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
import org.jetbrains.annotations.NotNullByDefault;

/// Folding spear that can stay open without occupying the holder's use action.
@NotNullByDefault
public final class PufferfishUmbrellaItem extends Item {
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
            case NETHERITE, RADIANT -> 2031;
            case HEAVY -> 2600;
        });
        return material.fireResistant() ? properties.fireResistant() : properties;
    }

    /// Checks temporary use by identity so an identical second umbrella stays closed.
    public static boolean isEffectivelyOpen(LivingEntity holder, ItemStack stack) {
        return stack.getItem() instanceof PufferfishUmbrellaItem && PufferfishUmbrellaConfig.enabled()
                && (PufferfishUmbrellaState.of(stack).lockedOpen() || holder.isUsingItem() && holder.getUseItem() == stack);
    }

    /// Reads the inherited skin tier.
    public static int tier(ItemStack stack) {
        return stack.getOrDefault(PufferfishPlease.SKIN_LEVEL.get(), PufferfishLevel.LEVEL_0).number();
    }

    /// Only a locked canopy permits ordinary main-hand attacks while open.
    public static void attributes(ItemAttributeModifierEvent event) {
        var stack = event.getItemStack();
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item) || !PufferfishUmbrellaConfig.enabled()) return;
        boolean open = PufferfishUmbrellaState.of(stack).lockedOpen();
        double damage = switch (item.variant.material()) {
            case NORMAL, COPPER -> 5.0;
            case GOLDEN -> 5.5;
            case IRON, REDSTONE -> 6.0;
            case AMETHYST -> 6.5;
            case DIAMOND, STURDY, SCULK -> 7.5;
            case NETHERITE, RADIANT -> 8.5;
            case HEAVY -> 10.5;
        };
        double speed = switch (item.variant.material()) {
            case NORMAL, COPPER -> 1.6;
            case GOLDEN -> 2.0;
            case IRON, REDSTONE, AMETHYST -> 1.5;
            case HEAVY -> 0.85;
            default -> 1.45;
        };
        double total = (damage + tier(stack) * 0.15) * (open ? 0.55 : 1.0);
        event.addModifier(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID,
                total - 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        event.addModifier(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID,
                speed - 4, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        if (!open) event.addModifier(Attributes.ENTITY_INTERACTION_RANGE,
                new AttributeModifier(PufferfishPlease.id("umbrella_reach"),
                        PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.REACH), AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);
    }

    /// Sneaking toggles the lock. Ordinary use holds the canopy open.
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!PufferfishUmbrellaConfig.enabled()) return InteractionResultHolder.pass(stack);
        var state = PufferfishUmbrellaState.of(stack);
        boolean toggle = player.isShiftKeyDown();
        boolean opening = !toggle || !state.lockedOpen();
        if (toggle) new PufferfishUmbrellaState(opening, state.lightningChargeTicks()).store(stack);
        else player.startUsingItem(hand);
        sound(level, player, opening);
        return toggle ? InteractionResultHolder.sidedSuccess(stack, level.isClientSide()) : InteractionResultHolder.consume(stack);
    }

    /// Holds until release.
    @Override
    public int getUseDuration(ItemStack stack, LivingEntity holder) {
        return 72000;
    }

    /// Only unlocked canopies fold on release.
    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity holder, int remaining) {
        if (!PufferfishUmbrellaState.of(stack).lockedOpen()) sound(level, holder, false);
    }

    /// Broadcasts a fabric snap and opening flutter.
    private static void sound(Level level, LivingEntity holder, boolean opening) {
        if (level.isClientSide()) return;
        level.playSound(null, holder.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
                SoundSource.PLAYERS, 0.7F, opening ? 1.3F : 0.8F);
        if (opening) level.playSound(null, holder.blockPosition(), SoundEvents.BAT_TAKEOFF, SoundSource.PLAYERS, 0.45F, 1.5F);
    }

    /// Allows post-hit durability consumption.
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    /// Successful melee hits cost one point.
    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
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
