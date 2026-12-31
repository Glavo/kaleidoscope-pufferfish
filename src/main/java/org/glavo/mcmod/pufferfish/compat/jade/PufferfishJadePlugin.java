// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.compat.jade;

import com.mojang.serialization.MapCodec;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PlacedPufferfishBlock;
import org.glavo.mcmod.pufferfish.PlacedPufferfishBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import snownee.jade.api.Accessor;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class PufferfishJadePlugin implements IWailaPlugin {
    private static final ResourceLocation ID = PufferfishPlease.id("level");
    private static final MapCodec<Component> DISPLAY = ComponentSerialization.CODEC.fieldOf(ID.toString());
    private static final MapCodec<Component> GENE_DISPLAY = ComponentSerialization.CODEC.fieldOf(PufferfishPlease.id("genes").toString());
    private static final MapCodec<Component> WALK_DISPLAY = ComponentSerialization.CODEC.fieldOf(PufferfishPlease.id("walking").toString());
    private static final MapCodec<Component> DUEL_DISPLAY = ComponentSerialization.CODEC.fieldOf(PufferfishPlease.id("duel").toString());
    private static final MapCodec<Component> DUEL_RECORD_DISPLAY = ComponentSerialization.CODEC.fieldOf(PufferfishPlease.id("duel_record").toString());
    private static final LevelProvider<EntityAccessor> ENTITY = new LevelProvider<>(
            accessor -> PufferfishData.stored((Pufferfish) accessor.getEntity()));
    private static final LevelProvider<BlockAccessor> BLOCK = new LevelProvider<>(
            accessor -> accessor.getBlockEntity() instanceof PlacedPufferfishBlockEntity fish ? fish.fish()
                    : accessor.getBlockEntity() instanceof org.glavo.mcmod.pufferfish.FishProcessingTableBlockEntity table ? table.item() : ItemStack.EMPTY);

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerEntityDataProvider(ENTITY, Pufferfish.class);
        registration.registerBlockDataProvider(BLOCK, PlacedPufferfishBlockEntity.class);
        registration.registerBlockDataProvider(BLOCK, org.glavo.mcmod.pufferfish.FishProcessingTableBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(ENTITY, Pufferfish.class);
        registration.registerBlockComponent(BLOCK, PlacedPufferfishBlock.class);
        registration.registerBlockComponent(BLOCK, org.glavo.mcmod.pufferfish.FishProcessingTableBlock.class);
    }

    private record LevelProvider<T extends Accessor<?>>(Function<T, ItemStack> source)
            implements IComponentProvider<T>, IServerDataProvider<T> {
        @Override public ResourceLocation getUid() { return ID; }

        /// Synchronizes localized cultivation and privacy-safe gene summaries without raw talent or hidden traits.
        @Override
        public void appendServerData(CompoundTag data, T accessor) {
            var stack = source.apply(accessor);
            var name = PufferfishCultivation.visibleName(stack);
            if (name != null) accessor.writeData(DISPLAY, name);
            var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(stack);
            if (!genes.isDefault()) {
                var parts = new java.util.ArrayList<Component>();
                if (genes.body() != org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.NORMAL) {
                    parts.add(genes.body().displayName());
                }
                for (var allele : genes.traits()) {
                    parts.add(allele.trait().displayName(allele.grade()));
                }
                if (genes.recessive() != null) {
                    parts.add(genes.recessiveRevealed()
                            ? Component.translatable("tooltip.pufferfish_please.gene_recessive_revealed", genes.recessive().displayName())
                            : Component.translatable("tooltip.pufferfish_please.gene_recessive_hidden"));
                }
                if (genes.lineageLocked()) {
                    parts.add(Component.translatable("tooltip.pufferfish_please.gene_locked"));
                }
                if (!parts.isEmpty()) {
                    accessor.writeData(GENE_DISPLAY, net.minecraft.network.chat.ComponentUtils.formatList(parts, Component.literal(" · ")));
                }
            }
            var duelRecord = org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.of(stack);
            if (!duelRecord.isEmpty()) {
                accessor.writeData(DUEL_RECORD_DISPLAY, duelRecord.displayText());
            }
            if (accessor instanceof EntityAccessor entityAccessor && entityAccessor.getEntity() instanceof Pufferfish liveFish) {
                var walkKey = org.glavo.mcmod.pufferfish.walking.PufferfishWalking.jadeStatusKey(liveFish);
                if (walkKey != null) accessor.writeData(WALK_DISPLAY, Component.translatable(walkKey));
                var duelKey = org.glavo.mcmod.pufferfish.duel.PufferfishDuels.jadeStatusKey(liveFish);
                if (duelKey != null) accessor.writeData(DUEL_DISPLAY, Component.translatable(duelKey));
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, T accessor, IPluginConfig config) {
            accessor.readData(DISPLAY).ifPresent(name -> tooltip.add(Component.translatable("tooltip.pufferfish_please.level", name)));
            accessor.readData(GENE_DISPLAY).ifPresent(summary -> tooltip.add(Component.translatable("tooltip.pufferfish_please.genes_inline", summary)));
            accessor.readData(DUEL_RECORD_DISPLAY).ifPresent(tooltip::add);
            accessor.readData(WALK_DISPLAY).ifPresent(tooltip::add);
            accessor.readData(DUEL_DISPLAY).ifPresent(tooltip::add);
        }
    }
}
