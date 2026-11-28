package com.flansmod.common.network;

import com.flansmod.client.TickHandlerClient;
import com.flansmod.common.FlansMod;
import com.flansmod.common.NtmDoorCompatibility;
import com.flansmod.common.guns.item.ItemGun;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import java.io.IOException;
import java.lang.reflect.Method;

public class PacketZZZDoorUse extends PacketBase {
    private static final ThreadLocal<PacketZZZDoorUse> ACTIVE = new ThreadLocal<>();
    private static final Method EFR_SERVER_EXTENDED = findEfrServerProfile();

    private int click, dimension, slot, x, y, z, face, hitX, hitY, hitZ;
    private boolean response, denied;
    private EntityPlayerMP sender;
    private PlayerInteractEvent interaction;

    public PacketZZZDoorUse() {}

    public PacketZZZDoorUse(int click, EntityPlayer player, MovingObjectPosition hit) {
        this.click = click;
        dimension = player.dimension;
        slot = player.inventory.currentItem;
        x = hit.blockX;
        y = hit.blockY;
        z = hit.blockZ;
        face = hit.sideHit;
        hitX = (int) ((hit.hitVec.xCoord - x) * 16);
        hitY = (int) ((hit.hitVec.yCoord - y) * 16);
        hitZ = (int) ((hit.hitVec.zCoord - z) * 16);
    }

    @Override
    public void encodeInto(ChannelHandlerContext ctx, ByteBuf data) {
        data.writeInt(click).writeBoolean(response);
        if (response) {
            data.writeBoolean(denied);
        } else {
            data.writeInt(dimension).writeByte(slot);
            data.writeInt(x).writeInt(y).writeInt(z).writeByte(face);
            data.writeByte(hitX).writeByte(hitY).writeByte(hitZ);
        }
    }

    @Override
    public void decodeInto(ChannelHandlerContext ctx, ByteBuf data) {
        click = data.readInt();
        response = data.readBoolean();
        if (response) {
            denied = data.readBoolean();
        } else {
            dimension = data.readInt();
            slot = data.readUnsignedByte();
            x = data.readInt();
            y = data.readInt();
            z = data.readInt();
            face = data.readUnsignedByte();
            hitX = data.readUnsignedByte();
            hitY = data.readUnsignedByte();
            hitZ = data.readUnsignedByte();
        }
    }

    @Override
    public void handleServerSide(EntityPlayerMP player) {
        if (response || player.isDead || player.dimension != dimension || player.inventory.currentItem != slot
                || !ItemGun.canAim(player.getHeldItem()) || face > 5 || y < 0
                || y >= player.worldObj.getHeight()) return;
        double reach = player.theItemInWorldManager.getBlockReachDistance() + 1;
        if (player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) >= reach * reach
                || !player.worldObj.blockExists(x, y, z)
                || !NtmDoorCompatibility.isDoor(player.worldObj.getBlock(x, y, z))) return;

        // The populated C08 constructor is client-only. Match the server decoder's
        // Y width and use the server-held stack to construct the native interaction.
        C08PacketPlayerBlockPlacement placement = new C08PacketPlayerBlockPlacement();
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            boolean extended = EFR_SERVER_EXTENDED != null && (Boolean) EFR_SERVER_EXTENDED.invoke(null);
            if (y > (extended ? 65535 : 255)) return;
            buffer.writeInt(x);
            if (extended) buffer.writeShort(y);
            else buffer.writeByte(y);
            buffer.writeInt(z).writeByte(face);
            buffer.writeItemStackToBuffer(player.getHeldItem());
            buffer.writeByte(hitX).writeByte(hitY).writeByte(hitZ);
            placement.readPacketData(buffer);
            if (buffer.isReadable() || placement.func_149576_c() != x || placement.func_149571_d() != y
                    || placement.func_149570_e() != z || placement.func_149568_f() != face) {
                FlansMod.log("NTM door interaction packet decoded to the wrong target");
                return;
            }
        } catch (IOException | ReflectiveOperationException | IndexOutOfBoundsException | LinkageError error) {
            FlansMod.log("Could not prepare NTM door interaction: " + error);
            return;
        } finally {
            buffer.release();
        }

        // Use the same entry point as a vanilla click, including Crucible's Bukkit bridge.
        sender = player;
        ACTIVE.set(this);
        try {
            player.playerNetServerHandler.processPlayerBlockPlacement(placement);
        } finally {
            ACTIVE.remove();
            sender = null;
        }
        response = true;
        denied = interaction != null && (interaction.isCanceled() || interaction.useBlock == Event.Result.DENY);
        interaction = null;
        FlansMod.getPacketHandler().sendTo(this, player);
    }

    private static Method findEfrServerProfile() {
        try {
            Class<?> profile = Class.forName("ganymedes01.etfuturum.network.profile.ProfilePacketFormat",
                    false, PacketZZZDoorUse.class.getClassLoader());
            return profile.getMethod("serverExtended");
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError unavailable) {
            return null;
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void handleClientSide(EntityPlayer player) {
        if (response) TickHandlerClient.onDoorUseResult(click, denied);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void observeInteraction(PlayerInteractEvent event) {
        PacketZZZDoorUse use = ACTIVE.get();
        if (use != null && use.interaction == null && event.entityPlayer == use.sender
                && event.action == PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK
                && event.x == use.x && event.y == use.y && event.z == use.z && event.face == use.face) {
            // Read the captured event after dispatch finishes, including listeners at LOWEST.
            use.interaction = event;
        }
    }
}
