package com.flansmod.client.model;

import com.flansmod.client.FlansModResourceHandler;
import com.flansmod.common.FlansMod;
import com.flansmod.common.guns.EntityGrenade;
import com.flansmod.common.guns.type.GrenadeType;
import com.flansmod.common.guns.item.ItemGrenade;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.model.AdvancedModelLoader;
import net.minecraftforge.client.model.IModelCustom;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

public class RenderGrenade extends Render implements IItemRenderer {
    private static final ResourceLocation PARTICLE_TEXTURE = new ResourceLocation("textures/particle/particles.png");
    private static final ResourceLocation INJECTOR_MODEL = new ResourceLocation("flansmod", "models/stim/syringe.obj");
    private static final ResourceLocation INJECTOR_TEXTURE = new ResourceLocation("flansmod", "skins/stim_injector.png");
    private static final ResourceLocation INJECTOR_SOUND = new ResourceLocation("flansmod", "sj6_inject");
    private static final float INJECTOR_FLICK_TICK = 6F;
    private static final float INJECTOR_CAP_CENTER_Y = -0.23625F;
    private IModelCustom injectorModel;
    private boolean injectorLoadAttempted;
    private long throwStarted;
    private EntityPlayer throwingPlayer;
    private World throwingWorld;
    private ItemStack thrownStack;
    private int throwingSlot;
    private EntityPlayer injectingPlayer;
    private World injectingWorld;
    private int injectingSlot;
    private int injectorDropTicks = -1;

    public void startThrow(EntityPlayer player, ItemStack stack) {
        throwingPlayer = player;
        throwingWorld = player.worldObj;
        thrownStack = stack.copy();
        thrownStack.stackSize = 1;
        throwingSlot = player.inventory.currentItem;
        throwStarted = System.nanoTime();
    }

    public void tick(Minecraft mc) {
        // The vanilla input loop can skip checking the use button while a screen takes input.
        if ((mc.currentScreen != null || !mc.inGameHasFocus) && injectorUseTicks(mc.thePlayer) >= 0F)
            mc.playerController.onStoppedUsingItem(mc.thePlayer);
        throwProgress(mc);
        if (injectingPlayer != null && (!injectorContextMatches(mc) || injectorDropTicks >= ItemGrenade.INJECTOR_RECOVERY_TICKS)) {
            injectingPlayer = null;
            injectingWorld = null;
            injectorDropTicks = -1;
        } else if (injectorDropTicks >= 0 && !mc.isGamePaused()) {
            injectorDropTicks++;
        }
    }

    public void onInjectorContact(EntityPlayer player, ItemStack stack) {
        Minecraft mc = Minecraft.getMinecraft();
        if (player == mc.thePlayer) {
            injectingPlayer = player;
            injectingWorld = player.worldObj;
            injectingSlot = player.inventory.currentItem;
            injectorDropTicks = -1;
        }
        mc.getSoundHandler().playSound(new InjectorSound(player, stack));
    }

    public void startInjectorDrop(Minecraft mc) {
        if (injectorContextMatches(mc)) injectorDropTicks = 0;
    }

    private boolean injectorContextMatches(Minecraft mc) {
        EntityPlayer player = mc.thePlayer;
        if (player == null || player != injectingPlayer || mc.theWorld != injectingWorld || !player.isEntityAlive()
                || player.ridingEntity != null || player.inventory.currentItem != injectingSlot) return false;
        ItemStack held = player.getHeldItem();
        return held == null || isInjector(held);
    }

    private float injectorDropPoseTicks(Minecraft mc) {
        if (injectorDropTicks < 0 || injectorDropTicks >= ItemGrenade.INJECTOR_RECOVERY_TICKS
                || !injectorContextMatches(mc)) return -1F;
        return ItemGrenade.INJECTOR_DROP_TICKS + injectorDropTicks + RenderGun.smoothing;
    }

