// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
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

    /// Binds the registry and dynamic attributes.
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        PufferfishUmbrellaBehavior.register();
        PufferfishUmbrellaCombat.register();
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaItem::attributes);
    }
}
