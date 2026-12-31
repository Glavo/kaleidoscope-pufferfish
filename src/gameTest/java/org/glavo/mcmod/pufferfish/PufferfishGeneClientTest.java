// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.glavo.mcmod.pufferfish.client.PlacedPufferfishRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishBalloonRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishChariotRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishTooltips;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.glavo.mcmod.pufferfish.test.ClientTestLevel;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.jetbrains.annotations.NotNullByDefault;

/// Client-side test verifying colossal/pygmy gene rendering across forms and recessive tooltip privacy.
@NotNullByDefault
public final class PufferfishGeneClientTest {
    /// Static client test entry points only.
    private PufferfishGeneClientTest() {}

    /// Verifies placed, chariot, balloon and headgear scaling/rendering plus tooltip privacy rules.
    public static void verify(Minecraft minecraft) {
        verifyTooltips();
        verifyRendering(minecraft);
    }

    /// Confirms hidden recessive genes never leak their name until revealed, and Shift expands trade-offs.
    private static void verifyTooltips() {
        var fish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(fish, PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.SWIFT, 2)
                .withRecessive(PufferfishTrait.PLUMP, false));

        List<Component> collapsed = new ArrayList<>();
        PufferfishTooltips.appendGeneLines(fish, collapsed, false);
        String hiddenName = PufferfishTrait.PLUMP.displayName().getString();
        String hiddenHint = Component.translatable("tooltip.pufferfish_please.gene_recessive_hidden").getString();
        String shiftHint = Component.translatable("tooltip.pufferfish_please.gene_shift_hint").getString();
        String collapsedText = String.join("\n", collapsed.stream().map(Component::getString).toList());
        if (collapsedText.contains(hiddenName)) {
            throw new IllegalStateException("Tooltip leaked unrevealed recessive trait name: " + collapsedText);
        }
        if (!collapsedText.contains(hiddenHint) || !collapsedText.contains(shiftHint)) {
            throw new IllegalStateException("Tooltip missing hidden recessive hint or Shift prompt: " + collapsedText);
        }

        List<Component> expanded = new ArrayList<>();
        PufferfishTooltips.appendGeneLines(fish, expanded, true);
        String expandedText = String.join("\n", expanded.stream().map(Component::getString).toList());
        String bodyDesc = Component.translatable(PufferfishBodyGene.COLOSSAL.summaryKey()).getString();
        String traitDesc = Component.translatable(PufferfishTrait.SWIFT.summaryKey()).getString();
        if (!expandedText.contains(bodyDesc) || !expandedText.contains(traitDesc)) {
            throw new IllegalStateException("Expanded tooltip missing gene trade-off summaries: " + expandedText);
        }

        PufferfishGenes.set(fish, PufferfishGenes.of(fish).revealed().withLineageLocked(true));
        List<Component> revealed = new ArrayList<>();
        PufferfishTooltips.appendGeneLines(fish, revealed, false);
        String revealedText = String.join("\n", revealed.stream().map(Component::getString).toList());
        String lockLabel = Component.translatable("tooltip.pufferfish_please.gene_locked").getString();
        if (!revealedText.contains(hiddenName) || !revealedText.contains(lockLabel)) {
            throw new IllegalStateException("Revealed tooltip missing recessive name or lineage lock label: " + revealedText);
        }

        // Five compatible traits wrap at three badges per row, show conflict hints on Shift, and hide recessives.
        var multi = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(multi, PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.THICK_SKINNED, 2)
                .withTrait(PufferfishTrait.VENOMOUS, 2)
                .withTrait(PufferfishTrait.VOLATILE, 2)
                .withTrait(PufferfishTrait.LUMINOUS, 1)
                .withTrait(PufferfishTrait.LUCKY, 1)
                .withRecessive(PufferfishTrait.SWIFT, false));
        List<Component> multiCollapsed = new ArrayList<>();
        PufferfishTooltips.appendGeneLines(multi, multiCollapsed, false);
        String multiCollapsedText = String.join("\n", multiCollapsed.stream().map(Component::getString).toList());
        String rivalName = PufferfishTrait.SWIFT.displayName().getString();
        if (multiCollapsedText.contains(rivalName)) {
            throw new IllegalStateException("Multi-trait tooltip leaked unrevealed recessive rival: " + multiCollapsedText);
        }
        long badgeRows = multiCollapsed.stream().map(Component::getString).filter(line -> line.contains(" · ")).count();
        if (badgeRows < 2) {
            throw new IllegalStateException("Expected 5 dominant traits to wrap into 2 badge rows: " + multiCollapsedText);
        }
        List<Component> multiExpanded = new ArrayList<>();
        PufferfishTooltips.appendGeneLines(multi, multiExpanded, true);
        String multiExpandedText = String.join("\n", multiExpanded.stream().map(Component::getString).toList());
        String conflictHint = Component.translatable("tooltip.pufferfish_please.gene_conflict_hint",
                PufferfishTrait.SWIFT.displayName()).getString();
        if (!multiExpandedText.contains(conflictHint)) {
            throw new IllegalStateException("Expanded tooltip missing conflict hint: " + multiExpandedText);
        }
    }

    /// Renders colossal and pygmy fish through placed displays, chariots and balloons using real BufferSource checks.
    private static void verifyRendering(Minecraft minecraft) {
        var colossal = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(colossal, PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.LUMINOUS, 2));
        var pygmy = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(pygmy, PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.PYGMY)
                .withTrait(PufferfishTrait.SWIFT, 1));

        var placedRenderer = new PlacedPufferfishRenderer(minecraft.getEntityModels());
        var state = PufferfishBlocks.PLACED_FISH.get().defaultBlockState();
        var pygmyCapture = new RenderCapture();
        var colossalCapture = new RenderCapture();
        placedRenderer.render(pygmy, state, new PoseStack(), pygmyCapture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        placedRenderer.render(colossal, state, new PoseStack(), colossalCapture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (colossalCapture.bounds().getXsize() <= pygmyCapture.bounds().getXsize()) {
            throw new IllegalStateException("Colossal placed fish rendered no larger than pygmy fish");
        }

        if (PufferfishSize.equipmentScale(colossal) <= PufferfishSize.equipmentScale(pygmy)) {
            throw new IllegalStateException("Colossal headgear scale should exceed pygmy headgear scale");
        }

        var level = ClientTestLevel.level(minecraft);
        var bufferSource = minecraft.renderBuffers().bufferSource();

        var chariot = PufferfishChariots.ENTITY.get().create(level);
        if (chariot == null) throw new IllegalStateException("Failed to create chariot for gene client test");
        chariot.setWheel(PufferfishChariot.FRONT_LEFT, colossal);
        chariot.setWheel(PufferfishChariot.FRONT_RIGHT, pygmy);
        var chariotRenderer = (PufferfishChariotRenderer) minecraft.getEntityRenderDispatcher().getRenderer(chariot);
        chariotRenderer.render(chariot, 0.0F, 0.5F, new PoseStack(), bufferSource, LightTexture.FULL_BRIGHT);
        bufferSource.endBatch();

        var balloon = PufferfishBalloons.ENTITY.get().create(level);
        if (balloon == null) throw new IllegalStateException("Failed to create balloon for gene client test");
        balloon.setBalloonFish(colossal);
        var balloonRenderer = (PufferfishBalloonRenderer) minecraft.getEntityRenderDispatcher().getRenderer(balloon);
        balloonRenderer.render(balloon, 0.0F, 0.5F, new PoseStack(), bufferSource, LightTexture.FULL_BRIGHT);
        bufferSource.endBatch();
    }
}
