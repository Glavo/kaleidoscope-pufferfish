// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.PufferfishHeadgear;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishPumpBlockEntity;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Cross-form buff, trade-off, aura, burst, food-gene and immunity coordinator for pufferfish genetics.
@NotNullByDefault
public final class PufferfishGeneEffects {
    /// Attribute modifier IDs for headgear and handheld weapon gene bonuses.
    private static final ResourceLocation HEAD_SPEED = PufferfishPlease.id("gene_head_speed");
    /// Knockback resistance granted by large/colossal headgear.
    private static final ResourceLocation HEAD_KB_RES = PufferfishPlease.id("gene_head_kb_res");
    /// Armor bonus granted by thick-skinned headgear.
    private static final ResourceLocation HEAD_ARMOR = PufferfishPlease.id("gene_head_armor");
    /// Armor toughness bonus granted by thick-skinned headgear.
    private static final ResourceLocation HEAD_TOUGHNESS = PufferfishPlease.id("gene_head_toughness");
    /// Underwater mining speed bonus granted by swift headgear.
    private static final ResourceLocation HEAD_MINING = PufferfishPlease.id("gene_head_mining");
    /// Luck bonus granted by lucky headgear.
    private static final ResourceLocation HEAD_LUCK = PufferfishPlease.id("gene_head_luck");
    /// Attack damage multiplier granted by body, plump and lucky traits.
    private static final ResourceLocation MAIN_DAMAGE = PufferfishPlease.id("gene_main_damage");
    /// Attack speed multiplier granted by body and thick-skinned traits.
    private static final ResourceLocation MAIN_SPEED = PufferfishPlease.id("gene_main_speed");
    /// Luck bonus granted by lucky main-hand items.
    private static final ResourceLocation MAIN_LUCK = PufferfishPlease.id("gene_main_luck");
    /// Luck bonus granted by lucky off-hand items.
    private static final ResourceLocation OFF_LUCK = PufferfishPlease.id("gene_off_luck");

    /// Per-level cooldown expiry timestamps preventing volatile II retaliation loops.
    private static final Map<ServerLevel, Map<UUID, Long>> VOLATILE_RETALIATION_COOLDOWNS = new WeakHashMap<>();

    /// Static gene effects dispatcher.
    private PufferfishGeneEffects() {}

