// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.glavo.mcmod.pufferfish.FishProcessingTableBlockEntity;
import org.glavo.mcmod.pufferfish.PlacedPufferfishBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishColors;
import org.glavo.mcmod.pufferfish.PufferfishConduitSpawning;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishMobs;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Server-authoritative underwater breeding, gene inheritance, purebred purification, pearl appraisal and mutation rules.
@NotNullByDefault
public final class PufferfishBreeding {
    /// Item tag listing foods that trigger courtship or accelerate juvenile growth.
    public static final TagKey<Item> BREEDING_FOOD =
            TagKey.create(Registries.ITEM, PufferfishPlease.id("pufferfish_breeding_food"));
    /// Subset of breeding foods granting gourmet mutation, purification and cooldown bonuses.
    public static final TagKey<Item> GOURMET_FOOD =
            TagKey.create(Registries.ITEM, PufferfishPlease.id("pufferfish_gourmet_breeding_food"));
    /// Visual scale multiplier applied to juvenile pufferfish.
    public static final float JUVENILE_SCALE = 0.62F;
    /// Duration of courtship love mode in ticks (30 seconds).
    public static final int LOVE_TICKS = 600;
    /// Search radius for finding a willing mate in water.
    public static final double MATE_SEARCH_RADIUS = 8.0;
    /// Scan radius for plump breeding acceleration aura sources.
    public static final int PLUMP_AURA_RADIUS = 6;

    /// Static breeding and genetics rules class.
    private PufferfishBreeding() {}

    /// Returns whether the given material requires an active conduit and gourmet food to breed true.
    public static boolean isRareRestricted(PufferfishMaterial material) {
        return switch (material) {
            case DIAMOND, STURDY, SCULK, NETHERITE, HEAVY, RADIANT, VOID -> true;
            default -> false;
        };
    }

    /// Reads the current breeding state attached to a pufferfish, or DEFAULT when absent.
    public static State state(Pufferfish fish) {
        @Nullable var state = fish.getExistingDataOrNull(PufferfishPlease.BREEDING_STATE);
        return state == null ? State.DEFAULT : state;
    }

    /// Updates or removes the breeding state attachment on a pufferfish.
    public static void setState(Pufferfish fish, State next) {
        if (next.isEmpty()) {
            fish.removeData(PufferfishPlease.BREEDING_STATE);
        } else {
            fish.setData(PufferfishPlease.BREEDING_STATE, next);
        }
    }

    /// Returns whether the pufferfish is currently a growing juvenile.
    public static boolean isJuvenile(Pufferfish fish) {
        return state(fish).isJuvenile();
    }

    /// Returns whether the pufferfish is currently courting a mate.
    public static boolean isInLove(Pufferfish fish) {
        return state(fish).inLove();
    }

