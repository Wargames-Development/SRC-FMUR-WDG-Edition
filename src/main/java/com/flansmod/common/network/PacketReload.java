package com.flansmod.common.network;

import com.flansmod.client.FlansModClient;
import com.flansmod.client.model.GunAnimations;
import com.flansmod.client.model.ModelGun;
import com.flansmod.common.FlansMod;
import com.flansmod.common.PlayerData;
import com.flansmod.common.PlayerHandler;
import com.flansmod.common.guns.item.ItemGun;
import com.flansmod.common.guns.item.ItemShootable;
import com.flansmod.common.guns.EnumFireMode;
import com.flansmod.common.guns.type.AttachmentType;
import com.flansmod.common.guns.type.GunType;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

//When the client receives one, it "reloads". Basically to stop client side recoil effects when the gun should be in a reload animation
//When the server receives one, it is interpreted as a forced reload
public class PacketReload extends PacketBase {

    public static final float ANIMATION_SYNC_RANGE = 160F;
    public static final int INTERRUPTED_RACK_TICKS = 8;
    // These server responses reuse the existing cancellation fields and wire layout.
    public static final int INTERRUPTED_RACK_SHOT = -1;

    /**
     * 是否为左手换弹
     */
    public boolean left;
    /**
     * 换弹数量
     */
    public Integer amount = 0;
    /**
     * 换弹所需时间
     */
    public Integer reloadTime = 0;
    /**
     * 是否为单发换弹
     */
    public Boolean singlesReload = false;
    /**
     * 是否自动合并弹匣
     */
    public boolean combineAmmo;
    /**
     * 弹匣是否自动放于最高物品栏
     */
    public boolean ammoToUpperInventory;

    public boolean tacticalReload;

    /** Server-selected weapon identity for reliable client animation setup. */
    private int gunSlot = -1;
    private String gunTypeShortName = "";
    /** Entity performing the reload. Client intent packets leave this unset. */
    private int playerId = -1;

    public PacketReload() {
    }

    /**
     * 构造函数 , 包括是否为左手换弹 , 是否合并弹匣 , 是否置于最高处 , 用于R键换弹逻辑
     *
     * @param l
     * @param combineAmmo
     * @param ammoToUpperInventory
     */
    public PacketReload(boolean l, boolean combineAmmo, boolean ammoToUpperInventory) {
        left = l;
        this.combineAmmo = combineAmmo;
        this.ammoToUpperInventory = ammoToUpperInventory;

    }

    /**
     * 换弹构造函数
     *
     * @param l
     * @param count
     * @param reloadTime
     * @param single
     * @param combineAmmo
     * @param ammoToUpperInventory
     */
    public PacketReload(boolean l, int count, int reloadTime, boolean single, boolean combineAmmo, boolean ammoToUpperInventory) {

        this.left = l;
        /*
        换弹数量
         */
        this.amount = count;
        /*
        装弹操作的时间或持续时间
         */
        this.reloadTime = reloadTime;
        /*
        单发装弹操作
         */
        this.singlesReload = single;
        /*
        是否自动合并弹匣
         */
        this.combineAmmo = combineAmmo;
        /*
        是否自动把弹匣放到最高层
         */
        this.ammoToUpperInventory = ammoToUpperInventory;
    }

    public PacketReload(boolean l, int count, int reloadTime, boolean single, boolean combineAmmo,
            boolean ammoToUpperInventory, int gunSlot, String gunTypeShortName, boolean tacticalReload) {
        this(l, count, reloadTime, single, combineAmmo, ammoToUpperInventory, gunSlot, gunTypeShortName,
                tacticalReload, -1);
    }

    public PacketReload(boolean l, int count, int reloadTime, boolean single, boolean combineAmmo,
            boolean ammoToUpperInventory, int gunSlot, String gunTypeShortName, boolean tacticalReload,
            int playerId) {
        this(l, count, reloadTime, single, combineAmmo, ammoToUpperInventory);
        this.gunSlot = gunSlot;
        this.gunTypeShortName = gunTypeShortName == null ? "" : gunTypeShortName;
        this.tacticalReload = tacticalReload;
        this.playerId = playerId;
    }

