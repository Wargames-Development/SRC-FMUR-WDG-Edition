import com.flansmod.common.FlansMod;
import com.flansmod.common.eventhandlers.PlayerDeathEventListener;
import com.flansmod.common.mob.EntityCorpse;
import com.flansmod.common.teams.PlayerEquipmentInventory;
import com.mojang.authlib.GameProfile;
import cpw.mods.fml.common.LoadController;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.DamageSource;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.chunk.storage.RegionFileCache;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraft.world.storage.SaveHandler;
import net.minecraft.world.storage.SaveHandlerMP;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerDropsEvent;

public final class CorpsePersistenceChecks {
    public static void main(String[] args) throws Exception {
        Launch.classLoader = new LaunchClassLoader(((URLClassLoader) ClassLoader.getSystemClassLoader()).getURLs());
        Launch.blackboard = new HashMap<>();
        Launch.blackboard.put("fml.deobfuscatedEnvironment", true);
        Thread.currentThread().setContextClassLoader(Launch.classLoader);
        Launch.classLoader.registerTransformer("cpw.mods.fml.common.asm.transformers.EventSubscriptionTransformer");
        Launch.classLoader.loadClass(CorpsePersistenceChecks.class.getName()).getMethod("verify").invoke(null);
    }

    public static void verify() throws Exception {
        Thread.currentThread().setName("Server thread");
        Loader.injectData("7", "99", "40", "1614", "1.7.10", "9.05", new File("."), Collections.emptyList());
        field(FMLRelaunchLog.class, "side").set(null, Side.SERVER);
        Bootstrap.func_151354_b();
        Loader loader = Loader.instance();
        LoadController controller = new LoadController(loader);
        field(Loader.class, "modController").set(loader, controller);
        field(LoadController.class, "activeContainer").set(controller, loader.getMinecraftModContainer());
        EntityList.addMapping(EntityCorpse.class, "Corpse", 220);
        FlansMod.corpseLifetimeSeconds = 2;

        File dir = Files.createTempDirectory(new File(".").toPath(), "world-").toFile();
        TestWorld world = new TestWorld(100);
        EntityPlayer player = new EntityPlayer(world, new GameProfile(UUID.randomUUID(), "Owner")) {
            @Override public void addChatMessage(IChatComponent message) { }
            @Override public boolean canCommandSenderUseCommand(int level, String command) { return false; }
            @Override public ChunkCoordinates getPlayerCoordinates() { return new ChunkCoordinates(8, 64, 8); }
        };
        player.setPosition(8, 70, 8);
        ItemStack tagged = new ItemStack(Items.diamond, 7).setStackDisplayName("Tagged");
        player.inventory.setInventorySlotContents(3, tagged);
        player.inventory.setInventorySlotContents(39, new ItemStack(Items.iron_helmet));
        PlayerEquipmentInventory.get(player).setSyncedContents(null, new ItemStack(Items.leather));
        new PlayerDeathEventListener();
        MinecraftForge.EVENT_BUS.post(new LivingDeathEvent(player, DamageSource.generic));
        check(world.loadedEntityList.size() == 1 && world.loadedEntityList.get(0) instanceof EntityCorpse, "spawn failed");
        check(world.chunk.needsSaving(true), "spawn skipped on same-tick shutdown");

        // Simulate logout followed by a crash before the next world save.
        SaveHandler players = new SaveHandler(dir.getParentFile(), dir.getName(), true);
        world.useLoader(dir);
        player.captureDrops = true;
        player.inventory.dropAllItems();
        player.captureDrops = false;
        MinecraftForge.EVENT_BUS.post(new PlayerDropsEvent(player, DamageSource.generic, player.capturedDrops, false));
        players.writePlayerData(player);
        check(players.readPlayerData(player).getTagList("Inventory", 10).tagCount() == 0, "player kept inventory");
        check(PlayerEquipmentInventory.get(player).getStackInSlot(1) == null, "player kept equipment");
        check(world.writes == 1, "body missing after player save");
        check(player.capturedDrops.isEmpty(), "duplicated vanilla drops");
        players.writePlayerData(player);
        check(world.writes == 1, "redundant chunk save");
        player.capturedDrops.add(new EntityItem(world, 8, 70, 8, new ItemStack(Items.apple)));
        MinecraftForge.EVENT_BUS.post(new PlayerDropsEvent(player, DamageSource.generic, player.capturedDrops, false));
        check(player.capturedDrops.size() == 1, "older body swallowed drops from another death");
        RegionFileCache.clearRegionFileReferences();
        EntityCorpse quick = reload(dir, 110);
        quick.onUpdate();
        check(!quick.isDead && quick.getPlayerUuid().equals(player.getUniqueID()), "quick reload lost owner or body");
        check(ItemStack.areItemStacksEqual(quick.getStackInSlot(3), tagged), "lost tagged stack");
        check(quick.getStackInSlot(39).getItem() == Items.iron_helmet, "lost armour");
        check(quick.getStackInSlot(41).getItem() == Items.leather, "lost equipment");
        quick.decrStackSize(3, 2);
        check(((TestWorld)quick.worldObj).chunk.needsSaving(true), "partial loot skipped");
        quick.decrStackSize(39, 1);
        quick.attackEntityFrom(DamageSource.generic, 4F);
        ((TestWorld)quick.worldObj).save(dir);

        // Stay offline for longer than the entire configured lifetime.
        Thread.sleep(2100);
        EntityCorpse delayed = reload(dir, 110);
        delayed.worldObj.setWorldTime(240000L);
        delayed.onUpdate();
        check(!delayed.isDead && delayed.getHealth() == 16F, "downtime expired the body or reset damage");
        check(delayed.getStackInSlot(3).stackSize == 5 && delayed.getStackInSlot(39) == null, "looting rolled back");
        check(delayed.worldObj.loadedEntityList.isEmpty(), "premature item drops");
        checkLegacy(delayed);

        EntityCorpse rolledBack = reload(dir, 50);
        rolledBack.worldObj.getWorldInfo().incrementTotalWorldTime(79);
        rolledBack.onUpdate();
        check(!rolledBack.isDead, "older level.dat shortened remaining time");
        rolledBack.worldObj.getWorldInfo().incrementTotalWorldTime(80);
        rolledBack.onUpdate();
        check(rolledBack.isDead, "older level.dat extended remaining time");

        EntityCorpse lastTick = reload(dir, 139);
        lastTick.onUpdate();
        check(!lastTick.isDead, "expired one tick early");
        EntityCorpse expired = reload(dir, 140);
        expired.onUpdate();
        check(expired.isDead && expired.getStackInSlot(3) == null, "reload extended the deadline");
        expired.expireAndDropInventory();
        check(expired.worldObj.loadedEntityList.size() == 2, "wrong number of drops after expiry");
        ItemStack dropped = ((EntityItem)expired.worldObj.loadedEntityList.get(0)).getEntityItem();
        check(dropped.stackSize == 5 && "Tagged".equals(dropped.getDisplayName()), "incorrect remaining stack");
        ((TestWorld)expired.worldObj).save(dir);
        Chunk after = new AnvilChunkLoader(dir).loadChunk(new TestWorld(141), 0, 0);
        RegionFileCache.clearRegionFileReferences();
        check(after.entityLists[4].size() == 2 && after.entityLists[4].get(0) instanceof EntityItem
                && after.entityLists[4].get(1) instanceof EntityItem, "expired body persisted");
        System.out.println("PASS - player save, same-tick saves, restarts, owner, armour, equipment, partial loot, damage, legacy saves and expiry");
    }

