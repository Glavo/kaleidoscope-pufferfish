// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaActionPayload;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload;

import static org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload.*;

/// Client controls for the two umbrella stances.
@NotNullByDefault
public final class PufferfishUmbrellaClientEvents {
    /// Static event handlers only.
    private PufferfishUmbrellaClientEvents() {}

    /// Installs the client-side prediction hooks.
    public static void register() {
        UmbrellaActionPayload.setReceiver(PufferfishUmbrellaPose::receive);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> PufferfishUmbrellaPose.reset());
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaGlide::tick);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaEffects::tick);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaClientEvents::movement);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishUmbrellaClientEvents::attack);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaClientEvents::releaseHeavy);
    }

    /// Capture directions before vanilla sends the attack packet. AttackEntityEvent is too late on the client.
    private static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || event.getHand() != InteractionHand.MAIN_HAND || !PufferfishUmbrellaConfig.enabled()) return;
        var client = Minecraft.getInstance();
        @Nullable var player = client.player;
        @Nullable var hit = client.hitResult;
        if (player == null || hit == null || hit.getType() == HitResult.Type.BLOCK || player.isSpectator()
                || !(player.getMainHandItem().getItem() instanceof PufferfishUmbrellaItem)) return;
        var keys = client.options;
        int bits = (keys.keyUp.isDown() ? FORWARD : 0) | (keys.keyDown.isDown() ? BACK : 0)
                | (keys.keyLeft.isDown() ? LEFT : 0) | (keys.keyRight.isDown() ? RIGHT : 0);
        if (hit.getType() == HitResult.Type.MISS) bits |= AIR;
        PacketDistributor.sendToServer(new UmbrellaSwingPayload((byte) bits));
    }

    /// Vanilla otherwise discards attack clicks during sustained use. End the charge through the normal release packet.
    private static void releaseHeavy(ClientTickEvent.Pre event) {
        var client = Minecraft.getInstance();
        @Nullable var player = client.player;
        if (client.screen != null || player == null || client.gameMode == null || !player.onGround() || player.isInWater()
                || !(player.getUseItem().getItem() instanceof PufferfishUmbrellaItem item)
                || item.style() != PufferfishUmbrellaStyle.TITAN || player.getTicksUsingItem() < item.style().chargeTicks()
                || !client.options.keyAttack.consumeClick()) return;
        client.gameMode.releaseUsingItem(player);
        client.options.keyUse.setDown(false);
    }

    /// Vanilla applies its 0.2 use multiplier immediately after the input event.
    private static void movement(MovementInputUpdateEvent event) {
        var player = event.getEntity();
        var stack = player.getUseItem();
        if (player.isPassenger() || !(stack.getItem() instanceof PufferfishUmbrellaItem item)
                || !PufferfishUmbrellaItem.isSpinning(player, stack)) return;
        float factor = (item.style() == PufferfishUmbrellaStyle.TITAN ? 0.35F : 0.65F) / 0.2F;
        event.getInput().forwardImpulse *= factor;
        event.getInput().leftImpulse *= factor;
    }
}
