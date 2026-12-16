package com.smd.scalinghealth.event;

import com.smd.scalinghealth.Tags;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntitySlime;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import com.smd.scalinghealth.ScalingHealth;
import com.smd.scalinghealth.utils.SHUtils;
import com.smd.scalinghealth.config.Config;
import com.smd.scalinghealth.init.ModItems;

import java.util.Random;

public class ScalingHealthCommonEvents {
    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        // Handle heart drops.
        // Was a player responsible for the death?
        EntityPlayer player = SHUtils.getKillingPlayer(event.getSource());
        if (player == null || (player instanceof FakePlayer
                && !Config.FakePlayer.generateHearts)) {
            return;
        }

        // Mob loot disabled?
        if (!player.world.getGameRules().getBoolean("doMobLoot")) return;

        EntityLivingBase killedEntity = event.getEntityLiving();
        if (!killedEntity.world.isRemote) {
            Random rand = ScalingHealth.random;
            int stackSize = 0;

            // Different drop rates for hostiles and passives.
            float dropRate = killedEntity instanceof IMob ? Config.Items.Heart.chanceHostile : Config.Items.Heart.chancePassive;
            if (killedEntity instanceof EntitySlime) {
                dropRate /= 6f;
            }

            // Basic heart drops for all mobs.
            if (event.isRecentlyHit() && rand.nextFloat() <= dropRate) {
                stackSize += 1;
            }

            // Heart drops for bosses.
            if (!killedEntity.isNonBoss()) {
                int min = Config.Items.Heart.bossMin;
                int max = Config.Items.Heart.bossMax;
                stackSize += min + rand.nextInt(max - min + 1);
            }

            if (stackSize > 0) {
                Item itemToDrop = Config.Items.Heart.dropShardsInstead ? ModItems.crystalShard
                        : ModItems.heart;
                killedEntity.dropItem(itemToDrop, stackSize);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onXPDropped(LivingExperienceDropEvent event) {
        EntityLivingBase entityLiving = event.getEntityLiving();

        // Additional XP from all mobs.
        int difficulty = entityLiving.getEntityData()
                .getInteger(DifficultyHandler.NBT_ENTITY_DIFFICULTY);
        if (difficulty < 0) {
            difficulty = 0;
        }
        float multi = 1.0f + Config.Mob.xpBoost * difficulty;

        float amount = event.getDroppedExperience();
        amount *= multi;

        event.setDroppedExperience(Math.round(amount));
    }

    @SubscribeEvent
    public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (event.getModID().equals(Tags.MOD_ID)) {
            Config.INSTANCE.load();
            Config.INSTANCE.save();
        }
    }
}
