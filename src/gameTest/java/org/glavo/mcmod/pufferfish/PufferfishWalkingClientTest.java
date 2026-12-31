// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import org.glavo.mcmod.pufferfish.test.ClientTestLevel;
import org.jetbrains.annotations.NotNullByDefault;

/// Client-side smoke check ensuring leashed inflated pufferfish render safely through vanilla lead rendering.
@NotNullByDefault
public final class PufferfishWalkingClientTest {
    /// Static client test entry points only.
    private PufferfishWalkingClientTest() {}

    /// Renders a leashed inflated pufferfish with a real BufferSource to guard PoseStack and leash batch integrity.
    public static void verify(Minecraft minecraft) {
        var level = ClientTestLevel.level(minecraft);
        var fish = EntityType.PUFFERFISH.create(level);
        var holder = EntityType.ARMOR_STAND.create(level);
        if (fish == null || holder == null) {
            throw new IllegalStateException("Failed to create walking client test entities");
        }
        fish.setPos(0.0, 2.0, 0.0);
        holder.setPos(2.0, 0.0, 0.0);
        fish.setPuffState(2);
        fish.setLeashedTo(holder, false);

        Consumer<RenderNameTagEvent> hideNames = event -> event.setCanRender(TriState.FALSE);
        NeoForge.EVENT_BUS.addListener(hideNames);
        try {
            var renderer = minecraft.getEntityRenderDispatcher().getRenderer(fish);
            var bufferSource = minecraft.renderBuffers().bufferSource();
            var poses = new PoseStack();
            renderer.render(fish, 0.0F, 0.5F, poses, bufferSource, LightTexture.FULL_BRIGHT);
            bufferSource.endBatch();
            if (!poses.clear()) {
                throw new IllegalStateException("Leashed pufferfish render leaked a PoseStack entry");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(hideNames);
        }
    }
}
