// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaModel;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaRenderer;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/// Checks the skin atlas and hardware-to-canopy batch transition across every variant.
@NotNullByDefault
public final class PufferfishUmbrellaClientTest {
    /// Smoke tests only.
    private PufferfishUmbrellaClientTest() {}

    /// Exercises folded, partially open and extended geometry in both capture and live buffers.
    public static void verify(Minecraft minecraft) {
        verifyControls(minecraft);
        var live = minecraft.renderBuffers().bufferSource();
        var pose = new PoseStack();
        pose.translate(0.25, -0.5, 1.0);
        var before = new Matrix4f(pose.last().pose());
        var normal = new Matrix3f(pose.last().normal());
        PufferfishUmbrellas.VARIANTS.forEach((variant, item) -> {
            var stack = item.toStack();
            if (!(IClientItemExtensions.of(stack).getCustomRenderer() instanceof PufferfishUmbrellaRenderer renderer)
                    || !minecraft.getItemRenderer().getModel(stack, null, null, 0).isCustomRenderer()
                    || PufferfishUmbrellaModel.skin(variant).contents().name().equals(MissingTextureAtlasSprite.getLocation())
                    || stack.getHoverName().getString().startsWith("item.")) {
                throw new IllegalStateException("Missing umbrella assets for " + variant);
            }
            double width = 0;
            for (int sample = 0; sample <= 2; sample++) {
                float open = sample * 0.5F;
                var capture = new RenderCapture();
                renderer.render(stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, pose, capture,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, open);
                if (capture.count() == 0 || capture.bounds().getXsize() <= width) {
                    throw new IllegalStateException("Umbrella did not unfold: " + variant + " at " + open);
                }
                if (variant == PufferfishVariant.VOID && capture.count(net.minecraft.client.renderer.RenderType.entityTranslucentEmissive(
                        net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/particle/flash.png"))) == 0) {
                    throw new IllegalStateException("Missing void canopy sparks");
                }
                width = capture.bounds().getXsize();
                // Only the live source provides the dedicated simultaneous glint buffer.
                stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, sample == 1);
                renderer.render(stack, ItemDisplayContext.GUI, pose, live,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, open);
                live.endBatch();
                stack.remove(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
                if (!before.equals(pose.last().pose(), 1.0E-6F) || !normal.equals(pose.last().normal(), 1.0E-6F)) {
                    throw new IllegalStateException("Leaked umbrella pose: " + variant);
                }
            }
        });
    }

    /// Checks use events and the extension and recovery of both arms.
    private static void verifyControls(Minecraft minecraft) {
        var level = org.glavo.mcmod.pufferfish.test.ClientTestLevel.level(minecraft);
        var player = new LocalPlayer(minecraft, level,
                org.glavo.mcmod.pufferfish.test.ClientTestLevel.connection(minecraft), new net.minecraft.stats.StatsCounter(),
                new net.minecraft.client.ClientRecipeBook(), false, false);
        verifyPresses(minecraft, player);
        for (var arm : net.minecraft.world.entity.HumanoidArm.values()) {
            var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
            var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(stack).getCustomRenderer();
            var idle = new PoseStack();
            var stab = new PoseStack();
            var recovery = new PoseStack();
            renderer.applyForgeHandTransform(idle, player, arm, stack, 0, 0, 0);
            renderer.applyForgeHandTransform(recovery, player, arm, stack, 0, 0, 1);
            if (!renderer.applyForgeHandTransform(stab, player, arm, stack, 0, 0, 0.43F)
                    || stab.last().pose().m32() >= idle.last().pose().m32() - 0.4F
                    || Math.abs(stab.last().pose().m30()) >= Math.abs(idle.last().pose().m30())
                    || !idle.last().pose().equals(recovery.last().pose(), 1.0E-6F)) {
                throw new IllegalStateException("Missing straight umbrella thrust for " + arm);
            }
        }
    }

    /// A toggle or parry consumes repeats only for its own hand, until the binding is released.
    private static void verifyPresses(Minecraft minecraft, LocalPlayer player) {
        @Nullable var previous = minecraft.player;
        var use = minecraft.options.keyUse;
        boolean wasDown = use.isDown();
        try {
            minecraft.player = player;
            player.input = new Input();
            for (var hand : InteractionHand.values()) {
                var other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
                player.setItemInHand(hand, stack);
                for (int press = 0; press < 3; press++) {
                    // Lock, parry, then fold. Repeats arrive after the stack state has changed.
                    player.input.shiftKeyDown = press != 1;
                    use.setDown(true);
                    if (repeat(minecraft, hand).isCanceled()) {
                        throw new IllegalStateException("Umbrella swallowed a fresh press in " + hand);
                    }
                    NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, hand));
                    stack.use(player.level(), player, hand);
                    var held = repeat(minecraft, hand);
                    if (!held.isCanceled() || held.shouldSwingHand() || repeat(minecraft, other).isCanceled()
                            || PufferfishUmbrellaState.of(stack).lockedOpen() != (press != 2) || player.isUsingItem()) {
                        throw new IllegalStateException("Unexpected umbrella repeat on press " + press + " in " + hand);
                    }
                    use.setDown(false);
                    NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Post(1, 0, 0));
                }
                player.input.shiftKeyDown = false;
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, hand));
                if (repeat(minecraft, hand).isCanceled()) {
                    throw new IllegalStateException("Temporary shelter latched the use binding");
                }
            }
        } finally {
            use.setDown(wasDown);
            minecraft.player = previous;
        }
    }

    /// Posts the same per-hand use event as the vanilla click loop.
    private static InputEvent.InteractionKeyMappingTriggered repeat(Minecraft minecraft, InteractionHand hand) {
        return NeoForge.EVENT_BUS.post(new InputEvent.InteractionKeyMappingTriggered(1, minecraft.options.keyUse, hand));
    }
}
