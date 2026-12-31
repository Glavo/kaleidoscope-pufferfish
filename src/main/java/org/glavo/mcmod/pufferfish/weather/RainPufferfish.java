// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.weather;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishAdvancements;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishHeadgear;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishMobs;
import org.glavo.mcmod.pufferfish.PufferfishShields;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A falling pufferfish spawned during Pufferfish Rain that either bursts on dry land or flops alive.
@NotNullByDefault
public final class RainPufferfish extends Entity {
    /// Synchronized fish item stack carried by this falling fish.
    private static final EntityDataAccessor<ItemStack> FISH =
            SynchedEntityData.defineId(RainPufferfish.class, EntityDataSerializers.ITEM_STACK);
    /// Whether this fish bursts on dry land instead of converting into a live fish.
    private static final EntityDataAccessor<Boolean> VOLATILE =
            SynchedEntityData.defineId(RainPufferfish.class, EntityDataSerializers.BOOLEAN);
    /// Downward acceleration in blocks per tick squared.
    private static final double FALL_ACCELERATION = 0.06;
    /// Limits a typical 24–34 block fall to about two seconds while preserving shallow water landings.
    private static final double TERMINAL_FALL_SPEED = -0.85;
    /// Maximum safety lifetime in ticks before discarding an unresolved drop.
    private static final int MAX_LIFETIME_TICKS = 300;
    /// Radius of the nondestructive dry-land burst.
    public static final double BURST_RADIUS = 3.0;
    /// Peak damage dealt at the center of a volatile rain pufferfish burst.
    public static final float MAX_BURST_DAMAGE = 5.0F;

    /// Guard ensuring impact resolution happens at most once.
    private boolean resolved;

