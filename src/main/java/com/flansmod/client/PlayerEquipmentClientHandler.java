package com.flansmod.client;

import com.flansmod.common.FlansMod;
import com.flansmod.common.network.PacketZPlayerEquipmentSync;
import com.flansmod.common.teams.ItemNightVisionGoggles;
import com.flansmod.common.teams.ItemTeamArmour;
import com.flansmod.common.teams.PlayerEquipmentInventory;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.TextureMetadataSection;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.TextureStitchEvent;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/** Client presentation for the custom player equipment slots. */
@SideOnly(Side.CLIENT)
public final class PlayerEquipmentClientHandler {
    // Match the vanilla creative layout without replacing its screen class. NEI,
    // MouseTweaks and InventoryTweaks use exact-class checks for creative handling.
    private static final int EQUIPMENT_X = 117;
    private static final int NIGHT_VISION_Y = 6;
    private static final int FACE_Y = 33;
    private static final ResourceLocation SURVIVAL_INVENTORY_TEXTURE =
            new ResourceLocation("textures/gui/container/inventory.png");
    private IIcon nightVisionSlotIcon;
    private IIcon faceSlotIcon;
    private GuiContainerCreative creativeScreen;
    private ItemStack lastNightVision;
    private ItemStack lastFace;

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        Minecraft minecraft = Minecraft.getMinecraft();
        creativeScreen = event.gui != null && event.gui.getClass() == GuiContainerCreative.class
                ? (GuiContainerCreative)event.gui : null;
        if (creativeScreen != null) {
            ResourceLocation location = new ResourceLocation("textures/gui/container/creative_inventory/tab_"
                    + CreativeTabs.tabInventory.getBackgroundImageName());
            installInventoryTexture(minecraft.getTextureManager(), location, true);
        } else if (event.gui instanceof GuiInventory) {
            installInventoryTexture(minecraft.getTextureManager(), SURVIVAL_INVENTORY_TEXTURE, false);
        }
        updateSlotIcons(minecraft.thePlayer);
        rememberEquipment(minecraft.thePlayer);
    }

    @SubscribeEvent
    public void registerSlotIcons(TextureStitchEvent.Pre event) {
        if (event.map.getTextureType() == 1) {
            nightVisionSlotIcon = event.map.registerIcon("flansmod:slot_night_vision");
            faceSlotIcon = event.map.registerIcon("flansmod:slot_face");
            updateSlotIcons(Minecraft.getMinecraft().thePlayer);
        }
    }

    private void updateSlotIcons(EntityPlayer player) {
        if (player == null) {
            return;
        }
        for (Object object : player.inventoryContainer.inventorySlots) {
            Slot slot = (Slot)object;
            if (slot.inventory instanceof PlayerEquipmentInventory) {
                slot.setBackgroundIcon(slot.getSlotIndex() == PlayerEquipmentInventory.NIGHT_VISION_SLOT
                        ? nightVisionSlotIcon : faceSlotIcon);
            }
        }
    }

    @SubscribeEvent
    public void prepareCreativeEquipment(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (event.gui != creativeScreen || creativeScreen == null) {
            return;
        }
        int found = 0;
        for (Object object : creativeScreen.inventorySlots.inventorySlots) {
            Slot slot = (Slot)object;
            if (slot.inventory instanceof PlayerEquipmentInventory) {
                slot.xDisplayPosition = EQUIPMENT_X;
                slot.yDisplayPosition = found == 0 ? NIGHT_VISION_Y : FACE_Y;
                found++;
            }
        }
        syncCreativeEquipment(Minecraft.getMinecraft().thePlayer);
    }

    private static void installInventoryTexture(TextureManager textures, ResourceLocation location, boolean creative) {
        ITextureObject previous = textures.getTexture(location);
        if (previous == null || previous.getClass() == SimpleTexture.class) {
            if (textures.loadTexture(location, new EquipmentInventoryTexture(location, creative)) && previous != null) {
                ((SimpleTexture)previous).deleteGlTexture();
            }
        }
    }

    private static final class EquipmentInventoryTexture extends SimpleTexture {
        private final boolean creative;

        private EquipmentInventoryTexture(ResourceLocation location, boolean creative) {
            super(location);
            this.creative = creative;
        }

        @Override
        public void loadTexture(IResourceManager resources) throws IOException {
            IResource resource = resources.getResource(textureLocation);
            BufferedImage image;
            try (InputStream input = resource.getInputStream()) {
                image = ImageIO.read(input);
            }
            if (image == null) {
                throw new IOException("Invalid inventory texture: " + textureLocation);
            }
            // Copy the active pack's armour slot wells into the same background pass.
            if (image.getWidth() % 256 == 0 && image.getHeight() % 256 == 0) {
                if (creative) {
                    copySlot(image, 62, NIGHT_VISION_Y - 1, EQUIPMENT_X - 1, NIGHT_VISION_Y - 1);
                    copySlot(image, 62, FACE_Y - 1, EQUIPMENT_X - 1, FACE_Y - 1);
                } else {
                    copySlot(image, 7, 7, 25, 43);
                    copySlot(image, 7, 7, 25, 61);
                }
            }
            TextureMetadataSection metadata = null;
            try {
                metadata = (TextureMetadataSection)resource.getMetadata("texture");
            } catch (RuntimeException exception) {
                FlansMod.logger.warn("Failed reading metadata of " + textureLocation, exception);
            }
            deleteGlTexture();
            TextureUtil.uploadTextureImageAllocate(getGlTextureId(), image,
                    metadata != null && metadata.getTextureBlur(), metadata != null && metadata.getTextureClamp());
        }

        private static void copySlot(BufferedImage image, int sourceX, int sourceY, int targetX, int targetY) {
            int scaleX = image.getWidth() / 256;
            int scaleY = image.getHeight() / 256;
            int width = 18 * scaleX;
            int height = 18 * scaleY;
            int[] pixels = image.getRGB(sourceX * scaleX, sourceY * scaleY, width, height, null, 0, width);
            image.setRGB(targetX * scaleX, targetY * scaleY, width, height, pixels, 0, width);
        }
    }

    private void syncCreativeEquipment(EntityPlayer player) {
        PlayerEquipmentInventory equipment = player == null ? null : PlayerEquipmentInventory.get(player);
        if (equipment == null) {
            return;
        }
        ItemStack nightVision = equipment.getStackInSlot(PlayerEquipmentInventory.NIGHT_VISION_SLOT);
        ItemStack face = equipment.getStackInSlot(PlayerEquipmentInventory.FACE_SLOT);
        if (!ItemStack.areItemStacksEqual(nightVision, lastNightVision)
                || !ItemStack.areItemStacksEqual(face, lastFace)) {
            FlansMod.getPacketHandler().sendToServer(new PacketZPlayerEquipmentSync(player));
            rememberEquipment(player);
        }
    }

    private void rememberEquipment(EntityPlayer player) {
        PlayerEquipmentInventory equipment = player == null ? null : PlayerEquipmentInventory.get(player);
        lastNightVision = equipment == null ? null : ItemStack.copyItemStack(equipment.getStackInSlot(
                PlayerEquipmentInventory.NIGHT_VISION_SLOT));
        lastFace = equipment == null ? null : ItemStack.copyItemStack(equipment.getStackInSlot(
                PlayerEquipmentInventory.FACE_SLOT));
    }

    @SubscribeEvent
    public void renderEquipment(RenderPlayerEvent.Specials.Post event) {
        PlayerEquipmentInventory equipment = PlayerEquipmentInventory.get(event.entityPlayer);
        if (equipment == null) {
            return;
        }
        renderStack(event, equipment.getStackInSlot(PlayerEquipmentInventory.FACE_SLOT));
        renderStack(event, equipment.getStackInSlot(PlayerEquipmentInventory.NIGHT_VISION_SLOT));
    }

    private void renderStack(RenderPlayerEvent.Specials.Post event, ItemStack stack) {
        if (stack == null) {
            return;
        }

        Item item = stack.getItem();
        ModelBiped model;
        ResourceLocation texture;
        if (item instanceof ItemTeamArmour) {
            ItemTeamArmour armour = (ItemTeamArmour)item;
            model = armour.getArmorModel(event.entityPlayer, stack, 0);
            texture = armour.getArmorTextureLocation();
        } else if (item instanceof ItemNightVisionGoggles) {
            ItemNightVisionGoggles goggles = (ItemNightVisionGoggles)item;
            model = goggles.getArmorModel(event.entityPlayer, stack, 0);
            texture = goggles.getArmorTextureLocation();
        } else {
            return;
        }
        if (model == null || texture == null) {
            return;
        }

        EntityPlayer player = event.entityPlayer;
        RenderPlayer renderer = event.renderer;
        float partial = event.partialRenderTick;
        float limbSwingAmount = player.prevLimbSwingAmount
                + (player.limbSwingAmount - player.prevLimbSwingAmount) * partial;
        float limbSwing = player.limbSwing - player.limbSwingAmount * (1F - partial);
        float headYaw = interpolate(player.prevRotationYawHead, player.rotationYawHead, partial)
                - interpolate(player.prevRenderYawOffset, player.renderYawOffset, partial);
        float headPitch = player.prevRotationPitch
                + (player.rotationPitch - player.prevRotationPitch) * partial;

        model.onGround = renderer.modelBipedMain.onGround;
        model.isRiding = renderer.modelBipedMain.isRiding;
        model.isChild = renderer.modelBipedMain.isChild;
        net.minecraft.client.Minecraft.getMinecraft().getTextureManager()
                .bindTexture(texture);
        GL11.glPushMatrix();
        GL11.glColor4f(1F, 1F, 1F, 1F);
        model.render(player, limbSwing, limbSwingAmount, player.ticksExisted + partial,
                headYaw, headPitch, 0.0625F);
        GL11.glPopMatrix();
    }

    private static float interpolate(float previous, float current, float partial) {
        float difference = current - previous;
        while (difference < -180F) {
            difference += 360F;
        }
        while (difference >= 180F) {
            difference -= 360F;
        }
        return previous + partial * difference;
    }

}
