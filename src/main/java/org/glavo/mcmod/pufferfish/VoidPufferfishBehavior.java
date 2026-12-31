// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.entity.PufferfishBoat;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Server-side protections, safe movement and short-lived breath clouds for the dragon egg relic.
@NotNullByDefault
public final class VoidPufferfishBehavior {
    /// Last verified foothold, scoped to its original dimension.
    @NotNullByDefault
    private record Anchor(ResourceKey<Level> dimension, Vec3 position) {}

    /// Clouds retain only the attacker's identity, never a world or entity reference.
    @NotNullByDefault
    private record Rift(Vec3 center, UUID owner, long end) {}

    /// Weak keys release anchors when the player, cat or vehicle leaves the world.
    private static final Map<Entity, Anchor> ANCHORS = new WeakHashMap<>();
    /// Active clouds grouped by server level.
    private static final Map<ServerLevel, List<Rift>> RIFTS = new WeakHashMap<>();
    /// Shared evasive cooldown for projectile dodges and duel sidesteps.
    private static final Map<LivingEntity, Long> NEXT_DODGE = new WeakHashMap<>();
    /// Absolute game time so reconnecting cannot bypass the cooldown.
    private static final String RESCUE_TIME = "pufferfish_please:next_void_rescue";

    /// Static hooks only.
    private VoidPufferfishBehavior() {}

    /// Drops active breath clouds belonging to an unloaded server level.
    public static void clearLevel(ServerLevel level) {
        RIFTS.remove(level);
    }

    /// Clears all static anchor, breath-cloud and dodge caches on server stop.
    public static void clearAll() {
        ANCHORS.clear();
        RIFTS.clear();
        NEXT_DODGE.clear();
    }