    public boolean renderLastInjectorDrop(Minecraft mc, float partialTicks, int renderPass) {
        float ticks = injectorDropPoseTicks(mc);
        EntityPlayer player = mc.thePlayer;
        if (ticks < 0F || player.getHeldItem() != null || mc.renderViewEntity != player || player.isPlayerSleeping()
                || mc.gameSettings.thirdPersonView != 0 || mc.gameSettings.hideGUI
                || mc.playerController.enableEverythingIsScrewedUpMode()) return false;

        // Forge stops invoking the equipped renderer when the last injector is consumed.
        int matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        float lightX = OpenGlHelper.lastBrightnessX, lightY = OpenGlHelper.lastBrightnessY;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        if (mc.gameSettings.anaglyph) GL11.glTranslatef((1 - 2 * renderPass) * 0.07F, 0F, 0F);
        boolean underwater = ActiveRenderInfo.getBlockAtEntityViewpoint(mc.theWorld, player, partialTicks)
                .getMaterial() == Material.water;
        Project.gluPerspective(underwater ? 60F : 70F, (float) mc.displayWidth / mc.displayHeight, 0.05F, 16F);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDepthMask(true);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            FirstPersonHands.applyViewBobbing(player, partialTicks);
            mc.entityRenderer.enableLightmap(partialTicks);
            try {
                int brightness = player.getBrightnessForRender(partialTicks);
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, brightness & 65535, brightness >> 16);
                RenderHelper.enableStandardItemLighting();
                renderInjectorPose(player, ticks);
            } finally {
                RenderHelper.disableStandardItemLighting();
                mc.entityRenderer.disableLightmap(partialTicks);
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
            }
            GL11.glLoadIdentity();
            mc.entityRenderer.itemRenderer.renderOverlays(partialTicks);
        } finally {
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            GL11.glMatrixMode(matrixMode);
        }
        return true;
    }

    public float getInjectorHoldProgress(Minecraft mc) {
        float ticks = injectorUseTicks(mc.thePlayer);
        if (ticks < ItemGrenade.INJECTOR_CONTACT_TICKS || ticks >= ItemGrenade.INJECTOR_DROP_TICKS) return -1F;
        return (ticks - ItemGrenade.INJECTOR_CONTACT_TICKS)
                / (ItemGrenade.INJECTOR_DROP_TICKS - ItemGrenade.INJECTOR_CONTACT_TICKS);
    }

    private static float injectorUseTicks(EntityPlayer player) {
        ItemStack using = player == null ? null : player.getItemInUse();
        if (using == null || using != player.getHeldItem() || !player.isEntityAlive() || player.ridingEntity != null
                || !isInjector(using)) return -1F;
        return player.getItemInUseDuration() + RenderGun.smoothing;
    }

    private static boolean isInjector(ItemStack stack) {
        return stack.getItem() instanceof ItemGrenade && ((ItemGrenade) stack.getItem()).isInjector();
    }

    private static final class InjectorSound extends MovingSound {
        private final EntityPlayer player;
        private final ItemStack stack;

        private InjectorSound(EntityPlayer player, ItemStack stack) {
            super(INJECTOR_SOUND);
            this.player = player;
            this.stack = stack;
            update();
        }

        @Override
        public void update() {
            int elapsed = player.getItemInUseDuration();
            donePlaying = Minecraft.getMinecraft().theWorld != player.worldObj || !player.isEntityAlive()
                    || player.ridingEntity != null || player.getHeldItem() != stack || player.getItemInUse() != stack
                    || elapsed < ItemGrenade.INJECTOR_CONTACT_TICKS - 1 || elapsed >= ItemGrenade.INJECTOR_DROP_TICKS;
            xPosF = (float) player.posX;
            yPosF = (float) player.posY;
            zPosF = (float) player.posZ;
        }
    }

    private float throwProgress(Minecraft mc) {
        if (throwStarted == 0L) return -1F;
        ItemGrenade item = (ItemGrenade) thrownStack.getItem();
        float ticks = (System.nanoTime() - throwStarted) / 50000000F;
        float progress = ticks / item.getThrowAnimationTicks();
        ItemStack held = mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
        if (progress >= 1F || mc.thePlayer != throwingPlayer || mc.theWorld != throwingWorld
                || !throwingPlayer.isEntityAlive() || throwingPlayer.inventory.currentItem != throwingSlot
                || throwingPlayer.ridingEntity != null
                || held != null && held.getItem() != thrownStack.getItem()) {
            throwStarted = 0L;
            throwingPlayer = null;
            throwingWorld = null;
            thrownStack = null;
            return -1F;
        }
        return progress;
    }

    static void renderThrowPose(EntityPlayer player, float progress, ItemStack grenade) {
        if (grenade != null && grenade.getItem() instanceof ItemGrenade
                && ((ItemGrenade) grenade.getItem()).usesChargeThrow()) {
            renderChargePose(player, progress, grenade);
            return;
        }
        boolean molotov = grenade != null && grenade.getItem() instanceof ItemGrenade
                && ((ItemGrenade) grenade.getItem()).type.isMolotov();
        float lift = smooth((progress - 0.25F) / 0.18F);
        float swing = smooth((progress - 0.43F) / 0.12F);
        float recover = smooth((progress - 0.55F) / 0.45F);
        // Raise beside the head, then travel forward and down through the release.
        float x = 0.32F + 0.18F * lift - 0.3F * swing + 0.12F * recover;
        float y = -0.36F + 0.76F * lift - 0.3F * swing - 0.46F * recover;
        float z = -0.95F + 0.35F * lift - 0.7F * swing + 0.35F * recover;
        float pitch = -55F + 60F * lift - 35F * swing - 25F * recover;
        if (progress < ItemGrenade.THROW_RELEASE_TICKS / (float) ItemGrenade.THROW_ANIMATION_TICKS
                && grenade != null && grenade.getItem() instanceof ItemGrenade) {
            GrenadeType type = ((ItemGrenade) grenade.getItem()).type;
            if (type.model != null) {
                GL11.glPushMatrix();
                try {
                    GL11.glTranslatef(x, y + 0.09F, z - 0.05F);
                    GL11.glRotatef(60F * lift - 35F * swing, 1F, 0F, 0F);
                    GL11.glScalef(0.85F, 0.85F, 0.85F);
                    Minecraft.getMinecraft().renderEngine.bindTexture(FlansModResourceHandler.getTexture(type));
                    GL11.glColor4f(1F, 1F, 1F, 1F);
                    type.model.render(null, 0F, 0F, 0F, 0F, 0F, 0.0625F);
                    if (molotov && progress >= ItemGrenade.THROW_PIN_PULL_TICKS / (float) ItemGrenade.THROW_ANIMATION_TICKS)
                        renderRagFlame(progress);
                } finally { GL11.glPopMatrix(); }
            }
        }
        FirstPersonHands.render(player, true, x, y, z, pitch, 15F);
        if (molotov) {
            renderMolotovLighter(player, progress);
            return;
        }
        // The free hand reaches the top of the grenade, pulls outward, then lowers.
        float reach = smooth(progress / 0.08F);
        float pull = smooth((progress - 0.08F) / 0.17F);
        float lower = smooth((progress - 0.25F) / 0.18F);
        FirstPersonHands.render(player, false, -0.18F + 0.46F * reach - 0.36F * pull - 0.1F * lower,
                -0.45F + 0.24F * reach + 0.06F * pull - 0.3F * lower,
                -0.85F - 0.17F * reach + 0.17F * lower, -55F + 15F * reach - 15F * lower, -20F);
    }

    private static float smooth(float value) {
        float t = Math.max(0F, Math.min(1F, value));
        return t * t * (3F - 2F * t);
    }

    private void renderInjectorPose(EntityPlayer player, float ticks) {
        float lift = smooth(ticks / 5F);
        float capFall = ticks - INJECTOR_FLICK_TICK;
        float flick = smooth((capFall + 3F) / 3F) * (1F - smooth(capFall / 3F));
        float jab = smooth((ticks - (ItemGrenade.INJECTOR_CONTACT_TICKS - 3F)) / 3F);
        float drop = ticks - ItemGrenade.INJECTOR_DROP_TICKS;
        float retract = smooth(drop / 4F);
        float lower = smooth(drop / 7F);

        GL11.glPushMatrix();
        try {
            positionInjectorWrist(lift, flick, jab);
            FirstPersonHands.render(player, true, 0.39F * retract, -0.58F * lower, 0F,
                    -58F + 13F * lift + 10F * flick - 13F * jab + 32F * lower,
                    22F + 20F * flick + 16F * jab);
            if (drop < 0F) {
                positionInjectorInGrip(flick, jab);
                renderInjectorMesh(true, ticks < INJECTOR_FLICK_TICK);
            }
        } finally {
            GL11.glPopMatrix();
        }

        float reach = smooth(ticks / INJECTOR_FLICK_TICK);
        float pullBack = smooth(capFall / 4F);
        FirstPersonHands.render(player, false, -0.40F + 0.63F * reach - 0.68F * pullBack - 0.12F * lower,
                -0.44F + 0.22F * reach - 0.24F * pullBack - 0.47F * lower,
                -0.86F - 0.08F * reach - 0.06F * pullBack,
                -48F - 10F * pullBack + 20F * lower, -25F - 35F * reach + 35F * pullBack);
        if (capFall >= 0F && capFall < 8F) renderFallingInjectorPart(capFall, true);
        if (drop >= 0F && drop < 8F) renderFallingInjectorPart(drop, false);
    }

    private static void positionInjectorWrist(float lift, float flick, float jab) {
        // Negative Z is away from the camera. The jab drives back toward the torso.
        GL11.glTranslatef(0.38F + 0.025F * lift + 0.035F * flick - 0.25F * jab,
                -0.29F + 0.17F * lift + 0.025F * flick - 0.17F * jab,
                -0.97F - 0.16F * lift - 0.02F * flick + 0.32F * jab);
    }

    private static void positionInjectorInGrip(float flick, float jab) {
        GL11.glTranslatef(-0.06F, 0.06F, 0.135F);
        // The tip starts on local -Y and angles inward as it approaches the body.
        GL11.glRotatef(-8F - 19F * flick + 5F * jab, 0F, 0F, 1F);
        GL11.glRotatef(-12F - 12F * flick - 43F * jab, 1F, 0F, 0F);
    }

    private void renderFallingInjectorPart(float ticks, boolean cap) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef((cap ? -0.07F : 0.005F) * ticks,
                    -0.018F * ticks - 0.022F * ticks * ticks, -0.02F * ticks);
            // Start each fall at the pose where that part leaves the hand.
            float flick = cap ? 1F : 0F;
            float jab = 1F - flick;
            positionInjectorWrist(1F, flick, jab);
            positionInjectorInGrip(flick, jab);
            if (cap) GL11.glTranslatef(0F, INJECTOR_CAP_CENTER_Y, 0F);
            GL11.glRotatef((cap ? 37F : 24F) * ticks, 0.6F, 0F, 1F);
            if (cap) GL11.glTranslatef(0F, -INJECTOR_CAP_CENTER_Y, 0F);
            renderInjectorMesh(!cap, cap);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void renderInjectorMesh(boolean body, boolean cap) {
        if (!injectorLoadAttempted) {
            injectorLoadAttempted = true;
            try {
                injectorModel = AdvancedModelLoader.loadModel(INJECTOR_MODEL);
            } catch (RuntimeException failure) {
                FlansMod.logger.error("Unable to load stim injector model", failure);
            }
        }
        if (injectorModel == null) return;
        Minecraft.getMinecraft().renderEngine.bindTexture(INJECTOR_TEXTURE);
        GL11.glEnable(GL11.GL_NORMALIZE);
        GL11.glColor4f(1F, 1F, 1F, 1F);
        if (body) injectorModel.renderPart("body");
        if (cap) injectorModel.renderPart("cap");
    }

    private static void renderAxePose(EntityPlayer player, ItemGrenade item, float progress) {
        float windup = smooth(progress / 0.37F);
        float swing = smooth((progress - 0.37F) / 0.21F);
        float recover = smooth((progress - 0.58F) / 0.42F);
        float x = 0.32F + 0.16F * windup - 0.35F * swing + 0.19F * recover;
        float y = -0.36F + 0.67F * windup - 0.58F * swing - 0.09F * recover;
        float z = -0.95F + 0.31F * windup - 0.79F * swing + 0.48F * recover;
        float pitch = 52F * windup - 97F * swing + 45F * recover;
        FirstPersonHands.render(player, true, x, y, z, -55F + pitch, 15F - 20F * (swing - recover));
        if (progress < item.getThrowReleaseTicks() / (float) item.getThrowAnimationTicks())
            renderUtilityModel(item, x, y + 0.09F, z - 0.05F, pitch, -12F * windup);
    }

    private static void renderDevicePose(EntityPlayer player, ItemGrenade item, float progress) {
        boolean mine = "bouncymine".equals(item.type.shortName);
        float draw = smooth(progress / 0.30F);
        float reach = smooth((progress - 0.30F) / 0.24F);
        float recover = smooth((progress - 0.54F) / 0.46F);
        float carry = draw - recover;
        float extend = reach - recover;
        float x = 0.32F + (mine ? -0.13F : 0.14F) * carry - (mine ? 0F : 0.26F) * extend;
        float y = -0.36F + (mine ? 0.13F : -0.10F) * carry + (mine ? -0.31F : 0.29F) * extend;
        float z = -0.95F + 0.14F * carry - 0.52F * extend;
        float pitch = -55F + 30F * extend;
        FirstPersonHands.render(player, true, x, y, z, pitch, 15F);
        if (mine)
            FirstPersonHands.render(player, false, -x, y, z, pitch, -15F);
        if (progress < item.getThrowReleaseTicks() / (float) item.getThrowAnimationTicks())
            renderUtilityModel(item, mine ? 0F : x, y + 0.09F, z - 0.05F,
                    mine ? 0F : -28F * extend, mine ? 0F : 20F * carry);
    }

    private static void renderSupplyPose(EntityPlayer player, ItemGrenade item, float progress) {
        boolean pouch = item.type.isAmmoBag && item.type.spinWhenThrown;
        boolean medicBag = item.type.isMedicBag;
        float lift = smooth(progress / 0.25F);
        float deploy = smooth((progress - 0.25F) / 0.375F);
        float recover = smooth((progress - 0.625F) / 0.375F);
        float carry = lift * (1F - recover);
        float push = deploy * (1F - recover);
        float x = 0.32F - (pouch ? 0.03F : 0.15F) * carry + (medicBag ? 0.18F * push : 0F);
        float y = -0.36F + (medicBag ? 0.2F : 0.09F) * carry - (pouch ? 0.03F : 0.28F) * push;
        float z = -0.95F - (pouch ? 0.40F : 0.27F) * push;
        FirstPersonHands.render(player, true, x, y, z, -55F + 28F * push, 15F);
        if (!pouch)
            FirstPersonHands.render(player, false, x - 0.81F + 0.46F * carry, y - 0.03F,
                    z + 0.04F, -55F + 28F * push, -22F);
        if (progress < item.getThrowReleaseTicks() / (float) item.getThrowAnimationTicks()) {
            float roll = medicBag ? 40F * (carry - push) : -18F * carry;
            renderUtilityModel(item, x - (pouch ? 0F : 0.14F * carry), y + 0.09F,
                    z - 0.05F, (pouch ? -30F : 35F) * push, roll);
        }
    }

    private static void renderUtilityModel(ItemGrenade item, float x, float y, float z, float pitch, float roll) {
        GrenadeType type = item.type;
        if (type.model == null) return;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, z);
            GL11.glRotatef(pitch, 1F, 0F, 0F);
            GL11.glRotatef(roll, 0F, 0F, 1F);
            // The axe blade points along local +X. Turn it forward (-Z) around the handle.
            if (item.isThrowingAxe())
                GL11.glRotatef(90F, 0F, 1F, 0F);
            GL11.glScalef(0.85F, 0.85F, 0.85F);
            Minecraft.getMinecraft().renderEngine.bindTexture(FlansModResourceHandler.getTexture(type));
            GL11.glColor4f(1F, 1F, 1F, 1F);
            type.model.render(null, 0F, 0F, 0F, 0F, 0F, 0.0625F);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void renderChargePose(EntityPlayer player, float progress, ItemStack stack) {
        ItemGrenade item = (ItemGrenade) stack.getItem();
        float windup = smooth(progress / 0.18F);
        float toss = smooth((progress - 0.18F) / 0.24F);
        float recover = smooth((progress - 0.42F) / 0.58F);
        float x = 0.36F + 0.05F * windup - 0.08F * toss + 0.03F * recover;
        float y = -0.36F - 0.08F * windup + 0.16F * toss - 0.08F * recover;
        float z = -0.95F + 0.12F * windup - 0.42F * toss + 0.30F * recover;
        FirstPersonHands.render(player, true, x, y, z, -55F - 15F * windup + 25F * toss - 10F * recover, 15F);
        if (progress >= item.getThrowReleaseTicks() / (float) item.getThrowAnimationTicks()
                || item.type.model == null) return;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y + 0.06F, z - 0.03F);
            GL11.glRotatef(-15F * windup + 25F * toss, 1F, 0F, 0F);
            // Turn the long slab into the palm instead of balancing it like a tray.
            GL11.glRotatef(-20F, 0F, 1F, 0F);
            GL11.glRotatef(65F, 0F, 0F, 1F);
            GL11.glRotatef(65F, 1F, 0F, 0F);
            GL11.glScalef(0.85F, 0.85F, 0.85F);
            Minecraft.getMinecraft().renderEngine.bindTexture(FlansModResourceHandler.getTexture(item.type));
            GL11.glColor4f(1F, 1F, 1F, 1F);
            item.type.model.render(null, 0F, 0F, 0F, 0F, 0F, 0.0625F);
        } finally { GL11.glPopMatrix(); }
    }

    private static void renderMolotovLighter(EntityPlayer player, float progress) {
        float reach = smooth(progress / 0.08F);
        float strike = smooth((progress - 0.08F) / 0.025F);
        float withdraw = smooth((progress - 0.16F) / 0.15F);
        float x = -0.18F + 0.34F * reach - 0.045F * strike - 0.36F * withdraw;
        float y = -0.45F + 0.42F * reach - 0.035F * strike - 0.50F * withdraw;
        float z = -0.85F - 0.11F * reach + 0.16F * withdraw;
        FirstPersonHands.render(player, false, x, y, z, -55F + 15F * reach, -20F);
        renderFlintAndSteel(x, y, z, strike * (1F - withdraw));
    }

    private static void renderFlintAndSteel(float x, float y, float z, float strike) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            Minecraft.getMinecraft().renderEngine.bindTexture(TextureMap.locationItemsTexture);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_NORMALIZE);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1F, 1F, 1F, 1F);
            GL11.glTranslatef(x, y, z);
            GL11.glRotatef(-20F - 15F * strike, 0F, 0F, 1F);
            GL11.glRotatef(-15F, 1F, 0F, 0F);
            GL11.glScalef(0.26F, 0.26F, 0.26F);
            GL11.glTranslatef(-0.3F, -0.1F, 0F);
            IIcon icon = Items.flint_and_steel.getIconFromDamage(0);
            ItemRenderer.renderItemIn2D(Tessellator.instance, icon.getMaxU(), icon.getMinV(),
                    icon.getMinU(), icon.getMaxV(), icon.getIconWidth(), icon.getIconHeight(), 0.0625F);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void renderRagFlame(float progress) {
        boolean primaryColorOnly = ShaderRenderCompat.beginPrimaryColorOnly();
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        float brightnessX = OpenGlHelper.lastBrightnessX, brightnessY = OpenGlHelper.lastBrightnessY;
        try {
            Minecraft.getMinecraft().renderEngine.bindTexture(PARTICLE_TEXTURE);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            GL11.glColorMask(true, true, true, false);
            GL11.glColor4f(1F, 1F, 1F, 1F);
            // Match the rag in ModelMolotov after its OBJ scale and grip offset.
            // Draw in the bottle's matrix so view bobbing and the windup cannot
            // leave world-space particles floating behind the first-person hand.
            GL11.glTranslatef(0F, 0.44F, 0.055F);
            float size = 0.055F + 0.008F * (float) Math.sin(progress * 190F);
            Tessellator tessellator = Tessellator.instance;
            tessellator.startDrawingQuads();
            tessellator.setBrightness(15728880);
            tessellator.setColorRGBA_F(1F, 1F, 1F, 1F);
            // Vanilla EntityFlameFX uses particle atlas cell 48.
            for (int plane = 0; plane < 2; plane++) {
                float dx = plane == 0 ? size : 0F;
                float dz = plane == 0 ? 0F : size;
                tessellator.addVertexWithUV(-dx, 0F, -dz, 0.0624375F, 0.2499375F);
                tessellator.addVertexWithUV(dx, 0F, dz, 0F, 0.2499375F);
                tessellator.addVertexWithUV(dx, size * 2F, dz, 0F, 0.1875F);
                tessellator.addVertexWithUV(-dx, size * 2F, -dz, 0.0624375F, 0.1875F);
            }
            tessellator.draw();
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, brightnessX, brightnessY);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            ShaderRenderCompat.endPrimaryColorOnly(primaryColorOnly);
        }
    }

    public RenderGrenade() {
        shadowSize = 0.1F;
    }

    public void render(EntityGrenade grenade, double d, double d1, double d2, float f, float f1) {
        bindEntityTexture(grenade);
        GL11.glPushMatrix();
        GL11.glTranslatef((float) d, (float) d1, (float) d2);
        if (grenade.stuck) {
            GL11.glRotatef(180F - grenade.axes.getYaw(), 0.0F, 1.0F, 0.0F);
            GL11.glRotatef(grenade.axes.getPitch(), 0.0F, 0.0F, 1.0F);
            GL11.glRotatef(grenade.axes.getRoll(), 1.0F, 0.0F, 0.0F);
        } else {
            float dYaw = (grenade.axes.getYaw() - grenade.prevRotationYaw);
            for (; dYaw > 180F; dYaw -= 360F) {
            }
            for (; dYaw <= -180F; dYaw += 360F) {
            }
            float dPitch = (grenade.axes.getPitch() - grenade.prevRotationPitch);
            for (; dPitch > 180F; dPitch -= 360F) {
            }
            for (; dPitch <= -180F; dPitch += 360F) {
            }
            float dRoll = (grenade.axes.getRoll() - grenade.prevRotationRoll);
            for (; dRoll > 180F; dRoll -= 360F) {
            }
            for (; dRoll <= -180F; dRoll += 360F) {
            }
            GL11.glRotatef(180F - grenade.prevRotationYaw - dYaw * f1, 0.0F, 1.0F, 0.0F);
            GL11.glRotatef(grenade.prevRotationPitch + dPitch * f1, 0.0F, 0.0F, 1.0F);
            GL11.glRotatef(grenade.prevRotationRoll + dRoll * f1, 1.0F, 0.0F, 0.0F);
        }
        ModelBase model = grenade.type.model;
        if (model != null)
            model.render(grenade, 0.0F, 0.0F, -0.1F, 0.0F, 0.0F, 0.0625F);
        GL11.glPopMatrix();

    }

    @Override
    public void doRender(Entity entity, double d, double d1, double d2, float f, float f1) {
        render((EntityGrenade) entity, d, d1, d2, f, f1);
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        ResourceLocation texture = FlansModResourceHandler.getTexture(((EntityGrenade) entity).type);
        if (texture == null)
            return FlansModResourceHandler.getIcon(((EntityGrenade) entity).type);
        return texture;
    }

    @Override
    public boolean handleRenderType(ItemStack item, ItemRenderType type) {
        switch (type) {
            case EQUIPPED:
            case EQUIPPED_FIRST_PERSON:
                if (item == null || !(item.getItem() instanceof ItemGrenade))
                    return false;
                ItemGrenade grenade = (ItemGrenade) item.getItem();
                return grenade.type.renderHeldModel && (grenade.isInjector() || grenade.type.model != null);
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack item, ItemRendererHelper helper) {
        return type == ItemRenderType.EQUIPPED && item != null && item.getItem() instanceof ItemGrenade
                && ((ItemGrenade) item.getItem()).isInjector()
                && (helper == ItemRendererHelper.BLOCK_3D || helper == ItemRendererHelper.EQUIPPED_BLOCK);
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack item, Object... data) {
        if (item == null || !(item.getItem() instanceof ItemGrenade)) return;
        ItemGrenade grenade = (ItemGrenade) item.getItem();
        GrenadeType grenadeType = grenade.type;
        if (grenadeType.model == null && !grenade.isInjector()) return;
        Minecraft mc = Minecraft.getMinecraft();
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            if (type == ItemRenderType.EQUIPPED_FIRST_PERSON) {
                EntityPlayer player = mc.thePlayer;
                GL11.glLoadIdentity();
                FirstPersonHands.applyViewBobbing(player, RenderGun.smoothing);
                if (grenade.isInjector()) {
                    // Vanilla may still pass the old equipped stack after the server consumes the last stim.
                    ItemStack held = player.getHeldItem();
                    if (held != null && held.getItem() == item.getItem()) {
                        float drop = injectorDropPoseTicks(mc);
                        renderInjectorPose(player, drop >= 0F ? drop : Math.max(0F, injectorUseTicks(player)));
                    }
                    return;
                }
                float progress = throwProgress(mc);
                boolean animating = progress >= 0F && thrownStack.getItem() == item.getItem();
                if (grenade.isThrowingAxe()) {
                    renderAxePose(player, grenade, animating ? progress : 0F);
                    return;
                }
                if (grenade.usesDeviceThrow()) {
                    renderDevicePose(player, grenade, animating ? progress : 0F);
                    return;
                }
                if (grenade.usesSupplyPose()) {
                    renderSupplyPose(player, grenade, animating ? progress : 0F);
                    return;
                }
                if (animating) {
                    renderThrowPose(player, progress, item);
                    return;
                }
                if (grenade.usesChargeThrow()) {
                    renderChargePose(player, 0F, item);
                    return;
                }
                FirstPersonHands.render(player, true, 0.32F, -0.36F, -0.95F, -55F, 15F);
                FirstPersonHands.render(player, false, -0.18F, -0.45F, -0.85F, -55F, -20F);
                if (grenadeType.isMolotov())
                    renderFlintAndSteel(-0.18F, -0.45F, -0.85F, 0F);
                renderUtilityModel(grenade, 0.32F, -0.27F, -1F, 0F, 0F);
                return;
            }
            if (type == ItemRenderType.EQUIPPED) {
                if (grenade.isInjector()) {
                    // Undo the Forge block helper and vanilla block pose to recover the right hand's matrix.
                    GL11.glTranslatef(0.5F, 0.5F, 0.5F);
                    GL11.glScalef(-1F / 0.375F, -1F / 0.375F, 1F / 0.375F);
                    GL11.glRotatef(-45F, 0F, 1F, 0F);
                    GL11.glRotatef(-20F, 1F, 0F, 0F);
                    GL11.glTranslatef(0F, -0.09375F, 0.125F);
                    GL11.glRotatef(180F, 0F, 0F, 1F);
                    renderInjectorMesh(true, true);
                } else {
                    GL11.glRotatef(35F, 0F, 0F, 1F);
                    GL11.glRotatef(-5F, 0F, 1F, 0F);
                    GL11.glTranslatef(0.75F, 0.03F, -0.08F);
                    mc.renderEngine.bindTexture(FlansModResourceHandler.getTexture(grenadeType));
                    grenadeType.model.render(null, 0F, 0F, 0F, 0F, 0F, 0.0625F);
                }
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

}
