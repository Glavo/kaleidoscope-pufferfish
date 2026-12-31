// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/// Shields with vanilla mechanics and a permanent pufferfish skin facing.
public final class PufferfishShields {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    public static final Map<String, DeferredItem<ShieldItem>> VARIANTS;

    static {
        var variants = new LinkedHashMap<String, DeferredItem<ShieldItem>>();
        PufferfishVariant.ALL.stream().filter(PufferfishVariant::hasShield).forEach(variant -> register(variants, variant));
        VARIANTS = java.util.Collections.unmodifiableMap(variants);
    }

    private PufferfishShields() {}

    private static void register(Map<String, DeferredItem<ShieldItem>> variants, PufferfishVariant variant) {
        variants.put(variant.skinName() + "_shield", ITEMS.register(variant.skinName() + "_shield",
                () -> {
                    var properties = new Item.Properties().durability(336);
                    variant.material().protect(properties);
                    return variant.bind(new ShieldItem(properties) {
                        @Override
                        public String getDescriptionId(ItemStack stack) { return getDescriptionId(); }
                    });
                }));
    }

    public static void register(IEventBus bus) { ITEMS.register(bus); }

    /// Waives the blocking cost for sturdy shields against blasts and rolls retaliation against living attackers.
    public static void onBlock(LivingShieldBlockEvent event) {
        var defender = event.getEntity();
        var source = event.getDamageSource();
        var shield = defender.getUseItem();
        if (!(defender.level() instanceof ServerLevel level) || defender.isSpectator()
                || !event.getBlocked() || event.getBlockedDamage() <= 0 || source.is(DamageTypes.THORNS)
                || !(shield.getItem() instanceof ShieldItem)) return;
        @org.jetbrains.annotations.Nullable var variant = PufferfishVariant.of(shield);
        if (variant == null) return;
        if (variant == PufferfishVariant.STURDY && source.is(DamageTypeTags.IS_EXPLOSION)) {
            event.setShieldDamage(0);
        }
        if (variant == PufferfishVariant.AMETHYST) {
            AmethystResonance.trigger(level, defender.blockPosition(), defender);
        } else if (variant == PufferfishVariant.SCULK) {
            SculkPufferfishBehavior.sonarPulse(level, defender.blockPosition(), defender, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
        }
        if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == defender) return;
        if (variant == PufferfishVariant.VOID && source.getDirectEntity() == attacker) {
            if (attacker instanceof net.minecraft.world.entity.animal.Cat) return;
            VoidPufferfishBehavior.repel(level, defender, attacker);
        }
        PufferfishCombat.applyPassiveEffect(shield, attacker, defender);
        PufferfishRetaliation.thorns(level, PufferfishRetaliation.thornsLevel(shield),
                new EnchantedItemInUse(shield, LivingEntity.getSlotForHand(defender.getUsedItemHand()), defender), defender, source);
    }
}
