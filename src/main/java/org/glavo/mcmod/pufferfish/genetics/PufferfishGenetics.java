// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.NotNullByDefault;

/// Event registration facade for pufferfish breeding and gene effect systems.
@NotNullByDefault
public final class PufferfishGenetics {
    /// Static registration facade only.
    private PufferfishGenetics() {}

    /// Registers breeding lifecycle and genetic effect listeners on the game event bus.
    public static void register() {
        NeoForge.EVENT_BUS.addListener(PufferfishBreeding::joinLevel);
        NeoForge.EVENT_BUS.addListener(PufferfishBreeding::tickEntity);
        NeoForge.EVENT_BUS.addListener(PufferfishGeneEffects::attributes);
        NeoForge.EVENT_BUS.addListener(PufferfishGeneEffects::tickPlayer);
        NeoForge.EVENT_BUS.addListener(PufferfishGeneEffects::tickMob);
        NeoForge.EVENT_BUS.addListener(PufferfishGeneEffects::blockEffects);
        NeoForge.EVENT_BUS.addListener(PufferfishGeneEffects::onFoodFinished);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishGeneEffects::luckyMobDropXp);
    }

    /// Clears transient server-side genetics caches on shutdown.
    public static void clearAll() {
        PufferfishGeneEffects.clearAll();
    }
}