    /// Registers passive protections and server ticks.
    public static void register() {
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::protect);
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::pearl);
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::dodge);
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::tick);
        NeoForge.EVENT_BUS.addListener(VoidPufferfishBehavior::clouds);
    }

    /// Only the fish and its flail reserve the last point of durability.
    public static boolean exhausted(ItemStack stack) {
        return PufferfishItems.isVoid(stack) && PufferfishItems.isWeapon(stack)
                && stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage() - 1;
    }

    /// Caps a single wear event, including multi-point enchantment wear.
    public static int limitWear(ItemStack stack, int amount) {
        return Math.min(amount, Math.max(0, stack.getMaxDamage() - stack.getDamageValue() - 1));
    }

    /// Protects relic drops against environmental destruction and masked wearers against dragon breath.
    private static void protect(EntityInvulnerabilityCheckEvent event) {
        var source = event.getSource();
        if (event.getEntity() instanceof ItemEntity drop && PufferfishItems.isVoid(drop.getItem())
                && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.CACTUS))) {
            event.setInvulnerable(true);
        } else if (source.is(DamageTypes.DRAGON_BREATH) && event.getEntity() instanceof LivingEntity living && affinity(living)) {
            event.setInvulnerable(true);
        }
    }

    /// Masks prevent only the pearl's damage, preserving its normal teleport.
    private static void pearl(EntityTeleportEvent.EnderPearl event) {
        if (affinity(event.getPlayer())) event.setAttackDamage(0);
    }

    /// Checks the two wearable masks and a cat's body armor.
    private static boolean affinity(LivingEntity living) {
        var head = living.getItemBySlot(EquipmentSlot.HEAD);
        return head.is(PufferfishItems.VOID.get()) || head.getItem() instanceof ArmorItem && PufferfishItems.isVoid(head)
                || living instanceof Cat cat && PufferfishItems.isVoid(cat.getBodyArmorItem());
    }

    /// Counts only worn skin armor, never a fish worn in the helmet slot.
    private static boolean armored(Player player) {
        int count = 0;
        for (var stack : player.getArmorSlots()) {
            if (stack.getItem() instanceof ArmorItem && PufferfishItems.isVoid(stack) && ++count == 2) return true;
        }
        return false;
    }

    /// Tests whether a living wearer has an active rescue source.
    private static boolean equipped(LivingEntity wearer) {
        if (wearer instanceof Cat cat) return PufferfishItems.isVoid(cat.getBodyArmorItem());
        if (!(wearer instanceof Player player) || player.isSpectator()) return false;
        return activeFish(player.getMainHandItem()) || activeFish(player.getOffhandItem())
                || activeFish(player.getItemBySlot(EquipmentSlot.HEAD)) || armored(player)
                || PufferfishUmbrellaBehavior.hasOpen(player, PufferfishMaterial.VOID);
    }

    /// A spent relic keeps its passive defenses but cannot open portals.
    private static boolean activeFish(ItemStack stack) {
        return stack.is(PufferfishItems.VOID.get()) && !exhausted(stack);
    }

    /// Checks the actual vehicle loadout at the moment of rescue.
    private static boolean vehicle(Entity entity) {
        return entity instanceof PufferfishBoat boat && boat.skinBoatName().equals("void_pufferfish_skin_boat")
                || entity instanceof PufferfishBalloon balloon && activeFish(balloon.balloonFishReadOnly())
                || entity instanceof PufferfishChariot chariot && chariot.hasVoidWheel();
    }

    /// Runs before vanilla void removal, with one anchor sample per second.
    private static void tick(EntityTickEvent.Pre event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        int bottom = level.getMinBuildHeight();
        if (entity instanceof ItemEntity drop && drop.getY() < bottom - 2 && PufferfishItems.isVoid(drop.getItem())) {
            var destination = fallback(level, drop);
            drop.teleportTo(destination.x, destination.y, destination.z);
            drop.setNoGravity(true);
            stop(drop);
            ring(level, destination);
            return;
        }
        if (!(entity instanceof Player || entity instanceof Cat || entity instanceof PufferfishBoat
                || entity instanceof PufferfishBalloon || entity instanceof PufferfishChariot)
                || entity.isSpectator() || !entity.isAlive()) return;
        // Skip expensive safe-foothold sampling for ordinary unarmored cats and non-void boats.
        if (entity instanceof Cat cat && !PufferfishItems.isVoid(cat.getBodyArmorItem())) return;
        if (entity instanceof PufferfishBoat boat && !boat.skinBoatName().equals("void_pufferfish_skin_boat")) return;
        if (level.getGameTime() % 20 == 0 && entity.onGround() && !entity.isPassenger()
                && safe(level, entity, entity.position())) {
            ANCHORS.put(entity, new Anchor(level.dimension(), entity.position()));
        }
        if (entity.getY() >= bottom - 4) return;
        var root = entity.getRootVehicle();
        if (!vehicle(root) && root.getSelfAndPassengers().noneMatch(e -> e instanceof LivingEntity living && equipped(living))) return;
        for (var rider : root.getSelfAndPassengers().toList()) {
            if (rider.getPersistentData().getLong(RESCUE_TIME) > level.getGameTime()) return;
        }
        @Nullable var driver = root.getControllingPassenger();
        @Nullable var anchor = driver == null ? null : ANCHORS.get(driver);
        if (anchor == null || anchor.dimension() != level.dimension() || !safe(level, root, anchor.position())) {
            anchor = ANCHORS.get(root);
        }
        var destination = anchor != null && anchor.dimension() == level.dimension() && safe(level, root, anchor.position())
                ? anchor.position() : fallback(level, root);
        teleport(level, root, destination);
        long next = level.getGameTime() + PufferfishCombatConfig.value(PufferfishCombatConfig.VOID_RESCUE_COOLDOWN);
        root.getSelfAndPassengers().forEach(rider -> {
            rider.getPersistentData().putLong(RESCUE_TIME, next);
            if (rider instanceof LivingEntity living) living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100));
            if (rider instanceof Player player) {
                player.displayClientMessage(Component.translatable("message.pufferfish_please.void_rescue"), true);
            }
        });
        level.playSound(null, root.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 1);
    }

    /// Searches upward from the fallback height to avoid materializing inside terrain.
    private static Vec3 fallback(ServerLevel level, Entity entity) {
        var point = new Vec3(entity.getX(), level.getMinBuildHeight() + 64, entity.getZ());
        while (point.y < level.getMaxBuildHeight() && !clear(level, entity, point)) point = point.add(0, 1, 0);
        return point;
    }

    /// Validates stable support again at use time in case the terrain has changed.
    private static boolean safe(ServerLevel level, Entity entity, Vec3 point) {
        var floor = BlockPos.containing(point.add(0, -0.01, 0));
        if (!level.hasChunkAt(floor)) return false;
        var state = level.getBlockState(floor);
        return state.isFaceSturdy(level, floor, Direction.UP) && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CACTUS) && !state.is(BlockTags.CAMPFIRES) && clear(level, entity, point);
    }

    /// Includes mounted passengers when checking headroom.
    private static boolean clear(ServerLevel level, Entity entity, Vec3 point) {
        return clear(level, entity, point, false);
    }

    /// A charge may pass through enemies but must end at an unoccupied position.
    private static boolean clear(ServerLevel level, Entity entity, Vec3 point, boolean sweeping) {
        var box = entity.getBoundingBox().move(point.subtract(entity.position()));
        for (var passenger : entity.getIndirectPassengers()) {
            box = box.minmax(passenger.getBoundingBox().move(point.subtract(entity.position())));
        }
        return level.getWorldBorder().isWithinBounds(box) && level.hasChunkAt(BlockPos.containing(point))
                && (sweeping ? !level.getBlockCollisions(entity, box).iterator().hasNext() : level.noCollision(entity, box))
                && !level.containsAnyLiquid(box)
                && level.getBlockStates(box.deflate(0.001)).noneMatch(s -> s.is(BlockTags.FIRE) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE));
    }

    /// Clears residual motion on both sides of a server-authoritative teleport.
    private static void stop(Entity entity) {
        entity.fallDistance = 0;
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;
    }

    /// Moves an entire passenger tree and corrects the controlling client's predicted vehicle position.
    private static void teleport(ServerLevel level, Entity entity, Vec3 point) {
        ring(level, entity.position());
        entity.teleportTo(point.x, point.y, point.z);
        entity.getSelfAndPassengers().forEach(VoidPufferfishBehavior::stop);
        if (entity.getControllingPassenger() instanceof ServerPlayer driver) {
            driver.connection.send(new ClientboundMoveVehiclePacket(entity));
        }
        level.playSound(null, entity.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1, 1);
        ring(level, point);
    }

    /// Marks both ends of a blink with an expanding portal ring.
    private static void ring(ServerLevel level, Vec3 point) {
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * i / 6;
            level.sendParticles(i % 2 == 0 ? ParticleTypes.PORTAL : ParticleTypes.REVERSE_PORTAL,
                    point.x + Math.cos(angle), point.y + 0.3, point.z + Math.sin(angle), 2, 0.08, 0.15, 0.08, 0.06);
        }
    }

    /// Applies a direct hit bonus only to melee and flail strikes. Throws retain their normal trajectory and return.
    static void hit(ItemStack stack, LivingEntity target, Entity owner, boolean thrown) {
        if (!PufferfishItems.isVoid(stack) || exhausted(stack) || !(target.level() instanceof ServerLevel level)
                || target instanceof Cat || target instanceof Pufferfish || target == owner || target.isAlliedTo(owner)
                || target instanceof TamableAnimal pet && pet.isTame()) return;
        rift(level, target.position(), owner);
        if (!thrown && target.isAlive()) {
            if (!target.getType().is(Tags.EntityTypes.BOSSES)) {
                target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 30), owner);
            }
            // A successful weapon strike just started its invulnerability window.
            int remaining = target.invulnerableTime;
            target.invulnerableTime = 0;
            try {
                target.hurt(level.damageSources().indirectMagic(owner, owner), 1.5F);
            } finally {
                target.invulnerableTime = remaining;
            }
        }
    }

    /// Starts six pulses without holding a chunk or the attacker's entity alive.
    static void rift(ServerLevel level, Vec3 point, Entity owner) {
        RIFTS.computeIfAbsent(level, ignored -> new ArrayList<>()).add(new Rift(point, owner.getUUID(), level.getGameTime() + 60));
        level.sendParticles(ParticleTypes.DRAGON_BREATH, point.x, point.y + 0.4, point.z, 32, 0.8, 0.2, 0.8, 0.04);
    }

    /// Restricts area damage to living hostile mobs outside the owner's team.
    private static boolean hostile(LivingEntity target, @Nullable Entity owner) {
        return target instanceof Enemy && target.isAlive() && target != owner && !target.isSpectator()
                && !(target instanceof Cat || target instanceof Pufferfish || target instanceof TamableAnimal pet && pet.isTame())
                && (owner == null || !owner.isAlliedTo(target));
    }

    /// Ticks clouds only in their originating world and expires them even if their chunk unloads.
    private static void clouds(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        @Nullable var clouds = RIFTS.get(level);
        if (clouds == null) return;
        long now = level.getGameTime();
        for (int i = clouds.size() - 1; i >= 0; i--) {
            var cloud = clouds.get(i);
            long left = cloud.end() - now;
            if (left <= 0) clouds.remove(i);
            var point = cloud.center();
            if (left < 0 || left >= 60 || left % 2 != 0 || !level.hasChunkAt(BlockPos.containing(point))) continue;
            level.sendParticles(ParticleTypes.DRAGON_BREATH, point.x, point.y + 0.25, point.z, 8, 1, 0.15, 1, 0.01);
            if (left % 10 != 0) continue;
            @Nullable var owner = level.getEntity(cloud.owner());
            for (var target : level.getEntitiesOfClass(LivingEntity.class, new AABB(point, point).inflate(2.5),
                    e -> hostile(e, owner) && e.distanceToSqr(point) <= 6.25 && !e.getUUID().equals(cloud.owner()))) {
                target.hurt(level.damageSources().dragonBreath(), 2);
            }
        }
        if (clouds.isEmpty()) RIFTS.remove(level);
    }

    /// Relocates a display to a supported air block, preserving all fish components.
    static void blinkDisplay(ServerLevel level, Player player, BlockPos origin, BlockState state, ItemStack fish) {
        @Nullable BlockPos destination = null;
        int candidates = 0;
        var moved = state.setValue(PlacedPufferfishBlock.WATERLOGGED, false);
        for (var pos : BlockPos.betweenClosed(origin.offset(-3, -3, -3), origin.offset(3, 3, 3))) {
            if (pos.distSqr(origin) > 9 || level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)
                    || !level.isEmptyBlock(pos) || !level.mayInteract(player, pos)
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    || !level.isUnobstructed(moved, pos, CollisionContext.empty())) continue;
            if (level.random.nextInt(++candidates) == 0) destination = pos.immutable();
        }
        if (destination == null || !level.setBlock(destination, moved, 2)) return;
        if (!(level.getBlockEntity(destination) instanceof PlacedPufferfishBlockEntity display)
                || !level.removeBlock(origin, false)) {
            level.removeBlock(destination, false);
            return;
        }
        display.setFish(fish);
        level.updateNeighborsAt(destination, moved.getBlock());
        trail(level, origin.getCenter(), destination.getCenter());
        level.playSound(null, destination, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 1, 1);
    }

    /// Leaves a line of short-lived reverse portal particles.
    private static void trail(ServerLevel level, Vec3 from, Vec3 to) {
        for (int i = 0; i <= 12; i++) {
            var point = from.lerp(to, i / 12.0);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, point.x, point.y, point.z, 3, 0.1, 0.1, 0.1, 0.03);
        }
    }

    /// Avoids a projectile only after a valid, unobstructed destination has been found.
    private static void dodge(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity target)
                || !(target.level() instanceof ServerLevel level) || target.isPassenger() || target.isSpectator()) return;
        boolean fish = target instanceof MaterialPufferfish live && activeFish(live.fish()) && !PufferfishDuels.isDueling(live);
        if (!fish && !(target instanceof Player player && armored(player))) return;
        if (level.getGameTime() < NEXT_DODGE.getOrDefault(target, 0L)
                || target.getRandom().nextFloat() >= (fish ? 0.55F : 0.25F)) return;
        for (int i = 0; i < 16; i++) {
            double angle = target.getRandom().nextDouble() * Math.PI * 2;
            var point = target.position().add(Math.sin(angle) * 3, 0, Math.cos(angle) * 3);
            if (fish) {
                if (!swimmable(level, target, point)) continue;
            } else {
                @Nullable var landing = landing(level, target, point);
                if (landing == null) continue;
                point = landing;
            }
            teleport(level, target, point);
            NEXT_DODGE.put(target, level.getGameTime() + (fish ? 40 : 120));
            event.setCanceled(true);
            return;
        }
    }

    /// Keeps a swimming fish in open water without moving it into unloaded terrain.
    private static boolean swimmable(ServerLevel level, Entity fish, Vec3 point) {
        var pos = BlockPos.containing(point);
        var box = fish.getBoundingBox().move(point.subtract(fish.position()));
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(box)
                && level.isWaterAt(pos) && level.noCollision(fish, box);
    }

    /// Finds a nearby solid landing one block up or down.
    private static @Nullable Vec3 landing(ServerLevel level, Entity entity, Vec3 point) {
        var feet = BlockPos.containing(point);
        for (int dy = 1; dy >= -1; dy--) {
            var candidate = new Vec3(point.x, feet.getY() + dy, point.z);
            if (safe(level, entity, candidate)) return candidate;
        }
        return null;
    }

    /// Occasionally sidesteps an opponent without crossing a sumo boundary.
    public static void sidestep(ServerLevel level, Pufferfish fish, Entity opponent, Vec3 center, double radius) {
        if (!activeFish(PufferfishData.stored(fish)) || !fish.isAlive()
                || level.getGameTime() < NEXT_DODGE.getOrDefault(fish, 0L) || fish.getRandom().nextInt(4) != 0) return;
        var delta = fish.position().subtract(opponent.position());
        var side = new Vec3(delta.z, 0, -delta.x).normalize().scale(fish.getRandom().nextBoolean() ? 1.25 : -1.25);
        var point = fish.position().add(side);
        if (point.subtract(center).horizontalDistance() < radius && swimmable(level, fish, point)) {
            teleport(level, fish, point);
            NEXT_DODGE.put(fish, level.getGameTime() + 30);
        }
    }

    /// Rejoins a handler before vanilla can break an overstretched lead.
    public static void follow(ServerLevel level, Pufferfish fish, Player player) {
        if (player.level() != level || fish.level() != level) return;
        if (fish.distanceToSqr(player) <= 7.5 * 7.5 || !activeFish(PufferfishData.stored(fish))) return;
        var behind = Vec3.directionFromRotation(0, player.getYRot()).scale(-1.5);
        for (int i = 0; i < 8; i++) {
            var point = player.position().add(0, 1.1, 0).add(behind.yRot((float) (i * Math.PI / 4)));
            if (clear(level, fish, point) || swimmable(level, fish, point)) {
                teleport(level, fish, point);
                return;
            }
        }
    }

    /// Sends a close attacker away from the shield and leaves a retaliatory rift.
    static void repel(ServerLevel level, LivingEntity defender, LivingEntity attacker) {
        if (attacker instanceof Cat || attacker.isPassenger() || attacker.distanceToSqr(defender) > 16
                || attacker.isAlliedTo(defender)) return;
        var direction = attacker.position().subtract(defender.position()).multiply(1, 0, 1).normalize();
        var point = attacker.position().add(direction.scale(2.5));
        @Nullable var destination = landing(level, attacker, point);
        if (destination != null) teleport(level, attacker, destination);
        rift(level, attacker.position(), defender);
    }

    /// Blinks along the attack line. The original strike already damaged its target.
    public static void thrust(ServerLevel level, Player player, LivingEntity struck) {
        if (player.isPassenger()) return;
        var start = player.position();
        var end = advance(level, player, 6, false);
        if (start.equals(end)) return;
        @Nullable LivingEntity first = null;
        double closest = Double.POSITIVE_INFINITY;
        var from = start.add(0, player.getBbHeight() * 0.5, 0);
        var to = end.add(0, player.getBbHeight() * 0.5, 0);
        for (var mob : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1),
                e -> e != struck && hostile(e, player))) {
            var box = mob.getBoundingBox().inflate(0.35);
            if (!box.contains(from) && box.clip(from, to).isEmpty()) continue;
            double distance = mob.distanceToSqr(start);
            if (distance < closest) {
                closest = distance;
                first = mob;
            }
        }
        if (first != null && first != struck) first.hurt(level.damageSources().indirectMagic(player, player), 6);
        trail(level, from, to);
        teleport(level, player, end);
    }

    /// Moves a boosted chariot past low obstacles and rams hostile mobs along the swept path.
    public static void charge(ServerLevel level, PufferfishChariot chariot) {
        var start = chariot.position();
        var end = advance(level, chariot, 5, true);
        if (start.equals(end)) return;
        @Nullable var driver = chariot.getControllingPassenger();
        var source = chariot.ramDamageSource(level, driver);
        var path = chariot.getBoundingBox().expandTowards(end.subtract(start));
        for (var mob : level.getEntitiesOfClass(LivingEntity.class, path, e -> hostile(e, driver))) {
            if (mob.getBoundingBox().inflate(chariot.getBbWidth() * 0.5).clip(start, end).isPresent()) {
                mob.hurt(source, (float) chariot.specs().avgRamDamage());
            }
        }
        trail(level, start, end);
        teleport(level, chariot, end);
    }

    /// Samples sub-block steps so a blink cannot tunnel through a wall or enter an unloaded chunk.
    private static Vec3 advance(ServerLevel level, Entity entity, int distance, boolean climb) {
        var start = entity.position();
        var direction = Vec3.directionFromRotation(0, entity.getYRot());
        var end = start;
        for (int i = 1; i <= distance * 4; i++) {
            var point = start.add(direction.scale(i * 0.25));
            if (!clear(level, entity, point, true)) {
                if (!climb || !clear(level, entity, point.add(0, 1, 0), true)) break;
                point = point.add(0, 1, 0);
            }
            if (clear(level, entity, point)) end = point;
        }
        return end;
    }
}
