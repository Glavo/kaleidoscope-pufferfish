// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-selected attacks and one non-attacking momentum cue.
@NotNullByDefault
public enum PufferfishUmbrellaMove {
    /// A quick jab that preserves combo progress.
    LIGHT_POKE(6, 7, 1, 1),
    /// Opening thrust, shield-breaking push or diagonal cut.
    COMBO_1(11, 15, 1, 1),
    /// Rising cut, descending heavy sweep or reverse cut.
    COMBO_2(12, 16, 1, 1.05F),
    /// Spinning pierce or crushing impact.
    COMBO_3(14, 18, 1.15F, 1.25F),
    /// Damage is already reduced by the open stance attribute.
    OPEN_SWEEP(12, 16, 1, 1),
    /// Aerial counter or a heavy downward smash with its own vanilla bonus.
    AIR_VAULT(11, 15, 1.05F, 1),
    /// A charged counterattack that consumes wind.
    RIPOSTE(14, 18, 1.30F, 1.35F),
    /// A brief wind ring with no weapon swing.
    WIND_READY(1, 1, 1, 1);

    /// Minimum attack charge shared by strike selection and combo expiry.
    static final float COMBO_CHARGE = 0.80F;

    /// Light and phantom animation length.
    private final int ticks;
    /// Heavy animation length.
    private final int heavyTicks;
    /// Light and phantom primary damage multiplier.
    private final float damage;
    /// Heavy primary damage multiplier.
    private final float heavyDamage;

    /// Separates presentation duration from vanilla attack recharge.
    PufferfishUmbrellaMove(int ticks, int heavyTicks, float damage, float heavyDamage) {
        this.ticks = ticks;
        this.heavyTicks = heavyTicks;
        this.damage = damage;
        this.heavyDamage = heavyDamage;
    }

    /// Whether vanilla will supply enough attack strength to commit the next full stroke.
    public static boolean charged(Player player) {
        return player.getAttackStrengthScale(0.5F) >= COMBO_CHARGE;
    }

    /// Selects an animation from the same stance and attack charge on either side.
    public static PufferfishUmbrellaMove select(Player player, PufferfishUmbrellaItem item, boolean miss,
                                                boolean wind, int vaults, PufferfishUmbrellaMove next) {
        var stack = player.getMainHandItem();
        if (!charged(player)) return LIGHT_POKE;
        if (PufferfishUmbrellaState.of(stack).open()) return OPEN_SWEEP;
        if (!miss) {
            if (item.smashing(stack, player)) return AIR_VAULT;
            if (wind) return RIPOSTE;
            if (item.style() != PufferfishUmbrellaStyle.TITAN && vaults < 2 && !player.onGround()
                    && !player.isInWater() && !player.isInLava() && !player.isFallFlying()
                    && !player.isPassenger() && !player.getAbilities().flying) return AIR_VAULT;
        }
        return next;
    }

    /// Only a charged opener or second cut leads into a later combo stage.
    public PufferfishUmbrellaMove nextCut() {
        return switch (this) {
            case COMBO_1 -> COMBO_2;
            case COMBO_2 -> COMBO_3;
            default -> COMBO_1;
        };
    }

    /// Animation duration in game ticks.
    public int duration(PufferfishUmbrellaStyle style) {
        return style == PufferfishUmbrellaStyle.TITAN ? heavyTicks : ticks;
    }

    /// Multiplier for the primary hit before defenses.
    float multiplier(PufferfishUmbrellaStyle style) {
        return style == PufferfishUmbrellaStyle.TITAN ? heavyDamage : damage;
    }

    /// Finishers briefly unfurl and trigger elemental bonuses.
    public boolean finisher() {
        return this == COMBO_3 || this == RIPOSTE;
    }
}
