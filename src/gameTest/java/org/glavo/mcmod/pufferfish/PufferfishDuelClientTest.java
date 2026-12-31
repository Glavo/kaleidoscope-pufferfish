// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry;
import org.jetbrains.annotations.NotNullByDefault;

/// Client-side smoke check ensuring duel assets resolve and duel record tooltips format properly.
@NotNullByDefault
public final class PufferfishDuelClientTest {
    /// Static client test entry points only.
    private PufferfishDuelClientTest() {}

    /// Verifies duel flag/bell baked models and icons plus duel record tooltip formatting.
    public static void verify(Minecraft minecraft) {
        var missing = minecraft.getModelManager().getMissingModel();
        var itemRenderer = minecraft.getItemRenderer();
        for (var stack : List.of(PufferfishDuelRegistry.DUEL_FLAG.toStack(), PufferfishDuelRegistry.DUEL_BELL_ITEM.toStack())) {
            var model = itemRenderer.getModel(stack, null, null, 0);
            if (model == missing) {
                throw new IllegalStateException("Missing baked model for duel item: " + stack.getItem());
            }
            var icon = model.getParticleIcon();
            if (icon.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                throw new IllegalStateException("Missing texture for duel item: " + stack.getItem());
            }
        }

        var fish = new ItemStack(Items.PUFFERFISH);
        PufferfishDuelRecord.set(fish, new PufferfishDuelRecord(8, 1, 4, 4));
        var text = PufferfishDuelRecord.of(fish).displayText().getString();
        if (!text.contains("8") || !text.contains("1") || !text.contains("4")) {
            throw new IllegalStateException("Duel record tooltip omitted expected counts: " + text);
        }
    }
}
