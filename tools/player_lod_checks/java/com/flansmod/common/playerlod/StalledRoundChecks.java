package com.flansmod.common.playerlod;

import com.flansmod.common.FlansMod;
import com.flansmod.common.eventhandlers.BulletChunkEventListener;
import com.flansmod.common.guns.EntityBullet;
import com.flansmod.common.guns.type.BulletType;
import com.flansmod.common.types.EnumType;
import com.flansmod.common.types.TypeFile;
import cpw.mods.fml.common.LoadController;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import java.io.File;
import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.util.Collections;
import java.util.HashMap;
import net.minecraft.entity.Entity;
import net.minecraft.init.Bootstrap;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.event.entity.EntityEvent;
import sun.misc.Unsafe;

public final class StalledRoundChecks {
    public static void main(String[] args) throws Exception {
        Launch.classLoader = new LaunchClassLoader(((URLClassLoader) ClassLoader.getSystemClassLoader()).getURLs());
        Launch.blackboard = new HashMap<>();
        Launch.blackboard.put("fml.deobfuscatedEnvironment", true);
        Thread.currentThread().setContextClassLoader(Launch.classLoader);
        Launch.classLoader.registerTransformer("cpw.mods.fml.common.asm.transformers.EventSubscriptionTransformer");
        Launch.classLoader.loadClass(StalledRoundChecks.class.getName()).getMethod("verify").invoke(null);
    }

    public static void verify() throws Exception {
        Loader.injectData("7", "99", "40", "1614", "1.7.10", "9.05", new File("eclipse"), Collections.emptyList());
        field(FMLRelaunchLog.class, "side").set(null, Side.SERVER);
        Bootstrap.func_151354_b();
        Loader loader = Loader.instance();
        LoadController controller = new LoadController(loader);
        field(Loader.class, "modController").set(loader, controller);
        field(LoadController.class, "activeContainer").set(controller, loader.getMinecraftModContainer());
        Unsafe allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        BlockedWorld world = (BlockedWorld) allocator.allocateInstance(BlockedWorld.class);
        BulletChunkEventListener listener = new BulletChunkEventListener();

        BulletType ordinary = createType("stalledRoundCheck");
        BulletType explosive = createType("stalledExplosiveCheck");
        explosive.explosionRadius = 2F;
        FlightProbe blocked = new FlightProbe(world, ordinary);
        world.updateEntityWithOptionalForce(blocked, true);
        check(blocked.isDead, "Forge's blocked tick did not remove the ordinary round");

        FlightProbe allowed = new FlightProbe(world, ordinary);
        EntityEvent.CanUpdate allowedEvent = new EntityEvent.CanUpdate(allowed);
        allowedEvent.canUpdate = true;
        listener.onEntityCanUpdate(allowedEvent);
        check(!allowed.isDead, "The listener removed a round allowed to tick");

        FlightProbe special = new FlightProbe(world, explosive);
        world.updateEntityWithOptionalForce(special, true);
        check(!special.isDead, "An explosive projectile was removed by the ordinary round check");

        FlightProbe moving = new FlightProbe(world, ordinary);
        expectFlight(moving);
        expectFlight(moving); // Lag compensation can simulate multiple steps per server tick.
        FlansMod.ticker++;
        expectFlight(moving);
        FlansMod.ticker += 2;
        moving.onUpdate();
        check(moving.isDead, "The ordinary round resumed after missing a server tick");
        expectFlight(special);

        BlockedWorld clientWorld = (BlockedWorld) allocator.allocateInstance(BlockedWorld.class);
        field(World.class, "isRemote").setBoolean(clientWorld, true);
        FlightProbe clientBullet = new FlightProbe(clientWorld, ordinary);
        listener.onEntityCanUpdate(new EntityEvent.CanUpdate(clientBullet));
        check(!clientBullet.isDead, "A client-side chunk gap removed the round");

        check(savedRoundIsDiscarded(world, ordinary), "A saved ordinary round survived a chunk reload");
        check(!savedRoundIsDiscarded(world, explosive), "An explosive projectile lost its save behavior");
        System.out.println("PASS: blocked, resumed, continuous, client, special and saved projectile checks.");
    }

    private static BulletType createType(String name) {
        BulletType type = new BulletType(new TypeFile(EnumType.bullet, name, "checks", false));
        type.shortName = name;
        type.despawnTime = 100;
        return type;
    }

    private static boolean savedRoundIsDiscarded(World world, BulletType type) {
        NBTTagCompound saved = new NBTTagCompound();
        new FlightProbe(world, type).writeEntityToNBT(saved);
        FlightProbe restored = new FlightProbe(world, null);
        restored.readEntityFromNBT(saved);
        return restored.isDead;
    }

    private static void expectFlight(FlightProbe bullet) {
        try {
            bullet.onUpdate();
        } catch (FlightReached expected) {
            return;
        }
        throw new AssertionError("The round did not reach the normal flight update");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class BlockedWorld extends World {
        private BlockedWorld() { super(null, "", (WorldProvider) null, null, null); }

        @Override protected IChunkProvider createChunkProvider() { throw new AssertionError("Chunk provider called"); }
        @Override protected int func_152379_p() { return 8; }
        @Override public Entity getEntityByID(int id) { return null; }

        @Override
        public boolean checkChunksExist(int x1, int y1, int z1, int x2, int y2, int z2) {
            return false;
        }
    }

    private static final class FlightProbe extends EntityBullet {
        private FlightProbe(World world, BulletType type) {
            super(null);
            worldObj = world;
            this.type = type;
        }

        @Override
        public void onEntityUpdate() { throw new FlightReached(); }

        @Override
        public void setDead() { throw new AssertionError("Discard used the impact path"); }
    }

    private static final class FlightReached extends RuntimeException {}
}