    /// Attaches the underwater breeding goal when a pufferfish joins a server level.
    public static void joinLevel(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || fish.level().isClientSide()) return;
        boolean already = fish.goalSelector.getAvailableGoals().stream()
                .anyMatch(wrapped -> wrapped.getGoal() instanceof PufferfishBreedGoal);
        if (!already) {
            fish.goalSelector.addGoal(1, new PufferfishBreedGoal(fish));
        }
    }

    /// Ticks courtship, cooldown and juvenile growth counters for pufferfish carrying active breeding data.
    public static void tickEntity(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || fish.level().isClientSide() || !fish.isAlive()) return;
        @Nullable var current = fish.getExistingDataOrNull(PufferfishPlease.BREEDING_STATE);
        if (current == null || current.isEmpty()) return;

        int nextLove = Math.max(0, current.loveTicks() - 1);
        int nextCooldown = Math.max(0, current.cooldownTicks() - 1);
        int nextJuvenile = Math.max(0, current.juvenileTicks() - 1);
        boolean nextGourmet = nextLove > 0 && current.gourmetBonus();

        if (nextLove > 0 && fish.tickCount % 10 == 0 && fish.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART, fish.getX(), fish.getY() + fish.getBbHeight() + 0.15, fish.getZ(),
                    1, 0.2, 0.1, 0.2, 0.02);
        }
        setState(fish, new State(nextLove, nextCooldown, nextJuvenile, nextGourmet));
        if (current.isJuvenile() && nextJuvenile == 0) {
            PufferfishSize.update(fish);
        }
    }

    /// Performs a read-only check so the client cancels breeding-food right-clicks without eating bowl foods.
    public static boolean canAcceptBreedingFood(Pufferfish fish, ItemStack stack) {
        if (!stack.is(BREEDING_FOOD)) return false;
        var current = state(fish);
        if (current.isJuvenile()) return true;
        return fish.getHealth() >= fish.getMaxHealth() && !current.onCooldown() && !current.inLove();
    }

    /// Attempts to enter courtship or accelerate juvenile growth when a player feeds a breeding food.
    public static boolean tryFeedForBreeding(ServerLevel level, Pufferfish fish, Player player, ItemStack stack) {
        if (!stack.is(BREEDING_FOOD)) return false;
        var current = state(fish);
        if (current.isJuvenile()) {
            int shortened = Math.max(0, current.juvenileTicks() - Math.max(20, current.juvenileTicks() / 10));
            setState(fish, new State(0, current.cooldownTicks(), shortened, false));
            if (shortened == 0) PufferfishSize.update(fish);
            fish.playSound(SoundEvents.GENERIC_EAT, 0.8F, 1.3F);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    fish.getX(), fish.getY() + fish.getBbHeight() * 0.7, fish.getZ(), 4, 0.2, 0.15, 0.2, 0.02);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.breed_juvenile"), true);
            return true;
        }
        if (fish.getHealth() < fish.getMaxHealth()) return false;
        if (current.onCooldown()) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.breed_cooldown"), true);
            return false;
        }
        if (current.inLove()) return false;
        boolean gourmet = stack.is(GOURMET_FOOD);
        setState(fish, new State(LOVE_TICKS, 0, 0, gourmet));
        fish.setPersistenceRequired();
        fish.playSound(SoundEvents.GENERIC_EAT, 0.9F, 1.1F);
        level.sendParticles(ParticleTypes.HEART,
                fish.getX(), fish.getY() + fish.getBbHeight() + 0.15, fish.getZ(), 4, 0.25, 0.15, 0.25, 0.02);
        player.displayClientMessage(Component.translatable("message.pufferfish_please.breed_ready"), true);
        return true;
    }

    /// Completes mating between two courting adult pufferfish, spawning one juvenile and starting parent cooldowns.
    @Nullable
    public static Pufferfish mate(ServerLevel level, Pufferfish parentA, Pufferfish parentB) {
        if (!parentA.isAlive() || !parentB.isAlive() || parentA == parentB) return null;
        var stateA = state(parentA);
        var stateB = state(parentB);
        if (!stateA.inLove() || !stateB.inLove() || stateA.isJuvenile() || stateB.isJuvenile()) return null;

        var stackA = PufferfishData.copy(parentA);
        var stackB = PufferfishData.copy(parentB);
        var genesA = PufferfishGenes.of(stackA);
        var genesB = PufferfishGenes.of(stackB);
        boolean gourmet = stateA.gourmetBonus() || stateB.gourmetBonus();
        var pos = parentA.blockPosition();
        var random = level.random;

        @Nullable var varA = PufferfishVariant.of(stackA);
        @Nullable var varB = PufferfishVariant.of(stackB);
        var matA = varA == null ? PufferfishMaterial.NORMAL : varA.material();
        var matB = varB == null ? PufferfishMaterial.NORMAL : varB.material();

        boolean bredRareTrue = false;
        ItemStack babyStack;
        if (matA == PufferfishMaterial.VOID || matB == PufferfishMaterial.VOID) {
            // A dragon egg can pass on genes but never its material, even at an active conduit.
            babyStack = new ItemStack(Items.PUFFERFISH);
        } else if (matA == matB && isRareRestricted(matA)) {
            if (PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.RARE_CONDUIT_BREEDING_ENABLED)
                    && gourmet && PufferfishConduitSpawning.isInRange(level, pos)) {
                babyStack = new ItemStack(varA.fishItem());
                bredRareTrue = true;
            } else {
                babyStack = new ItemStack(Items.PUFFERFISH);
            }
        } else if (matA == matB) {
            if (matA == PufferfishMaterial.COPPER) {
                babyStack = PufferfishItems.COPPER.toStack();
            } else if (matA == PufferfishMaterial.NORMAL) {
                babyStack = new ItemStack(Items.PUFFERFISH);
                @Nullable var color = combineColors(level, PufferfishColors.get(stackA), PufferfishColors.get(stackB), random);
                if (color != null) PufferfishColors.dye(babyStack, color);
            } else {
                babyStack = new ItemStack(varA.fishItem());
            }
        } else if (!isRareRestricted(matA) && !isRareRestricted(matB) && random.nextBoolean()) {
            var chosen = random.nextBoolean() ? matA : matB;
            if (chosen == PufferfishMaterial.COPPER) {
                babyStack = PufferfishItems.COPPER.toStack();
            } else if (chosen == PufferfishMaterial.NORMAL) {
                babyStack = new ItemStack(Items.PUFFERFISH);
                @Nullable var color = combineColors(level, PufferfishColors.get(stackA), PufferfishColors.get(stackB), random);
                if (color != null) PufferfishColors.dye(babyStack, color);
            } else {
                babyStack = new ItemStack((chosen == matA ? varA : varB).fishItem());
            }
        } else {
            babyStack = new ItemStack(Items.PUFFERFISH);
        }

        var childGenes = inheritGenes(genesA, genesB, gourmet, random, level, pos);
        PufferfishGenes.set(babyStack, childGenes);

        @Nullable var babyVariant = PufferfishMobs.variant(babyStack);
        @Nullable Pufferfish baby = babyVariant == null
                ? EntityType.PUFFERFISH.create(level)
                : babyVariant.entity().get().create(level);
        if (baby == null) return null;

        double spawnX = (parentA.getX() + parentB.getX()) * 0.5;
        double spawnY = (parentA.getY() + parentB.getY()) * 0.5;
        double spawnZ = (parentA.getZ() + parentB.getZ()) * 0.5;
        baby.setPos(spawnX, spawnY, spawnZ);
        baby.setPersistenceRequired();
        setState(baby, new State(0, 0, PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.JUVENILE_TICKS), false));
        PufferfishData.set(baby, babyStack);
        level.addFreshEntity(baby);
        PufferfishSize.update(baby);

        // Consume single-use lineage locks on both parents once offspring is produced.
        if (genesA.lineageLocked()) {
            PufferfishGenes.set(stackA, genesA.withLineageLocked(false));
            PufferfishData.set(parentA, stackA);
        }
        if (genesB.lineageLocked()) {
            PufferfishGenes.set(stackB, genesB.withLineageLocked(false));
            PufferfishData.set(parentB, stackB);
        }

        int baseCooldown = bredRareTrue
                ? PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.RARE_BREED_COOLDOWN_TICKS)
                : PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.BREED_COOLDOWN_TICKS);
        double cooldownMult = gourmet ? 0.80 : 1.0;
        int plumpGrade = nearbyPlumpGrade(level, pos);
        if (plumpGrade == 2) cooldownMult *= 0.60;
        else if (plumpGrade == 1) cooldownMult *= 0.75;
        int cooldown = Math.max(100, (int) Math.round(baseCooldown * cooldownMult));

        setState(parentA, new State(0, cooldown, 0, false));
        setState(parentB, new State(0, cooldown, 0, false));

        level.sendParticles(ParticleTypes.HEART, spawnX, spawnY + 0.4, spawnZ, 8, 0.35, 0.25, 0.35, 0.04);
        level.sendParticles(ParticleTypes.BUBBLE_POP, spawnX, spawnY + 0.25, spawnZ, 8, 0.3, 0.2, 0.3, 0.03);
        int xp = 1 + random.nextInt(4);
        level.addFreshEntity(new ExperienceOrb(level, spawnX, spawnY + 0.3, spawnZ, xp));
        return baby;
    }

    /// Delegates gene inheritance and mutation resolution to {@link PufferfishGeneticsInheritance}.
    public static PufferfishGenes inheritGenes(PufferfishGenes a, PufferfishGenes b, boolean gourmet,
                                               RandomSource random, Level level, BlockPos pos) {
        return PufferfishGeneticsInheritance.inheritGenes(a, b, gourmet, random, level, pos);
    }

    /// Attempts vanilla dye blending for two dyed parents, falling back to a 50/50 choice.
    @Nullable
    private static DyeColor combineColors(ServerLevel level, @Nullable DyeColor a, @Nullable DyeColor b, RandomSource random) {
        if (a == null && b == null) return null;
        if (a == null) return random.nextBoolean() ? b : null;
        if (b == null) return random.nextBoolean() ? a : null;
        if (a == b) return a;
        var input = CraftingInput.of(2, 1, List.of(new ItemStack(DyeItem.byColor(a)), new ItemStack(DyeItem.byColor(b))));
        var mixed = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(holder -> holder.value().assemble(input, level.registryAccess()))
                .filter(result -> result.getItem() instanceof DyeItem)
                .map(result -> ((DyeItem) result.getItem()).getDyeColor())
                .orElse(null);
        return mixed != null ? mixed : (random.nextBoolean() ? a : b);
    }

    /// Scans nearby living fish and placed displays for plump breeding-cooldown acceleration aura.
    public static int nearbyPlumpGrade(ServerLevel level, BlockPos pos) {
        int best = 0;
        var box = new AABB(pos).inflate(PLUMP_AURA_RADIUS);
        double radiusSq = PLUMP_AURA_RADIUS * PLUMP_AURA_RADIUS;
        for (var fish : level.getEntitiesOfClass(Pufferfish.class, box, Entity -> Entity.isAlive())) {
            if (fish.blockPosition().distSqr(pos) > radiusSq) continue;
            best = Math.max(best, PufferfishGenes.traitGrade(PufferfishData.stored(fish), PufferfishTrait.PLUMP));
            if (best >= 2) return 2;
        }
        var cursor = new BlockPos.MutableBlockPos();
        for (int dx = -PLUMP_AURA_RADIUS; dx <= PLUMP_AURA_RADIUS; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -PLUMP_AURA_RADIUS; dz <= PLUMP_AURA_RADIUS; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radiusSq) continue;
                    cursor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    if (!level.hasChunkAt(cursor)) continue;
                    var state = level.getBlockState(cursor);
                    if ((state.is(PufferfishBlocks.PLACED_FISH.get()) || org.glavo.mcmod.pufferfish.PufferfishLamps.isLamp(state.getBlock()))
                            && level.getBlockEntity(cursor) instanceof PlacedPufferfishBlockEntity entity) {
                        best = Math.max(best, PufferfishGenes.traitGrade(entity.fish(), PufferfishTrait.PLUMP));
                        if (best >= 2) return 2;
                    }
                }
            }
        }
        return best;
    }

    /// Uses one ancient pufferfish pearl on a processing table fish to reveal recessive traits and lock lineage.
    public static boolean inspectWithAncientPearl(ServerLevel level, BlockPos pos,
                                                  FishProcessingTableBlockEntity table, Player player) {
        var fish = table.item();
        if (!PufferfishItems.isPufferfish(fish)) return false;
        var genes = PufferfishGenes.of(fish);
        boolean canReveal = genes.recessive() != null && !genes.recessiveRevealed();
        boolean canLock = !genes.lineageLocked();
        if (!canReveal && !canLock) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.gene_nothing_to_inspect"), true);
            return false;
        }
        var updated = genes;
        if (canReveal) updated = updated.revealed();
        if (canLock) updated = updated.withLineageLocked(true);
        PufferfishGenes.set(fish, updated);
        table.replaceItem(fish);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.9F, 1.25F);
        level.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                16, 0.3, 0.2, 0.3, 0.15);
        if (canReveal && updated.recessive() != null) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.gene_recessive_revealed",
                    updated.recessive().displayName()), true);
        } else {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.gene_locked"), true);
        }
        return true;
    }

    /// Induces a mild mutation when a full-durability fish safely vents from pump pressure 4 without bursting.
    public static boolean maybePumpMutate(ServerLevel level, BlockPos pos, ItemStack fish) {
        if (!PufferfishItems.isPufferfish(fish)) return false;
        if (level.random.nextDouble() >= PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.PUMP_MUTATION_CHANCE)) {
            return false;
        }
        var genes = PufferfishGenes.of(fish);
        PufferfishGenes updated = genes;
        if (genes.body() == PufferfishBodyGene.NORMAL) {
            updated = genes.withBody(PufferfishBodyGene.LARGE);
        } else if (genes.recessive() == null) {
            var candidate = level.random.nextBoolean() ? PufferfishTrait.VOLATILE : PufferfishTrait.BUOYANT;
            if (!genes.hasTrait(candidate)) {
                updated = genes.withRecessive(candidate, false);
            }
        }
        if (updated.equals(genes)) return false;
        PufferfishGenes.set(fish, updated);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7F, 1.4F);
        level.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5,
                10, 0.25, 0.2, 0.25, 0.08);
        for (var player : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(8.0))) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.pump_mutated", fish.getHoverName()), true);
        }
        return true;
    }

    /// Delegates natural gene sampling to {@link PufferfishWildGenetics}.
    public static PufferfishGenes rollNaturalGenes(Level level, BlockPos pos, RandomSource random) {
        return PufferfishWildGenetics.rollNaturalGenes(level, pos, random);
    }

    /// Server-side persistent breeding timers.
    public record State(int loveTicks, int cooldownTicks, int juvenileTicks, boolean gourmetBonus) {
        /// Idle adult state with no active courtship or cooldown.
        public static final State DEFAULT = new State(0, 0, 0, false);

        /// Persistent NBT codec for entity attachments.
        public static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("love_ticks", 0).forGetter(State::loveTicks),
                Codec.INT.optionalFieldOf("cooldown_ticks", 0).forGetter(State::cooldownTicks),
                Codec.INT.optionalFieldOf("juvenile_ticks", 0).forGetter(State::juvenileTicks),
                Codec.BOOL.optionalFieldOf("gourmet_bonus", false).forGetter(State::gourmetBonus)
        ).apply(instance, State::new));

        /// Sanitizes timer fields to non-negative values.
        public State {
            loveTicks = Math.max(0, loveTicks);
            cooldownTicks = Math.max(0, cooldownTicks);
            juvenileTicks = Math.max(0, juvenileTicks);
            if (loveTicks == 0) gourmetBonus = false;
        }

        /// Returns whether all breeding timers have reached zero.
        public boolean isEmpty() {
            return loveTicks == 0 && cooldownTicks == 0 && juvenileTicks == 0;
        }

        /// Returns whether this fish is currently in courtship love mode.
        public boolean inLove() {
            return loveTicks > 0 && juvenileTicks == 0;
        }

        /// Returns whether this fish is still recovering from a previous mating.
        public boolean onCooldown() {
            return cooldownTicks > 0;
        }

        /// Returns whether this fish is still growing from breeding.
        public boolean isJuvenile() {
            return juvenileTicks > 0;
        }
    }
}
