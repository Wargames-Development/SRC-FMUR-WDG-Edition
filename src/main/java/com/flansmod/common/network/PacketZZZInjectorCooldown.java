package com.flansmod.common.network;

import com.flansmod.client.ClientProxy;
import com.flansmod.common.PlayerHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

/** Sent to the player after the server completes a stim use. */
public final class PacketZZZInjectorCooldown extends PacketBase {
    @Override
    public void encodeInto(ChannelHandlerContext ctx, ByteBuf data) {
    }

    @Override
    public void decodeInto(ChannelHandlerContext ctx, ByteBuf data) {
    }

    @Override
    public void handleServerSide(EntityPlayerMP player) {
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void handleClientSide(EntityPlayer player) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(() -> {
            if (player != null && player == mc.thePlayer) {
                PlayerHandler.getPlayerData(player).startInjectorCooldown();
                if (ClientProxy.grenadeRenderer != null) ClientProxy.grenadeRenderer.startInjectorDrop(mc);
            }
        });
    }
}
