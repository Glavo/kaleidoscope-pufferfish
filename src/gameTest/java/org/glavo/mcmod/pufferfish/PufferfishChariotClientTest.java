// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashSet;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.glavo.mcmod.pufferfish.client.PufferfishChariotRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishTextures;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.test.ClientTestLevel;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/// Client-side test verifying chariot item resources, wheel rendering, and PoseStack restoration.
@NotNullByDefault
public final class PufferfishChariotClientTest {
    /// Prevents instantiation of the client test holder.
    private PufferfishChariotClientTest() {}

    /// Checks item model, translation, empty chassis rendering, mixed wheel rendering, and pose integrity.
    public static void verify(Minecraft minecraft) {
        var stack = new ItemStack(PufferfishChariots.ITEM.get());
        var model = minecraft.getItemRenderer().getModel(stack, null, null, 0);
        if (model == minecraft.getModelManager().getMissingModel() || !model.isCustomRenderer()
                || stack.getHoverName().getString().startsWith("item.")) {
            throw new IllegalStateException("Missing pufferfish chariot item model or translation");
        }

        var level = ClientTestLevel.level(minecraft);
        @Nullable var chariot = PufferfishChariots.ENTITY.get().create(level);
        if (chariot == null) throw new IllegalStateException("Failed to create client chariot entity");
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(chariot);
        if (!(renderer instanceof PufferfishChariotRenderer chariotRenderer)) {
            throw new IllegalStateException("Unexpected chariot renderer: " + renderer);
        }

        // Render empty chassis first and verify PoseStack restoration.
        var emptyCapture = renderAndVerifyPose(chariotRenderer, chariot);
        var fittings = RenderType.entityCutoutNoCull(PufferfishChariotRenderer.TEXTURE);
        if (emptyCapture.count(fittings) <= 0) {
            throw new IllegalStateException("Empty chariot emitted no vertices");
        }

        verifySkins(minecraft, chariotRenderer, chariot, fittings);
        verifyWheelContact(chariotRenderer, chariot);

        // Equip four distinct variants including dyed, oxidized copper, radiant, deflated stage 3, and rank 7 scale.
        var dyed = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.CYAN);
        PufferfishDurability.activate(dyed);
        dyed.setDamageValue(dyed.getMaxDamage() * 3 / 4);

        var oxidized = new ItemStack(PufferfishItems.COPPER_VARIANTS.get(3).get());

        var radiant = new ItemStack(PufferfishItems.RADIANT.get());

