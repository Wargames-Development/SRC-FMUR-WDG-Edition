package com.flansmod.common.guns;

import com.flansmod.common.FlansMod;
import com.flansmod.common.wgc.Integrations;
import cpw.mods.fml.common.Loader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Optional MCHeli-R Wargames server API. */
final class MCHeliExplosionBridge {
    private static final MCHeliExplosionBridge INSTANCE = findApi();

    private final Constructor<?> parameters;
    private final Method newExplosion;
    private final Field exploder, player, x, y, z, size, sizeBlock, terrainImpact, destroyBlocks, inWater;
    private final Field limitDownwardBreak;
    private final Field damagePlayer, damageLiving, damagePlane, damageHeli, damageTank, damageVehicle, damageShip;

    private MCHeliExplosionBridge() throws ReflectiveOperationException {
        Class<?> param = Class.forName("mcheli.MCH_ExplosionParam");
        parameters = param.getConstructor();
        newExplosion = Class.forName("mcheli.MCH_Explosion").getMethod("newExplosion", World.class, param);
        exploder = param.getField("exploder");
        player = param.getField("player");
        x = param.getField("x");
        y = param.getField("y");
        z = param.getField("z");
        size = param.getField("size");
        sizeBlock = param.getField("sizeBlock");
        terrainImpact = optionalField(param, "terrainImpact");
        limitDownwardBreak = optionalField(param, "isNewExplosionBreak");
        destroyBlocks = param.getField("isDestroyBlock");
        inWater = param.getField("isInWater");
        damagePlayer = param.getField("damageVsPlayer");
        damageLiving = param.getField("damageVsLiving");
        damagePlane = param.getField("damageVsPlane");
        damageHeli = param.getField("damageVsHeli");
        damageTank = param.getField("damageVsTank");
        damageVehicle = param.getField("damageVsVehicle");
        damageShip = param.getField("damageVsShip");
    }

    private static Field optionalField(Class<?> parameters, String name) {
        try {
            return parameters.getField(name);
        } catch (NoSuchFieldException ignored) {
            return null;
        }
    }

    private static MCHeliExplosionBridge findApi() {
        if (!Loader.isModLoaded("mcheli")) return null;
        try {
            MCHeliExplosionBridge bridge = new MCHeliExplosionBridge();
            FlansMod.logger.info("FMUR is using the native MCHeli-R explosion API.");
            return bridge;
        } catch (ReflectiveOperationException | LinkageError e) {
            FlansMod.logger.warn("MCHeli-R explosion API unavailable. Using FMUR explosions.", e);
            return null;
        }
    }

    static boolean isAvailable() {
        return INSTANCE != null;
    }

    static boolean handlesBlast(float radius, Entity owner) {
        // MCHeli uses vanilla blast damage. WGCore needs FMUR's attributed player
        // combat path, so select one complete explosion before dispatching effects.
        return radius > 0.1F && !(owner instanceof EntityPlayer && Integrations.isWGCoreIntegrationEnabled())
                && isAvailable();
    }

    static boolean explode(World world, Entity source, EntityPlayer owner, double x, double y, double z,
            float size, float terrainStrength, boolean destroyBlocks, MovingObjectPosition hit,
            float living, float player, float plane, float vehicle) {
        MCHeliExplosionBridge api = INSTANCE;
        if (api == null) return false;
        try {
            Object param = api.parameters.newInstance();
            api.exploder.set(param, source);
            api.player.set(param, owner);
            api.x.setDouble(param, x);
            api.y.setDouble(param, y);
            api.z.setDouble(param, z);
            api.size.setFloat(param, size);
            api.sizeBlock.setFloat(param, destroyBlocks ? terrainStrength : 0F);
            if (api.terrainImpact != null)
                api.terrainImpact.set(param, hit);
            // The legacy MCHeli terrain rule discards all lower layers for small blasts.
            if (api.limitDownwardBreak != null)
                api.limitDownwardBreak.setBoolean(param, false);
            api.destroyBlocks.setBoolean(param, destroyBlocks);
            api.inWater.setBoolean(param, source != null && source.isInWater());
            api.damagePlayer.setFloat(param, player);
            api.damageLiving.setFloat(param, living);
            api.damagePlane.setFloat(param, plane);
            api.damageHeli.setFloat(param, plane);
            api.damageTank.setFloat(param, vehicle);
            api.damageVehicle.setFloat(param, vehicle);
            api.damageShip.setFloat(param, vehicle);
            api.newExplosion.invoke(null, world, param);
        } catch (InvocationTargetException e) {
            // The native call may already have applied damage or queued terrain work.
            FlansMod.logger.error("MCHeli-R explosion failed at " + x + ", " + y + ", " + z, e.getCause());
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            FlansMod.logger.error("Could not dispatch explosion to MCHeli-R. Using FMUR explosion.", e);
            return false;
        }
        return true;
    }
}
