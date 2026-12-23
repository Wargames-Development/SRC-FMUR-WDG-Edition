package com.flansmod.common.mob;

import com.flansmod.common.FlansMod;
import com.flansmod.common.medical.CorpseMedicalService;
import com.flansmod.common.teams.PlayerEquipmentInventory;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.inventory.IInventory;
import net.minecraft.util.DamageSource;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class EntityCorpse extends Entity implements IEntityAdditionalSpawnData, IInventory {

    private EntityPlayer owner;
    private String playerName;
    private String playerDisplayName;
    private UUID playerUuid;
    private String scoreboardTeamName;

    private float headRotationX;
    private float headRotationY;
    private float leftArmRotationX, leftArmRotationY, leftArmRotationZ;
    private float rightArmRotationX, rightArmRotationY, rightArmRotationZ;
    private float bodyRotationX, bodyRotationY;
    private float leftLegRotationX, leftLegRotationY, leftLegRotationZ;
    private float rightLegRotationX, rightLegRotationY, rightLegRotationZ;
    private boolean isDown;
    private final ItemStack[] storedInventory = new ItemStack[54];
    private boolean inventoryReleased;
    public static final float MAX_HEALTH = 20F;
    private float lastDamage;
    public int hurtTime;
    private long expiresAtWorldTick;

    public EntityCorpse(World world) {
        super(world);
        renderDistanceWeight = 100D;
        ignoreFrustumCheck = true;
        setSize(0.6F, 0.3F);
        // Total world time advances while the chunk is unloaded and pauses while the server is down.
        if (world != null && !world.isRemote) {
            expiresAtWorldTick = world.getTotalWorldTime() + Math.max(1, FlansMod.corpseLifetimeSeconds) * 20L;
        }
    }

    public EntityCorpse(World world, EntityPlayer player) {
        this(world);
        this.owner = player;
        this.playerName = player.getCommandSenderName();
        this.playerDisplayName = player.getDisplayName();
        this.playerUuid = player.getUniqueID();
        this.scoreboardTeamName = player.getTeam() != null ? player.getTeam().getRegisteredName() : "";

        this.headRotationX = (float) (Math.random() * 30 - 15);
        this.headRotationY = (float) (Math.random() * 360 - 180);
        this.leftArmRotationX = (float) (Math.random() * 60 - 30);
        this.leftArmRotationY = (float) (Math.random() * 60 - 30);
        this.leftArmRotationZ = (float) (Math.random() * 180 - 90);
        this.rightArmRotationX = (float) (Math.random() * 60 - 30);
        this.rightArmRotationY = (float) (Math.random() * 60 - 30);
        this.rightArmRotationZ = (float) (Math.random() * 180 - 90);
        this.bodyRotationX = (float) (Math.random() * 10 - 5);
        this.bodyRotationY = player.rotationYaw + (float) (Math.random() * 20 - 10);
        this.leftLegRotationX = (float) (Math.random() * 90 - 45);
        this.leftLegRotationY = (float) (Math.random() * 90 - 45);
        this.leftLegRotationZ = (float) (Math.random() * 90 - 45);
        this.rightLegRotationX = (float) (Math.random() * 90 - 45);
        this.rightLegRotationY = (float) (Math.random() * 90 - 45);
        this.rightLegRotationZ = (float) (Math.random() * 90 - 45);
        this.isDown = ThreadLocalRandom.current().nextBoolean();
    }

    @Override
    protected void entityInit() {
        dataWatcher.addObject(2, (byte) 0);
        for (int slot = 0; slot < 4; slot++) dataWatcher.addObjectByDataType(10 + slot, 5);
        dataWatcher.addObject(14, Float.valueOf(MAX_HEALTH));
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (hurtTime > 0) hurtTime--;
        if (!worldObj.isRemote && hurtResistantTime > 0) hurtResistantTime--;

        if (!worldObj.isRemote) {
            for (int slot = 0; slot < 4; slot++) {
                ItemStack armour = getStackInSlot(36 + slot);
                if (!ItemStack.areItemStacksEqual(armour, dataWatcher.getWatchableObjectItemStack(10 + slot)))
                    dataWatcher.updateObject(10 + slot, ItemStack.copyItemStack(armour));
            }
        }

        if (!worldObj.isRemote && (getHealth() <= 0F || worldObj.getTotalWorldTime() >= expiresAtWorldTick)) {
            expireAndDropInventory();
            return;
        }

        // Corpses can fall, but damage/explosion impulses must not launch them.
        motionY = Math.min(0D, motionY) - 9.81D / 400D;
        motionX = motionZ = 0D;
        moveEntity(motionX, motionY, motionZ);
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound nbt) {
        playerName = nbt.getString("PlayerName");
        playerDisplayName = nbt.getString("PlayerDisplayName");
        String uuidString = nbt.getString("PlayerUUID");
        if (uuidString != null && !uuidString.isEmpty()) {
            try {
                playerUuid = UUID.fromString(uuidString);
            } catch (IllegalArgumentException ignored) {
                playerUuid = null;
            }
        }
        scoreboardTeamName = nbt.getString("ScoreboardTeam");

        for (int slot = 0; slot < storedInventory.length; slot++) storedInventory[slot] = null;
        NBTTagList inventoryTags = nbt.getTagList("StoredInventory", 10);
        for (int index = 0; index < inventoryTags.tagCount(); index++) {
            NBTTagCompound itemTag = inventoryTags.getCompoundTagAt(index);
            ItemStack stack = ItemStack.loadItemStackFromNBT(itemTag);
            int slot = itemTag.getInteger("CorpseSlot");
            if (stack != null && slot >= 0 && slot < storedInventory.length) storedInventory[slot] = stack;
        }
        inventoryReleased = nbt.getBoolean("InventoryReleased");
        float health = nbt.hasKey("Health") ? nbt.getFloat("Health")
                : MAX_HEALTH * (1F - Math.min(3, Math.max(0, nbt.getInteger("ShotCount"))) / 3F);
        dataWatcher.updateObject(14, Float.isFinite(health) ? Math.max(0F, Math.min(MAX_HEALTH, health)) : MAX_HEALTH);
        if (nbt.hasKey("ExpiresAtWorldTick", 4)) {
            expiresAtWorldTick = nbt.getLong("ExpiresAtWorldTick");
            // A crash can leave level.dat older than the saved death chunk.
            long savedAt = nbt.getLong("CorpseSavedAtWorldTick");
            long now = worldObj.getTotalWorldTime();
            if (now < savedAt) expiresAtWorldTick -= savedAt - now;
        } else if (nbt.hasKey("ExpiresAtMillis", 4)) {
            // Legacy saves only recorded a wall-clock deadline. Never refresh an expired body.
            long remainingMillis = Math.max(0L, nbt.getLong("ExpiresAtMillis") - System.currentTimeMillis());
            expiresAtWorldTick = worldObj.getTotalWorldTime() + (remainingMillis + 49L) / 50L;
        }

        headRotationX = nbt.getFloat("HeadRotationX");
        headRotationY = nbt.getFloat("HeadRotationY");
        leftArmRotationX = nbt.getFloat("LeftArmRotationX");
        leftArmRotationY = nbt.getFloat("LeftArmRotationY");
        leftArmRotationZ = nbt.getFloat("LeftArmRotationZ");
        rightArmRotationX = nbt.getFloat("RightArmRotationX");
        rightArmRotationY = nbt.getFloat("RightArmRotationY");
        rightArmRotationZ = nbt.getFloat("RightArmRotationZ");
        bodyRotationX = nbt.getFloat("BodyRotationX");
        bodyRotationY = nbt.getFloat("BodyRotationY");
        leftLegRotationX = nbt.getFloat("LeftLegRotationX");
        leftLegRotationY = nbt.getFloat("LeftLegRotationY");
        leftLegRotationZ = nbt.getFloat("LeftLegRotationZ");
        rightLegRotationX = nbt.getFloat("RightLegRotationX");
        rightLegRotationY = nbt.getFloat("RightLegRotationY");
        rightLegRotationZ = nbt.getFloat("RightLegRotationZ");
        isDown = nbt.getBoolean("IsDown");
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound nbt) {
        nbt.setString("PlayerName", safe(playerName));
        nbt.setString("PlayerDisplayName", safe(playerDisplayName));
        nbt.setString("PlayerUUID", playerUuid != null ? playerUuid.toString() : "");
        nbt.setString("ScoreboardTeam", safe(scoreboardTeamName));

        NBTTagList inventoryTags = new NBTTagList();
        for (int slot = 0; slot < storedInventory.length; slot++) {
            ItemStack stack = storedInventory[slot];
            if (stack == null) continue;
            NBTTagCompound itemTag = new NBTTagCompound();
            stack.writeToNBT(itemTag);
            itemTag.setInteger("CorpseSlot", slot);
            inventoryTags.appendTag(itemTag);
        }
        nbt.setTag("StoredInventory", inventoryTags);
        nbt.setBoolean("InventoryReleased", inventoryReleased);
        nbt.setFloat("Health", getHealth());
        long now = worldObj.getTotalWorldTime();
        nbt.setLong("CorpseSavedAtWorldTick", now);
        nbt.setLong("ExpiresAtWorldTick", expiresAtWorldTick);
        // Keep the old key readable by earlier FMUR builds.
        long remainingTicks = Math.max(0L, expiresAtWorldTick - now);
        nbt.setLong("ExpiresAtMillis", System.currentTimeMillis() + remainingTicks * 50L);

        nbt.setFloat("HeadRotationX", headRotationX);
        nbt.setFloat("HeadRotationY", headRotationY);
        nbt.setFloat("LeftArmRotationX", leftArmRotationX);
        nbt.setFloat("LeftArmRotationY", leftArmRotationY);
        nbt.setFloat("LeftArmRotationZ", leftArmRotationZ);
        nbt.setFloat("RightArmRotationX", rightArmRotationX);
        nbt.setFloat("RightArmRotationY", rightArmRotationY);
        nbt.setFloat("RightArmRotationZ", rightArmRotationZ);
        nbt.setFloat("BodyRotationX", bodyRotationX);
        nbt.setFloat("BodyRotationY", bodyRotationY);
        nbt.setFloat("LeftLegRotationX", leftLegRotationX);
        nbt.setFloat("LeftLegRotationY", leftLegRotationY);
        nbt.setFloat("LeftLegRotationZ", leftLegRotationZ);
        nbt.setFloat("RightLegRotationX", rightLegRotationX);
        nbt.setFloat("RightLegRotationY", rightLegRotationY);
        nbt.setFloat("RightLegRotationZ", rightLegRotationZ);
        nbt.setBoolean("IsDown", isDown);
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean interactFirst(EntityPlayer player) {
        if (!worldObj.isRemote && !isDead && player.getDistanceSqToEntity(this) <= 64.0D) {
            player.displayGUIChest(this);
        }
        return true;
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (worldObj.isRemote || isDead || !Float.isFinite(amount) || amount <= 0F
                || source == null || isEntityInvulnerable()) return false;
        float damage = amount;
        boolean freshHit = hurtResistantTime <= 10;
        if (!freshHit) {
            if (amount <= lastDamage) return false;
            damage -= lastDamage;
        } else {
            hurtResistantTime = 20;
            hurtTime = 10;
            setBeenAttacked();
            worldObj.setEntityState(this, (byte) 2);
        }
        lastDamage = amount;
        dataWatcher.updateObject(14, Math.max(0F, getHealth() - damage));
        if (getHealth() <= 0F) expireAndDropInventory();
        else markDirty();
        return true;
    }

    public float getHealth() {
        return dataWatcher.getWatchableObjectFloat(14);
    }

    @Override
    public void addVelocity(double x, double y, double z) {
        // Keep external entity knockback from moving the corpse.
    }

    @Override
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public void handleHealthUpdate(byte state) {
        if (state == 2) hurtTime = 10;
        else super.handleHealthUpdate(state);
    }

    @Override
    public boolean isInvisible() {
        return false;
    }

    @Override
    public float getShadowSize() {
        return 0.5F;
    }

    @Override
    public void setDead() {
        super.setDead();
        if (worldObj != null && !worldObj.isRemote) {
            markDirty();
            CorpseMedicalService.unregisterCorpse(this);
        }
    }

    public void captureInventory(EntityPlayer player) {
        for (int slot = 0; slot < storedInventory.length; slot++) storedInventory[slot] = null;
        inventoryReleased = false;
        if (player == null || player.inventory == null) {
            return;
        }
        if (player.worldObj.getGameRules().getGameRuleBooleanValue("keepInventory")) {
            return;
        }

        for (int slot = 0; slot < player.inventory.getSizeInventory(); slot++) {
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (stack != null) {
                if (slot < storedInventory.length) storedInventory[slot] = stack.copy();
            }
        }
        PlayerEquipmentInventory equipment = PlayerEquipmentInventory.get(player);
        if (equipment != null) {
            for (int slot = 0; slot < equipment.getSizeInventory(); slot++) {
                ItemStack stack = equipment.getStackInSlot(slot);
                if (stack != null) {
                    int corpseSlot = player.inventory.getSizeInventory() + slot;
                    if (corpseSlot < storedInventory.length) storedInventory[corpseSlot] = stack.copy();
                }
            }
        }
    }

    public void expireAndDropInventory() {
        if (worldObj != null && !worldObj.isRemote && !inventoryReleased) {
            for (int slot = 0; slot < storedInventory.length; slot++) {
                ItemStack stack = storedInventory[slot];
                if (stack != null) {
                    entityDropItem(stack.copy(), 0.0F);
                }
            }
            for (int slot = 0; slot < storedInventory.length; slot++) storedInventory[slot] = null;
            inventoryReleased = true;
        }
        setDead();
    }

    @Override
    public void writeSpawnData(ByteBuf buffer) {
        ByteBufUtils.writeUTF8String(buffer, safe(playerName));
        ByteBufUtils.writeUTF8String(buffer, safe(playerDisplayName));
        ByteBufUtils.writeUTF8String(buffer, playerUuid != null ? playerUuid.toString() : "");
        ByteBufUtils.writeUTF8String(buffer, safe(scoreboardTeamName));

        buffer.writeFloat(headRotationX);
        buffer.writeFloat(headRotationY);
        buffer.writeFloat(leftArmRotationX);
        buffer.writeFloat(leftArmRotationY);
        buffer.writeFloat(leftArmRotationZ);
        buffer.writeFloat(rightArmRotationX);
        buffer.writeFloat(rightArmRotationY);
        buffer.writeFloat(rightArmRotationZ);
        buffer.writeFloat(bodyRotationX);
        buffer.writeFloat(bodyRotationY);
        buffer.writeFloat(leftLegRotationX);
        buffer.writeFloat(leftLegRotationY);
        buffer.writeFloat(leftLegRotationZ);
        buffer.writeFloat(rightLegRotationX);
        buffer.writeFloat(rightLegRotationY);
        buffer.writeFloat(rightLegRotationZ);
        buffer.writeBoolean(isDown);
    }

    @Override
    public void readSpawnData(ByteBuf additionalData) {
        playerName = ByteBufUtils.readUTF8String(additionalData);
        playerDisplayName = ByteBufUtils.readUTF8String(additionalData);
        String uuidString = ByteBufUtils.readUTF8String(additionalData);
        try {
            playerUuid = uuidString == null || uuidString.isEmpty() ? null : UUID.fromString(uuidString);
        } catch (IllegalArgumentException ignored) {
            playerUuid = null;
        }
        scoreboardTeamName = ByteBufUtils.readUTF8String(additionalData);

        headRotationX = additionalData.readFloat();
        headRotationY = additionalData.readFloat();
        leftArmRotationX = additionalData.readFloat();
        leftArmRotationY = additionalData.readFloat();
        leftArmRotationZ = additionalData.readFloat();
        rightArmRotationX = additionalData.readFloat();
        rightArmRotationY = additionalData.readFloat();
        rightArmRotationZ = additionalData.readFloat();
        bodyRotationX = additionalData.readFloat();
        bodyRotationY = additionalData.readFloat();
        leftLegRotationX = additionalData.readFloat();
        leftLegRotationY = additionalData.readFloat();
        leftLegRotationZ = additionalData.readFloat();
        rightLegRotationX = additionalData.readFloat();
        rightLegRotationY = additionalData.readFloat();
        rightLegRotationZ = additionalData.readFloat();
        isDown = additionalData.readBoolean();
    }

    public ItemStack getCorpseArmour(int slot) {
        if (slot < 0 || slot >= 4) return null;
        return worldObj.isRemote ? dataWatcher.getWatchableObjectItemStack(10 + slot) : getStackInSlot(36 + slot);
    }

    public EntityPlayer getOwner() {
        return owner;
    }

    public EntityPlayer getPlayer() {
        if (owner != null) {
            return owner;
        }
        if (worldObj != null && !worldObj.isRemote && playerName != null && MinecraftServer.getServer() != null) {
            EntityPlayerMP player = MinecraftServer.getServer().getConfigurationManager().func_152612_a(playerName);
            if (player != null) {
                owner = player;
            }
        }
        return owner;
    }

    public String getPlayerName() {
        return playerName;
    }

    public String getPlayerDisplayName() {
        return playerDisplayName != null && !playerDisplayName.isEmpty() ? playerDisplayName : playerName;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public String getScoreboardTeamName() {
        return scoreboardTeamName;
    }

    public float getHeadRotationX() {
        return headRotationX;
    }

    public float getHeadRotationY() {
        return headRotationY;
    }

    public float getLeftArmRotationX() {
        return leftArmRotationX;
    }

    public float getLeftArmRotationY() {
        return leftArmRotationY;
    }

    public float getLeftArmRotationZ() {
        return leftArmRotationZ;
    }

    public float getRightArmRotationX() {
        return rightArmRotationX;
    }

    public float getRightArmRotationY() {
        return rightArmRotationY;
    }

    public float getRightArmRotationZ() {
        return rightArmRotationZ;
    }

    public float getBodyRotationX() {
        return bodyRotationX;
    }

    public float getBodyRotationY() {
        return bodyRotationY;
    }

    public float getLeftLegRotationX() {
        return leftLegRotationX;
    }

    public float getLeftLegRotationY() {
        return leftLegRotationY;
    }

    public float getLeftLegRotationZ() {
        return leftLegRotationZ;
    }

    public float getRightLegRotationX() {
        return rightLegRotationX;
    }

    public float getRightLegRotationY() {
        return rightLegRotationY;
    }

    public float getRightLegRotationZ() {
        return rightLegRotationZ;
    }

    public boolean isDown() {
        return isDown;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    @Override public int getSizeInventory() { return storedInventory.length; }
    @Override public ItemStack getStackInSlot(int slot) { return slot >= 0 && slot < storedInventory.length ? storedInventory[slot] : null; }
    @Override public ItemStack decrStackSize(int slot, int amount) {
        ItemStack stack = getStackInSlot(slot);
        if (stack == null) return null;
        if (stack.stackSize <= amount) return getStackInSlotOnClosing(slot);
        ItemStack taken = stack.splitStack(amount);
        markDirty();
        return taken;
    }
    @Override public ItemStack getStackInSlotOnClosing(int slot) {
        ItemStack stack = getStackInSlot(slot);
        if (stack != null) setInventorySlotContents(slot, null);
        return stack;
    }
    @Override public void setInventorySlotContents(int slot, ItemStack stack) {
        if (slot < 0 || slot >= storedInventory.length) return;
        storedInventory[slot] = stack;
        markDirty();
    }
    @Override public String getInventoryName() { return getPlayerDisplayName() + "'s body"; }
    @Override public boolean hasCustomInventoryName() { return true; }
    @Override public int getInventoryStackLimit() { return 64; }
    @Override public void markDirty() {
        // Forge can skip even a full save if this chunk was already saved or loaded this tick.
        if (addedToChunk && !worldObj.isRemote && worldObj.getChunkProvider().chunkExists(chunkCoordX, chunkCoordZ)) {
            worldObj.getChunkFromChunkCoords(chunkCoordX, chunkCoordZ).setChunkModified();
        }
    }
    @Override public boolean isUseableByPlayer(EntityPlayer player) { return !isDead && player.getDistanceSqToEntity(this) <= 64.0D; }
    @Override public void openInventory() { }
    @Override public void closeInventory() { }
    @Override public boolean isItemValidForSlot(int slot, ItemStack stack) { return false; }
}