    @Override
    public void encodeInto(ChannelHandlerContext ctx, ByteBuf data) {
        data.writeBoolean(left);
        data.writeInt(amount);
        data.writeInt(reloadTime);
        data.writeBoolean(singlesReload);
        data.writeBoolean(combineAmmo);
        data.writeBoolean(ammoToUpperInventory);
        data.writeInt(gunSlot);
        writeUTF(data, gunTypeShortName);
        data.writeBoolean(tacticalReload);
        data.writeInt(playerId);
    }

    @Override
    public void decodeInto(ChannelHandlerContext ctx, ByteBuf data) {
        left = data.readBoolean();
        amount = data.readInt();
        reloadTime = data.readInt();
        singlesReload = data.readBoolean();
        combineAmmo = data.readBoolean();
        ammoToUpperInventory = data.readBoolean();
        // These fields were appended so older reload-intent packets remain valid.
        if (data.readableBytes() >= 6) {
            gunSlot = data.readInt();
            gunTypeShortName = readUTF(data);
            tacticalReload = data.readBoolean();
            if (data.readableBytes() >= 4)
                playerId = data.readInt();
        }
    }

    //服务端处理逻辑
    @Override
    public void handleServerSide(EntityPlayerMP playerEntity) {
        if (reloadTime == 0 && amount == 0)
            PlayerHandler.getPlayerData(playerEntity).requestReload(this);
    }

