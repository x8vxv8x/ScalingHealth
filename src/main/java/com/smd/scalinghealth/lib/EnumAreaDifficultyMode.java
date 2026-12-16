package com.smd.scalinghealth.lib;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import com.smd.scalinghealth.ScalingHealth;
import com.smd.scalinghealth.capability.player.IPlayerState;
import com.smd.scalinghealth.capability.player.PlayerStateAccess;
import com.smd.scalinghealth.config.Config;

public enum EnumAreaDifficultyMode {
    SINGLE_PLAYER,
    LOCAL_PLAYERS;

    public double getAreaDifficulty(World world, BlockPos pos) {
        return getAreaDifficulty(world, pos, true);
    }

    public double getAreaDifficulty(World world, BlockPos pos, boolean addGroupBonus) {
        return getAreaDifficulty(world, pos, addGroupBonus, true);
    }

    public double getAreaDifficulty(World world, BlockPos pos, boolean addGroupBonus, boolean clampValue) {
        if (!ScalingHealth.isDifficultyRuleEnabled(world)) {
            // Difficulty is disabled via game rule.
            return 0.0;
        }

        double ret = 0;
        int playerCountForGroupBonus = 0;

        switch (this) {
            case SINGLE_PLAYER:
                ret = nearestDifficulty(world, pos);
                break;

            case LOCAL_PLAYERS:
                int radius = Config.Difficulty.searchRadius;
                long radiusSquared = radius <= 0 ? Long.MAX_VALUE : (long) radius * radius;
                if (radius <= 0) radius = Integer.MAX_VALUE;
                double total = 0;
                long totalWeight = 0;
                for (EntityPlayer player : world.playerEntities) {
                    double distanceSq = player.getDistanceSq(pos);
                    if (!(distanceSq <= radiusSquared)) continue;
                    ++playerCountForGroupBonus;

                    IPlayerState state = PlayerStateAccess.get(player);
                    if (state == null) continue;
                    int weight = Math.max(1, (int) ((radius - Math.sqrt(distanceSq)) / 16.0) + 1);
                    total += weight * state.getDifficulty();
                    totalWeight += weight;
                }
                if (playerCountForGroupBonus == 0) {
                    ret = nearestDifficulty(world, pos);
                } else if (totalWeight > 0) {
                    ret = total / totalWeight;
                }
                break;

        }

        // Clamp to difficulty range (intentionally done before group bonus)
        if (clampValue)
            ret = MathHelper.clamp(ret, Config.Difficulty.minValue, Config.Difficulty.maxValue);

        // Group bonus?
        if (addGroupBonus && playerCountForGroupBonus > 1)
            ret *= 1 + Config.Difficulty.groupAreaBonus * (playerCountForGroupBonus - 1);

        // Dimension value factor
        SimpleExpression dimensionFactor = Config.Difficulty.DIMENSION_VALUE_FACTOR.get(world.provider.getDimension());
        if (dimensionFactor != null)
            ret = dimensionFactor.apply(ret);

        return ret;
    }

    private static double nearestDifficulty(World world, BlockPos pos) {
        EntityPlayer nearest = world.getClosestPlayer(pos.getX(), pos.getY(), pos.getZ(), -1, false);
        IPlayerState state = nearest == null ? null : PlayerStateAccess.get(nearest);
        return state == null ? 0 : state.getDifficulty();
    }
}