    private static void checkLegacy(EntityCorpse corpse) {
        NBTTagCompound tag = new NBTTagCompound();
        corpse.writeToNBT(tag);
        check(tag.hasKey("ExpiresAtMillis", 4), "missing downgrade deadline");
        tag.removeTag("ExpiresAtWorldTick");
        tag.removeTag("CorpseSavedAtWorldTick");
        tag.setLong("ExpiresAtMillis", System.currentTimeMillis() + 10000L);
        EntityCorpse old = new EntityCorpse(new TestWorld(200));
        old.readFromNBT(tag);
        old.onUpdate();
        check(!old.isDead && old.getStackInSlot(3).stackSize == 5, "live legacy body lost");
        tag.setLong("ExpiresAtMillis", 1L);
        old.readFromNBT(tag);
        old.onUpdate();
        check(old.isDead, "expired legacy body revived");
    }

    private static EntityCorpse reload(File dir, long tick) throws Exception {
        TestWorld world = new TestWorld(tick);
        world.install(new AnvilChunkLoader(dir).loadChunk(world, 0, 0));
        RegionFileCache.clearRegionFileReferences();
        check(world.chunk.entityLists[4].size() == 1, "expected exactly one body");
        return (EntityCorpse)world.chunk.entityLists[4].get(0);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class TestWorld extends World {
        Chunk chunk;
        int writes;
        TestWorld(long tick) {
            super(new SaveHandlerMP(), "test", new WorldSettings(0, WorldSettings.GameType.SURVIVAL,
                    false, false, WorldType.FLAT), new WorldProviderSurface(), new Profiler());
            worldInfo.incrementTotalWorldTime(tick);
            install(new Chunk(this, 0, 0));
        }
        @Override protected IChunkProvider createChunkProvider() {
            return new ChunkProviderServer(null, null, null) {
                @Override public boolean canSave() { return true; }
            };
        }
        @Override protected int func_152379_p() { return 8; }
        @Override public Entity getEntityByID(int id) {
            for (Object entity : loadedEntityList) if (((Entity)entity).getEntityId() == id) return (Entity)entity;
            return null;
        }
        void install(Chunk chunk) {
            this.chunk = chunk;
            chunk.lastSaveTime = getTotalWorldTime();
            ((ChunkProviderServer)chunkProvider).loadedChunkHashMap.add(0L, chunk);
        }
        void save(File dir) throws Exception {
            check(chunk.needsSaving(true), "chunk would be skipped during shutdown");
            useLoader(dir);
            ((ChunkProviderServer)chunkProvider).currentChunkLoader.saveChunk(this, chunk);
            RegionFileCache.clearRegionFileReferences();
        }
        void useLoader(File dir) {
            // Write the same region data synchronously instead of launching Minecraft's permanent IO thread.
            ((ChunkProviderServer)chunkProvider).currentChunkLoader = new AnvilChunkLoader(dir) {
                @Override protected void addChunkToPending(ChunkCoordIntPair pos, NBTTagCompound data) {
                    try (DataOutputStream out = RegionFileCache.getChunkOutputStream(dir, pos.chunkXPos, pos.chunkZPos)) {
                        CompressedStreamTools.write(data, out);
                        writes++;
                    } catch (IOException e) { throw new AssertionError(e); }
                }
            };
        }
    }
}
