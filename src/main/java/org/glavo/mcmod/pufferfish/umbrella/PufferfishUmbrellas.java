// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

/// One umbrella per skin, in creative inventory order.
@NotNullByDefault
public final class PufferfishUmbrellas {
    /// Umbrella item registrations.
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    /// Dedicated damage type for umbrella gusts and heavy slams so armor thorns never cascade.
    public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, PufferfishPlease.id("pufferfish_umbrella"));
    /// Stable bindings for recipes, rendering and copper conversions.
    public static final @Unmodifiable Map<PufferfishVariant, DeferredItem<PufferfishUmbrellaItem>> VARIANTS;

    static {
        var variants = new LinkedHashMap<PufferfishVariant, DeferredItem<PufferfishUmbrellaItem>>();
        for (var variant : PufferfishVariant.ALL) {
            variants.put(variant, ITEMS.register(variant.skinName() + "_umbrella",
                    () -> variant.bind(new PufferfishUmbrellaItem(variant))));
        }
        VARIANTS = Collections.unmodifiableMap(variants);
    }

    /// Registry only.
    private PufferfishUmbrellas() {}

    /// Creates an umbrella damage source attributed directly to the wielding player.
    public static DamageSource damageSource(ServerLevel level, Player player) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DAMAGE_TYPE), player, player) {
            @Override
            public Component getLocalizedDeathMessage(LivingEntity victim) {
                return Component.translatable("death.attack.pufferfish_please.pufferfish_umbrella.player",
                        victim.getDisplayName(), player.getDisplayName());
            }
        };
    }

    /// Binds the registry and dynamic attributes.
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener(UmbrellaSwingPayload::register);
        bus.addListener(UmbrellaActionPayload::register);
        PufferfishUmbrellaBehavior.register();
        PufferfishUmbrellaCombat.register();
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaItem::attributes);
    }
}
