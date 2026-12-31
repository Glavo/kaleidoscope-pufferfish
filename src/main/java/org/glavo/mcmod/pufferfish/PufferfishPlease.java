// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import org.glavo.mcmod.pufferfish.compat.create.CreateIntegration;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.crafting.IngredientType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.glavo.mcmod.pufferfish.entity.ThrownPufferfish;
import org.glavo.mcmod.pufferfish.entity.PufferfishFlailHead;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.shoal.SovereignBlocks;
import org.glavo.mcmod.pufferfish.shoal.TidalBlocks;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaRecipe;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;

@Mod(PufferfishPlease.MODID)
public class PufferfishPlease {
    public static final String MODID = "pufferfish_please";
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, MODID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, MODID);
    private static final DeferredRegister<net.minecraft.world.item.crafting.RecipeType<?>> RECIPE_TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, MODID);
    public static final DeferredHolder<net.minecraft.world.item.crafting.RecipeType<?>, net.minecraft.world.item.crafting.RecipeType<FishProcessingRecipe>> FISH_PROCESSING_TYPE =
            RECIPE_TYPES.register("fish_processing", () -> new net.minecraft.world.item.crafting.RecipeType<>() {
                @Override public String toString() { return id("fish_processing").toString(); }
            });
    public static final DeferredHolder<RecipeSerializer<?>, FishProcessingRecipe.Serializer> FISH_PROCESSING_RECIPE =
            RECIPES.register("fish_processing", FishProcessingRecipe.Serializer::new);
    private static final DeferredRegister<IngredientType<?>> INGREDIENTS = DeferredRegister.create(NeoForgeRegistries.INGREDIENT_TYPES, MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DyeColor>> COLOR = COMPONENTS.register("color",
            () -> DataComponentType.<DyeColor>builder().persistent(DyeColor.CODEC).networkSynchronized(DyeColor.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PufferfishDurability.State>> MANAGED_DURABILITY =
            COMPONENTS.register("managed_durability", () -> DataComponentType.<PufferfishDurability.State>builder()
                    .persistent(PufferfishDurability.State.CODEC).networkSynchronized(PufferfishDurability.State.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PufferfishCultivation>> CULTIVATION =
            COMPONENTS.register("cultivation", () -> DataComponentType.<PufferfishCultivation>builder()
                    .persistent(PufferfishCultivation.CODEC).networkSynchronized(PufferfishCultivation.STREAM_CODEC).build());
    /// Sparse duel win/loss/streak record attached after a pufferfish completes its first match.
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord>> DUEL_RECORD =
            COMPONENTS.register("duel_record", () -> DataComponentType.<org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord>builder()
                    .persistent(org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.CODEC)
                    .networkSynchronized(org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.STREAM_CODEC).build());
    /// Sparse genome storing body size, dominant/recessive traits and lineage lock state.
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<org.glavo.mcmod.pufferfish.genetics.PufferfishGenes>> GENES =
            COMPONENTS.register("genes", () -> DataComponentType.<org.glavo.mcmod.pufferfish.genetics.PufferfishGenes>builder()
                    .persistent(org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.CODEC)
                    .networkSynchronized(org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.STREAM_CODEC).build());
    /// Active breeding courtship, cooldown and juvenile timers on pufferfish entities (server-only).
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.State>> BREEDING_STATE =
            ATTACHMENTS.register("breeding_state", () -> AttachmentType.builder(() -> org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.State.DEFAULT)
                    .serialize(org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.State.CODEC).build());
    /// Leash walking distance, guard cooldown, foraging cooldown and release grace state on pufferfish entities (server-only).
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<org.glavo.mcmod.pufferfish.walking.PufferfishWalking.State>> WALKING_STATE =
            ATTACHMENTS.register("walking_state", () -> AttachmentType.builder(() -> org.glavo.mcmod.pufferfish.walking.PufferfishWalking.State.DEFAULT)
                    .serialize(org.glavo.mcmod.pufferfish.walking.PufferfishWalking.State.CODEC).build());
    /// Transient client-visible flag suppressing dry-land flopping right after unleashing a pufferfish.
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> WALKING_GRACE =
            ATTACHMENTS.register("walking_grace", () -> AttachmentType.builder(() -> Boolean.FALSE)
                    .sync(net.minecraft.network.codec.ByteBufCodecs.BOOL).build());
    /// Server-side duel membership, corner badge, stun state and pending restore health on pufferfish entities.
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<org.glavo.mcmod.pufferfish.duel.PufferfishDuelState>> DUEL_STATE =
            ATTACHMENTS.register("duel_state", () -> AttachmentType.builder(() -> org.glavo.mcmod.pufferfish.duel.PufferfishDuelState.DEFAULT)
                    .serialize(org.glavo.mcmod.pufferfish.duel.PufferfishDuelState.CODEC).build());
    /// Persistent canopy lock and temporary charge.
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PufferfishUmbrellaState>> UMBRELLA_STATE =
            COMPONENTS.register("umbrella_state", () -> DataComponentType.<PufferfishUmbrellaState>builder()
                    .persistent(PufferfishUmbrellaState.CODEC).networkSynchronized(PufferfishUmbrellaState.STREAM_CODEC).build());
    /// Shaped recipes with inherited skin properties.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishUmbrellaRecipe.Serializer> UMBRELLA_RECIPE =
            RECIPES.register("pufferfish_skin_umbrella", PufferfishUmbrellaRecipe.Serializer::new);
    /// Shaped armor recipes transferring thick-skinned durability during assembly.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishArmorRecipe.Serializer> ARMOR_RECIPE =
            RECIPES.register("pufferfish_skin_armor", PufferfishArmorRecipe.Serializer::new);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PufferfishLevel>> SKIN_LEVEL =
            COMPONENTS.register("skin_level", () -> DataComponentType.<PufferfishLevel>builder()
                    .persistent(PufferfishLevel.CODEC).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.fromCodec(PufferfishLevel.CODEC)).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<DyeColor>> ENTITY_COLOR = ATTACHMENTS.register("color",
            () -> AttachmentType.builder(() -> DyeColor.WHITE).serialize(DyeColor.CODEC).sync(DyeColor.STREAM_CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ItemStack>> FISH_ITEM = ATTACHMENTS.register("fish_item",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY).serialize(ItemStack.OPTIONAL_CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<java.util.List<ItemStack>>> GOLEM_FISH = ATTACHMENTS.register("golem_fish",
            () -> AttachmentType.<java.util.List<ItemStack>>builder(() -> java.util.List.of())
                    .serialize(ItemStack.SINGLE_ITEM_CODEC.listOf(0, PufferfishGolemStack.MAX_SUPPORTED_COUNT - 1))
                    .sync(ItemStack.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list(PufferfishGolemStack.MAX_SUPPORTED_COUNT - 1)))
                    .build());
    public static final DeferredHolder<EntityType<?>, EntityType<ThrownPufferfish>> THROWN_PUFFERFISH = ENTITIES.register("thrown_pufferfish",
            () -> EntityType.Builder.<ThrownPufferfish>of(ThrownPufferfish::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build(id("thrown_pufferfish").toString()));
    /// The transient tethered head; the weapon remains in the player's inventory.
    public static final DeferredHolder<EntityType<?>, EntityType<PufferfishFlailHead>> FLAIL_HEAD = ENTITIES.register("pufferfish_flail_head",
            () -> EntityType.Builder.<PufferfishFlailHead>of(PufferfishFlailHead::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(1).noSave()
                    .build(id("pufferfish_flail_head").toString()));
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishShieldRecipe.Serializer> SHIELD_RECIPE =
            RECIPES.register("pufferfish_skin_shield", PufferfishShieldRecipe.Serializer::new);
    /// The shaped flail recipe serializer, which retains the ingredient fish's component changes.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishCraftingRecipe.Serializer> FLAIL_RECIPE =
            RECIPES.register("pufferfish_flail", () -> new PufferfishCraftingRecipe.Serializer(true));
    /// Material upgrades preserve weapon data while discarding dye.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishCraftingRecipe.Serializer> MATERIAL_RECIPE =
            RECIPES.register("material_pufferfish", () -> new PufferfishCraftingRecipe.Serializer(false));
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishLampRecipe.Serializer> LAMP_RECIPE =
            RECIPES.register("pufferfish_lamp", PufferfishLampRecipe.Serializer::new);
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<PufferfishDyeRecipe>> DYE_RECIPE =
            RECIPES.register("dye_pufferfish", () -> new SimpleCraftingRecipeSerializer<>(PufferfishDyeRecipe::new));
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<PufferfishBucketRecipe>> BUCKET_RECIPE =
            RECIPES.register("bucket_pufferfish", () -> new SimpleCraftingRecipeSerializer<>(PufferfishBucketRecipe::new));
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<CopperPufferfishWaxRecipe>> WAX_RECIPE =
            RECIPES.register("wax_copper_pufferfish", () -> new SimpleCraftingRecipeSerializer<>(CopperPufferfishWaxRecipe::new));
    public static final DeferredHolder<IngredientType<?>, IngredientType<PufferfishIngredient>> PUFFERFISH_INGREDIENT =
            INGREDIENTS.register("pufferfish", () -> new IngredientType<>(PufferfishIngredient.CODEC));
    public static final DeferredHolder<RecipeSerializer<?>, NetheritePufferfishUpgradeRecipe.Serializer> NETHERITE_UPGRADE =
            RECIPES.register("netherite_pufferfish_upgrade", NetheritePufferfishUpgradeRecipe.Serializer::new);

    /// The smithing upgrade from netherite to radiant pufferfish.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishUpgradeRecipe.Serializer> RADIANT_UPGRADE =
            RECIPES.register("radiant_pufferfish_upgrade", () -> new PufferfishUpgradeRecipe.Serializer(Items.NETHER_STAR, PufferfishItems.RADIANT));
    /// Consumes a dragon egg to forge the unique void relic.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishUpgradeRecipe.Serializer> VOID_UPGRADE =
            RECIPES.register("void_pufferfish_upgrade", () -> new PufferfishUpgradeRecipe.Serializer(Items.DRAGON_EGG, PufferfishItems.VOID));

    /// The smithing upgrade from netherite to heavy pufferfish.
    public static final DeferredHolder<RecipeSerializer<?>, PufferfishUpgradeRecipe.Serializer> HEAVY_UPGRADE =
            RECIPES.register("heavy_pufferfish_upgrade", () -> new PufferfishUpgradeRecipe.Serializer(Items.HEAVY_CORE, PufferfishItems.HEAVY));

    static {
        TABS.register("pufferfish", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.pufferfish_please"))
                .icon(() -> new ItemStack(Items.PUFFERFISH))
                .displayItems((parameters, output) -> {
                    PufferfishVariant.ALL.stream().filter(variant -> variant != PufferfishVariant.NORMAL)
                            .forEach(variant -> output.accept(variant.fish()));
                    for (var color : PufferfishVariant.DYED.keySet()) {
                        output.accept(PufferfishColors.dye(new ItemStack(Items.PUFFERFISH_BUCKET), color));
                    }
                    PufferfishMobs.VARIANTS.values().forEach(variant -> output.accept(variant.bucket()));
                    PufferfishMobs.VARIANTS.values().forEach(variant -> output.accept(variant.egg()));
                    for (var color : PufferfishVariant.DYED.keySet()) {
                        output.accept(PufferfishMobs.dyedEgg(color));
                    }

                    output.accept(PufferfishItems.SASHIMI);
                    output.accept(PufferfishItems.RAW_BAOZI);
                    output.accept(PufferfishItems.BAOZI);
                    output.accept(PufferfishItems.BRAISED);
                    output.accept(PufferfishItems.BRAISED_RICE_BOWL);
                    output.accept(PufferfishItems.ZOSUI);
                    if (ModList.get().isLoaded("kaleidoscope_cookery")) {
                        output.accept(org.glavo.mcmod.pufferfish.compat.cookery.CookeryFoodIntegration.STARGAZY_PIE_ITEM);
                        if (ModList.get().isLoaded("kaleidoscope_chinesefood")) {
                            output.accept(PufferfishItems.SKIN_BROTH);
                            output.accept(org.glavo.mcmod.pufferfish.compat.cookery.CookeryFoodIntegration.ASPIC_ITEM);
                        }
                    }
                    output.accept(PufferfishItems.PUMP);
                    output.accept(PufferfishBlocks.PROCESSING_TABLE);
                    output.accept(PufferfishItems.UPGRADE_TEMPLATE);
                    output.accept(PufferfishItems.ANCIENT_PEARL);

                    output.accept(PufferfishItems.FLAIL);
                    for (var color : PufferfishVariant.DYED.keySet()) {
                        var flail = new ItemStack(PufferfishItems.FLAIL.get());
                        flail.set(COLOR.get(), color);
                        output.accept(flail);
                    }
                    PufferfishItems.FLAIL_VARIANTS.stream().skip(1).forEach(output::accept);

                    PufferfishVariant.ALL.forEach(variant -> output.accept(variant.skin()));
                    PufferfishShields.VARIANTS.values().forEach(output::accept);
                    PufferfishUmbrellas.VARIANTS.values().forEach(output::accept);
                    PufferfishArmor.VARIANTS.values().forEach(output::accept);
                    PufferfishCatArmor.VARIANTS.values().forEach(output::accept);
                    PufferfishBoats.VARIANTS.values().forEach(variant -> output.accept(variant.item()));
                    output.accept(PufferfishChariots.ITEM);
                    output.accept(PufferfishBalloons.ITEM);
                    output.accept(org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry.DUEL_FLAG);
                    output.accept(org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry.DUEL_BELL_ITEM);

                    PufferfishLamps.VARIANTS.values().forEach(variant -> output.accept(variant.block().get()));
                    if (ModList.get().isLoaded("create")) {
                        output.accept(CreateIntegration.ENGINE_ITEM.get());
                    }
                    output.accept(PufferfishBlocks.CONDUIT);
                    output.accept(PufferfishBlocks.ANCIENT_CONDUIT);
                    output.accept(PufferfishBlocks.ANCIENT_PRISMARINE);
                    output.accept(PufferfishBlocks.SUSPICIOUS_ANCIENT_PRISMARINE);
                    output.accept(TidalBlocks.TIDE_FAN_CORAL);
                    output.accept(TidalBlocks.GILL_PLATE);
                    output.accept(TidalBlocks.TIDAL_GILL_BRICKS);
                    output.accept(SovereignBlocks.TROPHY);
                    output.accept(SovereignBlocks.PATTERN);
                }).build());
    }

    public PufferfishPlease(IEventBus bus, ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, PufferfishMobConfig.SPEC,
                MODID + "-mobs.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, PufferfishCombatConfig.SPEC,
                MODID + "-combat.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, PufferfishUmbrellaConfig.SPEC,
                MODID + "-umbrella.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, PufferfishChariotConfig.SPEC,
                MODID + "-chariot.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, PufferfishBalloonConfig.SPEC,
                MODID + "-balloon.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                org.glavo.mcmod.pufferfish.weather.PufferfishWeatherConfig.SPEC,
                MODID + "-weather.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                org.glavo.mcmod.pufferfish.genetics.PufferfishGeneticsConfig.SPEC,
                MODID + "-genetics.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                org.glavo.mcmod.pufferfish.walking.PufferfishWalkingConfig.SPEC,
                MODID + "-walking.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                org.glavo.mcmod.pufferfish.duel.PufferfishDuelConfig.SPEC,
                MODID + "-duel.toml");
        if (ModList.get().isLoaded("create")) {
            CreateIntegration.register(bus, container);
        }
        PufferfishItems.register(bus);
        PufferfishAdvancements.register(bus);
        PufferfishEffects.register(bus);
        PufferfishMobs.register(bus);
        if (ModList.get().isLoaded("kaleidoscope_chinesefood")) {
            org.glavo.mcmod.pufferfish.compat.chinesefood.ChineseFoodIntegration.register(bus);
        }
        if (ModList.get().isLoaded("kaleidoscope_cookery")) {
            org.glavo.mcmod.pufferfish.compat.cookery.CookeryFoodIntegration.register(bus);
        }
        PufferfishShields.register(bus);
        PufferfishUmbrellas.register(bus);
        PufferfishArmor.register(bus);
        PufferfishCatArmor.register(bus);
        PufferfishBoats.register(bus);
        PufferfishChariots.register(bus);
        PufferfishBalloons.register(bus);
        org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry.register(bus);
        org.glavo.mcmod.pufferfish.weather.PufferfishWeather.register(bus);
        PufferfishLamps.register(bus);
        PufferfishBlocks.register(bus);
        org.glavo.mcmod.pufferfish.worldgen.PufferfishRuins.register(bus);
        PelagicShoal.register(bus);
        COMPONENTS.register(bus);
        ATTACHMENTS.register(bus);
        ENTITIES.register(bus);
        RECIPES.register(bus);
        RECIPE_TYPES.register(bus);
        INGREDIENTS.register(bus);
        TABS.register(bus);
        bus.addListener(PufferfishPlease::addCreativeTabContents);
        bus.addListener(FlailAttackPayload::register);
        bus.addListener(ChariotInputPayload::register);
        bus.addListener(BalloonInputPayload::register);
        NeoForge.EVENT_BUS.addListener(PufferfishCommands::register);
        NeoForge.EVENT_BUS.addListener(FishProcessingTableBlockEntity::brushTick);
        NeoForge.EVENT_BUS.addListener(CopperPufferfish::interact);
        NeoForge.EVENT_BUS.addListener(PufferfishColors::interact);
        NeoForge.EVENT_BUS.addListener(PufferfishMobs::feed);
        NeoForge.EVENT_BUS.addListener(PufferfishColors::colorDrops);
        NeoForge.EVENT_BUS.addListener(PufferfishMobs::naturalTraits);
        NeoForge.EVENT_BUS.addListener(PufferfishSize::joinLevel);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding::joinLevel);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding::tickEntity);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.walking.PufferfishWalking::interact);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.walking.PufferfishWalking::onJoinLevel);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.walking.PufferfishWalking::beforeLeash);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.walking.PufferfishWalking::tickEntity);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.walking.PufferfishWalking::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onJoinLevel);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onLevelTick);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onEntityTick);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onEffectApplicable);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onDamagePre);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.duel.PufferfishDuels::onDamagePost);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel server) {
                org.glavo.mcmod.pufferfish.duel.PufferfishDuelManager.clearLevel(server);
                VoidPufferfishBehavior.clearLevel(server);
                RedstonePufferfishBehavior.clearLevel(server);
                AmethystResonance.clearLevel(server);
                org.glavo.mcmod.pufferfish.shoal.ShoalGate.clearLevel(server);
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) -> {
            org.glavo.mcmod.pufferfish.duel.PufferfishDuelManager.clearAll();
            VoidPufferfishBehavior.clearAll();
            RedstonePufferfishBehavior.clearAll();
            AmethystResonance.clearAll();
            org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaCombat.clearAll();
            org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.clearAll();
            org.glavo.mcmod.pufferfish.shoal.ShoalGate.clearAll();
        });
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects::attributes);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects::tickPlayer);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects::tickMob);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects::blockEffects);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects::onFoodFinished);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects::luckyMobDropXp);
        NeoForge.EVENT_BUS.addListener(PufferfishHealth::joinLevel);
        NeoForge.EVENT_BUS.addListener(PufferfishZombieHeadgear::prepare);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, PufferfishZombieHeadgear::equip);
        NeoForge.EVENT_BUS.addListener(PufferfishFriendlyFire::damage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PufferfishFriendlyFire::attack);
        NeoForge.EVENT_BUS.addListener(PufferfishFriendlyFire::lightning);
        NeoForge.EVENT_BUS.addListener(PufferfishFriendlyFire::effect);
        NeoForge.EVENT_BUS.addListener(PufferfishMobThorns::retaliate);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishThrowing::use);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishPlacement::use);
        NeoForge.EVENT_BUS.addListener(PufferfishCombat::attributes);
        NeoForge.EVENT_BUS.addListener(PufferfishCombat::meleeHit);
        VoidPufferfishBehavior.register();
        NeoForge.EVENT_BUS.addListener(PufferfishDurability::beforeAttack);
        NeoForge.EVENT_BUS.addListener(PufferfishDurability::beforeDamage);
        NeoForge.EVENT_BUS.addListener(PufferfishDurability::repair);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishCultivation::pickupExperience);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PufferfishAwakening::afterDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishAwakening::afterDeath);
        NeoForge.EVENT_BUS.addListener(HeavyPufferfishBlock::poisonOnImpact);
        NeoForge.EVENT_BUS.addListener(PufferfishContactDamage::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishConduitSpawning::potentialSpawns);
        NeoForge.EVENT_BUS.addListener(PufferfishConduitSpawning::unload);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishEnchantments::applyBook);
        NeoForge.EVENT_BUS.addListener(PufferfishBlastProtection::reduceDamage);
        NeoForge.EVENT_BUS.addListener(PufferfishHeadgear::breathe);
        NeoForge.EVENT_BUS.addListener(PufferfishHeadgear::breatheMob);
        NeoForge.EVENT_BUS.addListener(PufferfishGolemStack::interact);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishGolemStack::spawn);
        NeoForge.EVENT_BUS.addListener(PufferfishGolemStack::tick);
        NeoForge.EVENT_BUS.addListener(PufferfishGolemStack::drops);
        NeoForge.EVENT_BUS.addListener(PufferfishHeadgear::retaliate);
        NeoForge.EVENT_BUS.addListener(PufferfishArmor::retaliate);
        NeoForge.EVENT_BUS.addListener(PufferfishRetaliation::effectsOnThorns);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishShields::onBlock);
        NeoForge.EVENT_BUS.addListener(PufferfishDurability::afterDamage);
        NeoForge.EVENT_BUS.addListener(RedstonePufferfishBehavior::tick);
        NeoForge.EVENT_BUS.addListener(AmethystResonance::tick);
        NeoForge.EVENT_BUS.addListener(SculkPufferfishBehavior::blockDarkness);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SculkPufferfishBehavior::devourSoul);
    }

    /// Appends all material pufferfish spawn eggs to the vanilla Spawn Eggs creative tab.
    private static void addCreativeTabContents(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS) {
            PufferfishMobs.VARIANTS.values().forEach(variant -> event.accept(variant.egg()));
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
