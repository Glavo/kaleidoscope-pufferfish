// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.glavo.mcmod.pufferfish.client.PufferfishBalloonRenderer;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.test.ClientTestLevel;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/// Client-side test verifying balloon item resources, multi-batch rendering and PoseStack restoration.
@NotNullByDefault
public final class PufferfishBalloonClientTest {
    /// Static client smoke entry points only.
    private PufferfishBalloonClientTest() {}

    /// Verifies empty and variant-equipped balloons against both RenderCapture and a real BufferSource.
    public static void verify(Minecraft minecraft) {
        var stack = new ItemStack(PufferfishBalloons.ITEM.get());
        var model = minecraft.getItemRenderer().getModel(stack, null, null, 0);
        if (model == minecraft.getModelManager().getMissingModel()
                || stack.getHoverName().getString().startsWith("item.")) {
            throw new IllegalStateException("Missing pufferfish balloon item model or translation");
        }

        var level = ClientTestLevel.level(minecraft);
        var balloon = PufferfishBalloons.ENTITY.get().create(level);
        if (balloon == null) throw new IllegalStateException("Failed to create client balloon entity");
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(balloon);
        if (!(renderer instanceof PufferfishBalloonRenderer balloonRenderer)) {
            throw new IllegalStateException("Unexpected balloon renderer: " + renderer);
        }

        var emptyCapture = renderAndVerifyPose(balloonRenderer, balloon);
        var fittings = RenderType.entityCutoutNoCull(PufferfishBalloonRenderer.TEXTURE);
        if (emptyCapture.count(fittings) <= 0) {
            throw new IllegalStateException("Empty balloon emitted no vertices");
        }

        var dyed = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.PINK);
        PufferfishDurability.activate(dyed);
        dyed.setDamageValue(dyed.getMaxDamage() * 3 / 4);
        var oxidized = new ItemStack(PufferfishItems.COPPER_VARIANTS.get(3).get());
        var radiant = new ItemStack(PufferfishItems.RADIANT.get());
        var giant = new ItemStack(PufferfishItems.HEAVY.get());
        giant.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_7, 0.5, 0, 0));

        for (var envelope : java.util.List.of(dyed, oxidized, radiant, giant, PufferfishItems.VOID.toStack())) {
            balloon.setBalloonFish(envelope);
            balloon.setPressure(envelope == radiant ? 4 : 0);
            var capture = renderAndVerifyPose(balloonRenderer, balloon);
            if (capture.count(fittings) <= emptyCapture.count(fittings)
                    || capture.count() <= capture.count(fittings)) {
                throw new IllegalStateException("Missing harness or envelope geometry: " + envelope);
            }
            // Exercise a real BufferSource to catch BufferBuilder invalidation regressions.
            var bufferSource = minecraft.renderBuffers().bufferSource();
            var realPose = new PoseStack();
            balloonRenderer.render(balloon, 25.0F, 0.5F, realPose, bufferSource, LightTexture.FULL_BRIGHT);
            bufferSource.endBatch();
        }
        verifyDismount(minecraft, balloon);
    }

    /// Ensures relative packet decoding resumes at the parked balloon coordinates after dismount.
    private static void verifyDismount(Minecraft minecraft, PufferfishBalloon balloon) {
        var pilot = new LocalPlayer(minecraft, ClientTestLevel.level(minecraft), ClientTestLevel.connection(minecraft),
                new StatsCounter(), new ClientRecipeBook(), false, false);
        balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        balloon.syncPacketPositionCodec(0, 80, 0);
        if (!pilot.startRiding(balloon, true)) throw new IllegalStateException("Local pilot could not board");
        balloon.setPos(18, 96, -10);
        balloon.setDeltaMovement(0, 0, 0.25);
        balloon.tick();
        var parked = balloon.position();
        pilot.stopRiding();
        var target = balloon.getPositionCodec().decode(0, 0, 1024);
        balloon.lerpTo(target.x, target.y, target.z, 0, 0, 3);
        balloon.tick();
        if (balloon.isRemoved() || balloon.position().distanceTo(parked.add(0, 0, 0.25)) > 0.25) {
            throw new IllegalStateException("Dismount jumped balloon from " + parked + " to " + balloon.position());
        }
    }

    /// Renders once through RenderCapture and verifies PoseStack matrices remain untouched.
    private static RenderCapture renderAndVerifyPose(PufferfishBalloonRenderer renderer, PufferfishBalloon balloon) {
        var pose = new PoseStack();
        pose.translate(-1.5, 0.75, 2.25);
        var beforePose = new Matrix4f(pose.last().pose());
        var beforeNormal = new Matrix3f(pose.last().normal());
        var capture = new RenderCapture();
        renderer.render(balloon, 25.0F, 0.5F, pose, capture, LightTexture.FULL_BRIGHT);
        if (!pose.last().pose().equals(beforePose, 1.0E-6F)
                || !pose.last().normal().equals(beforeNormal, 1.0E-6F)) {
            throw new IllegalStateException("Balloon renderer did not restore PoseStack");
        }
        return capture;
    }
}
