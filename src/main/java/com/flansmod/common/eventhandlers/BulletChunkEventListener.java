package com.flansmod.common.eventhandlers;

import com.flansmod.common.guns.EntityBullet;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityEvent;

public class BulletChunkEventListener {
    public BulletChunkEventListener() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEntityCanUpdate(EntityEvent.CanUpdate event) {
        if (!event.canUpdate && event.entity instanceof EntityBullet) {
            ((EntityBullet) event.entity).discardStalledRound();
        }
    }
}
