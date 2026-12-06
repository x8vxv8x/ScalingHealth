package com.smd.scalinghealth.event;

import com.smd.scalinghealth.Tags;
import com.smd.scalinghealth.utils.EntityMatchList;
import com.smd.scalinghealth.utils.ModifierHandler;
import com.smd.scalinghealth.utils.SHUtils;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import com.smd.scalinghealth.ScalingHealth;
import com.smd.scalinghealth.capability.player.IPlayerState;
import com.smd.scalinghealth.capability.player.PlayerStateAccess;
import com.smd.scalinghealth.config.Config;
import com.smd.scalinghealth.service.PlayerStateService;
import com.smd.scalinghealth.utils.EntityDifficultyChangeList.DifficultyChanges;
import com.smd.scalinghealth.utils.*;

import java.util.List;
import java.util.Random;

public class DifficultyHandler {
    public static final String NBT_ENTITY_DIFFICULTY = Tags.MOD_ID + ":difficulty";
    public static DifficultyHandler INSTANCE = new DifficultyHandler();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        if (!event.getWorld().isRemote && event.getEntity() instanceof EntityLiving) {
            process((EntityLiving) event.getEntity());
        }
    }

    private boolean process(EntityLivingBase entity) {
        if (!(entity instanceof EntityLiving) || entity.isDead || entity.world == null || entity.world.isRemote || isProcessed(entity)) {
            return false;
        }

        boolean difficultyEnabled = Config.Difficulty.maxValue > 0
                && ScalingHealth.isDifficultyRuleEnabled(entity.world);
        if (!difficultyEnabled) {
            return false;
        }

        if (entityBlacklistedFromHealthIncrease(entity) || !hasOpenHealthModifierSlot(entity)) {
            entity.getEntityData().setInteger(NBT_ENTITY_DIFFICULTY, -1);
            return true;
        }

        return increaseEntityHealth(entity);
    }

    public boolean recalculate(EntityLivingBase entity) {
        SHUtils.removeModifier(entity, SharedMonsterAttributes.ATTACK_DAMAGE, ModifierHandler.MODIFIER_ID_DAMAGE);
        SHUtils.removeModifier(entity, SharedMonsterAttributes.MAX_HEALTH, ModifierHandler.MODIFIER_ID_HEALTH);
        entity.getEntityData().setInteger(NBT_ENTITY_DIFFICULTY, 0);
        return process(entity);
    }

    private static boolean isProcessed(EntityLivingBase entity) {
        return entity.getEntityData().getInteger(NBT_ENTITY_DIFFICULTY) != 0;
    }

    @SubscribeEvent
    public void onMobDeath(LivingDeathEvent event) {
        EntityLivingBase killed = event.getEntityLiving();
        DamageSource source = event.getSource();

        if (source.getTrueSource() instanceof EntityPlayer) {
            DifficultyChanges changes = Config.Difficulty.DIFFICULTY_PER_KILL_BY_MOB.get(killed);
            EntityPlayer player = (EntityPlayer) source.getTrueSource();
            IPlayerState state = PlayerStateAccess.get(player);
            if (state != null) {
                float amount = changes.value;
                PlayerStateService.incrementDifficulty(player, state, amount);
            }
        }
    }

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (!event.getWorld().isRemote) {
            if (!event.getWorld().getGameRules().hasRule(ScalingHealth.GAME_RULE_DIFFICULTY)) {
                event.getWorld().getGameRules().addGameRule(ScalingHealth.GAME_RULE_DIFFICULTY, "true", GameRules.ValueType.BOOLEAN_VALUE);
            }
        }
    }

    private boolean increaseEntityHealth(EntityLivingBase entityLiving) {
        World world = entityLiving.world;
        double areaDifficulty = Config.Difficulty.AREA_DIFFICULTY_MODE.getAreaDifficulty(world, entityLiving.getPosition());
        float originalMaxHealth = entityLiving.getMaxHealth();
        Random rand = ScalingHealth.random;
        boolean isHostile = entityLiving instanceof IMob;

        // Lunar phase multipliers?
        if (Config.Difficulty.DIFFICULTY_LUNAR_MULTIPLIERS_ENABLED && world.getWorldTime() % 24000 > 12000) {
            int moonPhase = world.provider.getMoonPhase(world.getWorldTime()) % 8;
            float multi = Config.Difficulty.DIFFICULTY_LUNAR_MULTIPLIERS[moonPhase];
            areaDifficulty *= multi;
        }

        int appliedDifficulty = (int) areaDifficulty;
        if (appliedDifficulty <= 0) return false;

        float difficulty = appliedDifficulty;
        float genAddedHealth = difficulty;
        float baseMaxHealth = (float) entityLiving
                .getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).getBaseValue();
        float healthMultiplier = isHostile ? Config.Mob.Health.hostileHealthMultiplier
                : Config.Mob.Health.peacefulHealthMultiplier;

        genAddedHealth *= healthMultiplier;

        if (Config.Difficulty.statsConsumeDifficulty) difficulty -= genAddedHealth;

        if (difficulty > 0) {
            float diffIncrease = 2 * healthMultiplier * difficulty * rand.nextFloat();
            if (Config.Difficulty.statsConsumeDifficulty) difficulty -= diffIncrease;
            genAddedHealth += diffIncrease;
        }

        // Increase attack damage.
        float genAddedDamage = 0;
        if (difficulty > 0 && !Config.Mob.damageBonusBlacklist.contains(entityLiving)) {
            float diffIncrease = difficulty * rand.nextFloat();
            genAddedDamage = diffIncrease * Config.Mob.damageMultiplier;
            // Clamp the value so it doesn't go over the maximum config.
            if (Config.Mob.maxDamageBoost > 0f)
                genAddedDamage = MathHelper.clamp(genAddedDamage, 0f, Config.Mob.maxDamageBoost);

        }

        // Apply extra health and damage.
        float healthMulti;
        float healthScaleDiff = Math.max(0, baseMaxHealth - 20f);
        switch (Config.Mob.Health.healthScalingMode) {
            case ADD:
                ModifierHandler.setMaxHealth(entityLiving, genAddedHealth + baseMaxHealth, 0);
                break;
            case MULTI:
                healthMulti = genAddedHealth / 20f;
                ModifierHandler.setMaxHealth(entityLiving, healthMulti + baseMaxHealth, 1);
                break;
            case MULTI_HALF:
                healthMulti = genAddedHealth / (20f + healthScaleDiff * 0.5f);
                ModifierHandler.setMaxHealth(entityLiving, healthMulti + baseMaxHealth, 1);
                break;
            case MULTI_QUARTER:
                healthMulti = genAddedHealth / (20f + healthScaleDiff * 0.75f);
                ModifierHandler.setMaxHealth(entityLiving, healthMulti + baseMaxHealth, 1);
                break;
            default:
                ScalingHealth.LOGGER.fatal("Unknown mob health scaling mode: {}", Config.Mob.Health.healthScalingMode.name());
                break;
        }
        ModifierHandler.addAttackDamage(entityLiving, genAddedDamage, 0);

        // Heal.
        if (entityLiving.getMaxHealth() != originalMaxHealth) {
            entityLiving.setHealth(entityLiving.getMaxHealth());
        }
        entityLiving.getEntityData().setInteger(NBT_ENTITY_DIFFICULTY, appliedDifficulty);
        return true;
    }

    private static boolean entityBlacklistedFromHealthIncrease(EntityLivingBase entityLiving) {
        if (entityLiving == null) return true;

        boolean isBoss = !entityLiving.isNonBoss();
        boolean isHostile = entityLiving instanceof IMob;
        boolean isPassive = !isHostile;

        if ((isHostile && (Config.Mob.Health.hostileHealthMultiplier == 0 || !Config.Mob.Health.allowHostile))
                || (isPassive && (Config.Mob.Health.peacefulHealthMultiplier == 0 || !Config.Mob.Health.allowPeaceful))
                || (isBoss && (Config.Mob.Health.hostileHealthMultiplier == 0 || !Config.Mob.Health.allowBoss)))
            return true;

        EntityMatchList blacklist = Config.Mob.Health.mobBlacklist;
        List<Integer> dimBlacklist = Config.Mob.Health.dimensionBlacklist;

        if (blacklist == null || dimBlacklist == null) return false;

        return blacklist.contains(entityLiving) || dimBlacklist.contains(entityLiving.dimension);
    }

    private static boolean hasOpenHealthModifierSlot(EntityLivingBase entity) {
        AttributeModifier modifier = entity.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).getModifier(ModifierHandler.MODIFIER_ID_HEALTH);

        return modifier == null || modifier.getAmount() == 0.0 || Double.isNaN(modifier.getAmount());
    }
}
