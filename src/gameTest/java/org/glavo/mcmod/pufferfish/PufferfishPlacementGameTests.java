// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.test.TestItems;

@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishPlacementGameTests {

    @GameTest(template = "empty")
    public static void decorationShapesFollowStoredGrowthAndWear(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 3, 2));
        var blocks = new java.util.ArrayList<PlacedPufferfishBlock>();
        blocks.add(PufferfishBlocks.PLACED_FISH.get());
        blocks.add(PufferfishBlocks.PLACED_HEAVY_FISH.get());
        PufferfishLamps.VARIANTS.values().forEach(variant -> blocks.add(variant.block().get()));
        for (var block : blocks) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var entity = (PlacedPufferfishBlockEntity) level.getBlockEntity(pos);
            var fish = block instanceof HeavyPufferfishBlock ? PufferfishItems.HEAVY.toStack() : new ItemStack(Items.PUFFERFISH);
            entity.setFish(fish);
            var state = level.getBlockState(pos);
            var initial = state.getShape(level, pos).bounds();
            fish.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_10, 0.5, 0, 0));
            entity.setFish(fish);
            var grown = state.getShape(level, pos).bounds();
            helper.assertTrue(Math.abs(grown.getXsize() - initial.getXsize() * 2) < 0.0001
                    && Math.abs(grown.getYsize() - initial.getYsize() * 2) < 0.0001
                    && Math.abs(grown.getZsize() - initial.getZsize() * 2) < 0.0001,
                    "Decoration retained a cached unranked outline");
            helper.assertTrue(state.getCollisionShape(level, pos).bounds().equals(grown), "Outline and collision disagreed");
            var probe = new AABB(pos.getX() + 1.1, pos.getY() + 0.2, pos.getZ() + 0.4,
                    pos.getX() + 1.2, pos.getY() + 0.4, pos.getZ() + 0.6);
            helper.assertTrue(!level.noCollision(null, probe), "Collision traversal missed the fish outside its block cell");
            var restored = new PlacedPufferfishBlockEntity(pos, state);
            restored.loadWithComponents(entity.getUpdateTag(level.registryAccess()), level.registryAccess());
            helper.assertTrue(restored.shape(Direction.NORTH).bounds().equals(grown), "Synchronized fish lost its collision size");
            PufferfishDurability.activate(fish);
            fish.setDamageValue((fish.getMaxDamage() * 3 + 3) / 4);
            entity.setFish(fish);
            helper.assertTrue(state.getShape(level, pos).bounds().getYsize() < initial.getYsize()
                    && level.noCollision(null, probe), "Deflated fish retained its inflated collision");
            fish.remove(PufferfishPlease.CULTIVATION.get());
            entity.setFish(fish);
            helper.assertTrue(state.getShape(level, pos).bounds().getXsize() < initial.getXsize(), "Lowering rank retained the enlarged shape");
            level.removeBlock(pos, false);
        }
        helper.succeed();
    }

    /// The displayed fish determines whether a blast destroys the shared decoration block.
    @GameTest(template = "empty")
    public static void sturdyDecorationSurvivesAnExplosion(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var center = Vec3.atCenterOf(pos);
        var block = PufferfishBlocks.PLACED_FISH.get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var display = (PlacedPufferfishBlockEntity) java.util.Objects.requireNonNull(level.getBlockEntity(pos));
        display.setFish(PufferfishItems.STURDY.toStack());
        level.explode(null, center.x, center.y, center.z, 1, net.minecraft.world.level.Level.ExplosionInteraction.BLOCK);
        helper.assertTrue(level.getBlockEntity(pos) == display && display.fish().is(PufferfishItems.STURDY.get()),
                "Explosion destroyed the obsidian shell or its stored fish");
        display.setFish(new ItemStack(Items.PUFFERFISH));
        level.explode(null, center.x, center.y, center.z, 1, net.minecraft.world.level.Level.ExplosionInteraction.BLOCK);
        helper.assertTrue(level.isEmptyBlock(pos), "Ordinary fish inherited the obsidian shell");
        helper.succeed();
    }

    private static PlayerInteractEvent.RightClickBlock use(Player player, BlockPos floor) {
        var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, floor,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false));
        NeoForge.EVENT_BUS.post(event);
        return event;
    }

    private static Player player(GameTestHelper helper, GameType mode) {
        var player = helper.makeMockPlayer(mode);
        mode.updatePlayerAbilities(player.getAbilities());
        player.setShiftKeyDown(true);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(0, 2, 0))));
        player.setYRot(0);
        return player;
    }

    @GameTest(template = "empty")
    public static void allFishPreserveComponentsThroughPlacementSavingAndDrops(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 1, 2));
        var pos = floor.above();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var player = player(helper, GameType.SURVIVAL);
        for (var stack : TestItems.fishVariants()) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Display fish"));
            stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.RESPIRATION), 3);
            stack.setCount(2);
            var expected = stack.copyWithCount(1);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var event = use(player, floor);
            helper.assertTrue(event.isCanceled() && event.getCancellationResult().consumesAction() && stack.getCount() == 1,
                    "Sneak-use did not place exactly one fish");
            var placed = (PlacedPufferfishBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(placed != null && ItemStack.matches(expected, placed.fish())
                    && placed.getBlockState().getValue(PlacedPufferfishBlock.FACING) == player.getDirection().getOpposite(),
                    "Placement lost fish components or did not face the player");
            var restored = new PlacedPufferfishBlockEntity(pos, placed.getBlockState());
            restored.loadWithComponents(placed.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            helper.assertTrue(ItemStack.matches(expected, restored.fish()), "Saved fish did not survive loading");
            restored.loadWithComponents(placed.getUpdateTag(level.registryAccess()), level.registryAccess());
            helper.assertTrue(ItemStack.matches(expected, restored.fish()), "Fish update packet lost components");
            helper.assertTrue(ItemStack.matches(expected, placed.getBlockState().getBlock().getCloneItemStack(level, pos, placed.getBlockState())),
                    "Pick-block did not return the original fish");
            level.destroyBlock(pos, true);
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(0.5));
            helper.assertTrue(drops.size() == 1 && ItemStack.matches(expected, drops.getFirst().getItem()), "Broken fish did not drop exactly its stored item");
            drops.forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void placementRespectsCancellationAndUseModes(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 1, 2));
        var pos = floor.above();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var player = player(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PufferfishItems.GOLDEN.get(), 2));
        Consumer<BlockEvent.EntityPlaceEvent> deny = event -> { if (event.getPos().equals(pos)) event.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            helper.assertTrue(!use(player, floor).getCancellationResult().consumesAction() && level.isEmptyBlock(pos)
                    && player.getMainHandItem().getCount() == 2, "Denied placement changed the world or consumed a fish");
        } finally { NeoForge.EVENT_BUS.unregister(deny); }
        player.setShiftKeyDown(false);
        helper.assertTrue(!use(player, floor).isCanceled() && level.isEmptyBlock(pos), "Normal right-click was intercepted");
        for (var mode : List.of(GameType.ADVENTURE, GameType.SPECTATOR)) {
            var restricted = player(helper, mode);
            restricted.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PUFFERFISH));
            use(restricted, floor);
            helper.assertTrue(level.isEmptyBlock(pos) && restricted.getMainHandItem().getCount() == 1, "Restricted player placed a fish");
        }
        var creative = player(helper, GameType.CREATIVE);
        creative.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PufferfishItems.GOLDEN.get()));
        helper.assertTrue(use(creative, floor).getCancellationResult().consumesAction() && creative.getMainHandItem().getCount() == 1,
                "Creative placement consumed a fish");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fishCanFloatAndBeWaterloggedWithoutReplacingSolidBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 1, 2));
        var pos = floor.above();
        var player = player(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PUFFERFISH, 3));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        helper.assertTrue(!use(player, floor).getCancellationResult().consumesAction() && player.getMainHandItem().getCount() == 3,
                "Placement overwrote an occupied block");
        level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
        helper.assertTrue(use(player, floor).getCancellationResult().consumesAction()
                && level.getBlockState(pos).getValue(PlacedPufferfishBlock.WATERLOGGED), "Underwater placement did not retain water");
        level.destroyBlock(floor, false);
        helper.assertTrue(level.getBlockState(pos).is(PufferfishBlocks.PLACED_FISH.get()), "Floating fish disappeared after removing support");
        level.destroyBlock(pos, true);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(0.5));
        helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.PUFFERFISH), "Breaking a floating fish lost or duplicated its item");
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var side = floor.east();
        var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, floor,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0.5, 0, 0), Direction.EAST, floor, false));
        NeoForge.EVENT_BUS.post(event);
        helper.assertTrue(event.getCancellationResult().consumesAction() && level.getBlockState(side).is(PufferfishBlocks.PLACED_FISH.get()),
                "Fish could not be placed beside a block without floor support");
        helper.succeed();
    }
}
