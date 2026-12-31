// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies amethyst pufferfish sonic shockwaves, cat/fish immunity, 3-hop relay chains and Mirror Sea spawns.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class AmethystPufferfishGameTests {
    /// Static GameTest entry points only.
    private AmethystPufferfishGameTests() {}

    /// Amethyst shield blocks always trigger a sonic pulse that damages and knocks back enemies while sparing cats and pufferfish.
    @GameTest(template = "chariot_arena")
    public static void shieldBlockTriggersShockwaveAndSparesCatsAndPufferfish(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        player.setPos(Vec3.atBottomCenterOf(origin));
        player.setNoGravity(true);
        player.setYRot(0);
        var shield = new ItemStack(PufferfishShields.VARIANTS.get("amethyst_pufferfish_skin_shield").get());
        player.setItemInHand(InteractionHand.OFF_HAND, shield);
        shield.use(level, player, InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) player.tick();

        var enemy = EntityType.ZOMBIE.create(level);
        var cat = EntityType.CAT.create(level);
        var fish = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(enemy != null && cat != null && fish != null, "Failed to spawn shockwave test entities");
        enemy.setNoAi(true);
        cat.setNoAi(true);
        fish.setNoAi(true);
        enemy.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 2.5);
        cat.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() + 1.5);
        fish.setPos(origin.getX() - 1.5, origin.getY(), origin.getZ() + 1.5);
        level.addFreshEntity(enemy);
        level.addFreshEntity(cat);
        level.addFreshEntity(fish);

        float enemyBefore = enemy.getHealth();
        float catBefore = cat.getHealth();
        float fishBefore = fish.getHealth();
        double enemyZBefore = enemy.getZ();

        player.hurt(player.damageSources().mobAttack(enemy), 6.0F);
        helper.assertTrue(enemy.getHealth() < enemyBefore, "Enemy should take sonic shockwave damage");
        helper.assertTrue(enemy.getDeltaMovement().z > 0.1 || enemy.getZ() > enemyZBefore, "Enemy should be knocked back");
        helper.assertTrue(cat.getHealth() == catBefore, "Cat must remain immune to amethyst shockwaves");
        helper.assertTrue(fish.getHealth() == fishBefore, "Pufferfish must remain immune to amethyst shockwaves");
        enemy.discard();
        cat.discard();
        fish.discard();
        helper.succeed();
    }

    /// Five placed amethyst fish spaced 5 blocks apart relay exactly 3 hops and stop without looping.
    @GameTest(template = "chariot_arena", timeoutTicks = 60)
    public static void placedAmethystFishChainsExactlyThreeHops(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos first = helper.absolutePos(new BlockPos(10, 2, 6));
        for (int i = 0; i < 5; i++) {
            var pos = first.offset(0, 0, i * 5);
            level.setBlockAndUpdate(pos, PufferfishBlocks.PLACED_FISH.get().defaultBlockState());
            var entity = (PlacedPufferfishBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(entity != null, "Missing placed fish block entity at index " + i);
            entity.setFish(PufferfishItems.AMETHYST.toStack());
        }

        var tracker = AmethystResonance.triggerTracked(level, first, null);
        helper.assertTrue(tracker.triggers() == 1, "Root amethyst resonance failed to start");
        helper.runAfterDelay(24, () -> {
            helper.assertTrue(tracker.triggers() == 4, "Expected 4 total pulses (root + 3 hops), got " + tracker.triggers());
            helper.assertTrue(tracker.maxHop() == AmethystResonance.MAX_HOPS,
                    "Expected max hop " + AmethystResonance.MAX_HOPS + ", got " + tracker.maxHop());
            helper.succeed();
        });
    }

    /// Mirror Sea biome spawners include amethyst pufferfish with the planned weight.
    @GameTest(template = "empty")
    public static void mirrorSeaSpawnsAmethystPufferfish(GameTestHelper helper) {
        var biomeKey = ResourceKey.create(Registries.BIOME, PufferfishPlease.id("mirror_sea"));
        var biome = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(biomeKey);
        var entries = biome.getMobSettings().getMobs(MobCategory.WATER_AMBIENT).unwrap();
        boolean found = entries.stream().anyMatch(entry ->
                entry.type == PufferfishMobs.VARIANTS.get("amethyst_pufferfish").entity().get()
                        && entry.getWeight().asInt() == 14);
        helper.assertTrue(found, "Mirror Sea biome should spawn amethyst pufferfish with weight 14");
        helper.succeed();
    }
}
