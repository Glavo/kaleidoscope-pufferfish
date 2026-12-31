// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import org.glavo.mcmod.pufferfish.client.PufferfishGloveRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaModel;
import org.glavo.mcmod.pufferfish.test.ClientTestLevel;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.jetbrains.annotations.NotNullByDefault;

/// Client smoke checks for VoidPufferfishVisuals across all updated renderers and the void umbrella shaft sprite.
@NotNullByDefault
public final class AuditFixesClientTest {
    /// Emissive spark render type emitted by VoidPufferfishVisuals.
    private static final RenderType VOID_SPARKS =
            RenderType.entityTranslucentEmissive(ResourceLocation.withDefaultNamespace("textures/particle/flash.png"));

    /// Smoke test utility class only.
    private AuditFixesClientTest() {}

    /// Verifies void visual layers on items, gloves, living entities, shields, boats and the void umbrella handle.
    public static void verify(Minecraft minecraft) {
        var voidFish = PufferfishItems.VOID.toStack();
        var level = ClientTestLevel.level(minecraft);

        // 1. DeflatedPufferfishItemRenderer (GUI slot)
        var itemCapture = new RenderCapture();
        IClientItemExtensions.of(voidFish).getCustomRenderer().renderByItem(
                voidFish, ItemDisplayContext.GUI, new PoseStack(), itemCapture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        requireVoidSparks(itemCapture, "DeflatedPufferfishItemRenderer");

        // 2. PufferfishGloveRenderer
        var gloveCapture = new RenderCapture();
        var player = new RemotePlayer(level, new GameProfile(UUID.randomUUID(), "void-glove-test")) {
            @Override
            protected PlayerInfo getPlayerInfo() {
                return null;
            }
        };
        var playerModel = new PlayerModel<>(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        new PufferfishGloveRenderer().renderAttached(
                playerModel, player, voidFish, HumanoidArm.RIGHT, new PoseStack(), gloveCapture, LightTexture.FULL_BRIGHT, 0.0F);
        requireVoidSparks(gloveCapture, "PufferfishGloveRenderer");

        // 3. MaterialPufferfishRenderer (idle and PULSE); suppress name tag distance check when no camera is active.
        var voidMob = PufferfishMobs.VARIANTS.get("void_pufferfish").entity().get().create(level);
        if (voidMob == null) throw new IllegalStateException("Failed to create client void pufferfish");
        var mobRenderer = minecraft.getEntityRenderDispatcher().getRenderer(voidMob);
        Consumer<RenderNameTagEvent> hideNames = event -> event.setCanRender(TriState.FALSE);
        NeoForge.EVENT_BUS.addListener(hideNames);
        try {
            var mobCapture = new RenderCapture();
            mobRenderer.render(voidMob, 0.0F, 0.0F, new PoseStack(), mobCapture, LightTexture.FULL_BRIGHT);
            requireVoidSparks(mobCapture, "MaterialPufferfishRenderer");
            voidMob.setAttackPhase(org.glavo.mcmod.pufferfish.entity.MaterialPufferfish.PULSE);
            var pulseCapture = new RenderCapture();
            mobRenderer.render(voidMob, 0.0F, 0.0F, new PoseStack(), pulseCapture, LightTexture.FULL_BRIGHT);
            if (pulseCapture.count(VOID_SPARKS) <= mobCapture.count(VOID_SPARKS)) {
                throw new IllegalStateException("MaterialPufferfishRenderer PULSE did not emit extra void sparks");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(hideNames);
        }

        // 4. PufferfishShieldRenderer
        var shield = PufferfishShields.VARIANTS.get("void_pufferfish_skin_shield").toStack();
        var shieldCapture = new RenderCapture();
        IClientItemExtensions.of(shield).getCustomRenderer().renderByItem(
                shield, ItemDisplayContext.GUI, new PoseStack(), shieldCapture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        requireVoidSparks(shieldCapture, "PufferfishShieldRenderer");

        // 5. PufferfishBoatItemRenderer
        var boat = PufferfishBoats.VARIANTS.get("void_pufferfish_skin_boat").item().toStack();
        var boatCapture = new RenderCapture();
        IClientItemExtensions.of(boat).getCustomRenderer().renderByItem(
                boat, ItemDisplayContext.GUI, new PoseStack(), boatCapture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        requireVoidSparks(boatCapture, "PufferfishBoatItemRenderer");

        // 6. Void umbrella renders cleanly with hardware solid atlas batch and live buffer.
        var umbrellaCapture = new RenderCapture();
        PufferfishUmbrellaModel.render(new PoseStack(), umbrellaCapture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                PufferfishVariant.VOID, false, 1.0F);
        if (umbrellaCapture.count(RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS)) == 0) {
            throw new IllegalStateException("Void umbrella missing solid hardware batch");
        }
    }

    /// Fails loudly when a void renderer omits the VoidPufferfishVisuals spark pass.
    private static void requireVoidSparks(RenderCapture capture, String rendererName) {
        if (capture.count(VOID_SPARKS) == 0) {
            throw new IllegalStateException("Missing VoidPufferfishVisuals pass in " + rendererName);
        }
    }
}
