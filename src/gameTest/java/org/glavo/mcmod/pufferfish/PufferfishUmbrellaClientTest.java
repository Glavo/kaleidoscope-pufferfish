// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import io.netty.buffer.Unpooled;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaModel;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaPose;
import org.glavo.mcmod.pufferfish.client.UmbrellaMotionSample;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaRenderer;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaActionPayload;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload;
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
        verifyRaisedSweep(minecraft);
        verifyUniformScale(minecraft);
        verifyPaperTextures(minecraft);
        verifyComboExpiry(minecraft);
        verifyPrediction(minecraft);
        verifyControls(minecraft);
        verifyPerspective(minecraft);
        verifyShelter(minecraft);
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
            var folded = new RenderCapture();
            PufferfishUmbrellaModel.render(new PoseStack(), folded, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, variant, false, 0);
            var bounds = folded.bounds();
            var style = PufferfishUmbrellaStyle.of(variant.material());
            double section = Math.max(bounds.getXsize(), bounds.getZsize());
            boolean profile = switch (style) {
                case RANGER -> section >= 0.10 && section <= 0.12;
                case TITAN -> section >= 0.13 && section <= 0.16
                        && folded.sectionWidth(0.71, 1.26) < folded.sectionWidth(0.25, 0.65);
                case PHANTOM -> section >= 0.11 && section <= 0.14;
            };
            if (!profile || bounds.minY > -0.3 || Math.abs(bounds.maxY - PufferfishUmbrellaModel.tip(style)) > 0.001) {
                throw new IllegalStateException("Unexpected folded umbrella profile: " + variant + ", " + bounds);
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

    /// Check the actual held item transform, including the slim player's shifted wrist.
    private static void verifyShelter(Minecraft minecraft) {
        var context = new EntityRendererProvider.Context(minecraft.getEntityRenderDispatcher(), minecraft.getItemRenderer(),
                minecraft.getBlockRenderer(), minecraft.getEntityRenderDispatcher().getItemInHandRenderer(),
                minecraft.getResourceManager(), minecraft.getEntityModels(), minecraft.font);
        var player = new TestPlayer(minecraft);
        player.setOnGround(true);
        verifyGlide(context);
        for (boolean slim : new boolean[] {false, true}) {
            var renderer = new PlayerRenderer(context, slim);
            var model = renderer.getModel();
            model.young = false;
            var layer = new ItemInHandLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>(
                    renderer, context.getItemInHandRenderer());
            for (var hand : InteractionHand.values()) {
                for (var arm : HumanoidArm.values()) {
                    player.setMainArm(arm);
                    var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
                    new PufferfishUmbrellaState(true, 0).store(stack);
                    player.setItemInHand(hand, stack);
                    player.tickCount += 6;
                    model.setupAnim(player, 0, 0, player.tickCount, 0, 0);
                    var capture = new RenderCapture();
                    layer.render(new PoseStack(), capture, LightTexture.FULL_BRIGHT, player, 0, 0, 0, 0, 0, 0);
                    var bounds = capture.bounds();
                    // The head spans +/- 0.25 blocks in both horizontal directions.
                    if (bounds.minX > -0.65 || bounds.maxX < 0.65 || bounds.minZ > -0.65
                            || bounds.maxZ < 0.65 || bounds.minY > -1 || bounds.getXsize() < 1.9) {
                        throw new IllegalStateException("Canopy missed the head: " + hand + ", " + arm + ", " + bounds);
                    }
                    player.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
        }
    }

    /// Landing, horizontal travel and first-person look direction must not restart the walking loop in flight.
    private static void verifyGlide(EntityRendererProvider.Context context) {
        var renderer = new PlayerRenderer(context, false) {
            /// Projects the suspended feet relative to the shoulders through the live player rotation hook.
            org.joml.Vector3f hang(TestPlayer player, float yaw) {
                var pose = new PoseStack();
                setupRotations(player, pose, 0, yaw, 1, 1);
                return pose.last().pose().transformDirection(new org.joml.Vector3f(0, -1, 0));
            }
        };
        var model = renderer.getModel();
        var player = new TestPlayer(Minecraft.getInstance());
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        new PufferfishUmbrellaState(true, 0).store(stack);
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        player.setOnGround(false);
        player.setDeltaMovement(0.24, -0.14, 0.24);
        for (int i = 0; i < 9; i++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        for (int yaw = 0; yaw < 360; yaw += 90) {
            var feet = renderer.hang(player, yaw);
            if (feet.x >= -0.16F || feet.z >= -0.16F || feet.y > -0.9F) {
                throw new IllegalStateException("Glider did not trail travel at yaw " + yaw + ": " + feet);
            }
        }
        model.setupAnim(player, 0, 1, 0, 0, 0);
        float left = model.leftLeg.xRot;
        float right = model.rightLeg.xRot;
        model.setupAnim(player, 4, 1, 0, 0, 0);
        if (Math.abs(left) > 0.15F || Math.abs(right) > 0.3F
                || model.leftLeg.xRot != left || model.rightLeg.xRot != right) {
            throw new IllegalStateException("Walking under a gliding umbrella");
        }
        player.setOnGround(true);
        for (int i = 0; i < 5; i++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        model.setupAnim(player, 0, 1, 0, 0, 0);
        if (renderer.hang(player, 0).y > -0.999F || Math.abs(model.leftLeg.xRot) < 1) {
            throw new IllegalStateException("Suspension persisted after landing: " + renderer.hang(player, 0) + ", " + model.leftLeg.xRot);
        }
        player.setOnGround(false);
        var heavy = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.HEAVY).toStack();
        new PufferfishUmbrellaState(true, 0).store(heavy);
        player.setItemInHand(InteractionHand.OFF_HAND, heavy);
        for (int i = 0; i < 6; i++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        if (renderer.hang(player, 0).y > -0.999F) throw new IllegalStateException("Heavy slam used the gliding pose");
    }

    /// Checks use events and the extension and recovery of both arms.
    private static void verifyControls(Minecraft minecraft) {
        var player = new TestPlayer(minecraft);
        verifyMoves(minecraft, player);
        verifyPresses(player);
        for (var arm : net.minecraft.world.entity.HumanoidArm.values()) {
            player.setMainArm(arm);
            var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(stack).getCustomRenderer();
            var idle = new PoseStack();
            var stab = new PoseStack();
            var recovery = new PoseStack();
            renderer.applyForgeHandTransform(idle, player, arm, stack, 0, 0, 0);
            renderer.applyForgeHandTransform(recovery, player, arm, stack, 0, 0, 1);
            if (!renderer.applyForgeHandTransform(stab, player, arm, stack, 0, 0, 0.34F)
                    || stab.last().pose().m32() > idle.last().pose().m32() - 0.25F
                    || Math.abs(stab.last().pose().m30()) >= Math.abs(idle.last().pose().m30())
                    || !idle.last().pose().equals(recovery.last().pose(), 1.0E-6F)) {
                throw new IllegalStateException("Missing straight umbrella thrust for " + arm);
            }
        }
    }

    /// Advances vanilla use time without ticking a network connection in the isolated test world.
    @NotNullByDefault
    private static final class TestPlayer extends LocalPlayer {
        /// Creates the local player in the shared fixture level.
        TestPlayer(Minecraft client) {
            super(client, org.glavo.mcmod.pufferfish.test.ClientTestLevel.level(client),
                    org.glavo.mcmod.pufferfish.test.ClientTestLevel.connection(client), new net.minecraft.stats.StatsCounter(),
                    new net.minecraft.client.ClientRecipeBook(), false, false);
            input = new Input();
        }

        /// The test level has no network player list.
        @Override
        public boolean isSpectator() {
            return false;
        }

        /// Keep skin lookup independent of a live connection.
        @Override
        public net.minecraft.client.resources.PlayerSkin getSkin() {
            return net.minecraft.client.resources.DefaultPlayerSkin.get(new java.util.UUID(0,
                    getMainArm() == HumanoidArm.RIGHT ? 15 : 6));
        }

        /// Complete the attack cooldown without ticking the isolated network connection.
        void chargeAttack() {
            attackStrengthTicker = 32;
        }

        /// Advance the two clocks used by local attack input.
        void advanceAttack() {
            tickCount++;
            attackStrengthTicker++;
        }

        /// Elapses the requested number of continuous use ticks.
        void hold(int ticks) {
            useItemRemaining -= ticks;
            tickCount += ticks;
        }
    }

    /// Sample a real first-person grip, including vanilla's recovery and swing parameters.
    private static Matrix4f wrist(TestPlayer player, float equip, float swing) {
        var stack = player.getMainHandItem();
        var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(stack).getCustomRenderer();
        var pose = new PoseStack();
        renderer.applyForgeHandTransform(pose, player, player.getMainArm(), stack, 0.5F, equip, swing);
        return pose.last().pose();
    }

    /// Measure the moving grip and shaft after projection into a 16:9 Minecraft hand view.
    private static void verifyPerspective(Minecraft minecraft) {
        @Nullable var oldPlayer = minecraft.player;
        try {
            for (var variant : java.util.List.of(PufferfishVariant.NORMAL, PufferfishVariant.HEAVY, PufferfishVariant.VOID)) {
                var style = PufferfishUmbrellaStyle.of(variant.material());
                for (var arm : HumanoidArm.values()) {
                    var player = new TestPlayer(minecraft);
                    minecraft.player = player;
                    player.setMainArm(arm);
                    player.setOnGround(true);
                    var stack = PufferfishUmbrellas.VARIANTS.get(variant).toStack();
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(stack).getCustomRenderer();
                    for (var move : java.util.List.of(PufferfishUmbrellaMove.COMBO_1, PufferfishUmbrellaMove.COMBO_2,
                            PufferfishUmbrellaMove.COMBO_3)) {
                        player.tickCount += 24;
                        int start = player.tickCount;
                        PufferfishUmbrellaPose.play(player, new UmbrellaActionPayload(player.getId(), style, move, (byte) 0, false));
                        float extent = PufferfishUmbrellaModel.tip(style);
                        var minHandPos = new org.joml.Vector3f(Float.POSITIVE_INFINITY);
                        var maxHandPos = new org.joml.Vector3f(Float.NEGATIVE_INFINITY);
                        var minTipPos = new org.joml.Vector3f(Float.POSITIVE_INFINITY);
                        var maxTipPos = new org.joml.Vector3f(Float.NEGATIVE_INFINITY);
                        for (int sample = 0; sample <= 40; sample++) {
                            float age = sample * move.duration(style) / 40.0F;
                            player.tickCount = start + (int) age;
                            var pose = new PoseStack();
                            renderer.applyForgeHandTransform(pose, player, arm, stack, age % 1, 1, 0.6F);
                            var handPos = pose.last().pose().transformPosition(new org.joml.Vector3f());
                            var tipPos = pose.last().pose().transformPosition(new org.joml.Vector3f(0, extent * 0.86F, 0));
                            var projection = new Matrix4f().perspective((float) Math.toRadians(70), 16F / 9, 0.05F, 100)
                                    .mul(pose.last().pose());
                            var hand = projection.transformProject(new org.joml.Vector3f());
                            if (!hand.isFinite() || Math.abs(hand.x) > 0.97F || Math.abs(hand.y) > 0.97F) {
                                throw new IllegalStateException("Grip left the frame: " + style + ", " + move + ", " + hand);
                            }
                            minHandPos.min(handPos);
                            maxHandPos.max(handPos);
                            minTipPos.min(tipPos);
                            maxTipPos.max(tipPos);
                            if (sample == 10) {
                                var capture = new RenderCapture();
                                minecraft.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, stack,
                                        arm == HumanoidArm.RIGHT ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                                                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                                        arm == HumanoidArm.LEFT, pose, capture, LightTexture.FULL_BRIGHT);
                                var skin = net.minecraft.client.renderer.RenderType.entitySolid(player.getSkin().texture());
                                if (capture.count(skin) != 0) {
                                    throw new IllegalStateException("First-person sleeve was still rendered for " + style);
                                }
                            }
                        }
                        if (maxHandPos.distance(minHandPos) < 0.20F || maxTipPos.distance(minTipPos) < 0.40F) {
                            throw new IllegalStateException("Insufficient motion travel: " + style + ", " + move
                                    + ", hand=" + maxHandPos.distance(minHandPos) + ", tip=" + maxTipPos.distance(minTipPos));
                        }
                    }
                }
            }
        } finally {
            minecraft.player = oldPlayer;
        }
    }

    /// The raised sweep travels above the aim line in both hands, including the heavy push.
    private static void verifyRaisedSweep(Minecraft minecraft) {
        for (var arm : HumanoidArm.values()) {
            for (var variant : java.util.List.of(PufferfishVariant.NORMAL, PufferfishVariant.HEAVY, PufferfishVariant.RADIANT)) {
                var player = new TestPlayer(minecraft);
                player.setMainArm(arm);
                player.setOnGround(true);
                var stack = PufferfishUmbrellas.VARIANTS.get(variant).toStack();
                new PufferfishUmbrellaState(true, 0).store(stack);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                var style = PufferfishUmbrellaStyle.of(variant.material());
                var move = PufferfishUmbrellaMove.OPEN_SWEEP;
                PufferfishUmbrellaPose.play(player, new UmbrellaActionPayload(player.getId(), style, move, (byte) 0, false));
                for (int tick = 0; tick < move.duration(style); tick++, player.tickCount++) {
                    var grip = wrist(player, 1, 0.5F);
                    // Account for the uniform 0.68 first-person scale on the open canopy.
                    var center = grip.transformPosition(new org.joml.Vector3f(0, 0.85F * 0.68F, 0));
                    double bottom = center.y - 1.04F * 0.68F * Math.hypot(grip.m01(), grip.m21());
                    if (bottom < 0.03 || Math.abs(grip.m30()) < 0.16F) {
                        throw new IllegalStateException("Open canopy obstructed the reticle: " + arm + ", " + style + ", " + tick);
                    }
                }
            }
        }
    }

    /// Verifies that first-person open, guard and half-bloom frames stay strictly uniformly scaled (1:1:1).
    private static void verifyUniformScale(Minecraft minecraft) {
        var blockAtlas = net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;
        for (var variant : java.util.List.of(PufferfishVariant.NORMAL, PufferfishVariant.HEAVY, PufferfishVariant.VOID)) {
            var style = PufferfishUmbrellaStyle.of(variant.material());
            var stack = PufferfishUmbrellas.VARIANTS.get(variant).toStack();
            var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(stack).getCustomRenderer();
            var canopyType = style == PufferfishUmbrellaStyle.PHANTOM
                    ? net.minecraft.client.renderer.RenderType.entityTranslucent(blockAtlas)
                    : net.minecraft.client.renderer.RenderType.entityCutoutNoCull(blockAtlas);
            float apex = style == PufferfishUmbrellaStyle.TITAN ? 0.38F : 0.36F;
            var samples = java.util.List.of(
                    UmbrellaMotionSample.frame(1.0F, style, PufferfishUmbrellaMove.OPEN_SWEEP, 0.0F, 0.0F, 0.0F),
                    UmbrellaMotionSample.frame(1.0F, style, PufferfishUmbrellaMove.OPEN_SWEEP, 0.0F, 1.0F, 0.0F),
                    UmbrellaMotionSample.frame(0.0F, style, PufferfishUmbrellaMove.COMBO_3, apex, 0.0F, 0.0F));
            for (var context : java.util.List.of(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, ItemDisplayContext.FIRST_PERSON_LEFT_HAND)) {
                for (var frame : samples) {
                    var rendered = new RenderCapture();
                    var raw = new RenderCapture();
                    renderer.render(stack, context, new PoseStack(), rendered,
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, frame);
                    PufferfishUmbrellaModel.render(new PoseStack(), raw, LightTexture.FULL_BRIGHT,
                            OverlayTexture.NO_OVERLAY, variant, false, frame.canopy(), frame.spinAngleDeg());
                    var actual = rendered.bounds(canopyType);
                    var expected = raw.bounds(canopyType);
                    double scaleX = actual.getXsize() / expected.getXsize();
                    double scaleY = actual.getYsize() / expected.getYsize();
                    double scaleZ = actual.getZsize() / expected.getZsize();
                    double ratioActual = actual.getXsize() / actual.getZsize();
                    double ratioExpected = expected.getXsize() / expected.getZsize();
                    if (Math.abs(scaleX - scaleY) > 1.0E-4 || Math.abs(scaleX - scaleZ) > 1.0E-4
                            || Math.abs(ratioActual - ratioExpected) > 1.0E-4
                            || Math.abs(actual.getXsize() - actual.getZsize()) > 1.0E-4) {
                        throw new IllegalStateException("Non-uniform first-person umbrella scale for " + variant
                                + ", " + context + ", " + frame.move() + ": " + scaleX + ", " + scaleY + ", " + scaleZ);
                    }
                }
            }
        }
    }

    /// Verifies that generated oil-paper canopy textures are 64x64, textured and distinct per variant.
    private static void verifyPaperTextures(Minecraft minecraft) {
        var variants = java.util.List.of(
                PufferfishVariant.NORMAL,
                java.util.Objects.requireNonNull(PufferfishVariant.DYED.get(net.minecraft.world.item.DyeColor.RED)),
                PufferfishVariant.COPPER.get(3),
                PufferfishVariant.HEAVY,
                PufferfishVariant.RADIANT,
                PufferfishVariant.VOID);
        var images = new java.util.ArrayList<com.mojang.blaze3d.platform.NativeImage>(variants.size());
        for (var variant : variants) {
            var image = PufferfishUmbrellaModel.skin(variant).contents().getOriginalImage();
            if (image.getWidth() != 64 || image.getHeight() != 64) {
                throw new IllegalStateException("Expected 64x64 umbrella paper for " + variant + ", got "
                        + image.getWidth() + "x" + image.getHeight());
            }
            var distinct = new java.util.HashSet<Integer>();
            double sum = 0.0;
            double sumSq = 0.0;
            int count = 0;
            for (int y = 0; y < 64; y++) {
                double dy = (y + 0.5 - 32.0) / (64.0 * 0.499);
                for (int x = 0; x < 64; x++) {
                    double dx = (x + 0.5 - 32.0) / (64.0 * 0.499);
                    if (Math.hypot(dx, dy) >= 0.85) continue;
                    int abgr = image.getPixelRGBA(x, y);
                    int r = abgr & 0xFF;
                    int g = (abgr >>> 8) & 0xFF;
                    int b = (abgr >>> 16) & 0xFF;
                    int rgb = (r << 16) | (g << 8) | b;
                    distinct.add(rgb);
                    double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                    sum += lum;
                    sumSq += lum * lum;
                    count++;
                }
            }
            double mean = sum / count;
            double stddev = Math.sqrt(Math.max(0.0, sumSq / count - mean * mean));
            if (distinct.size() < 24 || stddev < 8.0) {
                throw new IllegalStateException("Flat umbrella paper texture for " + variant
                        + ": distinct=" + distinct.size() + ", stddev=" + stddev);
            }
            images.add(image);
        }
        for (int i = 0; i < images.size(); i++) {
            for (int j = i + 1; j < images.size(); j++) {
                var a = images.get(i);
                var b = images.get(j);
                int diff = 0;
                int total = 0;
                for (int y = 0; y < 64; y++) {
                    double dy = (y + 0.5 - 32.0) / (64.0 * 0.499);
                    for (int x = 0; x < 64; x++) {
                        double dx = (x + 0.5 - 32.0) / (64.0 * 0.499);
                        if (Math.hypot(dx, dy) >= 0.85) continue;
                        total++;
                        if (a.getPixelRGBA(x, y) != b.getPixelRGBA(x, y)) diff++;
                    }
                }
                if (diff < total * 0.5) {
                    throw new IllegalStateException("Umbrella paper textures too similar: "
                            + variants.get(i) + " vs " + variants.get(j) + " (" + diff + "/" + total + ")");
                }
            }
        }
    }

    /// Verifies seamless mid-retract follow-ups, non-interrupting early pokes, and expiry after retraction.
    private static void verifyComboExpiry(Minecraft minecraft) {
        var player = new TestPlayer(minecraft);
        player.setOnGround(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack());
        java.util.Objects.requireNonNull(player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED))
                .setBaseValue(1.90);
        player.chargeAttack();
        var style = PufferfishUmbrellaStyle.RANGER;
        var first = PufferfishUmbrellaPose.predict(player, 0);
        var opener = new UmbrellaActionPayload(player.getId(), style, PufferfishUmbrellaMove.COMBO_1, first.dirBits(), false);
        PufferfishUmbrellaPose.play(player, opener);
        var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(player.getMainHandItem()).getCustomRenderer();

        // An early uncharged click during retraction nudges slightly without snapping back to idle.
        player.tickCount += 8;
        player.resetAttackStrengthTicker();
        var beforePoke = new PoseStack();
        renderer.applyForgeHandTransform(beforePoke, player, player.getMainArm(), player.getMainHandItem(), 0, 1, 0);
        PufferfishUmbrellaPose.predict(player, 0);
        var duringPoke = new PoseStack();
        renderer.applyForgeHandTransform(duringPoke, player, player.getMainArm(), player.getMainHandItem(), 0, 1, 0);
        var pokeDelta = new org.joml.Vector3f(beforePoke.last().pose().m30(), beforePoke.last().pose().m31(), beforePoke.last().pose().m32())
                .distance(duringPoke.last().pose().m30(), duringPoke.last().pose().m31(), duringPoke.last().pose().m32());
        if (pokeDelta > 0.02F) {
            throw new IllegalStateException("Early light poke interrupted retraction: " + pokeDelta);
        }

        // At tick 12 (mid-retraction inside the 22-tick window), chaining COMBO_2 starts from the live hand pose.
        player.tickCount += 4;
        player.chargeAttack();
        var beforeChain = new PoseStack();
        renderer.applyForgeHandTransform(beforeChain, player, player.getMainArm(), player.getMainHandItem(), 0, 1, 0);
        PufferfishUmbrellaPose.predict(player, 0);
        var chainStart = new PoseStack();
        renderer.applyForgeHandTransform(chainStart, player, player.getMainArm(), player.getMainHandItem(), 0, 1, 0);
        var chainDelta = new org.joml.Vector3f(beforeChain.last().pose().m30(), beforeChain.last().pose().m31(), beforeChain.last().pose().m32())
                .distance(chainStart.last().pose().m30(), chainStart.last().pose().m31(), chainStart.last().pose().m32());
        if (chainDelta > 0.02F) {
            throw new IllegalStateException("Chained COMBO_2 snapped instead of continuing from live retraction pose: " + chainDelta);
        }
        player.tickCount += 4;
        var sweepPose = new PoseStack();
        renderer.applyForgeHandTransform(sweepPose, player, player.getMainArm(), player.getMainHandItem(), 0, 1, 0);
        if (Math.abs(sweepPose.last().pose().m30() - beforeChain.last().pose().m30()) < 0.15F) {
            throw new IllegalStateException("Mid-retract follow-up did not sweep into COMBO_2");
        }

        // Reset past the 22-tick window and verify expiry back to COMBO_1.
        player.tickCount += 30;
        var fresh = PufferfishUmbrellaPose.predict(player, 0);
        var freshOpener = new UmbrellaActionPayload(player.getId(), style, PufferfishUmbrellaMove.COMBO_1, fresh.dirBits(), false);
        PufferfishUmbrellaPose.play(player, freshOpener);
        player.tickCount += 3;
        var freshThrust = wrist(player, 0, 0);
        player.tickCount += 21;
        PufferfishUmbrellaPose.predict(player, 0);
        player.tickCount += 3;
        if (!freshThrust.equals(wrist(player, 0, 0), 1.0E-5F)) throw new IllegalStateException("Predicted an expired sweep");
        PufferfishUmbrellaPose.play(player, freshOpener);
        player.tickCount += 10;
        PufferfishUmbrellaPose.predict(player, 0);
        player.tickCount += 3;
        if (!freshThrust.equals(wrist(player, 0, 0), 1.0E-5F)) throw new IllegalStateException("Late cue revived a sweep");
    }

    /// A delayed acknowledgement must neither repeat an attack nor replace a later click.
    private static void verifyPrediction(Minecraft minecraft) {
        var player = new TestPlayer(minecraft);
        player.setOnGround(true);
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var idle = wrist(player, 0, 0);
        java.util.Objects.requireNonNull(player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED))
                .setBaseValue(1.90);
        player.chargeAttack();
        var style = PufferfishUmbrellaStyle.RANGER;
        var first = PufferfishUmbrellaPose.predict(player, UmbrellaSwingPayload.AIR);
        player.tickCount += 2;
        var moving = wrist(player, 1, 0);
        var opener = new UmbrellaActionPayload(player.getId(), style, PufferfishUmbrellaMove.COMBO_1, first.dirBits(), false);
        PufferfishUmbrellaPose.play(player, opener);
        if (idle.equals(moving, 0.01F) || !wrist(player, 1, 0.35F).equals(moving, 1.0E-5F)) {
            throw new IllegalStateException("Server confirmation restarted the predicted thrust");
        }
        player.tickCount += 20;
        var settled = wrist(player, 1, 0);
        if (Math.abs(settled.m30() - idle.m30()) > 1.0E-5F || Math.abs(settled.m32() - idle.m32()) > 1.0E-5F
                || Math.abs(settled.m31() - idle.m31()) > 0.02F) {
            throw new IllegalStateException("Completed stroke did not return to idle");
        }
        // Start a fresh opener and chain COMBO_2 while still inside its 22-tick retraction window.
        var fresh = PufferfishUmbrellaPose.predict(player, UmbrellaSwingPayload.AIR);
        var freshOpener = new UmbrellaActionPayload(player.getId(), style, PufferfishUmbrellaMove.COMBO_1, fresh.dirBits(), false);
        PufferfishUmbrellaPose.play(player, freshOpener);
        player.tickCount += 12;
        var second = PufferfishUmbrellaPose.predict(player, UmbrellaSwingPayload.LEFT);
        player.tickCount += 3;
        var cutting = wrist(player, 1, 0);
        PufferfishUmbrellaPose.play(player, freshOpener);
        if (!wrist(player, 1, 0).equals(cutting, 1.0E-5F)) throw new IllegalStateException("Stale thrust replaced a cut");
        PufferfishUmbrellaPose.play(player, new UmbrellaActionPayload(player.getId(), style,
                PufferfishUmbrellaMove.COMBO_2, second.dirBits(), false));
        if (!wrist(player, 1, 0).equals(cutting, 1.0E-5F)) throw new IllegalStateException("Second cut restarted");
        player.tickCount += 24;
        var afterSecond = wrist(player, 0, 0);
        PufferfishUmbrellaPose.play(player, new UmbrellaActionPayload(player.getId(), style,
                PufferfishUmbrellaMove.COMBO_2, second.dirBits(), false));
        if (!wrist(player, 0, 0).equals(afterSecond, 1.0E-5F)) throw new IllegalStateException("Late confirmation replayed a cut");
        new PufferfishUmbrellaState(true, 0).store(stack);
        player.tickCount += 8;
        if (!wrist(player, 0, 0).equals(wrist(player, 1, 0.5F), 1.0E-5F)) {
            throw new IllegalStateException("A vanilla interaction swung the open canopy");
        }
    }

    /// Checks both packet directions, all motion curves and live buffer switches across camera views.
    private static void verifyMoves(Minecraft minecraft, TestPlayer player) {
        var wire = Unpooled.buffer();
        try {
            var input = new UmbrellaSwingPayload((byte) (UmbrellaSwingPayload.AIR | UmbrellaSwingPayload.LEFT));
            UmbrellaSwingPayload.CODEC.encode(wire, input);
            if (wire.readableBytes() != 1 || !UmbrellaSwingPayload.CODEC.decode(wire).equals(input)) {
                throw new IllegalStateException("Umbrella swing is not one byte");
            }
            for (var style : PufferfishUmbrellaStyle.values()) {
                for (var move : PufferfishUmbrellaMove.values()) {
                    var cue = new UmbrellaActionPayload(player.getId(), style, move, (byte) 4, move.finisher());
                    UmbrellaActionPayload.CODEC.encode(wire, cue);
                    if (!cue.equals(UmbrellaActionPayload.CODEC.decode(wire))) {
                        throw new IllegalStateException("Action codec mismatch for " + cue);
                    }
                    verifyMotion(minecraft, player, cue);
                }
            }
        } finally {
            wire.release();
        }
    }

    /// Checks transient bloom, free-arm balance, occupied offhand safety and spin compensation.
    private static void verifyMotion(Minecraft minecraft, TestPlayer player, UmbrellaActionPayload cue) {
        var variant = switch (cue.style()) {
            case RANGER -> PufferfishVariant.NORMAL;
            case TITAN -> PufferfishVariant.HEAVY;
            case PHANTOM -> PufferfishVariant.VOID;
        };
        var stack = PufferfishUmbrellas.VARIANTS.get(variant).toStack();
        var renderer = (PufferfishUmbrellaRenderer) IClientItemExtensions.of(stack).getCustomRenderer();
        var move = cue.move();
        float open = move == PufferfishUmbrellaMove.OPEN_SWEEP ? 1 : 0;
        if (open == 1) new PufferfishUmbrellaState(true, 0).store(stack);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var model = new HumanoidModel<LocalPlayer>(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER));
        var free = player.getMainArm() == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        int duration = move.duration(cue.style());
        var live = minecraft.renderBuffers().bufferSource();
        var pose = new PoseStack();
        var before = new Matrix4f(pose.last().pose());
        var normals = new Matrix3f(pose.last().normal());
        float bloom = 0;
        PufferfishUmbrellaPose.play(player, cue);
        for (int tick = 0; tick <= duration; tick++, player.tickCount++) {
            var frame = UmbrellaMotionSample.frame(open, cue.style(), move, (float) tick / duration, 0, 0);
            bloom = Math.max(bloom, frame.flashOpen());
            if (tick == duration && frame.flashOpen() != 0) throw new IllegalStateException("Bloom did not close");
            model.leftArm.resetPose();
            model.rightArm.resetPose();
            PufferfishUmbrellaPose.poseArm(model, player, 0);
            if (tick == duration / 2 && move != PufferfishUmbrellaMove.WIND_READY) {
                if (Math.abs(free.xRot) < 0.01) throw new IllegalStateException("Missing balance pose for " + cue);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(net.minecraft.world.item.Items.SHIELD));
                free.resetPose();
                PufferfishUmbrellaPose.poseArm(model, player, 0);
                if (free.xRot != 0) throw new IllegalStateException("Occupied off hand changed for " + cue);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            }
            renderer.renderByItem(stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, pose, live,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            for (var arm : HumanoidArm.values()) {
                pose.pushPose();
                renderer.applyForgeHandTransform(pose, player, arm, stack, 0, 0, 0);
                if (!pose.last().pose().isFinite()) throw new IllegalStateException("Invalid wrist transform for " + cue);
                renderer.render(stack, arm == HumanoidArm.RIGHT ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                        pose, live, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, frame);
                pose.popPose();
            }
            live.endBatch();
            if (!before.equals(pose.last().pose(), 1.0E-6F) || !normals.equals(pose.last().normal(), 1.0E-6F)) {
                throw new IllegalStateException("Unbalanced render for " + cue);
            }
        }
        float minBloom = switch (cue.style()) {
            case TITAN -> 0.45F;
            case RANGER -> 0.50F;
            case PHANTOM -> 0.54F;
        };
        if (move.finisher() && (bloom < minBloom || bloom > 0.60F)) {
            throw new IllegalStateException("Unexpected partial bloom for " + cue + ": " + bloom);
        }
        if (move != PufferfishUmbrellaMove.OPEN_SWEEP) return;
        stack.use(player.level(), player, InteractionHand.MAIN_HAND);
        player.hold(12);
        player.input.forwardImpulse = 1;
        NeoForge.EVENT_BUS.post(new MovementInputUpdateEvent(player, player.input));
        float speed = cue.style() == PufferfishUmbrellaStyle.TITAN ? 0.35F : 0.65F;
        if (Math.abs(player.input.forwardImpulse * 0.2F - speed) > 0.001F) throw new IllegalStateException("Spin speed");
        PufferfishUmbrellaPose.poseArm(model, player, 0);
        renderer.renderByItem(stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, pose, live,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        live.endBatch();
        player.releaseUsingItem();
        if (!PufferfishUmbrellaState.of(stack).open()) throw new IllegalStateException("Client hold folded the canopy");
    }

    /// Local prediction must leave the same persistent state for either hand, even while sneaking.
    private static void verifyPresses(LocalPlayer player) {
        player.input = new Input();
        for (var hand : InteractionHand.values()) {
            var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
            player.setItemInHand(hand, stack);
            for (int press = 0; press < 2; press++) {
                player.input.shiftKeyDown = press == 1;
                stack.use(player.level(), player, hand);
                if (!player.isUsingItem() || !PufferfishUmbrellaState.of(stack).open()) {
                    throw new IllegalStateException("Missing canopy while pressing " + hand);
                }
                player.releaseUsingItem();
                if (player.isUsingItem() || PufferfishUmbrellaState.of(stack).open() != (press == 0)) {
                    throw new IllegalStateException("Unexpected tap in " + hand);
                }
            }
        }
    }
}
