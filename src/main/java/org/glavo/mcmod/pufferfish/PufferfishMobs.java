// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.RegistryAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.jetbrains.annotations.Nullable;

public final class PufferfishMobs {
    public static final TagKey<Item> FOOD = TagKey.create(Registries.ITEM, PufferfishPlease.id("pufferfish_food"));
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, PufferfishPlease.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    public static final Map<String, Variant> VARIANTS;

    static {
        var variants = new LinkedHashMap<String, Variant>();
        for (int i = 0; i < PufferfishItems.COPPER_VARIANTS.size(); i++) {
            add(variants, PufferfishItems.COPPER_VARIANTS.get(i), i % 4 == 0 ? 0xC5724B : 0x58B69C, 0x653322, 4);
        }
        add(variants, PufferfishItems.IRON, 0xCDD2D3, 0x73787F, 4);
        add(variants, PufferfishItems.GOLDEN, 0xFAD64A, 0xB26411, 8);
        add(variants, PufferfishItems.DIAMOND, 0x6EE1D6, 0x258C91, 16, 64);
        add(variants, PufferfishItems.STURDY, 0x1B132C, 0x8760C2, 4);
        add(variants, PufferfishItems.REDSTONE, 0x8F1616, 0xFF3824, 8);
        add(variants, PufferfishItems.AMETHYST, 0x9B6CE0, 0xEBD2FF, 8);
        add(variants, PufferfishItems.SCULK, 0x0B252E, 0x1CE3D4, 16, 64);
        add(variants, PufferfishItems.NETHERITE, 0x594F52, 0xE5DED1, 64, 1024);
        add(variants, PufferfishItems.HEAVY, 0x73787F, 0xE5F0FA, 256, 4096);
        add(variants, PufferfishItems.RADIANT, 0x9A92AE, 0xFFBE20, 256, 4096);
        add(variants, PufferfishItems.VOID, 0x0B0812, 0xCC00FA, 0);
        VARIANTS = Collections.unmodifiableMap(variants);
    }

    private PufferfishMobs() {}

    private static void add(Map<String, Variant> variants, DeferredItem<? extends Item> fish, int shell, int spots, int rarity) {
        add(variants, fish, shell, spots, rarity, rarity);
    }

    private static void add(Map<String, Variant> variants, DeferredItem<? extends Item> fish, int shell, int spots, int rarity, int conduitRarity) {
        String name = fish.getId().getPath();
        var entity = ENTITIES.register(name, () -> {
            var builder = EntityType.Builder.<MaterialPufferfish>of((type, level) -> new MaterialPufferfish(type, level, fish.get()), MobCategory.WATER_AMBIENT)
                    .sized(0.7F, 0.7F).eyeHeight(0.455F).clientTrackingRange(4);
            if (fish == PufferfishItems.VOID || name.startsWith("netherite_") || name.startsWith("radiant_") || name.startsWith("heavy_")) builder.fireImmune();
            return builder.build(PufferfishPlease.id(name).toString());
        });
        var bucket = ITEMS.register(name + "_bucket", () -> PufferfishVariant.of(new ItemStack(fish.get())).bind(new MobBucketItem(entity.get(), Fluids.WATER, SoundEvents.BUCKET_EMPTY_FISH,
                mobProperties(fish).stacksTo(1))));
        var egg = ITEMS.register(name + "_spawn_egg", () -> PufferfishVariant.of(new ItemStack(fish.get())).bind(new DeferredSpawnEggItem(entity, shell, spots, mobProperties(fish))));
        variants.put(name, new Variant(fish, entity, bucket, egg, rarity, conduitRarity));
    }

    /// Keeps void eggs and buckets fireproof without altering other containers.
    private static Item.Properties mobProperties(DeferredItem<? extends Item> fish) {
        var properties = new Item.Properties();
        return fish == PufferfishItems.VOID ? PufferfishMaterial.VOID.protect(properties) : properties;
    }

    /// Resolves a material fish item; buckets and other derivatives are not accepted.
    @Nullable
    public static Variant variant(ItemStack fish) {
        var id = BuiltInRegistries.ITEM.getKey(fish.getItem());
        return id.getNamespace().equals(PufferfishPlease.MODID) ? VARIANTS.get(id.getPath()) : null;
    }