    /// Creates a falling rain pufferfish entity.
    public RainPufferfish(EntityType<? extends RainPufferfish> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FISH, new ItemStack(Items.PUFFERFISH));
        builder.define(VOLATILE, false);
    }

    /// Returns a copy of the carried pufferfish item stack.
    public ItemStack fish() {
        return entityData.get(FISH).copy();
    }

    /// Sets the carried pufferfish item stack.
    public void setFish(ItemStack stack) {
        entityData.set(FISH, PufferfishItems.isPufferfish(stack) ? stack.copyWithCount(1) : new ItemStack(Items.PUFFERFISH));
    }

    /// Returns whether this drop bursts when landing on dry ground.
    public boolean isVolatile() {
        return entityData.get(VOLATILE);
    }

    /// Configures whether this drop bursts when landing on dry ground.
    public void setVolatile(boolean value) {
        entityData.set(VOLATILE, value);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (resolved) return;

        var vel = getDeltaMovement();
        double vy = Math.max(vel.y - FALL_ACCELERATION, TERMINAL_FALL_SPEED);
        setDeltaMovement(vel.x * 0.99, vy, vel.z * 0.99);
        move(MoverType.SELF, getDeltaMovement());

        if (level().isClientSide()) {
            if (isVolatile() && random.nextInt(2) == 0) {
                level().addParticle(ParticleTypes.CLOUD, getX(), getY() + 0.3, getZ(), 0.0, 0.04, 0.0);
            }
            return;
        }

        var server = (ServerLevel) level();
        if (isInWater() || server.isWaterAt(blockPosition())) {
            resolveImpact(server, true);
        } else if (!isVolatile() && rebound(server)) {
            discard();
        } else if (onGround() || verticalCollision) {
            resolveImpact(server, false);
        } else if (tickCount >= MAX_LIFETIME_TICKS) {
            discard();
        }
    }

    /// Resolves water release, dry-land volatile explosion, or dry-land live flopping.
    public void resolveImpact(ServerLevel server, boolean inWater) {
        if (resolved || isRemoved()) return;
        resolved = true;
        var stack = fish();
        if (inWater) {
            if (isVolatile()) {
                server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.WEATHER, 0.65F, 1.5F);
                server.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.25, getZ(), 8, 0.2, 0.15, 0.2, 0.04);
            }
            spawnLiveFish(server, stack, position(), false);
        } else if (isVolatile()) {
            burstOnLand(server, stack);
        } else {
            bonkEntityOnLanding(server);
            spawnLiveFish(server, stack, position().add(0.0, 0.2, 0.0), true);
            server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_FLOP, SoundSource.WEATHER, 0.7F, 1.0F);
            server.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.15, getZ(), 8, 0.2, 0.1, 0.2, 0.05);
        }
        discard();
    }

    /// A canopy in either hand shelters its holder.
    public static boolean isShelteredByUmbrella(LivingEntity holder) {
        return !PufferfishUmbrellaBehavior.shelter(holder).isEmpty();
    }

    /// Releases a live fish above the rim before an ordinary drop can reach the holder's feet.
    private boolean rebound(ServerLevel server) {
        for (var target : server.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.55, 1.2, 0.55),
                entity -> entity.isAlive() && !entity.isSpectator() && isShelteredByUmbrella(entity))) {
            double rim = target.getEyeY() + 0.55;
            if (getY() > rim || getY() - getDeltaMovement().y < rim) continue;
            @Nullable var live = spawnLiveFish(server, fish(), new Vec3(getX(), rim, getZ()), true);
            if (live == null) return false;
            var away = position().subtract(target.position()).multiply(1, 0, 1).normalize();
            if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
            live.setDeltaMovement(away.scale(0.36).add(0, 0.42, 0));
            PufferfishUmbrellaBehavior.block(target, PufferfishUmbrellaBehavior.shelter(target));
            return true;
        }
        return false;
    }

    /// Deals a minor comedic bonk when a non-volatile drop lands directly on a vulnerable target.
    private void bonkEntityOnLanding(ServerLevel server) {
        var source = PufferfishWeather.rainDamageSource(server, position());
        for (var target : server.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.25),
                entity -> entity.isAlive() && !entity.isSpectator()
                        && !(entity instanceof Cat) && !(entity instanceof Pufferfish)
                        && !PufferfishHeadgear.isWearing(entity)
                        && !isShelteredByBalloon(entity))) {
            if (isShelteredByUmbrella(target)) {
                PufferfishUmbrellaBehavior.block(target, PufferfishUmbrellaBehavior.shelter(target));
                break;
            }
            target.hurt(source, 1.0F);
            break;
        }
    }

    /// Triggers a nondestructive overpressure explosion, sparing cats, live fish, fish headgear, and fish shields.
    private void burstOnLand(ServerLevel server, ItemStack stack) {
        var center = position().add(0.0, 0.25, 0.0);
        var source = PufferfishWeather.rainDamageSource(server, center);
        server.gameEvent(this, GameEvent.EXPLODE, center);
        server.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.WEATHER, 0.9F, 1.35F);
        server.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        server.sendParticles(ParticleTypes.CLOUD, center.x, center.y, center.z, 24, 0.3, 0.3, 0.3, 0.15);
        server.sendParticles(ParticleTypes.SPLASH, center.x, center.y, center.z, 12, 0.3, 0.2, 0.3, 0.1);

        for (var target : server.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(BURST_RADIUS),
                entity -> entity.isAlive() && !entity.isSpectator()
                        && !(entity instanceof Pufferfish) && !(entity instanceof Cat)
                        && !(entity instanceof Player player && player.getAbilities().instabuild))) {
            // Wearing any pufferfish headgear grants full immunity with playful bubble feedback.
            if (PufferfishHeadgear.isWearing(target) || isShelteredByBalloon(target)) {
                server.sendParticles(ParticleTypes.BUBBLE_POP, target.getX(), target.getEyeY(), target.getZ(), 6, 0.25, 0.2, 0.25, 0.05);
                continue;
            }
            // Blocking with a pufferfish skin shield absorbs the blast and spends one durability point.
            if (target.isBlocking() && isPufferfishShield(target.getUseItem())) {
                var shield = target.getUseItem();
                shield.hurtAndBreak(1, server, target, item -> target.onEquippedItemBroken(item, LivingEntity.getSlotForHand(target.getUsedItemHand())));
                server.playSound(null, target.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.9F, 1.1F);
                continue;
            }
            double distance = Math.sqrt(target.distanceToSqr(center));
            double strength = (1.0 - distance / BURST_RADIUS) * Explosion.getSeenPercent(center, target);
            if (strength <= 0.0) continue;
            var canopy = PufferfishUmbrellaBehavior.shelter(target);
            if (!canopy.isEmpty()) {
                PufferfishUmbrellaBehavior.block(target, canopy);
                continue;
            }
            if (!target.hurt(source, (float) (MAX_BURST_DAMAGE * strength))) continue;
            PufferfishCombat.applyPassiveEffect(stack, target, this);
            var dir = target.position().subtract(center);
            if (dir.horizontalDistanceSqr() > 1.0E-5) {
                target.knockback(strength * 0.75, -dir.x, -dir.z);
                target.hurtMarked = true;
            }
            if (target instanceof net.minecraft.server.level.ServerPlayer player && !target.isAlive()) {
                PufferfishAdvancements.STRUCK_BY_RAIN_FISH.get().trigger(player);
            }
        }

        // Eject the burst fish near breakage so players can reinflate it with a pump.
        PufferfishDurability.activate(stack);
        int maxDamage = stack.getMaxDamage();
        stack.setDamageValue(maxDamage - Math.max(1, maxDamage / 10));
        double angle = server.random.nextDouble() * Math.PI * 2.0;
        var drop = new ItemEntity(server, center.x, center.y + 0.15, center.z, stack,
                Math.cos(angle) * 0.16, 0.32, Math.sin(angle) * 0.16);
        drop.setDefaultPickUpDelay();
        server.addFreshEntity(drop);
    }

    /// Returns whether the supplied item stack is one of this mod's pufferfish skin shields.
    private static boolean isPufferfishShield(ItemStack stack) {
        return !stack.isEmpty() && PufferfishShields.VARIANTS.values().stream().anyMatch(holder -> stack.is(holder.get()));
    }

    /// Returns whether a passenger rides beneath an inflated pufferfish balloon umbrella.
    private static boolean isShelteredByBalloon(LivingEntity entity) {
        return entity.getVehicle() instanceof org.glavo.mcmod.pufferfish.entity.PufferfishBalloon balloon
                && balloon.specs().equipped();
    }

    /// Spawns a live pufferfish entity carrying the exact color, material, and cultivation data.
    private static @Nullable Pufferfish spawnLiveFish(ServerLevel server, ItemStack stack, Vec3 pos, boolean flopping) {
        var variant = PufferfishMobs.variant(stack);
        Pufferfish fish = variant != null ? variant.entity().get().create(server) : EntityType.PUFFERFISH.create(server);
        if (fish == null) return null;
        fish.moveTo(pos.x, pos.y, pos.z, server.random.nextFloat() * 360.0F, 0.0F);
        PufferfishData.set(fish, stack);
        if (flopping) {
            fish.setPuffState(1);
            fish.setDeltaMovement((server.random.nextDouble() - 0.5) * 0.14, 0.28, (server.random.nextDouble() - 0.5) * 0.14);
        }
        server.addFreshEntity(fish);
        return fish;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Fish")) {
            setFish(ItemStack.parseOptional(registryAccess(), tag.getCompound("Fish")));
        }
        setVolatile(tag.getBoolean("Volatile"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Fish", fish().saveOptional(registryAccess()));
        tag.putBoolean("Volatile", isVolatile());
    }

    /// Computes horizontal render wobble intensity for volatile drops.
    public float wobble(float partialTick) {
        return isVolatile() ? Mth.sin((tickCount + partialTick) * 1.9F) * 0.05F : 0.0F;
    }
}