        var bigWheel = new ItemStack(PufferfishItems.HEAVY.get());
        bigWheel.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_7, 0.5, 0, 0));

        chariot.setWheel(PufferfishChariot.FRONT_LEFT, dyed);
        chariot.setWheel(PufferfishChariot.FRONT_RIGHT, oxidized);
        chariot.setWheel(PufferfishChariot.REAR_LEFT, radiant);
        chariot.setWheel(PufferfishChariot.REAR_RIGHT, bigWheel);

        var mixedCapture = renderAndVerifyPose(chariotRenderer, chariot);
        if (mixedCapture.count(fittings) != emptyCapture.count(fittings)) {
            throw new IllegalStateException("Installing fish added rigid wheel geometry");
        }
        for (int slot = 0; slot < PufferfishChariot.WHEEL_COUNT; slot++) {
            var texture = PufferfishTextures.entity(chariot.wheel(slot));
            if (mixedCapture.count(RenderType.entityCutoutNoCull(texture)) == 0) {
                throw new IllegalStateException("Missing pufferfish wheel in slot " + slot);
            }
        }
        if (!chariot.triggerBoost()) throw new IllegalStateException("Failed to trigger a test boost");
        var boosted = renderAndVerifyPose(chariotRenderer, chariot);
        if (boosted.count(fittings) != mixedCapture.count(fittings)
                || !boosted.bounds(fittings).equals(mixedCapture.bounds(fittings))) {
            throw new IllegalStateException("Boosting changed the exhaust geometry");
        }

        // Also exercise a real BufferSource to catch BufferBuilder lifecycle regressions.
        var bufferSource = minecraft.renderBuffers().bufferSource();
        chariot.setWheel(PufferfishChariot.FRONT_LEFT, PufferfishItems.VOID.toStack());
        var realPose = new PoseStack();
        chariotRenderer.render(chariot, 35.0F, 0.5F, realPose, bufferSource, LightTexture.FULL_BRIGHT);
        bufferSource.endBatch();
        verifyDismount(minecraft, chariot);
    }

    /// The inventory and deployed chassis must draw the same skin sprite, including after resource reloads.
    private static void verifySkins(Minecraft minecraft, PufferfishChariotRenderer renderer, PufferfishChariot chariot,
                                    RenderType fittings) {
        var sprites = new HashSet<Long>();
        for (var variant : PufferfishVariant.ALL) {
            var skin = variant.skin();
            var stack = PufferfishChariots.ITEM.toStack();
            PufferfishChariotItem.setSkin(stack, skin);
            var item = new RenderCapture();
            var pose = new PoseStack();
            minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, item, null, 0);
            var bounds = item.bounds();
            if (!pose.clear() || bounds.minX < -0.5 || bounds.maxX > 0.5 || bounds.minY < -0.5 || bounds.maxY > 0.5) {
                throw new IllegalStateException("Chariot preview exceeds its slot: " + bounds);
            }
            chariot.setSkin(skin);
            var placed = renderAndVerifyPose(renderer, chariot);
            if (placed.textureCoordinateHash(fittings) != item.textureCoordinateHash(fittings)) {
                throw new IllegalStateException("Chariot item and placed skin differ for " + variant.skinName());
            }
            sprites.add(placed.textureCoordinateHash(fittings));
        }
        if (sprites.size() != PufferfishVariant.ALL.size()) {
            throw new IllegalStateException("Distinct chariot skins shared a missing or fixed texture");
        }
        chariot.setSkin(PufferfishBlocks.skin(null));
    }

    /// A stationary wheel rests on its lower fins or belly at every deflation stage.
    private static void verifyWheelContact(PufferfishChariotRenderer renderer, PufferfishChariot chariot) {
        var wheel = new ItemStack(Items.PUFFERFISH);
        PufferfishDurability.activate(wheel);
        for (int stage = 0; stage <= 3; stage++) {
            wheel.setDamageValue((wheel.getMaxDamage() * stage + 3) / 4);
            chariot.setWheel(PufferfishChariot.FRONT_LEFT, wheel);
            var capture = new RenderCapture();
            renderer.render(chariot, 0, 0, new PoseStack(), capture, LightTexture.FULL_BRIGHT);
            var fish = RenderType.entityCutoutNoCull(PufferfishTextures.entity(wheel));
            if (Math.abs(capture.bounds(fish).minY) > 0.001) {
                throw new IllegalStateException("Unsupported wheel at stage " + stage + ": " + capture.bounds(fish));
            }
        }
        chariot.setWheel(PufferfishChariot.FRONT_LEFT, ItemStack.EMPTY);
    }

    /// The first relative update after driving must start at the parked chariot, even across a rotation update.
    private static void verifyDismount(Minecraft minecraft, PufferfishChariot chariot) {
        var driver = new LocalPlayer(minecraft, ClientTestLevel.level(minecraft), ClientTestLevel.connection(minecraft),
                new StatsCounter(), new ClientRecipeBook(), false, false);
        chariot.syncPacketPositionCodec(0, 64, 0);
        if (!driver.startRiding(chariot, true)) throw new IllegalStateException("Local driver could not board");
        chariot.setPos(25, 72, -13);
        chariot.setDeltaMovement(0, 0, 0.3);
        chariot.tick();
        var parked = chariot.position();
        driver.stopRiding();
        var target = chariot.getPositionCodec().decode(0, 0, 1024);
        chariot.lerpTo(target.x, target.y, target.z, 0, 0, 3);
        chariot.tick();
        chariot.lerpTo(chariot.lerpTargetX(), chariot.lerpTargetY(), chariot.lerpTargetZ(), 30, 0, 3);
        for (int i = 0; i < 3; i++) chariot.tick();
        if (chariot.isRemoved() || chariot.position().distanceTo(parked.add(0, 0, 0.25)) > 0.001) {
            throw new IllegalStateException("Dismount moved the chariot from " + parked + " to " + chariot.position());
        }
    }

    /// Renders the chariot once and asserts that the PoseStack matrices match their prior values exactly.
    private static RenderCapture renderAndVerifyPose(PufferfishChariotRenderer renderer, PufferfishChariot chariot) {
        var pose = new PoseStack();
        pose.translate(1.25, -0.5, 3.0);
        var beforePose = new Matrix4f(pose.last().pose());
        var beforeNormal = new Matrix3f(pose.last().normal());
        var capture = new RenderCapture();
        renderer.render(chariot, 35.0F, 0.5F, pose, capture, LightTexture.FULL_BRIGHT);
        if (!pose.last().pose().equals(beforePose, 1.0E-6F)
                || !pose.last().normal().equals(beforeNormal, 1.0E-6F)) {
            throw new IllegalStateException("Chariot renderer did not restore PoseStack");
        }
        return capture;
    }
}