    /// Applies body and functional trait attribute modifiers to pufferfish weapons and headgear.
    public static void attributes(ItemAttributeModifierEvent event) {
        var stack = event.getItemStack();
        if (!PufferfishItems.isWeapon(stack)) return;
        var genes = PufferfishGenes.of(stack);
        if (genes.isDefault()) return;
        var body = genes.body();

        int thick = genes.traitGrade(PufferfishTrait.THICK_SKINNED);
        int swift = genes.traitGrade(PufferfishTrait.SWIFT);
        int plump = genes.traitGrade(PufferfishTrait.PLUMP);
        int lucky = genes.traitGrade(PufferfishTrait.LUCKY);

        // Head slot bonuses and trade-offs.
        double headSpeed = body.headSpeedMultiplier() * (swift == 2 ? 1.10 : swift == 1 ? 1.05 : 1.0) - 1.0;
        if (headSpeed != 0.0) {
            event.addModifier(Attributes.MOVEMENT_SPEED,
                    new AttributeModifier(HEAD_SPEED, headSpeed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
                    EquipmentSlotGroup.HEAD);
        }
        if (body.headKnockbackResistance() != 0.0) {
            event.addModifier(Attributes.KNOCKBACK_RESISTANCE,
                    new AttributeModifier(HEAD_KB_RES, body.headKnockbackResistance(), AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.HEAD);
        }
        if (thick > 0) {
            event.addModifier(Attributes.ARMOR,
                    new AttributeModifier(HEAD_ARMOR, thick == 2 ? 2.0 : 1.0, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.HEAD);
            event.addModifier(Attributes.ARMOR_TOUGHNESS,
                    new AttributeModifier(HEAD_TOUGHNESS, thick == 2 ? 1.5 : 0.5, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.HEAD);
        }
        if (swift > 0) {
            event.addModifier(Attributes.SUBMERGED_MINING_SPEED,
                    new AttributeModifier(HEAD_MINING, swift == 2 ? 0.75 : 0.35, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.HEAD);
        }
        if (lucky > 0) {
            event.addModifier(Attributes.LUCK,
                    new AttributeModifier(HEAD_LUCK, lucky, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.HEAD);
            event.addModifier(Attributes.LUCK,
                    new AttributeModifier(MAIN_LUCK, lucky, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
            event.addModifier(Attributes.LUCK,
                    new AttributeModifier(OFF_LUCK, lucky, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.OFFHAND);
        }

        // Main-hand weapon combat trade-offs (multiplicative over base attack stats).
        double damageMult = body.weaponDamageMultiplier()
                * (plump == 2 ? 0.78 : plump == 1 ? 0.88 : 1.0)
                * (lucky == 2 ? 0.82 : lucky == 1 ? 0.90 : 1.0) - 1.0;
        if (damageMult != 0.0) {
            event.addModifier(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(MAIN_DAMAGE, damageMult, AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
                    EquipmentSlotGroup.MAINHAND);
        }
        double attackSpeedMult = body.attackSpeedMultiplier()
                * (thick == 2 ? 0.85 : thick == 1 ? 0.92 : 1.0) - 1.0;
        if (attackSpeedMult != 0.0) {
            event.addModifier(Attributes.ATTACK_SPEED,
                    new AttributeModifier(MAIN_SPEED, attackSpeedMult, AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
                    EquipmentSlotGroup.MAINHAND);
        }
    }

    /// Aggregates worn and held gene effects for players every 20 ticks.
    public static void tickPlayer(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (player.level().isClientSide() || player.isSpectator() || player.tickCount % 20 != 0) return;

        var merged = equippedTraits(player);
        int headSwift = PufferfishHeadgear.isWearing(player)
                ? PufferfishGenes.traitGrade(player.getItemBySlot(EquipmentSlot.HEAD), PufferfishTrait.SWIFT) : 0;
        int buoyant = merged[PufferfishTrait.BUOYANT.ordinal()];
        int luminous = merged[PufferfishTrait.LUMINOUS.ordinal()];
        int venomous = merged[PufferfishTrait.VENOMOUS.ordinal()];

        if (buoyant > 0) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, true));
            if (buoyant >= 2 && player.isInWater()) {
                player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 60, 0, true, false, true));
            }
        }
        if (headSwift > 0 && player.isInWater()) {
            player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 60, 0, true, false, true));
        }
        if (luminous > 0) {
            var current = player.getEffect(MobEffects.NIGHT_VISION);
            if (current == null || current.endsWithin(240)) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, true));
            }
            player.removeEffect(MobEffects.BLINDNESS);
        }
        if (venomous > 0) {
            clearPoison(player);
        }
    }

    /// Handles luminous/venomous living pufferfish and iron golem headgear benefits plus sparse ambient particles.
    public static void tickMob(EntityTickEvent.Post event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel server) || !entity.isAlive()) return;
        if (entity instanceof Pufferfish fish && fish.tickCount % 20 == 0) {
            var genes = PufferfishGenes.of(PufferfishData.stored(fish));
            if (genes.isDefault()) return;
            if (genes.hasTrait(PufferfishTrait.LUMINOUS)) {
                fish.removeEffect(MobEffects.BLINDNESS);
            }
            emitTraitParticles(server, fish, genes);
        } else if (entity instanceof IronGolem golem && golem.tickCount % 20 == 0) {
            var head = golem.getItemBySlot(EquipmentSlot.HEAD);
            if (!PufferfishItems.isPufferfish(head)) return;
            var genes = PufferfishGenes.of(head);
            if (genes.hasTrait(PufferfishTrait.VENOMOUS)) clearPoison(golem);
            if (genes.hasTrait(PufferfishTrait.LUMINOUS)) golem.removeEffect(MobEffects.BLINDNESS);
            if (genes.hasTrait(PufferfishTrait.THICK_SKINNED)) {
                golem.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60,
                        genes.traitGrade(PufferfishTrait.THICK_SKINNED) >= 2 ? 1 : 0, true, false, false));
            }
        }
    }

    /// Emits subtle ambient particles matching a living pufferfish's active functional traits.
    private static void emitTraitParticles(ServerLevel server, LivingEntity entity, PufferfishGenes genes) {
        double x = entity.getX();
        double y = entity.getY() + entity.getBbHeight() * 0.6;
        double z = entity.getZ();
        if (genes.hasTrait(PufferfishTrait.BUOYANT) && server.random.nextInt(2) == 0) {
            server.sendParticles(ParticleTypes.BUBBLE_POP, x, y + 0.2, z, 1, 0.2, 0.15, 0.2, 0.02);
        }
        if (genes.hasTrait(PufferfishTrait.LUMINOUS)) {
            server.sendParticles(ParticleTypes.END_ROD, x, y, z, 1, 0.2, 0.15, 0.2, 0.01);
        }
        if (genes.hasTrait(PufferfishTrait.VENOMOUS) && server.random.nextInt(2) == 0) {
            server.sendParticles(
                    net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF4F8A24),
                    x, y, z, 1, 0.2, 0.15, 0.2, 0.01);
        }
        if (genes.hasTrait(PufferfishTrait.THICK_SKINNED) && server.random.nextInt(3) == 0) {
            server.sendParticles(ParticleTypes.CRIT, x, y, z, 1, 0.2, 0.15, 0.2, 0.02);
        }
        if (genes.hasTrait(PufferfishTrait.SWIFT) && entity.getDeltaMovement().horizontalDistanceSqr() > 0.002) {
            server.sendParticles(ParticleTypes.SPLASH, x, y, z, 2, 0.15, 0.1, 0.15, 0.02);
        }
        if (genes.hasTrait(PufferfishTrait.VOLATILE) && server.random.nextInt(2) == 0) {
            server.sendParticles(ParticleTypes.CLOUD, x, y + 0.1, z, 1, 0.15, 0.1, 0.15, 0.02);
        }
        if (genes.hasTrait(PufferfishTrait.PLUMP) && server.random.nextInt(3) == 0) {
            server.sendParticles(ParticleTypes.WAX_OFF, x, y, z, 1, 0.2, 0.15, 0.2, 0.01);
        }
        if (genes.hasTrait(PufferfishTrait.LUCKY) && server.random.nextInt(3) == 0) {
            server.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y + 0.1, z, 1, 0.2, 0.15, 0.2, 0.01);
        }
    }

    /// Blocks poison for venomous bearers/riders and blindness for luminous fish/wearers.
    public static void blockEffects(MobEffectEvent.Applicable event) {
        var instance = event.getEffectInstance();
        if (instance == null) return;
        var entity = event.getEntity();
        if (instance.is(MobEffects.POISON) || instance.is(PufferfishEffects.LETHAL_TOXIN)) {
            if (hasVenomousProtection(entity)) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        } else if (instance.is(MobEffects.BLINDNESS)) {
            if ((entity instanceof Pufferfish fish && PufferfishGenes.hasTrait(PufferfishData.stored(fish), PufferfishTrait.LUMINOUS))
                    || hasEquippedTrait(entity, PufferfishTrait.LUMINOUS)) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        }
    }

    /// Applies periodic passive auras around placed displays and lamps carrying buoyant, lucky or venomous genes.
    public static void tickPlacedDisplay(ServerLevel level, BlockPos pos, ItemStack fish) {
        if (!PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.DISPLAY_AURAS_ENABLED)) return;
        var genes = PufferfishGenes.of(fish);
        if (genes.isDefault()) return;
        var center = pos.getCenter();
        if (genes.hasTrait(PufferfishTrait.BUOYANT)) {
            for (var player : level.getEntitiesOfClass(Player.class, new AABB(center, center).inflate(6.0),
                    p -> p.isAlive() && !p.isSpectator() && p.distanceToSqr(center) <= 36.0)) {
                player.addEffect(new MobEffectInstance(MobEffects.JUMP, 80, 0, true, false, true));
            }
        }
        if (genes.hasTrait(PufferfishTrait.LUCKY)) {
            for (var player : level.getEntitiesOfClass(Player.class, new AABB(center, center).inflate(8.0),
                    p -> p.isAlive() && !p.isSpectator() && p.distanceToSqr(center) <= 64.0)) {
                player.addEffect(new MobEffectInstance(MobEffects.LUCK, 80, 0, true, false, true));
            }
        }
        if (genes.hasTrait(PufferfishTrait.VENOMOUS)) {
            for (var enemy : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(5.0),
                    entity -> entity instanceof Enemy && entity.isAlive() && !entity.isSpectator()
                            && !(entity instanceof Cat) && !(entity instanceof Pufferfish)
                            && !(entity instanceof TamableAnimal pet && pet.isTame())
                            && entity.distanceToSqr(center) <= 25.0)) {
                enemy.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
            }
        }
    }

    /// Triggers a volatile mini air-burst knockback on weapon hits using level randomness.
    public static boolean volatileBurst(ServerLevel server, BlockPos origin, @Nullable Entity source, int grade) {
        float chance = grade >= 2 ? 0.35F : 0.20F;
        if (server.random.nextFloat() >= chance) return false;
        emitAirBurst(server, origin, source, grade >= 2 ? 3.0F : 1.5F, 2.5, 0.55);
        return true;
    }

    /// Triggers a cooldown-gated volatile II retaliation knockback wave without block damage.
    public static void volatileRetaliationBurst(ServerLevel server, LivingEntity wearer) {
        long now = server.getGameTime();
        var map = VOLATILE_RETALIATION_COOLDOWNS.computeIfAbsent(server, ignored -> new WeakHashMap<>());
        @Nullable Long expiry = map.get(wearer.getUUID());
        if (expiry != null && expiry > now) return;
        map.put(wearer.getUUID(), now + 30L);
        emitAirBurst(server, wearer.blockPosition(), wearer, 1.5F, 2.5, 0.50);
    }

    /// Grants occasional bonus XP orbs when enemies die near a lucky living pufferfish.
    public static void luckyMobDropXp(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Mob victim)
                || !(victim.level() instanceof ServerLevel server) || !(victim instanceof Enemy)) {
            return;
        }
        var box = new AABB(victim.position(), victim.position()).inflate(8.0);
        int bestLucky = 0;
        for (var fish : server.getEntitiesOfClass(Pufferfish.class, box,
                f -> f.isAlive() && f.distanceToSqr(victim) <= 64.0)) {
            bestLucky = Math.max(bestLucky, PufferfishGenes.traitGrade(PufferfishData.stored(fish), PufferfishTrait.LUCKY));
            if (bestLucky >= 2) break;
        }
        if (bestLucky == 0) return;
        double chance = bestLucky >= 2 ? 0.30 : 0.15;
        if (server.random.nextDouble() < chance) {
            server.addFreshEntity(new ExperienceOrb(server, victim.getX(), victim.getY() + 0.3, victim.getZ(),
                    2 + server.random.nextInt(4)));
        }
    }

    /// Applies culinary flavor buffs and trade-offs when eating gene-tagged sashimi or golden pufferfish.
    public static void onFoodFinished(LivingEntityUseItemEvent.Finish event) {
        var stack = event.getItem();
        if (!stack.is(PufferfishItems.SASHIMI.get()) && !stack.is(PufferfishItems.GOLDEN.get())) return;
        var genes = PufferfishGenes.of(stack);
        if (genes.isDefault()) return;
        var consumer = event.getEntity();
        if (consumer.level().isClientSide()) return;

        int plump = genes.traitGrade(PufferfishTrait.PLUMP);
        if (plump > 0) {
            consumer.addEffect(new MobEffectInstance(MobEffects.REGENERATION, plump >= 2 ? 320 : 160, 0));
            if (consumer instanceof Player player) {
                player.getFoodData().eat(2, 0.4F);
            }
        }
        int buoyant = genes.traitGrade(PufferfishTrait.BUOYANT);
        if (buoyant > 0) {
            consumer.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, buoyant >= 2 ? 800 : 400, 0));
        }
        int luminous = genes.traitGrade(PufferfishTrait.LUMINOUS);
        if (luminous > 0) {
            consumer.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, luminous >= 2 ? 1200 : 600, 0));
        }
        int swift = genes.traitGrade(PufferfishTrait.SWIFT);
        if (swift > 0) {
            consumer.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, swift >= 2 ? 800 : 400, 0));
        }
        int lucky = genes.traitGrade(PufferfishTrait.LUCKY);
        if (lucky > 0) {
            consumer.addEffect(new MobEffectInstance(MobEffects.LUCK, lucky >= 2 ? 1800 : 900, lucky - 1));
        }
        int venomous = genes.traitGrade(PufferfishTrait.VENOMOUS);
        if (venomous > 0) {
            consumer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, venomous >= 2 ? 600 : 300, 0));
            consumer.addEffect(new MobEffectInstance(MobEffects.POISON, venomous >= 2 ? 120 : 80, 0));
        }
    }

    /// Raises max durability on crafted pufferfish skin shields or armor inheriting thick-skinned leather.
    public static void applyThickSkinBonus(ItemStack result, int thickGrade) {
        if (thickGrade <= 0 || !result.isDamageableItem()) return;
        int base = result.getMaxDamage();
        double mult = thickGrade >= 2 ? 1.30 : 1.15;
        int nextMax = Math.max(base + 1, (int) Math.round(base * mult));
        result.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, nextMax);
    }

    /// Transfers thick-skinned durability bonuses when crafting skin armor from tagged pufferfish skins.
    public static void onArmorCrafted(net.neoforged.neoforge.event.entity.player.PlayerEvent.ItemCraftedEvent event) {
        var result = event.getCrafting();
        if (!(result.getItem() instanceof net.minecraft.world.item.ArmorItem)) return;
        if (org.glavo.mcmod.pufferfish.PufferfishVariant.of(result) == null) return;
        int best = 0;
        var inv = event.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var ingredient = inv.getItem(i);
            if (org.glavo.mcmod.pufferfish.PufferfishSkinBlock.isSkin(ingredient)) {
                best = Math.max(best, PufferfishGenes.traitGrade(ingredient, PufferfishTrait.THICK_SKINNED));
            }
        }
        if (best > 0) {
            applyThickSkinBonus(result, best);
        }
    }

    /// Applies luminous, venomous and lucky passenger benefits from merged trait grades.
    public static void applyRiderBenefits(LivingEntity passenger, int[] traitGrades) {
        if (traitGrades[PufferfishTrait.LUMINOUS.ordinal()] > 0) {
            var current = passenger.getEffect(MobEffects.NIGHT_VISION);
            if (current == null || current.endsWithin(240)) {
                passenger.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, false));
            }
            passenger.removeEffect(MobEffects.BLINDNESS);
        }
        int lucky = traitGrades[PufferfishTrait.LUCKY.ordinal()];
        if (lucky > 0) {
            passenger.addEffect(new MobEffectInstance(MobEffects.LUCK, 60, lucky - 1, true, false, false));
        }
        if (traitGrades[PufferfishTrait.VENOMOUS.ordinal()] > 0) {
            clearPoison(passenger);
        }
    }

    /// Merges one item's dominant trait grades into a per-trait ordinal array without slot truncation.
    public static void mergeTraitGrades(int[] target, PufferfishGenes genes) {
        if (genes.primary() != null) {
            int idx = genes.primary().trait().ordinal();
            target[idx] = Math.max(target[idx], genes.primary().grade());
        }
        if (genes.secondary() != null) {
            int idx = genes.secondary().trait().ordinal();
            target[idx] = Math.max(target[idx], genes.secondary().grade());
        }
    }

    /// Builds a per-trait grade array from a single pufferfish genome.
    public static int[] traitGrades(PufferfishGenes genes) {
        var grades = new int[PufferfishTrait.values().length];
        mergeTraitGrades(grades, genes);
        return grades;
    }

    /// Returns the overpressure burst threshold lowered by volatile traits (5 -> 4 -> 3).
    public static int burstPressure(ItemStack stack) {
        int volatileGrade = PufferfishGenes.traitGrade(stack, PufferfishTrait.VOLATILE);
        if (volatileGrade >= 2) return 3;
        if (volatileGrade == 1) return 4;
        return PufferfishPumpBlockEntity.BURST_PRESSURE;
    }

    /// Returns the effective durability wear-distance multiplier for vehicles (higher lasts longer).
    public static double wearDistanceMultiplier(ItemStack stack) {
        var genes = PufferfishGenes.of(stack);
        if (genes.isDefault()) return 1.0;
        double mult = 1.0;
        int thick = genes.traitGrade(PufferfishTrait.THICK_SKINNED);
        if (thick == 2) mult *= 1.60;
        else if (thick == 1) mult *= 1.30;
        int buoyant = genes.traitGrade(PufferfishTrait.BUOYANT);
        if (buoyant == 2) mult *= 1.45;
        else if (buoyant == 1) mult *= 1.25;
        int swift = genes.traitGrade(PufferfishTrait.SWIFT);
        if (swift == 2) mult *= 0.75;
        else if (swift == 1) mult *= 0.85;
        int venomous = genes.traitGrade(PufferfishTrait.VENOMOUS);
        if (venomous == 2) mult *= 0.75;
        else if (venomous == 1) mult *= 0.85;
        int luminous = genes.traitGrade(PufferfishTrait.LUMINOUS);
        if (luminous == 2) mult *= 0.85;
        else if (luminous == 1) mult *= 0.90;
        return mult;
    }

    /// Returns the cultivation XP multiplier conferred by plump traits (1.0 / 1.2 / 1.4).
    public static double cultivationMultiplier(ItemStack stack) {
        int plump = PufferfishGenes.traitGrade(stack, PufferfishTrait.PLUMP);
        return plump >= 2 ? 1.40 : plump == 1 ? 1.20 : 1.0;
    }

    /// Returns extra horizontal knockback from body genes attenuated by buoyant traits.
    public static double weaponKnockbackBonus(ItemStack stack) {
        var genes = PufferfishGenes.of(stack);
        double bonus = genes.body().weaponKnockbackBonus();
        int buoyant = genes.traitGrade(PufferfishTrait.BUOYANT);
        double mult = buoyant >= 2 ? 0.75 : buoyant == 1 ? 0.85 : 1.0;
        return bonus * mult;
    }

    /// Returns the gravity scale for thrown pufferfish carrying buoyant genes.
    public static double throwGravityScale(ItemStack stack) {
        int buoyant = PufferfishGenes.traitGrade(stack, PufferfishTrait.BUOYANT);
        return buoyant >= 2 ? 0.55 : buoyant == 1 ? 0.75 : 1.0;
    }

    /// Returns the dynamic light emission level for a placed display or lamp carrying luminous or redstone traits.
    public static int placedLightEmission(ItemStack stack, boolean lit, int redstonePower, int fallback) {
        if (stack.is(PufferfishItems.RADIANT.get())) return 15;
        int luminous = PufferfishGenes.traitGrade(stack, PufferfishTrait.LUMINOUS);
        int lumLight = luminous >= 2 ? 13 : luminous == 1 ? 9 : 0;
        int rsLight = lit && redstonePower > 0 ? 7 : 0;
        return Math.max(fallback, Math.max(lumLight, rsLight));
    }

    /// Returns whether an entity currently carries venomous poison immunity from equipment or vehicles.
    private static boolean hasVenomousProtection(LivingEntity entity) {
        if (hasEquippedTrait(entity, PufferfishTrait.VENOMOUS)) return true;
        if (entity.getVehicle() instanceof PufferfishChariot chariot) {
            return chariot.specs().traitGrade(PufferfishTrait.VENOMOUS) > 0;
        }
        if (entity.getVehicle() instanceof PufferfishBalloon balloon) {
            return PufferfishGenes.hasTrait(balloon.balloonFish(), PufferfishTrait.VENOMOUS);
        }
        return false;
    }

    /// Returns whether a living entity holds or wears a pufferfish weapon expressing the given trait.
    private static boolean hasEquippedTrait(LivingEntity entity, PufferfishTrait trait) {
        for (var slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            var stack = entity.getItemBySlot(slot);
            if (!PufferfishItems.isWeapon(stack)) continue;
            if (slot == EquipmentSlot.HEAD && !(entity instanceof Player || entity instanceof IronGolem
                    || entity.getType() == net.minecraft.world.entity.EntityType.ZOMBIE)) {
                continue;
            }
            if (PufferfishGenes.hasTrait(stack, trait)) return true;
        }
        return false;
    }

    /// Merges active traits across head, main-hand and off-hand pufferfish items without losing extra traits.
    private static int[] equippedTraits(Player player) {
        var result = new int[PufferfishTrait.values().length];
        for (var slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            var stack = player.getItemBySlot(slot);
            if (PufferfishItems.isWeapon(stack)) {
                mergeTraitGrades(result, PufferfishGenes.of(stack));
            }
        }
        return result;
    }

    /// Removes both vanilla poison and lethal toxin from a protected entity.
    private static void clearPoison(LivingEntity entity) {
        entity.removeEffect(MobEffects.POISON);
        entity.removeEffect(PufferfishEffects.LETHAL_TOXIN);
    }

    /// Emits a non-destructive outward knockback wave sparing cats, pufferfish, owners and owned pets.
    private static void emitAirBurst(ServerLevel server, BlockPos origin, @Nullable Entity source,
                                     float damage, double radius, double pushStrength) {
        var center = origin.getCenter();
        server.playSound(null, origin, SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.85F, 1.35F);
        server.sendParticles(ParticleTypes.CLOUD, center.x, center.y + 0.4, center.z, 10, 0.45, 0.25, 0.45, 0.08);
        var box = new AABB(center, center).inflate(radius);
        var damageSource = source == null ? server.damageSources().generic() : server.damageSources().indirectMagic(source, source);
        double radiusSq = radius * radius;
        for (var target : server.getEntitiesOfClass(LivingEntity.class, box,
                entity -> entity.isAlive() && !entity.isSpectator()
                        && !(entity instanceof Cat) && !(entity instanceof Pufferfish)
                        && entity != source
                        && !(source != null && source.isAlliedTo(entity))
                        && !(entity instanceof TamableAnimal pet && pet.isTame() && source != null && source.getUUID().equals(pet.getOwnerUUID())))) {
            if (target.distanceToSqr(center) > radiusSq) continue;
            target.hurt(damageSource, damage);
            var dir = target.position().subtract(center).multiply(1.0, 0.0, 1.0);
            if (dir.lengthSqr() > 1.0E-5) {
                var impulse = dir.normalize().scale(pushStrength);
                target.push(impulse.x, 0.16, impulse.z);
                target.hurtMarked = true;
                if (target instanceof ServerPlayer sp) {
                    sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
                }
            }
        }
    }
}