    public static ItemStack dyedEgg(DyeColor color) {
        var stack = new ItemStack(Items.PUFFERFISH_SPAWN_EGG);
        stack.set(PufferfishPlease.COLOR.get(), color);
        stack.set(net.minecraft.core.component.DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.translatable(
                "item.pufferfish_please.dyed_pufferfish_spawn_egg", net.minecraft.network.chat.Component.translatable("color.minecraft." + color.getName())));
        return stack;
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener(PufferfishMobs::attributes);
        bus.addListener(PufferfishMobs::placements);
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(() ->
                VARIANTS.values().forEach(variant -> net.minecraft.world.level.block.DispenserBlock.registerBehavior(variant.bucket().get(),
                        net.minecraft.world.level.block.DispenserBlock.DISPENSER_REGISTRY.get(Items.PUFFERFISH_BUCKET)))));
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        VARIANTS.values().forEach(variant -> event.put(variant.entity().get(), PufferfishMobConfig.attributes(variant.fish().toStack())));
    }

    /// The Shoal also supports natural schools in deep water and sky pools at the usual material rarities.
    private static void placements(RegisterSpawnPlacementsEvent event) {
        VARIANTS.values().forEach(variant -> event.register(variant.entity().get(), SpawnPlacementTypes.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, level, reason, pos, random) ->
                        (reason != MobSpawnType.NATURAL || variant.rarity() > 0) &&
                        (reason == MobSpawnType.NATURAL && level.getLevel().dimension() == PelagicShoal.LEVEL
                                ? level.getBlockState(pos).is(Blocks.WATER) && level.isWaterAt(pos.below())
                                        && level.getBlockState(pos.above()).is(Blocks.WATER)
                                : WaterAnimal.checkSurfaceWaterAnimalSpawnRules(type, level, reason, pos, random))
                                && (reason != MobSpawnType.NATURAL || random.nextInt(Math.max(1,
                                        (PufferfishConduitSpawning.isInRange(level.getLevel(), pos)
                                                ? variant.conduitRarity() : variant.rarity())
                                                / org.glavo.mcmod.pufferfish.weather.PufferfishWeather.rarityDivisor(level.getLevel()))) == 0),
                RegisterSpawnPlacementsEvent.Operation.REPLACE));
    }

    public static void naturalTraits(FinalizeSpawnEvent event) {
        if (event.getSpawnType() != MobSpawnType.NATURAL || !(event.getEntity() instanceof Pufferfish fish)) return;
        if (fish.getType() == EntityType.PUFFERFISH && fish.getRandom().nextInt(4) == 0) {
            PufferfishColors.set(fish, DyeColor.byId(fish.getRandom().nextInt(16)));
        }
        if (PufferfishData.stored(fish).has(PufferfishPlease.CULTIVATION.get())) return;
        // Natural cultivation chances are 10%, 2%, and 0.2%; active conduits divide each by four.
        double traitBoost = org.glavo.mcmod.pufferfish.weather.PufferfishWeather.naturalTraitMultiplier(fish.level());
        int roll = fish.getRandom().nextInt(PufferfishConduitSpawning.isInRange(fish.level(), fish.blockPosition()) ? 2000 : 500);
        int commonLimit = (int) Math.round(50 * traitBoost);
        int rareLimit = commonLimit + (int) Math.round(10 * traitBoost);
        int epicLimit = rareLimit + (int) Math.max(1, Math.round(traitBoost));
        var rank = roll < commonLimit ? PufferfishLevel.LEVEL_1 : roll < rareLimit ? PufferfishLevel.LEVEL_2
                : roll < epicLimit ? PufferfishLevel.LEVEL_3 : null;
        var stack = PufferfishData.copy(fish);
        boolean changed = false;
        if (rank != null) {
            PufferfishDurability.activate(stack);
            stack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(rank, fish.getRandom().nextDouble(), 0, 0));
            changed = true;
        }
        if (!stack.has(PufferfishPlease.GENES.get())) {
            var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.rollNaturalGenes(
                    fish.level(), fish.blockPosition(), fish.getRandom());
            if (!genes.isDefault()) {
                org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.set(stack, genes);
                changed = true;
            }
        }
        if (changed) PufferfishData.set(fish, stack);
    }

    /// Samples unranked fish using warm-ocean spawn weights adjusted by natural rarity checks.
    public static ItemStack naturalFish(RegistryAccess registries, RandomSource random) {
        var candidates = registries.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.WARM_OCEAN).value()
                .getMobSettings().getMobs(MobCategory.WATER_AMBIENT).unwrap();
        double total = candidates.stream().mapToDouble(PufferfishMobs::naturalWeight).sum();
        if (total <= 0) return ItemStack.EMPTY;
        double roll = random.nextDouble() * total;
        for (var entry : candidates) {
            roll -= naturalWeight(entry);
            if (roll >= 0) continue;
            if (entry.type == EntityType.PUFFERFISH) {
                var fish = new ItemStack(Items.PUFFERFISH);
                return random.nextInt(4) == 0 ? PufferfishColors.dye(fish, DyeColor.byId(random.nextInt(16))) : fish;
            }
            return new ItemStack(variant(entry.type).fish().get());
        }
        return ItemStack.EMPTY;
    }

    /// Resolves a material fish entity through the registration names shared with its fish item.
    @Nullable
    private static Variant variant(EntityType<?> type) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return id.getNamespace().equals(PufferfishPlease.MODID) ? VARIANTS.get(id.getPath()) : null;
    }

    /// Excludes unrelated aquatic mobs and applies each material's natural rarity divisor.
    private static double naturalWeight(MobSpawnSettings.SpawnerData entry) {
        if (entry.type == EntityType.PUFFERFISH) return entry.getWeight().asInt();
        @Nullable var variant = variant(entry.type);
        return variant == null || variant.rarity() <= 0 ? 0 : entry.getWeight().asInt() / (double) variant.rarity();
    }

    public static void feed(PlayerInteractEvent.EntityInteract event) {
        var player = event.getEntity();
        if (!(event.getTarget() instanceof Pufferfish fish) || !fish.isAlive()
                || player.isSpectator() || !player.mayBuild()) return;
        var stack = event.getItemStack();
        if (fish.level() instanceof ServerLevel server) {
            if (org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.tryFeedForBreeding(server, fish, player, stack)) {
                if (!player.hasInfiniteMaterials()) {
                    var food = stack.getFoodProperties(fish);
                    var remainder = (food != null ? food.usingConvertsTo().orElseGet(stack::getCraftingRemainingItem)
                            : stack.getCraftingRemainingItem()).copy();
                    player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(stack, player, remainder));
                }
                event.setCancellationResult(InteractionResult.sidedSuccess(false));
                event.setCanceled(true);
                return;
            }
        } else if (org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.canAcceptBreedingFood(fish, stack)) {
            event.setCancellationResult(InteractionResult.sidedSuccess(true));
            event.setCanceled(true);
            return;
        }
        if (fish.getHealth() >= fish.getMaxHealth()) return;
        if (!stack.is(FOOD)) return;
        var food = stack.getFoodProperties(fish);
        if (food == null || food.nutrition() <= 0) return;
        if (fish.level() instanceof ServerLevel level) {
            var crumbs = new ItemParticleOption(ParticleTypes.ITEM, stack.copyWithCount(1));
            float heal = food.nutrition();
            var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(PufferfishData.stored(fish));
            if (genes.hasTrait(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.PLUMP)) heal *= 1.5F;
            if (genes.hasTrait(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.VENOMOUS)) heal *= 0.8F;
            fish.heal(heal);
            fish.setPersistenceRequired();
            if (!player.hasInfiniteMaterials()) {
                var remainder = food.usingConvertsTo().orElseGet(stack::getCraftingRemainingItem).copy();
                player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(stack, player, remainder));
            }
            fish.playSound(SoundEvents.GENERIC_EAT, 1, 1);
            fish.gameEvent(GameEvent.EAT);
            var mouth = fish.getEyePosition().add(fish.getLookAngle().scale(fish.getBbWidth() * 0.5));
            level.sendParticles(crumbs, mouth.x, mouth.y, mouth.z, 5, 0.08, 0.08, 0.08, 0.02);
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(fish.level().isClientSide));
        event.setCanceled(true);
    }

    public record Variant(DeferredItem<? extends Item> fish, DeferredHolder<EntityType<?>, EntityType<MaterialPufferfish>> entity,
            DeferredItem<MobBucketItem> bucket, DeferredItem<DeferredSpawnEggItem> egg, int rarity, int conduitRarity) {}
}