    public void applyReloadIntent(EntityPlayerMP playerEntity, PlayerData data) {
        if (!playerEntity.isEntityAlive())
            return;
        int slot = playerEntity.inventory.currentItem;
        ItemStack gunStack = playerEntity.getCurrentEquippedItem(); // 获取玩家目前手持物品的物品堆

        if (left) {
            if (data.offHandGunSlot <= 0 || data.offHandGunSlot > 9 || gunStack == null
                    || !(gunStack.getItem() instanceof ItemGun) || !((ItemGun) gunStack.getItem()).type.getOneHanded())
                return;
            slot = data.offHandGunSlot - 1;
            if (slot == playerEntity.inventory.currentItem)
                return;
            gunStack = playerEntity.inventory.getStackInSlot(slot);
        }

        if ((gunSlot == -1 || gunSlot == slot) && gunStack != null && gunStack.getItem() instanceof ItemGun) {
            GunType type = ((ItemGun) gunStack.getItem()).type; // 获取枪械类型
            if ((!gunTypeShortName.isEmpty() && !gunTypeShortName.equals(type.shortName))
                    || data.isReloading(gunStack) || data.hasReloadInHand(left))
                return;
            if (type.useHeatSystem) {
                ItemGun.tryEarlyCooldown(gunStack, type, playerEntity);
                return;
            }
            boolean empty = true;
            for (int i = 0; i < type.getNumAmmoItemsInGun(gunStack); i++) { // 遍历枪械的所有弹药槽
                ItemStack bulletStack = ((ItemGun) gunStack.getItem()).getBulletItemStack(gunStack, i); // 获取该弹药槽
                if (bulletStack != null && bulletStack.getItem() != null && bulletStack.getItemDamage() < bulletStack.getMaxDamage()) {
                    // 若某个bulletstack不为空 , 且 其item不为空 , 且其耐久不为负耐久 , 则该枪内有子弹
                    empty = false;
                    break;
                }
            }

            int maxAmmo = type.getNumAmmoItemsInGun(gunStack); // 最大弹药槽数量
            boolean singlesReload = maxAmmo > 1; // 如果弹药槽数量大于1 , 则启用单发装弹
            int reloadCount; // 定义装弹数量

            if (singlesReload) { // 若为单发装弹
                reloadCount = 0; // 初始化装弹数量为 0
                for (int i = 0; i < type.getNumAmmoItemsInGun(gunStack); i++) { // 遍历
                    ItemStack oldBulletStack = ((ItemGun) gunStack.getItem()).getBulletItemStack(gunStack, i); // 遍历到的gun中原有的弹药槽
                    if (oldBulletStack == null
                            || oldBulletStack.getItemDamage() >= oldBulletStack.getMaxDamage()) {
                        reloadCount += 1;
                    }
                }
            } else {
                reloadCount = 1;
                // 如果不为单发换弹 , 则只需要一次换弹 , 直接赋值为1
            }

            ItemGun gunItem = (ItemGun) gunStack.getItem();
            if (gunItem.canReload(gunStack, type, playerEntity.inventory, true)) {
                // 若成功装弹
                float reloadTime;
                if(empty){
                    reloadTime = singlesReload ? (type.getEmptyReloadTime(gunStack) / maxAmmo) * reloadCount : type.getEmptyReloadTime(gunStack);
                } else {
                    reloadTime = type.getTacticalReloadTime(gunStack) / maxAmmo * reloadCount;
                }

                int reloadTicks = Math.max(1, (int) Math.ceil(reloadTime));
                if (!data.tryStartReload(gunStack, reloadTicks, reloadCount, left, true, combineAmmo, ammoToUpperInventory))
                    return;
                //Set the reload delay
                if (left)
                    data.reloadingLeft = true;
                else data.reloadingRight = true;
                //Send reload packet to induce reload effects client side

                PacketReload animationPacket = new PacketReload(left, reloadCount, reloadTicks,
                        singlesReload, combineAmmo, ammoToUpperInventory, slot, type.shortName, !empty,
                        playerEntity.getEntityId());
                FlansMod.getPacketHandler().sendToAllAround(animationPacket, playerEntity.posX, playerEntity.posY,
                        playerEntity.posZ, ANIMATION_SYNC_RANGE, playerEntity.dimension);

                //Play reload sound, empty variant if not null
                String soundToPlay = null;
                AttachmentType grip = type.getGrip(gunStack);

                if (type.getSecondaryFire(gunStack) && grip != null && grip.secondaryReloadSound != null)
                    soundToPlay = grip.secondaryReloadSound;
                else if (empty && type.reloadSoundOnEmpty != null)
                    soundToPlay = type.reloadSoundOnEmpty;
                else if (type.reloadSound != null)
                    soundToPlay = type.reloadSound;

                if (soundToPlay != null && reloadTicks > 0)
                    FlansMod.getPacketHandler().sendToAllExcept(
                            new PacketPlaySound(playerEntity.posX, playerEntity.posY, playerEntity.posZ, soundToPlay),
                            playerEntity.posX, playerEntity.posY, playerEntity.posZ, type.reloadSoundRange, playerEntity, playerEntity.dimension);
            }
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void handleClientSide(EntityPlayer clientPlayer) {
        Minecraft.getMinecraft().func_152344_a(() -> {
            if (clientPlayer != null && clientPlayer == Minecraft.getMinecraft().thePlayer)
                applyClientReload(clientPlayer);
        });
    }

    @SideOnly(Side.CLIENT)
    private void applyClientReload(EntityPlayer clientPlayer) {
        EntityPlayer animationPlayer = clientPlayer;
        if (playerId >= 0 && playerId != clientPlayer.getEntityId()) {
            Entity entity = clientPlayer.worldObj.getEntityByID(playerId);
            if (!(entity instanceof EntityPlayer))
                return;
            animationPlayer = (EntityPlayer) entity;
        }

        if (reloadTime == 0 && amount != INTERRUPTED_RACK_SHOT) {
            GunAnimations animations = left ? FlansModClient.gunAnimationsLeft.get(animationPlayer)
                    : FlansModClient.gunAnimationsRight.get(animationPlayer);
            if (animations != null)
                animations.cancelReload();
            return;
        }

        boolean localPlayer = animationPlayer == clientPlayer;
        PlayerData data = PlayerHandler.getPlayerData(animationPlayer, Side.CLIENT);
        if (data == null) return;

        if (reloadTime == 0) {
            if (localPlayer)
                FlansModClient.getGunAnimations(clientPlayer, left).confirmReloadRackShot(() -> {
                    int equippedSlot = left ? data.offHandGunSlot - 1 : clientPlayer.inventory.currentItem;
                    if (!clientPlayer.isEntityAlive() || clientPlayer != Minecraft.getMinecraft().thePlayer
                            || equippedSlot < 0 || equippedSlot != gunSlot)
                        return;
                    ItemStack held = clientPlayer.inventory.getStackInSlot(equippedSlot);
                    if (held != null && held.getItem() instanceof ItemGun) {
                        ItemGun gun = (ItemGun) held.getItem();
                        if (!gunTypeShortName.equals(gun.type.shortName))
                            return;
                        gun.playShotAnimation(clientPlayer, held, gun.type, left);
                        if (gun.type.getFireMode(held) == EnumFireMode.BURST) {
                            int remaining = Math.max(0, gun.type.getNumBurstRounds(held) - 1);
                            if (left)
                                data.burstRoundsRemainingLeft = remaining;
                            else
                                data.burstRoundsRemainingRight = remaining;
                        }
                    }
                });
            return;
        }

        int animationSlot = gunSlot;
        ItemStack stack;
        if (localPlayer) {
            if (animationSlot < 0)
                animationSlot = left ? data.offHandGunSlot - 1 : animationPlayer.inventory.currentItem;
            stack = animationSlot >= 0 && animationSlot < animationPlayer.inventory.getSizeInventory()
                    ? animationPlayer.inventory.getStackInSlot(animationSlot) : null;
        } else if (left) {
            animationSlot = -1;
            stack = data.offHandGunStack;
        } else {
            animationSlot = animationPlayer.inventory.currentItem;
            stack = animationPlayer.getCurrentEquippedItem();
        }

        if (localPlayer && left) {
            data.burstRoundsRemainingLeft = 0;
        } else if (localPlayer) {
            data.burstRoundsRemainingRight = 0;
        }

        GunType type = gunTypeShortName.isEmpty() ? null : GunType.getGun(gunTypeShortName);
        if (type == null && stack != null && stack.getItem() instanceof ItemGun)
            type = ((ItemGun) stack.getItem()).type;

        if (type != null && type.item instanceof ItemGun) {
            if (stack == null || stack.getItem() != type.item)
                stack = new ItemStack(type.item);
            GunAnimations animations = FlansModClient.getGunAnimations(animationPlayer, left);
            if (reloadTime == -INTERRUPTED_RACK_TICKS) {
                ModelGun model = type.model;
                boolean pump = model != null && model.pumpHandleDistance != 0F;
                boolean charge = !pump && model != null && model.chargeHandleDistance != 0F;
                animations.startReloadRack(stack, animationSlot, INTERRUPTED_RACK_TICKS, pump, charge, localPlayer);
                return;
            }

            boolean empty = !tacticalReload;
            if (gunTypeShortName.isEmpty()) {
                empty = true;
                for (int i = 0; i < type.getNumAmmoItemsInGun(stack); i++) {
                    ItemStack bulletStack = ((ItemGun) stack.getItem()).getBulletItemStack(stack, i);
                    if (bulletStack != null && bulletStack.getItem() != null
                            && bulletStack.getItemDamage() < bulletStack.getMaxDamage()) {
                        empty = false;
                        break;
                    }
                }
            }

            int animationReloadTime = Math.max(0, reloadTime);

            //Apply animations
            int pumpDelay = type.model == null ? 0 : type.model.pumpDelayAfterReload;
            int pumpTime = type.model == null ? 1 : type.model.pumpTime;
            int chargeDelay = type.model == null ? 0 : type.model.chargeDelayAfterReload;
            int chargeTime = type.model == null ? 1 : type.model.chargeTime;
            String soundToPlay = null;
            AttachmentType grip = type.getGrip(stack);
            if (type.getSecondaryFire(stack) && grip != null && grip.secondaryReloadSound != null)
                soundToPlay = grip.secondaryReloadSound;
            else if (empty && type.reloadSoundOnEmpty != null)
                soundToPlay = type.reloadSoundOnEmpty;
            else if (type.reloadSound != null)
                soundToPlay = type.reloadSound;
            animations.doReload(stack, animationSlot, animationReloadTime, pumpDelay, pumpTime, chargeDelay, chargeTime,
                    amount, singlesReload, !empty, localPlayer ? soundToPlay : null, localPlayer);

            //Iterate over all inventory slots and find the magazine / bullet item with the most bullets
            int bestSlot = -1;
            int bulletsInBestSlot = 0;
            for (int j = 0; localPlayer && j < clientPlayer.inventory.getSizeInventory(); j++) {
                ItemStack item = clientPlayer.inventory.getStackInSlot(j);
                if (item != null && item.getItem() instanceof ItemShootable && type.isAmmo(((ItemShootable) (item.getItem())).type, stack)) {
                    int bulletsInThisSlot = item.getMaxDamage() - item.getItemDamage();
                    if (bulletsInThisSlot > bulletsInBestSlot) {
                        bestSlot = j;
                        bulletsInBestSlot = bulletsInThisSlot;
                    }
                }
            }

        }
    }
}
