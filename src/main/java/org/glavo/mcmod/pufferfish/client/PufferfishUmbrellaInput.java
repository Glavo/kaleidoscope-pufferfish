// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Locks and gusts are single presses. Only temporary shelter uses the vanilla hold action.
@NotNullByDefault
public final class PufferfishUmbrellaInput {
    /// Hand that consumed this press, if the click actually reached an umbrella.
    private static @Nullable InteractionHand latched;

    /// Client hooks only.
    private PufferfishUmbrellaInput() {}

    /// Observes the use binding, including releases between consecutive client ticks.
    public static void register() {
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaInput::used);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaInput::repeat);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> checkRelease());
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Post event) -> checkRelease());
        NeoForge.EVENT_BUS.addListener((InputEvent.Key event) -> checkRelease());
    }

    /// Leave ordinary block, entity and other-hand interactions alone.
    private static void used(PlayerInteractEvent.RightClickItem event) {
        if (!event.getLevel().isClientSide() || !PufferfishUmbrellaConfig.enabled()) return;
        var stack = event.getItemStack();
        if (stack.getItem() instanceof PufferfishUmbrellaItem
                && (event.getEntity().isShiftKeyDown() || PufferfishUmbrellaState.of(stack).lockedOpen())) {
            latched = event.getHand();
        }
    }

    /// Suppress vanilla's four-tick repeats before they send another interaction packet.
    private static void repeat(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || latched == null || event.getHand() != latched) return;
        @Nullable var player = Minecraft.getInstance().player;
        if (player == null || !(player.getItemInHand(latched).getItem() instanceof PufferfishUmbrellaItem)) {
            latched = null;
            return;
        }
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    /// Reset on release, focus loss or a world change.
    private static void checkRelease() {
        if (latched == null) return;
        var client = Minecraft.getInstance();
        if (client.player == null || client.screen != null || !client.options.keyUse.isDown()) latched = null;
    }
}
