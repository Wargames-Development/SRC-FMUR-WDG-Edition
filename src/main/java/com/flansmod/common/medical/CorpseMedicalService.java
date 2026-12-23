package com.flansmod.common.medical;

import com.flansmod.common.FlansMod;
import com.flansmod.common.mob.EntityCorpse;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.entity.player.PlayerDropsEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks visual player corpses and the inventory they temporarily hold.
 */
public final class CorpseMedicalService {

    private static final Map<UUID, CorpseRef> ACTIVE_CORPSES = new HashMap<UUID, CorpseRef>();

    private CorpseMedicalService() {
    }

    public static EntityCorpse spawnCorpseForPlayer(EntityPlayer player) {
        if (player == null || player.worldObj == null || player.worldObj.isRemote || !FlansMod.playerCorpsesEnabled) {
            return null;
        }

        CorpseRef previous = ACTIVE_CORPSES.get(player.getUniqueID());
        if (previous != null) previous.awaitingDrops = false;
        EntityCorpse corpse = new EntityCorpse(player.worldObj, player);
        corpse.captureInventory(player);
        corpse.setLocationAndAngles(player.posX, player.posY, player.posZ, player.rotationYaw, 0.0F);
        corpse.motionX = 0.0D;
        corpse.motionY = 0.0D;
        corpse.motionZ = 0.0D;

        if (player.worldObj.spawnEntityInWorld(corpse)) {
            corpse.markDirty();
            ACTIVE_CORPSES.put(player.getUniqueID(), new CorpseRef(corpse, true));
            return corpse;
        }

        return null;
    }

    public static void registerCorpse(EntityCorpse corpse) {
        if (corpse == null || corpse.getPlayerUuid() == null) {
            return;
        }
        ACTIVE_CORPSES.put(corpse.getPlayerUuid(), new CorpseRef(corpse, false));
    }

    public static void unregisterCorpse(EntityCorpse corpse) {
        if (corpse == null || corpse.getPlayerUuid() == null) {
            return;
        }
        CorpseRef registered = ACTIVE_CORPSES.get(corpse.getPlayerUuid());
        if (registered != null && registered.entityId == corpse.getEntityId()) {
            ACTIVE_CORPSES.remove(corpse.getPlayerUuid());
        }
    }

    public static void clearCorpseForPlayer(EntityPlayer player) {
        if (player == null) {
            return;
        }
        clearCorpseForPlayer(player.getUniqueID(), player.getCommandSenderName());
    }

    public static void clearCorpseForPlayer(World world, UUID playerUuid, String playerName) {
        clearCorpseForPlayer(playerUuid, playerName);
    }

    public static void clearCorpseForPlayer(UUID playerUuid, String playerName) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.worldServers == null) {
            return;
        }

        if (playerUuid != null) {
            CorpseRef registered = ACTIVE_CORPSES.remove(playerUuid);
            if (registered != null) {
                World registeredWorld = server.worldServerForDimension(registered.dimension);
                if (registeredWorld != null) {
                    Entity entity = registeredWorld.getEntityByID(registered.entityId);
                    if (entity instanceof EntityCorpse) {
                        ((EntityCorpse) entity).expireAndDropInventory();
                    }
                }
            }
        }

        for (World world : server.worldServers) {
            if (world == null || world.isRemote) {
                continue;
            }
            for (Object object : world.loadedEntityList) {
                if (!(object instanceof EntityCorpse)) {
                    continue;
                }
                EntityCorpse corpse = (EntityCorpse) object;
                if (corpseMatches(corpse, playerUuid, playerName)) {
                    corpse.expireAndDropInventory();
                }
            }
        }
    }

    public static void captureDeathDrops(PlayerDropsEvent event) {
        if (event == null || event.entityPlayer == null || event.entityPlayer.worldObj.isRemote || !FlansMod.playerCorpsesEnabled) {
            return;
        }

        // Only the body spawned for this death can replace vanilla drops. An older body
        // loaded from disk may belong to the same player but cannot hold these items.
        EntityPlayer player = event.entityPlayer;
        CorpseRef ref = ACTIVE_CORPSES.get(player.getUniqueID());
        if (ref == null || !ref.awaitingDrops) return;
        ref.awaitingDrops = false;
        EntityCorpse corpse = ref.resolve(player.worldObj, player.getUniqueID());
        if (corpse == null || corpse.getOwner() != player) return;
        ref.saveWithPlayer = true;
        // Keep the event uncancelled for Crucible.
        event.drops.clear();
    }

    // Logout and autosave can persist an empty player inventory well before the next
    // world save. Queue the death chunk once through the world's existing writer.
    public static void savePendingCorpse(EntityPlayer player) {
        UUID uuid = player.getUniqueID();
        CorpseRef ref = ACTIVE_CORPSES.get(uuid);
        if (ref == null || !ref.saveWithPlayer) return;

        World world = player.worldObj;
        if (world == null || world.provider.dimensionId != ref.dimension) world = DimensionManager.getWorld(ref.dimension);
        EntityCorpse corpse = ref.resolve(world, uuid);
        if (corpse == null || !corpse.addedToChunk || !(world.getChunkProvider() instanceof ChunkProviderServer)) return;
        ChunkProviderServer provider = (ChunkProviderServer) world.getChunkProvider();
        if (!provider.canSave() || provider.currentChunkLoader == null
                || !provider.chunkExists(corpse.chunkCoordX, corpse.chunkCoordZ)) return;

        ref.saveWithPlayer = false;
        Chunk chunk = world.getChunkFromChunkCoords(corpse.chunkCoordX, corpse.chunkCoordZ);
        if (!chunk.isModified) return;
        try {
            // Leave the dirty flag intact for the normal world save.
            provider.currentChunkLoader.saveChunk(world, chunk);
        } catch (Exception e) {
            ref.saveWithPlayer = true;
            FlansMod.logger.warn("Failed to queue corpse chunk save for " + uuid, e);
        }
    }

    private static boolean corpseMatches(EntityCorpse corpse, UUID playerUuid, String playerName) {
        if (corpse == null) {
            return false;
        }
        if (playerUuid != null && playerUuid.equals(corpse.getPlayerUuid())) {
            return true;
        }
        return playerName != null && corpse.getPlayerName() != null && playerName.equalsIgnoreCase(corpse.getPlayerName());
    }

    private static final class CorpseRef {
        private final int dimension;
        private final int entityId;
        private boolean awaitingDrops;
        private boolean saveWithPlayer;

        private CorpseRef(EntityCorpse corpse, boolean awaitingDrops) {
            this.dimension = corpse.dimension;
            this.entityId = corpse.getEntityId();
            this.awaitingDrops = awaitingDrops;
        }

        private EntityCorpse resolve(World world, UUID playerUuid) {
            if (world == null || world.isRemote || world.provider.dimensionId != dimension) return null;
            Entity entity = world.getEntityByID(entityId);
            if (!(entity instanceof EntityCorpse) || entity.isDead) return null;
            EntityCorpse corpse = (EntityCorpse) entity;
            return playerUuid.equals(corpse.getPlayerUuid()) ? corpse : null;
        }
    }
}
