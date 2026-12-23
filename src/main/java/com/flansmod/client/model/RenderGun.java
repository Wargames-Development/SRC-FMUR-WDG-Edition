package com.flansmod.client.model;

import com.flansmod.client.FlansModClient;
import com.flansmod.client.AttachmentLightRenderer;
import com.flansmod.client.DotReticleLens;
import com.flansmod.client.FlansModResourceHandler;
import com.flansmod.client.ThermalScopeEffect;
import com.flansmod.client.model.NewTapArmor.ModelGhillieBase;
import com.flansmod.client.model.BFMCpack.ModelSketchfabGun;
import com.flansmod.client.model.animation.gltf.GLTFAnimationController;
import com.flansmod.client.model.animation.gltf.model.EnumAnimationPart;
import com.flansmod.client.tmt.ModelRendererTurbo;
import com.flansmod.common.FlansMod;
import com.flansmod.common.PlayerData;
import com.flansmod.common.PlayerHandler;
import com.flansmod.common.guns.EnumFireMode;
import com.flansmod.common.guns.EnumAttachmentType;
import com.flansmod.common.guns.IScope;
import com.flansmod.common.guns.item.ItemBullet;
import com.flansmod.common.guns.item.ItemGun;
import com.flansmod.common.guns.item.ItemShootable;
import com.flansmod.common.guns.type.AttachmentType;
import com.flansmod.common.guns.type.BulletType;
import com.flansmod.common.guns.type.GunType;
import com.flansmod.common.guns.type.ShootableType;
import com.flansmod.common.paintjob.Paintjob;
import com.flansmod.common.teams.ItemTeamArmour;
import com.flansmod.common.vector.Vector3f;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.IItemRenderer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.util.vector.Matrix4f;
import org.lwjgl.util.vector.Vector4f;

import java.nio.FloatBuffer;
import java.util.Random;

import static com.flansmod.client.FlansModClient.zoomProgress;

public class RenderGun implements IItemRenderer {
    private static final float ADS_SIGHT_SWAY_LIMIT_DEGREES = 0.1F;
    // First-person slide/rail tops in post-flip model pixels. These four
    // legacy mounts are either at the origin or inside the frame.
    private static final Vector3f NP22_DOT_MOUNT = new Vector3f(12F / 16F, 52.2F / 16F, 0F);
    private static final Vector3f QSZ92_DOT_MOUNT = new Vector3f(24F / 16F, 51.75F / 16F, 0F);
    private static final Vector3f M93R_DOT_MOUNT = new Vector3f(30F / 16F, 112.75F / 16F, 0.17F / 16F);
    private static final Vector3f MAGNUM_DOT_MOUNT = new Vector3f(89F / 16F, 136F / 16F, 0F);
    /** Produces the configured PiP lens diameter at full ADS. */
    private static final float PIP_TARGET_LENS_NDC_RADIUS =
            ThermalScopeEffect.MODEL_SCOPE_LENS_DIAMETER_FRACTION;
    /**
     * The stock first-person projection clips geometry very close to the camera.
     * PiP alignment deliberately brings the rear lens close enough that bulky
     * housings can cross that plane, especially with Angelica's hand projection.
     */
    private static final float ADS_SCOPE_NEAR_PLANE = 0.01F;
    private static final FloatBuffer MODELVIEW_BUFFER = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer PROJECTION_BUFFER = BufferUtils.createFloatBuffer(16);
    private static final ResourceLocation RED_TRACER_TEXTURE =
            new ResourceLocation("flansmod", "particle/FMTracerRed.png");
    private static final ResourceLocation GREEN_TRACER_TEXTURE =
            new ResourceLocation("flansmod", "particle/FMTracerGreen.png");
    private static final ResourceLocation BLUE_TRACER_TEXTURE =
            new ResourceLocation("flansmod", "particle/FMTracerBlue.png");
    public static float smoothing;
    public static float actualZoomProgress;
    public static float actualStanceProgress;
    public static float actualCrouchProgress;
    public static float actualSpringProgress;
    private static TextureManager renderEngine;
    private final ModelBiped firstPersonArmModel = new ModelBiped(0.0F);
    private float effectiveReloadAnimationProgress;
    private EntityLivingBase attachmentOwner;
    private ItemStack renderedGun;
    private float renderedLaserPose;
    private Matrix4f dotSwayDelta;
    private static IScope dotReticleScope;
    public static float dotReticleX, dotReticleY;
    private static EntityPlayerSP adsHandPlayer;
    private static float savedArmYaw, savedPreviousArmYaw, savedArmPitch, savedPreviousArmPitch;
    private static float savedCameraYaw, savedPreviousCameraYaw, savedCameraPitch, savedPreviousCameraPitch;

    public static void beginReticleFrame() {
        restoreAdsHand();
        dotReticleScope = null;
        dotReticleX = dotReticleY = 0F;
    }

    public static void stabilizeAdsHand(Minecraft mc) {
        if (adsHandPlayer != null || mc.thePlayer == null || mc.gameSettings.thirdPersonView != 0
                || mc.gameSettings.hideGUI || mc.renderViewEntity != mc.thePlayer) return;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemGun)) return;
        IScope scope = ((ItemGun)held.getItem()).type.getCurrentScope(held);
        float blend = adsStabilityBlend(scope);
        if (blend <= 0F) return;

        // The world has already been drawn. Fade vanilla's bob and hand lag for
        // the hand pass, then restore the inputs before rendering the scope camera.
        EntityPlayerSP player = adsHandPlayer = mc.thePlayer;
        savedArmYaw = player.renderArmYaw;
        savedPreviousArmYaw = player.prevRenderArmYaw;
        savedArmPitch = player.renderArmPitch;
        savedPreviousArmPitch = player.prevRenderArmPitch;
        savedCameraYaw = player.cameraYaw;
        savedPreviousCameraYaw = player.prevCameraYaw;
        savedCameraPitch = player.cameraPitch;
        savedPreviousCameraPitch = player.prevCameraPitch;
        player.renderArmYaw += (player.rotationYaw - player.renderArmYaw) * blend;
        player.prevRenderArmYaw += (player.rotationYaw - player.prevRenderArmYaw) * blend;
        player.renderArmPitch += (player.rotationPitch - player.renderArmPitch) * blend;
        player.prevRenderArmPitch += (player.rotationPitch - player.prevRenderArmPitch) * blend;
        player.cameraYaw *= 1F - blend;
        player.prevCameraYaw *= 1F - blend;
        player.cameraPitch *= 1F - blend;
        player.prevCameraPitch *= 1F - blend;
    }

    public static void restoreAdsHand() {
        if (adsHandPlayer == null) return;
        adsHandPlayer.renderArmYaw = savedArmYaw;
        adsHandPlayer.prevRenderArmYaw = savedPreviousArmYaw;
        adsHandPlayer.renderArmPitch = savedArmPitch;
        adsHandPlayer.prevRenderArmPitch = savedPreviousArmPitch;
        adsHandPlayer.cameraYaw = savedCameraYaw;
        adsHandPlayer.prevCameraYaw = savedPreviousCameraYaw;
        adsHandPlayer.cameraPitch = savedCameraPitch;
        adsHandPlayer.prevCameraPitch = savedPreviousCameraPitch;
        adsHandPlayer = null;
    }

    private static float adsStabilityBlend(IScope scope) {
        if (!ThermalScopeEffect.hasPictureInPictureLensGeometry(scope)) return 0F;
        float zoom = FlansModClient.lastZoomProgress + (zoomProgress - FlansModClient.lastZoomProgress) * smoothing;
        return scopeAlignmentProgress(zoom);
    }

    private static float scopeAlignmentProgress(float zoom) {
        float progress = MathHelper.clamp_float((zoom - 0.7F) / 0.3F, 0F, 1F);
        return progress * progress * (3F - 2F * progress);
    }

    public static boolean hasModelReticle(IScope scope) {
        return scope != null && scope == dotReticleScope;
    }

    public static Random rand = new Random();

    public static float var1 = 0.15F;
    public static float var2 = 0.25F;
    public static float var3 = 0.155F;
    public static float var4 = -0.7F;
    public static float var5 = -0.305F;


    @Override
    public boolean handleRenderType(ItemStack item, ItemRenderType type) {
        switch (type) {
            case ENTITY:
                if (!Minecraft.getMinecraft().gameSettings.fancyGraphics)
                    return false;
            case EQUIPPED:
            case EQUIPPED_FIRST_PERSON:
                /* case INVENTORY : */
                return item != null && item.getItem() instanceof ItemGun
                        && ((ItemGun) item.getItem()).type.model != null;
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack item, ItemRendererHelper helper) {
        return false;
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack item, Object... data) {
        EntityLivingBase previousOwner = attachmentOwner;
        ItemStack previousGun = renderedGun;
        float previousLaserPose = renderedLaserPose;
        attachmentOwner = data.length > 1 && data[1] instanceof EntityLivingBase
                ? (EntityLivingBase) data[1] : null;
        try {
        // Avoid any broken cases by returning
        if (!(item.getItem() instanceof ItemGun))
            return;

        RenderBlocks renderBlocks = (RenderBlocks) data[0];

        GunType gunType = ((ItemGun) item.getItem()).type;
        if (gunType == null)
            return;

        ModelGun model = gunType.model;
        if (model == null)
            return;

        // Render main hand gun
        {
            GunAnimations animations = type == ItemRenderType.ENTITY ? new GunAnimations()
                    : FlansModClient.getGunAnimations((EntityLivingBase) data[1], false);
            preRenderGun(type, item, gunType, animations, false, data);
        }

        // Render off-hand gun
        if (gunType.oneHanded && type == ItemRenderType.EQUIPPED_FIRST_PERSON) {
            EntityLivingBase entity = (EntityLivingBase) data[1];
            if (entity instanceof EntityPlayer) {
                EntityPlayer player = (EntityPlayer) entity;
                PlayerData playerData = PlayerHandler.getPlayerData(player, Side.CLIENT);
                if (playerData.offHandGunSlot != 0) {
                    GunAnimations animations = FlansModClient.gunAnimationsLeft.get(data[1]);
                    if (animations == null) {
                        animations = new GunAnimations();
                        FlansModClient.gunAnimationsLeft.put((EntityLivingBase) data[1], animations);
                    }
                    ItemStack offHandItem = player.inventory.getStackInSlot(playerData.offHandGunSlot - 1);
                    if (offHandItem == null || !(offHandItem.getItem() instanceof ItemGun))
                        return;
                    GunType offHandGunType = ((ItemGun) offHandItem.getItem()).type;
                    if (!offHandGunType.oneHanded)
                        return;

                    preRenderGun(type, offHandItem, offHandGunType, animations, true, data);
                }

            }
        }
        } finally {
            attachmentOwner = previousOwner;
            renderedGun = previousGun;
            renderedLaserPose = previousLaserPose;
        }
    }

    // Render off-hand gun in 3rd person
    public void renderOffHandGun(EntityPlayer player, ItemStack offHandItemStack) {
        GunAnimations animations = FlansModClient.gunAnimationsLeft.get(player);
        if (animations == null) {
            animations = new GunAnimations();
            FlansModClient.gunAnimationsLeft.put(player, animations);
        }
        GunType offHandGunType = ((ItemGun) offHandItemStack.getItem()).type;
        if (!offHandGunType.oneHanded)
            return;

        preRenderGun(ItemRenderType.EQUIPPED, offHandItemStack, offHandGunType, animations, true, player);
    }

    private void preRenderGun(ItemRenderType type, ItemStack item, GunType gunType, GunAnimations animations, boolean offHand, Object... data) {

        // The model scale
        float f = 1F / 16F;
        ModelGun model = gunType.model;

        int flip = offHand ? -1 : 1;

        GL11.glPushMatrix();
        {
            // Get the reload animation rotation
            float reloadRotate = 0F;

            // Setup transforms based on gun position
            switch (type) {
                case ENTITY: {
                    EntityItem entity = (EntityItem) data[1];
                    GL11.glRotatef(entity.age + (entity.age == 0 ? 0 : smoothing), 0F, 1F, 0F);
                    GL11.glTranslatef(-0.2F + model.itemFrameOffset.x, 0.2F + model.itemFrameOffset.y,
                            0.1F + model.itemFrameOffset.z);
                    break;
                }
                case EQUIPPED: {
                    if (offHand) {
                        GL11.glRotatef(-70F, 1F, 0F, 0F);
                        GL11.glRotatef(48F, 0F, 0F, 1F);
                        GL11.glRotatef(105F, 0F, 1F, 0F);
                        GL11.glTranslatef(-0.1F, -0.22F, -0.15F);
                    } else {
                        GL11.glRotatef(35F, 0F, 0F, 1F);
                        GL11.glRotatef(-5F, 0F, 1F, 0F);
                        GL11.glTranslatef(0.75F, -0.22F, -0.08F);
                        if (model.mirrorThirdPerson)
                            GL11.glScalef(1F, 1F, -1F);
                    }
                    GL11.glTranslatef(model.thirdPersonOffset.x, model.thirdPersonOffset.y, model.thirdPersonOffset.z);
                    renderGun(item, gunType, f, model, animations, reloadRotate, type);
                    GL11.glPopMatrix();
                    /*
                     * if(animations.meleeAnimationProgress > 0 && animations.meleeAnimationProgress
                     * < gunType.meleePath.size()) { Vector3f meleePos =
                     * gunType.meleePath.get(animations.meleeAnimationProgress); Vector3f
                     * nextMeleePos = animations.meleeAnimationProgress + 1 <
                     * gunType.meleePath.size() ?
                     * gunType.meleePath.get(animations.meleeAnimationProgress + 1) : new
                     * Vector3f(); GL11.glTranslatef(meleePos.x + (nextMeleePos.x - meleePos.x) *
                     * smoothing, meleePos.y + (nextMeleePos.y - meleePos.y) * smoothing, meleePos.z
                     * + (nextMeleePos.z - meleePos.z) * smoothing); }
                     */
                    return;
                }
                case EQUIPPED_FIRST_PERSON: {
                    IScope scope = gunType.getCurrentScope(item);
                    dotSwayDelta = null;

                    // 如果完全开镜，就停止渲染枪械
                    if (FlansModClient.zoomProgress > 0.9F && scope.hasZoomOverlay()
                            && !ThermalScopeEffect.usesModelScopeLens(scope)
                            && !model.stillRenderGunWhenScopedOverlay) {
                        GL11.glPopMatrix();
                        return;
                    }

                    //副手枪械
                    if (offHand) {
                        GL11.glTranslatef(0F, 0.03F, -0.76F);
                        GL11.glRotatef(23F, 0F, 0F, 1F);
                        GL11.glRotatef(-4F, 0F, 1F, 0F);
                        GL11.glTranslatef(0.15F, 0.2F, -0.6F);
                    }

                    float mouseOffsetX, mouseOffsetY;
                    mouseOffsetX = FlansModClient.lastMouseOffsetX + (FlansModClient.mouseOffsetX - FlansModClient.lastMouseOffsetX) * smoothing;
                    mouseOffsetY = FlansModClient.lastMouseOffsetY + (FlansModClient.mouseOffsetY - FlansModClient.lastMouseOffsetY) * smoothing;
                    if (FlansModClient.currentScope == null) {
                        mouseOffsetX *= 5.0F;
                        mouseOffsetY *= 5.0F;
                    } else if (ThermalScopeEffect.usesModelScopeLens(FlansModClient.currentScope)
                            || FlansModClient.currentScope.getDotOverlayTexture() != null) {
                        // Keep ADS movement small for close-up optic housings.
                        mouseOffsetX = MathHelper.clamp_float(mouseOffsetX,
                                -ADS_SIGHT_SWAY_LIMIT_DEGREES, ADS_SIGHT_SWAY_LIMIT_DEGREES);
                        mouseOffsetY = MathHelper.clamp_float(mouseOffsetY,
                                -ADS_SIGHT_SWAY_LIMIT_DEGREES, ADS_SIGHT_SWAY_LIMIT_DEGREES);
                    }
                    float passiveMovement = 1F - adsStabilityBlend(scope);
                    mouseOffsetX *= passiveMovement;
                    mouseOffsetY *= passiveMovement;

                    actualZoomProgress = FlansModClient.lastZoomProgress + (FlansModClient.zoomProgress - FlansModClient.lastZoomProgress) * (float) Math.sin(smoothing);
                    actualZoomProgress *= model.adsEffectMultiplier;
                    actualStanceProgress = FlansModClient.lastStanceProgress + (FlansModClient.stanceProgress - FlansModClient.lastStanceProgress) * (float) Math.sin(smoothing);
                    actualStanceProgress *= passiveMovement;
                    actualCrouchProgress = FlansModClient.lastCrouchProgress + (FlansModClient.crouchProgress - FlansModClient.lastCrouchProgress) * (float) Math.sin(smoothing);
                    actualSpringProgress = FlansModClient.lastSpringProgress + (FlansModClient.springProgress - FlansModClient.lastSpringProgress) * smoothing;
                    actualSpringProgress *= passiveMovement;
                    float rand = (float) Math.sin(System.currentTimeMillis() / 1000.0) * (1 - actualZoomProgress) * passiveMovement;

                    //收枪旋转
                    GL11.glRotatef(25F - 5F * actualZoomProgress + model.stanceRotate.z * actualStanceProgress, 0F, 0F, 1F);
                    GL11.glRotatef(model.stanceRotate.x * actualStanceProgress, 0F, 1F, 0.0F);
                    GL11.glRotatef(-5F + model.stanceRotate.y * actualStanceProgress, 1F, 0F, 0.0F);
                    GL11.glRotatef(5F, 1F, 0F, 0F);
                    GL11.glRotatef(-5F, 0F, 1F, 0F);

                    //收枪偏移
                    GL11.glTranslatef(model.stanceTranslate.x * actualStanceProgress, -0.03F * actualZoomProgress + model.stanceTranslate.y * actualStanceProgress,
                            model.stanceTranslate.z * actualStanceProgress);

                    //持枪位置
                    GL11.glTranslatef(0.15F, 0.25F + 0.155F * actualZoomProgress, -0.8F - 0.205F * actualZoomProgress);
                    GL11.glRotatef((4.5F + model.adsRotateZ) * actualZoomProgress, 0F, 0F, 1F);
                    if (model.firstPersonOffset != null) {
                        Vector3f offset = model.firstPersonOffset;
                        GL11.glTranslatef(offset.x, offset.y, offset.z);
                    }

                    //瞄准偏移
                    float sightedOffsetY = model instanceof ModelSketchfabGun && gunType.getScope(item) != null
                            ? ((ModelSketchfabGun) model).sightedZoomOffsetY : 0F;
                    GL11.glTranslatef((model.crouchZoom - model.zoomOffset) * actualZoomProgress, (model.zoomOffsetY + sightedOffsetY - 0.03F) * actualZoomProgress, model.zoomOffsetZ * actualZoomProgress);

                    if (!offHand && scope == gunType && model.ironSightOffset != null && actualZoomProgress > 0F) {
                        Vector3f offset = model.ironSightOffset;
                        GL11.glTranslatef(offset.x * actualZoomProgress, offset.y * actualZoomProgress,
                                offset.z * actualZoomProgress);
                        GL11.glRotatef(model.ironSightPitch * actualZoomProgress, 0F, 0F, 1F);
                        GL11.glRotatef(model.ironSightYaw * actualZoomProgress, 0F, 1F, 0F);
                    }

                    //跳跃偏移
                    GL11.glTranslatef(0, 0.005F * actualSpringProgress, 0F);

                    //狙击枪动态瞄具效果，将视角贴近瞄具
                    if (gunType.hasScopeOverlay && !model.stillRenderGunWhenScopedOverlay) {
                        GL11.glTranslatef(-0.35F * actualZoomProgress, -0.05F * actualZoomProgress, 0F);
                    }

                    //随机抖动
                    GL11.glTranslatef(rand * 0.01F, rand * 0.01F, rand * 0.01F);

                    //应用鼠标偏移
                    Matrix4f beforeSway = null;
                    boolean trackDot = !offHand && scope == FlansModClient.currentScope
                            && scope.getDotOverlayTexture() != null
                            && !ThermalScopeEffect.usesModelScopeLens(scope);
                    // The active scope clears before the zoom-out animation ends.
                    Vector3f dotMount = !offHand && actualZoomProgress > 0.7F
                            ? pistolDotMount(gunType, model, scope) : null;
                    if (trackDot || dotMount != null) {
                        MODELVIEW_BUFFER.clear();
                        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW_BUFFER);
                        beforeSway = new Matrix4f();
                        beforeSway.load(MODELVIEW_BUFFER);
                        if (dotMount != null) {
                            alignPistolDot(beforeSway, gunType, model, (AttachmentType) scope, dotMount, actualZoomProgress);
                        }
                        beforeSway = trackDot ? Matrix4f.invert(beforeSway, beforeSway) : null;
                    }
                    GL11.glRotatef(mouseOffsetX, 0.0F, 1.0F, 0.0F);
                    GL11.glRotatef(mouseOffsetY, 0.0F, 0.0F, 1.0F);
                    if (beforeSway != null) {
                        MODELVIEW_BUFFER.clear();
                        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW_BUFFER);
                        dotSwayDelta = new Matrix4f();
                        dotSwayDelta.load(MODELVIEW_BUFFER);
                        Matrix4f.mul(dotSwayDelta, beforeSway, dotSwayDelta);
                    }

                    if (animations.meleeAnimationProgress > 0 && animations.meleeAnimationProgress < gunType.meleePath.size()) {
                        Vector3f meleePos = gunType.meleePath.get(animations.meleeAnimationProgress);
                        Vector3f nextMeleePos = animations.meleeAnimationProgress + 1 < gunType.meleePath.size() ? gunType.meleePath.get(animations.meleeAnimationProgress + 1) : new Vector3f();
                        GL11.glTranslatef(meleePos.x + (nextMeleePos.x - meleePos.x) * smoothing, meleePos.y + (nextMeleePos.y - meleePos.y) * smoothing, meleePos.z + (nextMeleePos.z - meleePos.z) * smoothing);
                        Vector3f meleeAngles = gunType.meleePathAngles.get(animations.meleeAnimationProgress);
                        Vector3f nextMeleeAngles = animations.meleeAnimationProgress + 1 < gunType.meleePathAngles.size() ? gunType.meleePathAngles.get(animations.meleeAnimationProgress + 1) : new Vector3f();
                        GL11.glRotatef(meleeAngles.y + (nextMeleeAngles.y - meleeAngles.y) * smoothing, 0F, 1F, 0F);
                        GL11.glRotatef(meleeAngles.z + (nextMeleeAngles.z - meleeAngles.z) * smoothing, 0F, 0F, 1F);
                        GL11.glRotatef(meleeAngles.x + (nextMeleeAngles.x - meleeAngles.x) * smoothing, 1F, 0F, 0F);
                    }

                    if (model.spinningCocking) {
                        GL11.glTranslatef(model.spinPoint.x, model.spinPoint.y, model.spinPoint.z);
                        float pumped = (animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing);
                        GL11.glRotatef(pumped * 180F + 180F, 0F, 0F, 1F);
                        GL11.glTranslatef(-model.spinPoint.x, -model.spinPoint.y, -model.spinPoint.z);
                    }

                    float effectiveReloadAnimationProgress = animations.lastReloadAnimationProgress
                            + (animations.reloadAnimationProgress - animations.lastReloadAnimationProgress) * smoothing;

                    //播放GLTF换弹动画
                    if (animations.reloading && gunType.useGLTFAnimation) {
                        if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                            GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.GUN, gunType.tacticalReloadGLTFAnimation, "tacreload");
                        } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.GUN, gunType.gLTFAnimation, "reload");
                    }

                    //默认换弹动画
                    if (animations.reloading && !gunType.useGLTFAnimation) {
                        EnumAnimationType anim = model.animationType;
                        if (gunType.getGrip(item) != null && gunType.getSecondaryFire(item))
                            anim = gunType.getGrip(item).model.secondaryAnimType;

                        // Calculate the amount of tilt required for the reloading animation

                        reloadRotate = 1F;
                        if (effectiveReloadAnimationProgress < model.tiltGunTime)
                            reloadRotate = effectiveReloadAnimationProgress / model.tiltGunTime;
                        if (effectiveReloadAnimationProgress > model.tiltGunTime + model.unloadClipTime
                                + model.loadClipTime)
                            reloadRotate = 1F - (effectiveReloadAnimationProgress
                                    - (model.tiltGunTime + model.unloadClipTime + model.loadClipTime))
                                    / model.untiltGunTime;

                        // Rotate/translate the GUN dependent on the animation type
                        switch (anim) {
                            case BOTTOM_CLIP:
                            case PISTOL_CLIP:
                            case SHOTGUN:
                            case END_LOADED: {
                                GL11.glRotatef(60F * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(30F * reloadRotate * flip, 1F, 0F, 0F);
                                GL11.glTranslatef(0.25F * reloadRotate, 0F, 0F);
                                break;
                            }
                            case CUSTOMBOTTOM_CLIP:
                            case CUSTOMPISTOL_CLIP:
                            case CUSTOMSHOTGUN:
                            case CUSTOMEND_LOADED: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case BACK_LOADED: {
                                GL11.glRotatef(-75F * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(-30F * reloadRotate * flip, 1F, 0F, 0F);
                                GL11.glTranslatef(0.5F * reloadRotate, 0F, 0F);
                                break;
                            }
                            case CUSTOMBACK_LOADED: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case BULLPUP: {
                                GL11.glRotatef(70F * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(10F * reloadRotate * flip, 1F, 0F, 0F);
                                GL11.glTranslatef(0.5F * reloadRotate, -0.2F * reloadRotate, 0F);
                                break;
                            }
                            case CUSTOMBULLPUP: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case RIFLE: {
                                GL11.glRotatef(30F * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(-30F * reloadRotate * flip, 1F, 0F, 0F);
                                GL11.glTranslatef(0.5F * reloadRotate, 0F, -0.5F * reloadRotate);
                                break;
                            }
                            // CUSTOMRIFLE allows you to customize gun tilt & rotation while maintaining the
                            // specialized reload
                            case CUSTOMRIFLE: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case RIFLE_TOP:
                            case REVOLVER: {
                                GL11.glRotatef(30F * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(10F * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(-10F * reloadRotate * flip, 1F, 0F, 0F);
                                GL11.glTranslatef(0.1F * reloadRotate, -0.2F * reloadRotate, -0.1F * reloadRotate);
                                break;
                            }
                            case CUSTOMRIFLE_TOP:
                            case CUSTOMREVOLVER: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case REVOLVER2: {
                                GL11.glRotatef(20F * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(-10F * reloadRotate * flip, 1F, 0F, 0F);
                                break;
                            }
                            case CUSTOMREVOLVER2: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case ALT_PISTOL_CLIP: {
                                GL11.glRotatef(60F * reloadRotate * flip, 0F, 1F, 0F);
                                GL11.glTranslatef(0.15F * reloadRotate, 0.25F * reloadRotate, 0F);
                                break;
                            }
                            case CUSTOMALT_PISTOL_CLIP: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case STRIKER: {
                                GL11.glRotatef(-35F * reloadRotate * flip, 1F, 0F, 0F);
                                GL11.glTranslatef(0.2F * reloadRotate, 0F, -0.1F * reloadRotate);
                                break;
                            }
                            case CUSTOMSTRIKER: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case GENERIC: {
                                // Gun reloads partly or completely off-screen.
                                GL11.glRotatef(45F * reloadRotate, 0F, 0F, 1F);
                                GL11.glTranslatef(-0.2F * reloadRotate, -0.5F * reloadRotate, 0F);
                                break;
                            }
                            case CUSTOMGENERIC: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            case CUSTOM: {
                                GL11.glRotatef(model.rotateGunVertical * reloadRotate, 0F, 0F, 1F);
                                GL11.glRotatef(model.rotateGunHorizontal * reloadRotate, 0F, 1F, 0F);
                                GL11.glRotatef(model.tiltGun * reloadRotate, 1F, 0F, 0F);
                                GL11.glTranslatef(model.translateGun.x * reloadRotate, model.translateGun.y * reloadRotate,
                                        model.translateGun.z * reloadRotate);
                                break;
                            }
                            default:
                                break;
                        }
                    }
                    break;
                }
                default:
                    break;
            }

            renderGun(item, gunType, f, model, animations, reloadRotate, type);
        }
        GL11.glPopMatrix();
    }

    /**
     * Gun render method, seperated from transforms so that mecha renderer may also
     * call this
     */
    public void renderGun(ItemStack item, GunType gunType, float f, ModelGun model, GunAnimations animations, float reloadRotate, ItemRenderType rtype) {
        renderedGun = item;

        // Make sure we actually have the renderEngine
        if (renderEngine == null)
            renderEngine = Minecraft.getMinecraft().renderEngine;

        float scale = gunType.modelScale;

        // If we have no animation variables, use defaults
        if (animations == null)
            animations = GunAnimations.defaults;

        float reloadProgress = animations.lastReloadAnimationProgress
                + (animations.reloadAnimationProgress - animations.lastReloadAnimationProgress) * smoothing;
        float reloadPose = animations.reloading ? Math.max(reloadRotate,
                Math.min(reloadProgress / Math.max(0.05F, model.tiltGunTime),
                        (1F - reloadProgress) / Math.max(0.05F, model.untiltGunTime))) : 0F;
        float movementPose = rtype == ItemRenderType.EQUIPPED_FIRST_PERSON
                ? Math.max(actualStanceProgress, actualSpringProgress)
                : attachmentOwner != null && attachmentOwner.isSprinting() ? 1F : 0F;
        renderedLaserPose = MathHelper.clamp_float(Math.max(movementPose, reloadPose), 0F, 1F);

        // Get all the attachments that we may need to render
        AttachmentType scopeAttachment = gunType.getScope(item);
        AttachmentType barrelAttachment = gunType.getBarrel(item);
        AttachmentType stockAttachment = gunType.getStock(item);
        AttachmentType gripAttachment = gunType.getGrip(item);
        AttachmentType gadgetAttachment = gunType.isGadgetOnOppositeRail(item) ? null : gunType.getGadget(item);
        AttachmentType slideAttachment = gunType.getSlide(item);
        AttachmentType pumpAttachment = gunType.getPump(item);
        AttachmentType accessoryAttachment = gunType.getAccessory(item);

        ItemStack scopeItemStack = gunType.getScopeItemStack(item);
        ItemStack barrelItemStack = gunType.getBarrelItemStack(item);
        ItemStack stockItemStack = gunType.getStockItemStack(item);
        ItemStack gripItemStack = gunType.getGripItemStack(item);
        ItemStack slideItemStack = gunType.getSlideItemStack(item);
        ItemStack pumpItemStack = gunType.getPumpItemStack(item);
        ItemStack accessoryItemStack = gunType.getAccessoryItemStack(item);

        // Keep close-up ADS geometry from intersecting the first-person near plane.
        // This is projection-only: the authored ADS transform and PiP alignment stay
        // unchanged, so scope size/centering and shader post-compositing do not move.
        boolean scopeProjectionAdjusted = beginFirstPersonScopeProjection(
                rtype, gunType.getCurrentScope(item), scopeAttachment == null && model.closeBareAdsProjection);
        try {

        //枪械后坐力
        {
            animations.recoilAmount = model.recoilAmount;

            GL11.glPushMatrix();
            if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON) {

                if(gunType.shootAnimation != null) {
                    float effectiveRecoilAnimationProgress = animations.lastRecoilProgress
                            + (animations.recoilProgress - animations.lastRecoilProgress) * smoothing;
                    if(gunType.aimingShootAnimation != null) {
                        if(zoomProgress > 0.5F) {
                            GLTFAnimationController.playAnimation(effectiveRecoilAnimationProgress, EnumAnimationPart.GUN, gunType.shootAnimation, "shoot_aim");
                        } else {
                            GLTFAnimationController.playAnimation(effectiveRecoilAnimationProgress, EnumAnimationPart.GUN, gunType.shootAnimation, "shoot");
                        }
                    } else {
                        GLTFAnimationController.playAnimation(effectiveRecoilAnimationProgress, EnumAnimationPart.GUN, gunType.shootAnimation, "shoot");
                    }
                } else {
                    GL11.glTranslatef(0F, 0, 0);

                    float distanceAiming = getRecoilDistance(gripAttachment, gunType, item) * getRandomFloat(0.8F, 1);
                    float distanceHipFire = getRecoilDistanceHipFire(gunType, item) * getRandomFloat(0.8F, 1);
                    float angle = getRecoilAngle(gripAttachment, gunType, item) * getRandomFloat(0.8F, 1);
                    float shake = getRecoilShakeDistance(gunType, item) * getRandomFloat(-1.5F, 1.5F);

                    if(zoomProgress > 0.7F) {
                        GL11.glTranslatef(-(animations.lastGunRecoil + (animations.gunRecoil - animations.lastGunRecoil) * smoothing) * distanceAiming, 0F, 0F);
                    } else {
                        GL11.glTranslatef(-(animations.lastGunRecoil + (animations.gunRecoil - animations.lastGunRecoil) * smoothing) * distanceHipFire, 0F, 0F);
                    }
                    GL11.glRotatef(-(animations.lastGunRecoil + (animations.gunRecoil - animations.lastGunRecoil) * smoothing) * angle, 0F, 0F, 1F);
                    GL11.glRotatef((-animations.lastGunRecoil + (animations.gunRecoil - animations.lastGunRecoil) * smoothing) * shake * smoothing, 0.0f, 1.0f, 0.0f);
                    GL11.glRotatef((-animations.lastGunRecoil + (animations.gunRecoil - animations.lastGunRecoil) * smoothing) * shake * smoothing, 1.0f, 0.0f, 0.0f);

                    // Do not move gun when there's a pump in the reload
                    if (model.animationType == EnumAnimationType.SHOTGUN && !animations.reloading) {
                        GL11.glRotatef(-(1 - Math.abs(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing)) * -5F, 0F, 1F, 0F);
                        GL11.glRotatef(-(1 - Math.abs(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing)) * 5F, 1F, 0F, 0F);
                    }

                    if (model.isSingleAction) {
                        GL11.glRotatef(-(1 - Math.abs(animations.lastGunPullback + (animations.gunPullback - animations.lastGunPullback) * smoothing)) * -5F, 0F, 0F, 1F);
                        GL11.glRotatef(-(1 - Math.abs(animations.lastGunPullback + (animations.gunPullback - animations.lastGunPullback) * smoothing)) * 2.5F, 1F, 0F, 0F);
                    }
                }

            }
        }

        if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON) {
            // Recalculate from the matrix after recoil. Otherwise automatic fire can
            // pull the rear lens behind its housing until the recoil animation settles.
            alignPictureInPictureScope(gunType, model,
                    gunType.getCurrentScope(item), actualZoomProgress);
        }

        effectiveReloadAnimationProgress = animations.lastReloadAnimationProgress + (animations.reloadAnimationProgress - animations.lastReloadAnimationProgress) * smoothing;

        ItemStack[] bulletStacks = new ItemStack[gunType.getNumAmmoItemsInGun(item)];
        boolean empty = true;
        int numRounds = 0;
        for (int i = 0; i < gunType.getNumAmmoItemsInGun(item); i++) {
            bulletStacks[i] = ((ItemGun) item.getItem()).getBulletItemStack(item, i);
            if (bulletStacks[i] != null && bulletStacks[i].getItem() instanceof ItemShootable
                    && bulletStacks[i].getItemDamage() < bulletStacks[i].getMaxDamage()) {
                empty = false;
                numRounds += bulletStacks[i].getMaxDamage() - bulletStacks[i].getItemDamage();
            }
        }

        // Sanity check for empty guns
        if (model.slideLockOnEmpty) {
            if (empty)
                animations.onGunEmpty(true);
            else if (!animations.reloading)
                animations.onGunEmpty(false);
        }

        // Load Arm texture
        if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON && model.hasArms && FlansMod.armsEnable) {
            Minecraft mc = Minecraft.getMinecraft();
            renderFirstPersonArm(mc.thePlayer, model, gunType, animations);
        }


        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(gunType.getPaintjob(item.getItemDamage())));

        // This allows you to offset your gun with a sight attached to properly align
        // the aiming reticle
        // Can be adjusted per scope and per gun
        if (scopeAttachment != null && scopeAttachment.model != null
                && (model.gunOffset != 0.0F || scopeAttachment.model.renderOffset != 0.0F || scopeAttachment.model.coSightRenderOffset != 0.0F))
            if (FlansMod.coSight) {
                GL11.glTranslatef(
                        (model.gunOffsetX + scopeAttachment.model.renderOffsetX) * actualZoomProgress / 16.0F,
                        (-scopeAttachment.model.renderOffset - scopeAttachment.model.coSightRenderOffset + model.gunOffset) * actualZoomProgress / 16.0F,
                        model.gunOffsetZ * actualZoomProgress / 16.0F
                );
            } else {
                GL11.glTranslatef(
                        (model.gunOffsetX + scopeAttachment.model.renderOffsetX) * actualZoomProgress / 16.0F,
                        (-scopeAttachment.model.renderOffset + model.gunOffset) * actualZoomProgress / 16.0F,
                        model.gunOffsetZ * actualZoomProgress / 16.0F
                );
            }
        if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON && dotSwayDelta != null) {
            captureDotReticle(gunType, model, gunType.getCurrentScope(item));
        }
        // Render the gun and default attachment models
        GL11.glPushMatrix();
        {
            GL11.glScalef(scale, scale, scale);

            model.renderGun(f);
            // Render any default attachments
            if (scopeAttachment == null && !model.scopeIsOnSlide && (!model.scopeIsOnBreakAction || !model.defaultScopeIsOnBreakAction))
                model.renderDefaultScope(f);
			if (scopeAttachment == null && rtype == ItemRenderType.EQUIPPED_FIRST_PERSON)
				renderPictureInPictureLens(gunType, f);
            if (barrelAttachment == null)
                model.renderDefaultBarrel(f);
            if (stockAttachment == null)
                model.renderDefaultStock(f);
            if (gripAttachment == null && !model.gripIsOnPump)
                model.renderDefaultGrip(f);
            if (gadgetAttachment == null && !model.gadgetIsOnPump)
                model.renderDefaultGadget(f);

            if (scopeAttachment != null && !model.scopeIsOnSlide && (!model.scopeIsOnBreakAction || !model.defaultScopeIsOnBreakAction))
                model.renderAttachmentScope(f);
            if (barrelAttachment != null)
                model.renderAttachmentBarrel(f);
            if (stockAttachment != null)
                model.renderAttachmentStock(f);
            if (gripAttachment != null && !model.gripIsOnPump)
                model.renderAttachmentGrip(f);
            if (gadgetAttachment != null && !model.gadgetIsOnPump)
                model.renderAttachmentGadget(f);

            //Render the bullet counter
            GL11.glPushMatrix();
            {
                if (model.isBulletCounterActive)
                    model.renderBulletCounter(f, numRounds);
            }
            GL11.glPopMatrix();

            GL11.glPushMatrix();
            {
                if (model.isAdvBulletCounterActive)
                    model.renderAdvBulletCounter(f, numRounds, model.countOnRightHandSide);
            }
            GL11.glPopMatrix();

            boolean isFlashEnabled = (barrelAttachment == null || !barrelAttachment.disableMuzzleFlash)
                    && gunType.getShouldShowMuzzleFlash();
            boolean firing = animations.muzzleFlashTime > 0 && !gunType.getSecondaryFire(item);
            Vector3f muzzle = firing || gunType.useHeatSystem
                    ? model.getMuzzleFlashOffset(barrelAttachment != null, barrelAttachment == null ? null : barrelAttachment.model)
                    : null;

            if (firing && muzzle != null) {
                GL11.glPushMatrix();
                GL11.glScalef(model.flashScale, model.flashScale, model.flashScale);
                {
                    GL11.glTranslatef(muzzle.x, muzzle.y, muzzle.z);

                    BulletType loadedAmmo = getLoadedAmmo(item, gunType);
                    BulletType tracerAmmo = loadedAmmo != null && loadedAmmo.tracer
                            ? loadedAmmo : null;
                    if (tracerAmmo != null) {
                        renderMuzzleTracer(model.flashScale, tracerAmmo);
                        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(
                                gunType.getPaintjob(item.getItemDamage())));
                    }

                    if (isFlashEnabled) {
                        float combinedScale = Math.max(0.001F,
                                model.flashScale * gunType.modelScale);
                        MuzzleFlashRenderer.render(animations.flashInt,
                                animations.muzzleFlashTime, 1F / combinedScale, loadedAmmo,
                                animations.showMuzzleFireball,
                                animations.muzzleFlashSizeMultiplier,
                                animations.muzzleFlashRotation);
                        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(
                                gunType.getPaintjob(item.getItemDamage())));
                    }

                }
                GL11.glPopMatrix();
            }

            if (rtype != ItemRenderType.ENTITY && gunType.useHeatSystem
                    && muzzle != null && Minecraft.getMinecraft().theWorld != null) {
                if (!gunType.shortName.equals(animations.heatEffectGun)) {
                    animations.heatEffectGun = gunType.shortName;
                    animations.lastOverheatTicks = 0;
                    animations.overheatBurstUntil = 0L;
                    animations.steamBurstUntil = 0L;
                }
                long tick = Minecraft.getMinecraft().theWorld.getTotalWorldTime();
                int overheatTicks = ItemGun.getOverheatTicks(item);
                if (overheatTicks > 0 && animations.lastOverheatTicks == 0)
                    animations.overheatBurstUntil = tick + 12L;
                else if (overheatTicks == 0 && animations.lastOverheatTicks > 0)
                    animations.steamBurstUntil = tick + 20L;
                animations.lastOverheatTicks = overheatTicks;
                if (tick < animations.overheatBurstUntil || tick < animations.steamBurstUntil) {
                    GL11.glPushMatrix();
                    GL11.glTranslatef(muzzle.x * model.flashScale, muzzle.y * model.flashScale,
                            muzzle.z * model.flashScale);
                    if (tick < animations.overheatBurstUntil)
                        MuzzleFlashRenderer.renderHeatEffect(false,
                                (int)(tick + 12L - animations.overheatBurstUntil));
                    if (tick < animations.steamBurstUntil)
                        MuzzleFlashRenderer.renderHeatEffect(true,
                                (int)(tick + 20L - animations.steamBurstUntil));
                    GL11.glPopMatrix();
                    renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(
                            gunType.getPaintjob(item.getItemDamage())));
                }
            }

            // Render various shoot / reload animated parts
            // Render the slide and charge action
            if (slideAttachment == null) {
                GL11.glPushMatrix();
                {
                    if (!gunType.getSecondaryFire(item)) {
                        GL11.glTranslatef(
                                -(animations.lastGunSlide + (animations.gunSlide - animations.lastGunSlide) * smoothing)
                                        * model.gunSlideDistance,
                                0F, 0F);
                        GL11.glTranslatef(-(1 - Math.abs(
                                animations.lastCharged + (animations.charged - animations.lastCharged) * smoothing))
                                * model.chargeHandleDistance, 0F, 0F);
                    }
                    if (gunType.useGLTFAnimation && animations.reloading) {
                        if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                            GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.SLIDE, gunType.tacticalReloadGLTFAnimation, "tacreload", false, gunType.modelScale);
                        } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.SLIDE, gunType.gLTFAnimation, "reload", false, gunType.modelScale);
                    }
                    model.renderSlide(f);
                    if (scopeAttachment == null && model.scopeIsOnSlide)
                        model.renderDefaultScope(f);
                    if (scopeAttachment != null && model.scopeIsOnSlide)
                        model.renderAttachmentScope(f);
                }
                GL11.glPopMatrix();
            }

            // Render the alternate slide
            if (slideAttachment == null) {
                GL11.glPushMatrix();
                {
                    if (!gunType.getSecondaryFire(item)) {
                        GL11.glTranslatef(
                                -(animations.lastGunSlide + (animations.gunSlide - animations.lastGunSlide) * smoothing)
                                        * model.altgunSlideDistance,
                                0F, 0F);
                        model.renderaltSlide(f);
                    }

                    // if(scopeAttachment == null && model.scopeIsOnSlide)
                    // model.renderDefaultScope(f);
                }
                GL11.glPopMatrix();
            }

            // Render the break action
            GL11.glPushMatrix();
            {
                GL11.glTranslatef(model.barrelBreakPoint.x, model.barrelBreakPoint.y, model.barrelBreakPoint.z);
                GL11.glRotatef(reloadRotate * -model.breakAngle, 0F, 0F, 1F);
                GL11.glTranslatef(-model.barrelBreakPoint.x, -model.barrelBreakPoint.y, -model.barrelBreakPoint.z);
                if (gunType.useGLTFAnimation && animations.reloading) {

                    if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                        GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.BREAK_ACTION, gunType.tacticalReloadGLTFAnimation, "tacreload", false, gunType.modelScale, model.barrelBreakPoint);
                    } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.BREAK_ACTION, gunType.gLTFAnimation, "reload", false, gunType.modelScale, model.barrelBreakPoint);

                }
                model.renderBreakAction(f);
                if (scopeAttachment == null && model.scopeIsOnBreakAction && model.defaultScopeIsOnBreakAction)
                    model.renderDefaultScope(f);
                if (scopeAttachment != null && model.scopeIsOnBreakAction && model.defaultScopeIsOnBreakAction)
                    model.renderAttachmentScope(f);
            }
            GL11.glPopMatrix();

            // Render the alternate break action
            GL11.glPushMatrix();
            {
                GL11.glTranslatef(model.altbarrelBreakPoint.x, model.altbarrelBreakPoint.y, model.altbarrelBreakPoint.z);
                GL11.glRotatef(reloadRotate * -model.altbreakAngle, 0F, 0F, 1F);
                GL11.glTranslatef(-model.altbarrelBreakPoint.x, -model.altbarrelBreakPoint.y, -model.altbarrelBreakPoint.z);
                model.renderaltBreakAction(f);
                // if(scopeAttachment == null && model.scopeIsOnBreakAction)
                // model.renderDefaultScope(f);
            }
            GL11.glPopMatrix();

            // Render the hammer
            GL11.glPushMatrix();
            {
                GL11.glTranslatef(model.hammerSpinPoint.x, model.hammerSpinPoint.y, model.hammerSpinPoint.z);
                GL11.glRotatef(-animations.hammerRotation, 0F, 0F, 1F);
                GL11.glTranslatef(-model.hammerSpinPoint.x, -model.hammerSpinPoint.y, -model.hammerSpinPoint.z);
                model.renderHammer(f);
            }
            GL11.glPopMatrix();

            // Render the alternate hammer
            GL11.glPushMatrix();
            {
                GL11.glTranslatef(model.althammerSpinPoint.x, model.althammerSpinPoint.y, model.althammerSpinPoint.z);
                GL11.glRotatef(-animations.althammerRotation, 0F, 0F, 1F);
                GL11.glTranslatef(-model.althammerSpinPoint.x, -model.althammerSpinPoint.y, -model.althammerSpinPoint.z);
                model.renderaltHammer(f);
            }
            GL11.glPopMatrix();

            // Render the pump-action handle
            if (pumpAttachment == null) {
                GL11.glPushMatrix();
                {
                    if (gunType.useGLTFAnimation && animations.reloading) {
                        if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                            GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.PUMP, gunType.tacticalReloadGLTFAnimation, "tacreload", false, gunType.modelScale, model.pumpHandlePoint);
                        } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.PUMP, gunType.gLTFAnimation, "reload", false, gunType.modelScale, model.pumpHandlePoint);
                    } else {
                        model.applyPumpTransform(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing);
                    }
                    model.renderPump(f);
                    if (gripAttachment == null && model.gripIsOnPump)
                        model.renderDefaultGrip(f);
                    if (gadgetAttachment == null && model.gadgetIsOnPump)
                        model.renderDefaultGadget(f);
                    if (gripAttachment != null && model.gripIsOnPump)
                        model.renderAttachmentGrip(f);
                    if (gadgetAttachment != null && model.gadgetIsOnPump)
                        model.renderAttachmentGadget(f);
                }
                GL11.glPopMatrix();
            }

            // Render the alternate pump-action handle
            if (pumpAttachment == null) {
                GL11.glPushMatrix();
                {

                    GL11.glTranslatef(-(1 - Math.abs(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing)) * model.pumpHandleDistance, 0F, 0F);
                    float pumped = (animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing);
                    model.renderaltPump(f);
                    if (gripAttachment == null && model.gripIsOnPump)
                        model.renderDefaultGrip(f);
                    if (gadgetAttachment == null && model.gadgetIsOnPump)
                        model.renderDefaultGadget(f);
                    if (gripAttachment != null && model.gripIsOnPump)
                        model.renderAttachmentGrip(f);
                    if (gadgetAttachment != null && model.gadgetIsOnPump)
                        model.renderAttachmentGadget(f);
                }
                GL11.glPopMatrix();
            }

            if (animations.actionSoundPending) {
                animations.actionSoundPending = false;
                if (gunType.actionSound != null) {
                    Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.func_147673_a(FlansModResourceHandler.getSound(gunType.actionSound)));
                }
            }

            // Render the charge handle
            if (model.chargeHandleDistance != 0F) {
                GL11.glPushMatrix();
                {
                    GL11.glTranslatef(-(1 - Math.abs(animations.lastCharged + (animations.charged - animations.lastCharged) * smoothing)) * model.chargeHandleDistance, 0F, 0F);
                    model.renderCharge(f);
                }
                GL11.glPopMatrix();
            }

            // Render the minigun barrels
            if (gunType.mode == EnumFireMode.MINIGUN) {
                GL11.glPushMatrix();
                GL11.glTranslatef(model.minigunBarrelOrigin.x, model.minigunBarrelOrigin.y, model.minigunBarrelOrigin.z);
                GL11.glRotatef(animations.minigunBarrelRotation, 1F, 0F, 0F);
                GL11.glTranslatef(-model.minigunBarrelOrigin.x, -model.minigunBarrelOrigin.y, -model.minigunBarrelOrigin.z);
                model.renderMinigunBarrel(f);
                GL11.glPopMatrix();
            }

            // Render the cocking handle

            // Render the revolver barrel
            GL11.glPushMatrix();
            {
                GL11.glTranslatef(model.revolverFlipPoint.x, model.revolverFlipPoint.y, model.revolverFlipPoint.z);
                GL11.glRotatef(reloadRotate * model.revolverFlipAngle, 1F, 0F, 0F);
                GL11.glTranslatef(-model.revolverFlipPoint.x, -model.revolverFlipPoint.y, -model.revolverFlipPoint.z);
                if (gunType.useGLTFAnimation && animations.reloading) {
                    if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                        GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.REVOLVER_BARREL, gunType.tacticalReloadGLTFAnimation, "tacreload", false, gunType.modelScale, model.revolverFlipPoint);
                    } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.REVOLVER_BARREL, gunType.gLTFAnimation, "reload", false, gunType.modelScale, model.revolverFlipPoint);
                }
                model.renderRevolverBarrel(f);
            }
            GL11.glPopMatrix();

            // Render the revolver2 barrel
            GL11.glPushMatrix();
            {
                GL11.glTranslatef(model.revolverFlipPoint.x, model.revolverFlipPoint.y, model.revolverFlipPoint.z);
                GL11.glRotatef(reloadRotate * model.revolverFlipAngle, -1F, 0F, 0F);
                GL11.glTranslatef(-model.revolverFlipPoint.x, -model.revolverFlipPoint.y, -model.revolverFlipPoint.z);
                model.renderRevolver2Barrel(f);
            }
            GL11.glPopMatrix();

            //渲染额外弹匣
            if(gunType.renderExtraAmmo && animations.reloading){
                GL11.glPushMatrix();

                if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                    GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.EXTRA_AMMO, gunType.tacticalReloadGLTFAnimation, "tacreload", false, gunType.modelScale);
                } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.EXTRA_AMMO, gunType.gLTFAnimation, "reload", false, gunType.modelScale);

                model.renderExtraAmmo(f);
                GL11.glPopMatrix();
            }


            //----------------------------------------------------------------------------------------------------------渲染弹匣逻辑
            // Render the clip
            GL11.glPushMatrix();
            {
                boolean shouldRender = true;

                EnumAnimationType anim = model.animationType;
                if (gripAttachment != null && gunType.getSecondaryFire(item))
                    anim = gripAttachment.model.secondaryAnimType;

                float tiltGunTime = model.tiltGunTime, unloadClipTime = model.unloadClipTime, loadClipTime = model.loadClipTime;
                if (gripAttachment != null && gunType.getSecondaryFire(item)) {
                    tiltGunTime = gripAttachment.model.tiltGunTime;
                    unloadClipTime = gripAttachment.model.unloadClipTime;
                    loadClipTime = gripAttachment.model.loadClipTime;
                }

                // Check to see if the ammo should be rendered first
                switch (anim) {
                    case END_LOADED:
                    case BACK_LOADED: {
                        // The incoming round is a reload prop, even before server ammo sync.
                        if (empty && !(animations.reloading
                                && rtype == ItemRenderType.EQUIPPED_FIRST_PERSON))
                            shouldRender = false;
                        break;
                    }
                    default:
                        break;
                }

                // If it should be rendered, do the transformations required
                if (shouldRender && animations.reloading && Minecraft.getMinecraft().gameSettings.thirdPersonView == 0) {
                    // Calculate the amount of tilt required for the reloading animation

                    float clipPosition = 0F;
                    if (effectiveReloadAnimationProgress > tiltGunTime && effectiveReloadAnimationProgress < tiltGunTime + unloadClipTime)
                        clipPosition = (effectiveReloadAnimationProgress - tiltGunTime) / unloadClipTime;
                    if (effectiveReloadAnimationProgress >= tiltGunTime + unloadClipTime && effectiveReloadAnimationProgress < tiltGunTime + unloadClipTime + loadClipTime)
                        clipPosition = 1F - (effectiveReloadAnimationProgress - (tiltGunTime + unloadClipTime)) / loadClipTime;
                    float loadOnlyClipPosition = Math.max(0F, Math.min(1F, 1F - ((effectiveReloadAnimationProgress - tiltGunTime) / (unloadClipTime + loadClipTime))));

                    // Rotate/translate the AMMO dependent on the animation type

                    //播放GLTF换弹动画
                    if (gunType.useGLTFAnimation) {
                        if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                            GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.AMMO, gunType.tacticalReloadGLTFAnimation, "tacreload", false, gunType.modelScale, model.revolverFlipPoint);
                        } else GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.AMMO, gunType.gLTFAnimation, "reload", false, gunType.modelScale, model.revolverFlipPoint);

                    } else {
                        switch (anim) {
                            case BREAK_ACTION:
                            case CUSTOMBREAK_ACTION: {
                                if (model.ammoIsOnBreakAction) {
                                    GL11.glTranslatef(model.barrelBreakPoint.x, model.barrelBreakPoint.y, model.barrelBreakPoint.z);
                                    GL11.glRotatef(reloadRotate * -model.breakAngle, 0F, 0F, 1F);
                                    GL11.glTranslatef(-model.barrelBreakPoint.x, -model.barrelBreakPoint.y, -model.barrelBreakPoint.z);
                                    GL11.glTranslatef(-model.breakActionAmmoDistance * clipPosition * 1 / gunType.modelScale, 0F, 0F);
                                } else {
                                    if (effectiveReloadAnimationProgress < 0.5 && model.stagedReload) {
                                        GL11.glRotatef(model.rotateClipVertical * clipPosition, 0F, 0F, 1F);
                                        GL11.glRotatef(model.rotateClipHorizontal * clipPosition, 0F, 1F, 0F);
                                        GL11.glRotatef(model.tiltClip * clipPosition, 1F, 0F, 0F);
                                        GL11.glTranslatef(model.translateClip.x * clipPosition * 1 / gunType.modelScale, model.translateClip.y * clipPosition * 1 / gunType.modelScale, model.translateClip.z * clipPosition * 1 / gunType.modelScale);
                                        break;
                                    } else if (effectiveReloadAnimationProgress > 0.5 && model.stagedReload) {
                                        GL11.glRotatef(model.stagedrotateClipVertical * clipPosition, 0F, 0F, 1F);
                                        GL11.glRotatef(model.stagedrotateClipHorizontal * clipPosition, 0F, 1F, 0F);
                                        GL11.glRotatef(model.stagedtiltClip * clipPosition, 1F, 0F, 0F);
                                        GL11.glTranslatef(model.stagedtranslateClip.x * clipPosition * 1 / gunType.modelScale, model.stagedtranslateClip.y * clipPosition * 1 / gunType.modelScale, model.stagedtranslateClip.z * clipPosition * 1 / gunType.modelScale);
                                        break;
                                    } else {
                                        GL11.glRotatef(model.rotateClipVertical * clipPosition, 0F, 0F, 1F);
                                        GL11.glRotatef(model.rotateClipHorizontal * clipPosition, 0F, 1F, 0F);
                                        GL11.glRotatef(model.tiltClip * clipPosition, 1F, 0F, 0F);
                                        GL11.glTranslatef(model.translateClip.x * clipPosition * 1 / gunType.modelScale, model.translateClip.y * clipPosition * 1 / gunType.modelScale, model.translateClip.z * clipPosition * 1 / gunType.modelScale);
                                        break;
                                    }
                                }
                                break;
                            }
                            case REVOLVER:
                            case CUSTOMREVOLVER: {
                                GL11.glTranslatef(model.revolverFlipPoint.x, model.revolverFlipPoint.y, model.revolverFlipPoint.z);
                                GL11.glRotatef(reloadRotate * model.revolverFlipAngle, 1F, 0F, 0F);
                                GL11.glTranslatef(-model.revolverFlipPoint.x, -model.revolverFlipPoint.y, -model.revolverFlipPoint.z);
                                GL11.glTranslatef(-1F * clipPosition * 1 / gunType.modelScale, 0F, 0F);
                                break;
                            }
                            case REVOLVER2:
                            case CUSTOMREVOLVER2: {
                                GL11.glTranslatef(model.revolver2FlipPoint.x, model.revolver2FlipPoint.y, model.revolver2FlipPoint.z);
                                GL11.glRotatef(reloadRotate * model.revolver2FlipAngle, -1F, 0F, 0F);
                                GL11.glTranslatef(-model.revolver2FlipPoint.x, -model.revolver2FlipPoint.y, -model.revolver2FlipPoint.z);
                                GL11.glTranslatef(-1F * clipPosition * 1 / gunType.modelScale, 0F, 0F);
                                break;
                            }
                            case BOTTOM_CLIP:
                            case CUSTOMBOTTOM_CLIP: {
                                GL11.glRotatef(-180F * clipPosition, 0F, 0F, 1F);
                                GL11.glRotatef(60F * clipPosition, 1F, 0F, 0F);
                                GL11.glTranslatef(0.5F * clipPosition * 1 / gunType.modelScale, 0F, 0F);
                                break;
                            }
                            case PISTOL_CLIP:
                            case CUSTOMPISTOL_CLIP: {
                                GL11.glRotatef(-90F * clipPosition * clipPosition, 0F, 0F, 1F);
                                GL11.glTranslatef(0F, -1F * clipPosition * 1 / gunType.modelScale, 0F);
                                break;
                            }
                            case ALT_PISTOL_CLIP:
                            case CUSTOMALT_PISTOL_CLIP: {
                                GL11.glRotatef(5F * clipPosition, 0F, 0F, 1F);
                                GL11.glTranslatef(0F, -3F * clipPosition * 1 / gunType.modelScale, 0F);
                                break;
                            }
                            case SIDE_CLIP:
                            case CUSTOMSIDE_CLIP: {
                                GL11.glRotatef(180F * clipPosition, 0F, 1F, 0F);
                                GL11.glRotatef(60F * clipPosition, 0F, 1F, 0F);
                                GL11.glTranslatef(0.5F * clipPosition * 1 / gunType.modelScale, 0F, 0F);
                                break;
                            }
                            case BULLPUP:
                            case CUSTOMBULLPUP: {
                                GL11.glRotatef(-150F * clipPosition, 0F, 0F, 1F);
                                GL11.glRotatef(60F * clipPosition, 1F, 0F, 0F);
                                GL11.glTranslatef(1F * clipPosition * 1 / gunType.modelScale,
                                        -0.5F * clipPosition * 1 / gunType.modelScale, 0F);
                                break;
                            }
                            case P90:
                            case CUSTOMP90: {
                                GL11.glRotatef(-15F * reloadRotate * reloadRotate, 0F, 0F, 1F);
                                GL11.glTranslatef(0F, 0.075F * reloadRotate, 0F);
                                GL11.glTranslatef(-2F * clipPosition * 1 / gunType.modelScale, -0.3F * clipPosition * 1 / gunType.modelScale, 0.5F * clipPosition * 1 / gunType.modelScale);
                                break;
                            }
                            case RIFLE: {
                                float ammoPosition = clipPosition * getNumBulletsInReload(animations, gripAttachment, gunType, item);
                                int bulletNum = MathHelper.floor_float(ammoPosition);
                                float bulletProgress = ammoPosition - bulletNum;

                                GL11.glRotatef(bulletProgress * 15F, 0F, 1F, 0F);
                                GL11.glRotatef(bulletProgress * 15F, 0F, 0F, 1F);
                                GL11.glTranslatef(bulletProgress * -1F * 1 / gunType.modelScale, 0F, bulletProgress * 0.5F * 1 / gunType.modelScale);
                                break;
                            }
                            case CUSTOMRIFLE: {
                                float maxBullets = getNumBulletsInReload(animations, gripAttachment, gunType, item);
                                float ammoPosition = clipPosition * maxBullets;
                                int bulletNum = MathHelper.floor_float(ammoPosition);
                                float bulletProgress = ammoPosition - bulletNum;

                                if (animations.localPlayerReload && gunType.getNumAmmoItemsInGun(item) > 1
                                        && gunType.bulletInsert != null && animations.lastBulletReload != -2) {
                                    if (maxBullets == 2 && animations.lastBulletReload != -1) {
                                        int time = (int) (animations.reloadAnimationTime / maxBullets);
                                        Minecraft.getMinecraft().getSoundHandler().playDelayedSound(PositionedSoundRecord.func_147674_a(FlansModResourceHandler.getSound(gunType.bulletInsert), 1.0F), time);
                                        animations.lastBulletReload = -1;
                                    } else if ((bulletNum == (int) maxBullets || bulletNum == animations.lastBulletReload - 1)) {
                                        animations.lastBulletReload = bulletNum;
                                        Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(FlansModResourceHandler.getSound(gunType.bulletInsert), 1.0F));
                                    }

                                    if ((ammoPosition < 0.03 && bulletProgress > 0)) {
                                        animations.lastBulletReload = -2;
                                        Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(FlansModResourceHandler.getSound(gunType.bulletInsert), 1.0F));
                                    }
                                }

                                GL11.glRotatef(bulletProgress * model.rotateClipVertical, 0F, 1F, 0F);
                                GL11.glRotatef(bulletProgress * model.rotateClipHorizontal, 0F, 0F, 1F);
                                GL11.glRotatef(bulletProgress * model.tiltClip, 1F, 0F, 0F);
                                GL11.glTranslatef(bulletProgress * model.translateClip.x / gunType.modelScale, bulletProgress * model.translateClip.y / gunType.modelScale, bulletProgress * model.translateClip.z / gunType.modelScale);
                                break;
                            }
                            case RIFLE_TOP:
                            case CUSTOMRIFLE_TOP: {
                                float ammoPosition = clipPosition * getNumBulletsInReload(animations, gripAttachment, gunType, item);
                                int bulletNum = MathHelper.floor_float(ammoPosition);
                                float bulletProgress = ammoPosition - bulletNum;

                                GL11.glRotatef(bulletProgress * 55F, 0F, 1F, 0F);
                                GL11.glRotatef(bulletProgress * 95F, 0F, 0F, 1F);
                                GL11.glTranslatef(bulletProgress * -0.1F * 1 / gunType.modelScale, bulletProgress * 1F * 1 / gunType.modelScale, bulletProgress * 0.5F * 1 / gunType.modelScale);

                                break;
                            }

                            case SHOTGUN:
                            case STRIKER:
                            case CUSTOMSHOTGUN:
                            case CUSTOMSTRIKER: {
                                float maxBullets = getNumBulletsInReload(animations, gripAttachment, gunType, item);
                                float ammoPosition = clipPosition * maxBullets;
                                int bulletNum = MathHelper.floor_float(ammoPosition);
                                float bulletProgress = ammoPosition - bulletNum;

                                if (maxBullets > 1) {
                                    if (animations.localPlayerReload && gunType.getNumAmmoItemsInGun(item) > 1
                                            && gunType.bulletInsert != null && animations.lastBulletReload != -2) {
                                        if (maxBullets == 2 && animations.lastBulletReload != -1) {
                                            int time = (int) (animations.reloadAnimationTime / maxBullets);
                                            Minecraft.getMinecraft().getSoundHandler().playDelayedSound(PositionedSoundRecord.func_147674_a(FlansModResourceHandler.getSound(gunType.bulletInsert), 1.0F), time);
                                            animations.lastBulletReload = -1;
                                        } else if ((bulletNum == (int) maxBullets || bulletNum == animations.lastBulletReload - 1)) {
                                            animations.lastBulletReload = bulletNum;
                                            Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord
                                                    .func_147674_a(FlansModResourceHandler.getSound(gunType.bulletInsert), 1.0F));
                                        }

                                        if ((ammoPosition < 0.03 && bulletProgress > 0)) {
                                            animations.lastBulletReload = -2;
                                            Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord
                                                    .func_147674_a(FlansModResourceHandler.getSound(gunType.bulletInsert), 1.0F));
                                        }
                                    }
                                }


                                GL11.glRotatef(bulletProgress * -30F, 0F, 0F, 1F);
                                GL11.glTranslatef(bulletProgress * -0.5F * 1 / gunType.modelScale, bulletProgress * -1F * 1 / gunType.modelScale, 0F);

                                break;
                            }
                            case CUSTOM: {
                                // Staged reload allows you to change the animation route half way through
                                if (effectiveReloadAnimationProgress < 0.5 && model.stagedReload) {
                                    GL11.glRotatef(model.rotateClipVertical * clipPosition, 0F, 0F, 1F);
                                    GL11.glRotatef(model.rotateClipHorizontal * clipPosition, 0F, 1F, 0F);
                                    GL11.glRotatef(model.tiltClip * clipPosition, 1F, 0F, 0F);
                                    GL11.glTranslatef(model.translateClip.x * clipPosition * 1 / gunType.modelScale, model.translateClip.y * clipPosition * 1 / gunType.modelScale, model.translateClip.z * clipPosition * 1 / gunType.modelScale);
                                    break;
                                } else if (effectiveReloadAnimationProgress > 0.5 && model.stagedReload) {
                                    GL11.glRotatef(model.stagedrotateClipVertical * clipPosition, 0F, 0F, 1F);
                                    GL11.glRotatef(model.stagedrotateClipHorizontal * clipPosition, 0F, 1F, 0F);
                                    GL11.glRotatef(model.stagedtiltClip * clipPosition, 1F, 0F, 0F);
                                    GL11.glTranslatef(model.stagedtranslateClip.x * clipPosition * 1 / gunType.modelScale, model.stagedtranslateClip.y * clipPosition * 1 / gunType.modelScale, model.stagedtranslateClip.z * clipPosition * 1 / gunType.modelScale);
                                    break;
                                } else {
                                    GL11.glRotatef(model.rotateClipVertical * clipPosition, 0F, 0F, 1F);
                                    GL11.glRotatef(model.rotateClipHorizontal * clipPosition, 0F, 1F, 0F);
                                    GL11.glRotatef(model.tiltClip * clipPosition, 1F, 0F, 0F);
                                    GL11.glTranslatef(model.translateClip.x * clipPosition * 1 / gunType.modelScale, model.translateClip.y * clipPosition * 1 / gunType.modelScale, model.translateClip.z * clipPosition * 1 / gunType.modelScale);
                                    break;
                                }
                            }
                            case END_LOADED:
                            case CUSTOMEND_LOADED: {
                                float dYaw = (loadOnlyClipPosition > 0.5F ? loadOnlyClipPosition * 2F - 1F : 0F);

                                GL11.glRotatef(-45F * dYaw, 0F, 0F, 1F);
                                GL11.glTranslatef(-getEndLoadedDistance(gripAttachment, gunType, item) * dYaw, -0.5F * dYaw, 0F);

                                float xDisplacement = (loadOnlyClipPosition < 0.5F ? loadOnlyClipPosition * 2F : 1F);
                                GL11.glTranslatef(getEndLoadedDistance(gripAttachment, gunType, item) * xDisplacement, 0F, 0F);
                                break;
                            }
                            case BACK_LOADED:
                            case CUSTOMBACK_LOADED: {
                                float dYaw = (loadOnlyClipPosition > 0.5F ? loadOnlyClipPosition * 2F - 1F : 0F);
                                // GL11.glRotatef(-45F * dYaw, 0F, 0F, 1F);
                                GL11.glTranslatef(getEndLoadedDistance(gripAttachment, gunType, item) * dYaw, -0.5F * dYaw, 0F);

                                float xDisplacement = (loadOnlyClipPosition < 0.5F ? loadOnlyClipPosition * 2F : 1F);
                                GL11.glTranslatef(-getEndLoadedDistance(gripAttachment, gunType, item) * xDisplacement, 0F, 0F);
                            }

                            default:
                                break;
                        }
                    }
                }

                if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON && model.hasArms && FlansMod.armsEnable) {
                    Minecraft mc = Minecraft.getMinecraft();
                    renderAnimArm(mc.thePlayer, model, gunType, animations);
                }

                renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(gunType.getPaintjob(item.getItemDamage())));

                if (shouldRender) {
                    if (gripAttachment != null && gunType.getSecondaryFire(item))
                        renderAttachmentAmmo(f, gripAttachment, model, gripAttachment.getPaintjob(gripItemStack.getItemDamage()), gunType.getPaintjob(item.getItemDamage()));
                    else
                        model.renderAmmo(f);
                }
                // Renders fullammo model for 2nd half of reload animation
                if (effectiveReloadAnimationProgress > 0.5)
                    model.renderfullAmmo(f);
            }
            GL11.glPopMatrix();

            // Render a static model of the ammo NOT being reloaded
            GL11.glPushMatrix();
            {
                if (gunType.getSecondaryFire(item))
                    model.renderAmmo(f);
                else if (gripAttachment != null && !gunType.getSecondaryFire(item))
                    renderAttachmentAmmo(f, gripAttachment, model, gripAttachment.getPaintjob(gripItemStack.getItemDamage()), gunType.getPaintjob(item.getItemDamage()));
            }
            GL11.glPopMatrix();

            //----------------------------------------------------------------------------------------------------------渲染弹壳
            //Render casing ejection
            if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON && FlansMod.casingEnable && gunType.casingModel != null && !gunType.getSecondaryFire(item)) {
                ModelCasing casing = gunType.casingModel;
                GL11.glPushMatrix();
                {
                    float casingProg = (animations.lastCasingStage + (animations.casingStage - animations.lastCasingStage) * smoothing) / model.casingAnimTime;
                    if (casingProg >= 1)
                        casingProg = 0;
                    float moveX = model.casingAnimDistance.x + (animations.casingRandom.x * model.casingAnimSpread.x);
                    float moveY = model.casingAnimDistance.y + (animations.casingRandom.y * model.casingAnimSpread.y);
                    float moveZ = model.casingAnimDistance.z + (animations.casingRandom.z * model.casingAnimSpread.z);
                    GL11.glScalef(model.caseScale, model.caseScale, model.caseScale);
                    GL11.glTranslatef(model.casingAttachPoint.x + (casingProg * moveX), model.casingAttachPoint.y + (casingProg * moveY), model.casingAttachPoint.z + (casingProg * moveZ));
                    GL11.glRotatef(casingProg * 180, model.casingRotateVector.x, model.casingRotateVector.y, model.casingRotateVector.z);
                    renderEngine.bindTexture(FlansModResourceHandler.getAuxiliaryTexture(gunType.casingTexture));
                    casing.renderCasing(f);
                    renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(gunType.getPaintjob(item.getItemDamage())));
                }
                GL11.glPopMatrix();
            }
        }
        GL11.glPopMatrix();

        // Render attachment models
        renderAttachments(item, gunType, f, model, animations, reloadRotate, rtype);
        // Release
        GL11.glPopMatrix();
        } finally {
            endFirstPersonScopeProjection(scopeProjectionAdjusted);
        }
    }

    private static Vector3f pistolDotMount(GunType gun, ModelGun model, IScope scope) {
        if (!(scope instanceof AttachmentType) || gun.modelString == null) return null;
        AttachmentType sight = (AttachmentType) scope;
        if (sight.pictureInPicture || sight.getDotOverlayTexture() == null || sight.model == null
                || sight.model.reticleLensOutline == null || sight.model.reticleLensOutline.length < 6) return null;
        // Several rifles also use PISTOL_CLIP, and the NP22 uses CUSTOM.
        switch (gun.modelString) {
            case "BFMCpack.NP22": return NP22_DOT_MOUNT;
            case "BFMCpack.QSZ92": return QSZ92_DOT_MOUNT;
            case "BFMCpack.M93R": return M93R_DOT_MOUNT;
            case "BFMCpack.44Magnum": return MAGNUM_DOT_MOUNT;
            case "BFMCpack.G17":
            case "BFMCpack.G18":
            case "BFMCpack.M9":
            case "BFMCpack.M45A1":
            case "BFMCpack.MP443":
            case "BFMCpack.APS":
            case "BFMCpack.Compact45":
            case "BFMCpack.J941":
            case "BFMCpack.DEAGLE44":
            case "BFMCpack.NRP357":
            case "lolipk.SWM327":
                return model.scopeAttachPoint;
            default: return null;
        }
    }

    private static void alignPistolDot(Matrix4f view, GunType gun, ModelGun model, AttachmentType sight,
                                       Vector3f mount, float zoom) {
        ModelAttachment optic = sight.model;
        float[] outline = optic.reticleLensOutline;
        float low = outline[0], high = low, left = outline[1], right = left;
        for (int i = 2; i + 1 < outline.length; i += 2) {
            low = Math.min(low, outline[i]);
            high = Math.max(high, outline[i]);
            left = Math.min(left, outline[i + 1]);
            right = Math.max(right, outline[i + 1]);
        }
        float scale = sight.modelScale / 16F;
        float x = mount.x * gun.modelScale + optic.reticleLensX * scale;
        float y = mount.y * gun.modelScale + (low + high) * 0.5F * scale;
        float z = mount.z * gun.modelScale + (left + right) * 0.5F * scale;
        // Include the attachment translation applied later in renderGun.
        if (model.gunOffset != 0F || optic.renderOffset != 0F || optic.coSightRenderOffset != 0F) {
            x += (model.gunOffsetX + optic.renderOffsetX) * zoom / 16F;
            y += (model.gunOffset - optic.renderOffset - (FlansMod.coSight ? optic.coSightRenderOffset : 0F)) * zoom / 16F;
            z += model.gunOffsetZ * zoom / 16F;
        }
        // Move the neutral aperture to the eye axis before sway and recoil.
        // Preserve pistol eye relief and the original sight's angular size.
        float progress = scopeAlignmentProgress(zoom);
        view.m30 -= (view.m00 * x + view.m10 * y + view.m20 * z + view.m30) * progress;
        view.m31 -= (view.m01 * x + view.m11 * y + view.m21 * z + view.m31) * progress;
        MODELVIEW_BUFFER.clear();
        view.store(MODELVIEW_BUFFER);
        MODELVIEW_BUFFER.flip();
        GL11.glLoadMatrix(MODELVIEW_BUFFER);
    }

    private void captureDotReticle(GunType gunType, ModelGun model, IScope scope) {
        MODELVIEW_BUFFER.clear();
        PROJECTION_BUFFER.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW_BUFFER);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION_BUFFER);
        Matrix4f view = new Matrix4f();
        view.load(MODELVIEW_BUFFER);
        Matrix4f projection = new Matrix4f();
        projection.load(PROJECTION_BUFFER);
        Vector3f mount = pistolDotMount(gunType, model, scope);
        if (mount == null) mount = model.scopeAttachPoint;
        Vector4f eye = Matrix4f.transform(view, new Vector4f(
                mount == null ? 0F : mount.x * gunType.modelScale,
                mount == null ? 0F : mount.y * gunType.modelScale,
                mount == null ? 0F : mount.z * gunType.modelScale, 1F), null);
        Matrix4f inverse = Matrix4f.invert(dotSwayDelta, null);
        if (inverse == null) return;
        eye = Matrix4f.transform(inverse, eye, eye);
        if (eye.z >= -ADS_SCOPE_NEAR_PLANE) return;
        // Existing packs align the neutral reticle to screen centre. Move that point
        // with the housing at the optic mount's depth, preserving authored zeroing.
        Vector4f point = Matrix4f.transform(dotSwayDelta, new Vector4f(0F, 0F, eye.z, 1F), null);
        point = Matrix4f.transform(projection, point, point);
        if (point.w <= 0F) return;
        dotReticleX = point.x / point.w;
        dotReticleY = point.y / point.w;
        dotReticleScope = scope;
    }

    /**
     * Lower only the near plane used while drawing close first-person ADS geometry.
     * The world has already rendered, and the projection is restored before
     * returning, so this cannot alter terrain/DH culling or the main shader camera.
     *
     * Both model PiP scopes and model + dot-overlay sights need this. The latter do
     * not participate in ThermalScopeEffect's PiP path, but can clip for the same
     * reason when their rear housing sits close to the eye.
     */
    private boolean beginFirstPersonScopeProjection(ItemRenderType renderType, IScope scope, boolean closeBareAds) {
        if (renderType != ItemRenderType.EQUIPPED_FIRST_PERSON || scope == null
                || zoomProgress <= 0.7F
                || (!closeBareAds && !ThermalScopeEffect.usesModelScopeLens(scope)
                && scope.getDotOverlayTexture() == null)) {
            return false;
        }

        int previousMatrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();

        PROJECTION_BUFFER.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION_BUFFER);

        float m10 = PROJECTION_BUFFER.get(10);
        float m11 = PROJECTION_BUFFER.get(11);
        float m14 = PROJECTION_BUFFER.get(14);
        float m15 = PROJECTION_BUFFER.get(15);

        // Standard OpenGL perspective matrix. Leave unusual/orthographic projections
        // untouched rather than guessing at shader-pack-specific matrix layouts.
        if (Math.abs(m11 + 1F) < 0.01F && Math.abs(m15) < 0.01F
                && Math.abs(m10 - 1F) > 0.00001F) {
            float currentNear = m14 / (m10 - 1F);
            if (currentNear > ADS_SCOPE_NEAR_PLANE) {
                if (Math.abs(m10 + 1F) < 0.00001F) {
                    // Infinite-far projection: m10 == -1 and m14 == -2 * near.
                    PROJECTION_BUFFER.put(14, -2F * ADS_SCOPE_NEAR_PLANE);
                } else {
                    float farPlane = m14 / (m10 + 1F);
                    if (farPlane > ADS_SCOPE_NEAR_PLANE) {
                        float denominator = farPlane - ADS_SCOPE_NEAR_PLANE;
                        PROJECTION_BUFFER.put(10,
                                -(farPlane + ADS_SCOPE_NEAR_PLANE) / denominator);
                        PROJECTION_BUFFER.put(14,
                                -(2F * farPlane * ADS_SCOPE_NEAR_PLANE) / denominator);
                    }
                }
                PROJECTION_BUFFER.position(0);
                PROJECTION_BUFFER.limit(16);
                GL11.glLoadMatrix(PROJECTION_BUFFER);
            }
        }

        GL11.glMatrixMode(previousMatrixMode);
        return true;
    }

    private void endFirstPersonScopeProjection(boolean adjusted) {
        if (!adjusted) {
            return;
        }
        int previousMatrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(previousMatrixMode);
    }

    private void renderAttachments(ItemStack item, GunType gunType, float f, ModelGun model, GunAnimations animations, float reloadRotate, ItemRenderType rtype) {

        // Get all the attachments that we may need to render
        AttachmentType scopeAttachment = gunType.getScope(item);
        AttachmentType barrelAttachment = gunType.getBarrel(item);
        AttachmentType stockAttachment = gunType.getStock(item);
        AttachmentType gripAttachment = gunType.getGrip(item);
        AttachmentType gadgetAttachment = gunType.getGadget(item);
        AttachmentType slideAttachment = gunType.getSlide(item);
        AttachmentType pumpAttachment = gunType.getPump(item);
        AttachmentType accessoryAttachment = gunType.getAccessory(item);

        ItemStack scopeItemStack = gunType.getScopeItemStack(item);
        ItemStack barrelItemStack = gunType.getBarrelItemStack(item);
        ItemStack stockItemStack = gunType.getStockItemStack(item);
        ItemStack gripItemStack = gunType.getGripItemStack(item);
        ItemStack gadgetItemStack = gunType.getGadgetItemStack(item);
        ItemStack slideItemStack = gunType.getSlideItemStack(item);
        ItemStack pumpItemStack = gunType.getPumpItemStack(item);
        ItemStack accessoryItemStack = gunType.getAccessoryItemStack(item);

        // Render static attachments
        // Scope
        if (scopeAttachment != null) {
            GL11.glPushMatrix();
            {
                Vector3f scopeMount = rtype == ItemRenderType.EQUIPPED && model.thirdPersonScopeAttachPoint != null
                        ? model.thirdPersonScopeAttachPoint : model.scopeAttachPoint;
                if (rtype == ItemRenderType.EQUIPPED_FIRST_PERSON) {
                    Vector3f dotMount = pistolDotMount(gunType, model, scopeAttachment);
                    if (dotMount != null) scopeMount = dotMount;
                }
                preRenderAttachment(scopeAttachment, scopeItemStack, scopeMount, gunType, f);

                //TODO
                if (model.scopeIsOnBreakAction && animations.reloading) {
                    if (gunType.useGLTFAnimation) {
                        if(animations.tacticalReload && gunType.useTacticalReloadAnimation){
                            GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.BREAK_ACTION, gunType.tacticalReloadGLTFAnimation,
                                    "tacreload",
                                    false, gunType.modelScale,
                                    new Vector3f(model.barrelBreakPoint.x - model.scopeAttachPoint.x + 2,
                                            model.barrelBreakPoint.y - model.scopeAttachPoint.y,
                                            model.barrelBreakPoint.z - model.scopeAttachPoint.z));
                        } else {
                            GLTFAnimationController.playAnimation(effectiveReloadAnimationProgress, EnumAnimationPart.BREAK_ACTION, gunType.gLTFAnimation,
                                    "reload",
                                    false, gunType.modelScale,
                                    new Vector3f(model.barrelBreakPoint.x - model.scopeAttachPoint.x + 2,
                                            model.barrelBreakPoint.y - model.scopeAttachPoint.y,
                                            model.barrelBreakPoint.z - model.scopeAttachPoint.z));
                        }
                    } else {
                        GL11.glTranslatef(
                                model.barrelBreakPoint.x - model.scopeAttachPoint.x + 2,
                                model.barrelBreakPoint.y - model.scopeAttachPoint.y,
                                model.barrelBreakPoint.z - model.scopeAttachPoint.z
                        );
                        GL11.glRotatef(reloadRotate * -model.breakAngle, 0F, 0F, 1F);
                        GL11.glTranslatef(
                                -model.barrelBreakPoint.x + model.scopeAttachPoint.x - 2,
                                -model.barrelBreakPoint.y + model.scopeAttachPoint.y,
                                -model.barrelBreakPoint.z + model.scopeAttachPoint.z
                        );
                    }
                }
                if (model.scopeIsOnSlide)
                    GL11.glTranslatef(-(animations.lastGunSlide + (animations.gunSlide - animations.lastGunSlide) * smoothing) * model.gunSlideDistance, 0F, 0F);
                postRenderAttachment(scopeAttachment, scopeItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }

        // Grip
        if (gripAttachment != null) {
            GL11.glPushMatrix();
            {
                preRenderAttachment(gripAttachment, gripItemStack, model.gripAttachPoint, gunType, f);
                if (model.gripIsOnPump)
                    GL11.glTranslatef(-(1 - Math.abs(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing)) * model.pumpHandleDistance, 0F, 0F);
                postRenderAttachment(gripAttachment, gripItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }

        // Barrel
        if (barrelAttachment != null) {
            GL11.glPushMatrix();
            {
                preRenderAttachment(barrelAttachment, barrelItemStack, model.barrelAttachPoint, gunType, f);
                postRenderAttachment(barrelAttachment, barrelItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }

        // Stock
        if (stockAttachment != null) {
            GL11.glPushMatrix();
            {
                preRenderAttachment(stockAttachment, stockItemStack, model.stockAttachPoint, gunType, f);
                postRenderAttachment(stockAttachment, stockItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }

        // Slide
        if (slideAttachment != null && !gunType.getSecondaryFire(item)) {
            GL11.glPushMatrix();
            {
                preRenderAttachment(slideAttachment, slideItemStack, model.slideAttachPoint, gunType, f);
                GL11.glTranslatef(-(animations.lastGunSlide + (animations.gunSlide - animations.lastGunSlide) * smoothing) * model.gunSlideDistance, 0F, 0F);
                postRenderAttachment(slideAttachment, slideItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }

        // Gadget
        if (gadgetAttachment != null) {
            boolean opposite = gunType.isGadgetOnOppositeRail(item);
            if (opposite) GL11.glPushAttrib(GL11.GL_POLYGON_BIT);
            GL11.glPushMatrix();
            try {
                preRenderAttachment(gadgetAttachment, gadgetItemStack, model.getGadgetAttachPoint(opposite), gunType, f);
                if (model.gadgetIsOnPump)
                    GL11.glTranslatef(-(1 - Math.abs(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing)) * model.pumpHandleDistance, 0F, 0F);
                if (opposite) {
                    // Reflect the housing and emitter together, keeping face culling correct.
                    GL11.glScalef(1F, 1F, -1F);
                    GL11.glFrontFace(GL11.glGetInteger(GL11.GL_FRONT_FACE) == GL11.GL_CCW ? GL11.GL_CW : GL11.GL_CCW);
                }
                postRenderAttachment(gadgetAttachment, gadgetItemStack, f, rtype);
            } finally {
                GL11.glPopMatrix();
                if (opposite) GL11.glPopAttrib();
            }
        }

        // Accessory
        if (accessoryAttachment != null) {
            GL11.glPushMatrix();
            {
                preRenderAttachment(accessoryAttachment, accessoryItemStack, model.accessoryAttachPoint, gunType, f);
                postRenderAttachment(accessoryAttachment, accessoryItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }

        // Pump
        if (pumpAttachment != null) {
            GL11.glPushMatrix();
            {
                preRenderAttachment(pumpAttachment, pumpItemStack, model.pumpAttachPoint, gunType, f);
                GL11.glTranslatef(-(1 - Math.abs(animations.lastPumped + (animations.pumped - animations.lastPumped) * smoothing)) * model.pumpHandleDistance, 0F, 0F);
                postRenderAttachment(pumpAttachment, pumpItemStack, f, rtype);
            }
            GL11.glPopMatrix();
        }
    }

    /**
     * Clean up some redundant code
     */
    private void preRenderAttachment(AttachmentType attachment, ItemStack stack, Vector3f model, GunType type, float f) {
        Paintjob paintjob = attachment.getPaintjob(stack.getItemDamage());
        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(paintjob));
        GL11.glTranslatef(model.x * type.modelScale, model.y * type.modelScale, model.z * type.modelScale);
        float attachmentScale = attachment.modelScale;
        if (attachment.type == EnumAttachmentType.sights && type.model instanceof ModelSketchfabGun)
            attachmentScale *= 0.65F;
        GL11.glScalef(attachmentScale, attachmentScale, attachmentScale);
    }

    private void postRenderAttachment(AttachmentType attachment, ItemStack stack, float f, ItemRenderType type) {
        Paintjob paintjob = attachment.getPaintjob(stack.getItemDamage());
        ModelAttachment model = attachment.model;
        if (model != null) {
            if (type == ItemRenderType.EQUIPPED || type == ItemRenderType.EQUIPPED_FIRST_PERSON)
                AttachmentLightRenderer.renderEmitter(attachment, model, renderedGun, attachmentOwner, f,
                        type == ItemRenderType.EQUIPPED_FIRST_PERSON, renderedLaserPose, smoothing);
            // The active PiP image owns this aperture. Drawing the old glass as well
            // leaves an extra surface that can overlap the housing at the lens edge.
            boolean showGlass = type != ItemRenderType.EQUIPPED_FIRST_PERSON
                    || attachment != FlansModClient.currentScope || !attachment.pictureInPicture
                    || attachment.thermalOnModel || !ThermalScopeEffect.isModelLensActive();
            if (showGlass && zoomProgress > 0.8F) renderZDepthModel(model, f, type);
            model.renderAttachment(f);
            if (showGlass && zoomProgress <= 0.8F) renderZDepthModel(model, f, type);

			if (type == ItemRenderType.EQUIPPED_FIRST_PERSON) {
				if (dotSwayDelta != null && attachment == FlansModClient.currentScope
						&& !ThermalScopeEffect.usesModelScopeLens(attachment)) {
					DotReticleLens.capture(attachment, model, f);
				}
				renderPictureInPictureLens(attachment, f);
			}
        }

        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(paintjob));
    }

	private void renderPictureInPictureLens(AttachmentType attachment, float scale) {
		if (!attachment.pictureInPicture || attachment.thermalOnModel
				|| !ThermalScopeEffect.isModelLensActive()) {
			return;
		}
		renderPictureInPictureLens(attachment.pictureInPictureX, attachment.pictureInPictureY,
				attachment.pictureInPictureZ, attachment.pictureInPictureRadius, scale);
	}

	private void alignPictureInPictureScope(GunType gunType, ModelGun model,
			IScope scope, float zoom) {
		if (!ThermalScopeEffect.usesModelScopeLens(scope) || zoom <= 0.7F) {
			return;
		}

		float lensX;
		float lensY;
		float lensZ;
		float lensRadius;
		boolean preserveLensDepth = false;
		// Build the rear-lens position in gun render coordinates. Including the gun's
		// attachment point here automatically accounts for rails and risers.
		if (scope instanceof AttachmentType) {
			AttachmentType attachment = (AttachmentType)scope;
			if (!attachment.pictureInPicture || attachment.model == null
					|| model.scopeAttachPoint == null) {
				return;
			}

			float alignmentX = 0F;
			float alignmentY = 0F;
			float alignmentZ = 0F;
			if (model.gunOffset != 0F || attachment.model.renderOffset != 0F
					|| attachment.model.coSightRenderOffset != 0F) {
				alignmentX = (model.gunOffsetX + attachment.model.renderOffsetX) * zoom / 16F;
				alignmentY = (-attachment.model.renderOffset + model.gunOffset) * zoom / 16F;
				if (FlansMod.coSight) {
					alignmentY -= attachment.model.coSightRenderOffset * zoom / 16F;
				}
				alignmentZ = model.gunOffsetZ * zoom / 16F;
			}

			float attachmentScale = attachment.modelScale / 16F;
			if (model instanceof ModelSketchfabGun && attachment.type == EnumAttachmentType.sights)
				attachmentScale *= 0.65F;
			lensX = alignmentX + model.scopeAttachPoint.x * gunType.modelScale
					+ attachment.pictureInPictureX * attachmentScale;
			lensY = alignmentY + model.scopeAttachPoint.y * gunType.modelScale
					+ attachment.pictureInPictureY * attachmentScale;
			lensZ = alignmentZ + model.scopeAttachPoint.z * gunType.modelScale
					+ attachment.pictureInPictureZ * attachmentScale;
			lensRadius = attachment.pictureInPictureRadius * attachmentScale;
		} else if (scope instanceof GunType) {
			GunType scopedGun = (GunType)scope;
			if (!scopedGun.pictureInPicture) {
				return;
			}
			float gunScale = gunType.modelScale / 16F;
			lensX = scopedGun.pictureInPictureX * gunScale;
			lensY = scopedGun.pictureInPictureY * gunScale;
			lensZ = scopedGun.pictureInPictureZ * gunScale;
			lensRadius = scopedGun.pictureInPictureRadius * gunScale;
			// Integral optics need screen-space centering, but their model-specific ADS
			// offsets already establish a usable distance. Preserve that depth so a
			// small lens does not pull the entire weapon into the camera.
			preserveLensDepth = !scopedGun.pictureInPictureAutoDepth;
		} else {
			return;
		}

		if (lensRadius <= 0F) {
			return;
		}

		MODELVIEW_BUFFER.clear();
		PROJECTION_BUFFER.clear();
		GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW_BUFFER);
		GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION_BUFFER);

		float m0 = MODELVIEW_BUFFER.get(0);
		float m1 = MODELVIEW_BUFFER.get(1);
		float m2 = MODELVIEW_BUFFER.get(2);
		float m4 = MODELVIEW_BUFFER.get(4);
		float m5 = MODELVIEW_BUFFER.get(5);
		float m6 = MODELVIEW_BUFFER.get(6);
		float m8 = MODELVIEW_BUFFER.get(8);
		float m9 = MODELVIEW_BUFFER.get(9);
		float m10 = MODELVIEW_BUFFER.get(10);

		float eyeX = m0 * lensX + m4 * lensY + m8 * lensZ + MODELVIEW_BUFFER.get(12);
		float eyeY = m1 * lensX + m5 * lensY + m9 * lensZ + MODELVIEW_BUFFER.get(13);
		float eyeZ = m2 * lensX + m6 * lensY + m10 * lensZ + MODELVIEW_BUFFER.get(14);
		float yRadius = lensRadius * (float)Math.sqrt(m4 * m4 + m5 * m5 + m6 * m6);
		float zRadius = lensRadius * (float)Math.sqrt(m8 * m8 + m9 * m9 + m10 * m10);
		float eyeRadius = (yRadius + zRadius) * 0.5F;
		// Perspective size is projectionScale * radius / distance. Pick the distance
		// from the physical lens radius so differently scaled optics appear consistent.
		float targetEyeZ = preserveLensDepth
				? eyeZ / Math.max(0.1F, model.scopedLensScale) : -Math.max(0.052F,
				Math.abs(PROJECTION_BUFFER.get(5)) * eyeRadius / PIP_TARGET_LENS_NDC_RADIUS);

		float determinant = m0 * (m5 * m10 - m9 * m6)
				- m4 * (m1 * m10 - m9 * m2)
				+ m8 * (m1 * m6 - m5 * m2);
		if (Math.abs(determinant) < 0.000001F) {
			return;
		}

		float dx = -eyeX;
		float dy = -eyeY;
		float dz = targetEyeZ - eyeZ;
		float inverse = 1F / determinant;
		// OpenGL post-multiplies local translations, so transform the desired
		// eye-space correction through the inverse model-view linear component.
		float localX = ((m5 * m10 - m9 * m6) * dx
				+ (m8 * m6 - m4 * m10) * dy
				+ (m4 * m9 - m8 * m5) * dz) * inverse;
		float localY = ((m9 * m2 - m1 * m10) * dx
				+ (m0 * m10 - m8 * m2) * dy
				+ (m8 * m1 - m0 * m9) * dz) * inverse;
		float localZ = ((m1 * m6 - m5 * m2) * dx
				+ (m4 * m2 - m0 * m6) * dy
				+ (m0 * m5 - m4 * m1) * dz) * inverse;

		float progress = scopeAlignmentProgress(zoom);
		GL11.glTranslatef(localX * progress, localY * progress, localZ * progress);
	}

	private void renderPictureInPictureLens(GunType gunType, float scale) {
		if (!gunType.pictureInPicture || !ThermalScopeEffect.isModelLensActive()) {
			return;
		}
		renderPictureInPictureLens(gunType.pictureInPictureX, gunType.pictureInPictureY,
				gunType.pictureInPictureZ, gunType.pictureInPictureRadius, scale);
	}

	private void renderPictureInPictureLens(float lensX, float lensY, float lensZ,
			float lensRadius, float scale) {

		ThermalScopeEffect.capturePostCompositeModelLensGeometry(
				lensX, lensY, lensZ, lensRadius, scale);
		int lensTexture = ThermalScopeEffect.getModelLensTexture();
		if (lensTexture < 0) {
			return;
		}

		// The same aperture filters primary HUD markers and positions the late
		// shader compositor, which follows the physical optic during ADS alignment.
		if (ThermalScopeEffect.usesPostCompositeModelLens()) {
			return;
		}

		int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
		int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		float previousBrightnessX = OpenGlHelper.lastBrightnessX;
		float previousBrightnessY = OpenGlHelper.lastBrightnessY;

		GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
		try {
			GL11.glDisable(GL11.GL_LIGHTING);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDisable(GL11.GL_BLEND);
			OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
					240F, 240F);
			OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
			GL11.glEnable(GL11.GL_TEXTURE_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, lensTexture);
			GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
			GL11.glPolygonOffset(-2F, -2F);
			GL11.glColor4f(1F, 1F, 1F, 1F);

			float x = lensX * scale;
			float centerY = lensY * scale;
			float centerZ = lensZ * scale;
			float radius = lensRadius * scale;
			GL11.glBegin(GL11.GL_TRIANGLE_FAN);
			GL11.glTexCoord2f(0.5F, 0.5F);
			GL11.glVertex3f(x, centerY, centerZ);
			for (int index = 0; index <= 32; index++) {
				double angle = Math.PI * 2D * index / 32D;
				float horizontal = (float)Math.cos(angle);
				float vertical = (float)Math.sin(angle);
				GL11.glTexCoord2f(0.5F + horizontal * 0.5F, 0.5F + vertical * 0.5F);
				GL11.glVertex3f(x, centerY + vertical * radius,
						centerZ + horizontal * radius);
			}
			GL11.glEnd();
		} finally {
			GL11.glPopAttrib();
			OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
					previousBrightnessX, previousBrightnessY);
			OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
			OpenGlHelper.setActiveTexture(previousActiveTexture);
		}
	}

    private void renderZDepthModel(ModelAttachment model, float f, ItemRenderType type) {
        if (model.zDepthModel == null || model.zDepthModel.length == 0) {
            return;
        }

        if (type != ItemRenderType.EQUIPPED_FIRST_PERSON) {
            model.renderZDepthModel(f);
            return;
        }

        boolean primaryColorOnly = ShaderRenderCompat.beginPrimaryColorOnly();
        GL11.glPushAttrib(GL11.GL_DEPTH_BUFFER_BIT);
        try {
            // This is translucent lens geometry, not the solid optic housing.
            // Preserve the view through the glass for attachment lights/lasers,
            // as well as shader-pack fog, water and horizon effects.
            GL11.glDepthMask(false);
            model.renderZDepthModel(f);
        } finally {
            GL11.glPopAttrib();
            ShaderRenderCompat.endPrimaryColorOnly(primaryColorOnly);
        }
    }

    /**
     * Load the attachment ammo model plus its texture
     */
    private void renderAttachmentAmmo(float f, AttachmentType grip, ModelGun model, Paintjob ammo, Paintjob otherAmmo) {
        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(ammo));
        GL11.glTranslatef(model.gripAttachPoint.x, model.gripAttachPoint.y, model.gripAttachPoint.z);
        grip.model.renderAttachmentAmmo(f);
        renderEngine.bindTexture(FlansModResourceHandler.getPaintjobTexture(otherAmmo));
    }

    /** Load the corresponding casing model and texture */
//	private void renderCasingModel(float f, AttachmentType grip, GunType gun, ItemStack gunStack)
//	{

//	}

    /**
     * Load the corresponding flash model and texture
     */
//	private void renderFlashModel()
//	{
//
//	}
    private void renderArms(EntityPlayer player, ModelGun model, GunType type, GunAnimations anim) {

    }

    private void renderFirstPersonArm(EntityPlayer player, ModelGun model, GunType gunType, GunAnimations anim) {
        Minecraft mc = Minecraft.getMinecraft();
        ModelBiped modelBipedMain = firstPersonArmModel;
        mc.renderEngine.bindTexture(mc.thePlayer.getLocationSkin());

        float f = 1.0F;
        GL11.glColor3f(f, f, f);
        modelBipedMain.onGround = 0.0F;

        //Render right arm
        GL11.glPushMatrix();
        {
            if(anim.reloading && gunType.useRightArmGLTFAnimation){
                if(anim.tacticalReload && gunType.useTacticalReloadAnimation){
                    RenderArms.renderGLTFRightArmReload(model.rightArmPos, model.rightArmRot, effectiveReloadAnimationProgress, gunType.tacticalReloadGLTFAnimation, "tacreload");
                } else RenderArms.renderGLTFRightArmReload(model.rightArmPos, model.rightArmRot, effectiveReloadAnimationProgress, gunType.gLTFAnimation, "reload");
            }
            else if (!anim.reloading && model.righthandPump) {
                RenderArms.renderArmPump(model, anim, smoothing, model.rightArmRot, model.rightArmPos);
            } else if (anim.charged < 0.9 && model.leftHandAmmo && model.rightHandCharge && anim.charged != -1.0F) {
                RenderArms.renderArmCharge(model, anim, smoothing, model.rightArmChargeRot, model.rightArmChargePos);
            } else if (anim.pumped < 0.9 && model.rightHandBolt && model.leftHandAmmo) {
                RenderArms.renderArmBolt(model, anim, smoothing, model.rightArmChargeRot, model.rightArmChargePos);
            } else if (!anim.reloading && !model.righthandPump) {
                if(gunType.useRightArmGLTFAnimation){
                    RenderArms.renderGLTFRightArmDefault(model, anim, smoothing, model.rightArmRot, model.rightArmPos);
                } else {
                    RenderArms.renderArmDefault(model, anim, smoothing, model.rightArmRot, model.rightArmPos);
                }
            } else {
                RenderArms.renderArmReload(model, anim, smoothing, model.rightArmReloadRot, model.rightArmReloadPos);
            }

            GL11.glScalef(model.rightArmScale.x, model.rightArmScale.y, model.rightArmScale.z);
            modelBipedMain.setRotationAngles(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0625F, player);
            modelBipedMain.bipedRightArm.offsetY = 0F;
            if (!model.rightHandAmmo) {
                modelBipedMain.bipedRightArm.render(0.0625F);
                renderFirstPersonArmour(player, true);
            }
        }
        GL11.glPopMatrix();

        //Render left arm
        GL11.glPushMatrix();
        {
            if(anim.reloading && gunType.useLeftArmGLTFAnimation){
                if(anim.tacticalReload && gunType.useTacticalReloadAnimation){
                    RenderArms.renderGLTFLeftArmReload(model.leftArmPos, model.leftArmRot, effectiveReloadAnimationProgress, gunType.tacticalReloadGLTFAnimation, "tacreload");
                } else RenderArms.renderGLTFLeftArmReload(model.leftArmPos, model.leftArmRot, effectiveReloadAnimationProgress, gunType.gLTFAnimation, "reload");
            }
            else if (!anim.reloading && model.lefthandPump) {
                RenderArms.renderArmPump(model, anim, smoothing, model.leftArmRot, model.leftArmPos);
            } else if (anim.charged < 0.9 && model.rightHandCharge && model.leftHandAmmo && anim.charged != -1.0F) {
                RenderArms.renderArmCharge(model, anim, smoothing, model.leftArmChargeRot, model.leftArmChargePos);
            } else if (anim.pumped < 0.9 && model.rightHandBolt && model.leftHandAmmo) {
                RenderArms.renderArmBolt(model, anim, smoothing, model.leftArmChargeRot, model.leftArmChargePos);
            } else if (!anim.reloading && !model.lefthandPump) {
                if(gunType.useLeftArmGLTFAnimation){
                    RenderArms.renderGLTFLeftArmDefault(model, anim, smoothing, model.leftArmRot, model.leftArmPos);
                } else {
                    RenderArms.renderArmDefault(model, anim, smoothing, model.leftArmRot, model.leftArmPos);
                }
            } else {
                RenderArms.renderArmReload(model, anim, smoothing, model.leftArmReloadRot, model.leftArmReloadPos);
            }

            GL11.glScalef(model.leftArmScale.x, model.leftArmScale.y, model.leftArmScale.z);
            modelBipedMain.bipedLeftArm.offsetY = 0F;
            if (!model.leftHandAmmo || (model.leftHandAmmoReloadOnly && !anim.reloading)) {
                modelBipedMain.bipedLeftArm.render(0.0625F);
                renderFirstPersonArmour(player, false);
            }
        }
        GL11.glPopMatrix();
    }

    private void renderAnimArm(EntityPlayer player, ModelGun model, GunType gunType, GunAnimations anim) {
        Minecraft mc = Minecraft.getMinecraft();
        ModelBiped modelBipedMain = firstPersonArmModel;
        mc.renderEngine.bindTexture(mc.thePlayer.getLocationSkin());
        GL11.glPushMatrix();
        GL11.glScalef(1 / gunType.modelScale, 1 / gunType.modelScale, 1 / gunType.modelScale);
        float f = 1.0F;
        GL11.glColor3f(f, f, f);
        modelBipedMain.onGround = 0.0F;
        GL11.glPushMatrix();
        float effectiveReloadAnimationProgress = anim.lastReloadAnimationProgress
                + (anim.reloadAnimationProgress - anim.lastReloadAnimationProgress) * smoothing;

        if(anim.reloading && gunType.useRightArmGLTFAnimation){
            if(anim.tacticalReload && gunType.useTacticalReloadAnimation){
                RenderArms.renderGLTFRightArmReload(model.rightArmPos, model.rightArmRot, effectiveReloadAnimationProgress, gunType.tacticalReloadGLTFAnimation, "tacreload");
            } else RenderArms.renderGLTFRightArmReload(model.rightArmPos, model.rightArmRot, effectiveReloadAnimationProgress, gunType.gLTFAnimation, "reload");
        }
        else if (anim.charged < 0.9 && model.rightHandCharge && model.rightHandAmmo && anim.charged != -1.0F) {
            RenderArms.renderArmPump(model, anim, smoothing, model.rightArmRot, model.rightArmPos);
        } else if (anim.pumped < 0.9 && model.rightHandBolt && model.rightHandAmmo) {
            RenderArms.renderArmBolt(model, anim, smoothing, model.rightArmChargeRot, model.rightArmChargePos);
        } else if (!anim.reloading) {
            if(gunType.useRightArmGLTFAnimation){
                RenderArms.renderGLTFRightArmDefault(model, anim, smoothing, model.rightArmRot, model.rightArmPos);
            } else {
                RenderArms.renderArmDefault(model, anim, smoothing, model.rightArmRot, model.rightArmPos);
            }
        } else {
            RenderArms.renderArmReload(model, anim, smoothing, model.rightArmReloadRot, model.rightArmReloadPos);
        }

        GL11.glScalef(model.rightArmScale.x, model.rightArmScale.y, model.rightArmScale.z);
        modelBipedMain.setRotationAngles(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0625F, player);
        modelBipedMain.bipedRightArm.offsetY = 0F;
        if (model.rightHandAmmo) {
            modelBipedMain.bipedRightArm.render(0.0625F);
            renderFirstPersonArmour(player, true);
        }
        GL11.glPopMatrix();

        GL11.glPushMatrix();

        if(anim.reloading && gunType.useLeftArmGLTFAnimation){
            if(anim.tacticalReload && gunType.useTacticalReloadAnimation){
                RenderArms.renderGLTFLeftArmReload(model.leftArmPos, model.leftArmRot, effectiveReloadAnimationProgress, gunType.tacticalReloadGLTFAnimation, "tacreload");
            } else RenderArms.renderGLTFLeftArmReload(model.leftArmPos, model.leftArmRot, effectiveReloadAnimationProgress, gunType.gLTFAnimation, "reload");
        }
        else if (anim.charged < 0.9 && model.leftHandCharge && model.leftHandAmmo && anim.charged != -1.0F) {
            RenderArms.renderArmCharge(model, anim, smoothing, model.leftArmChargeRot, model.leftArmChargePos);
        } else if (!anim.reloading && model.lefthandPump) {
            RenderArms.renderArmPump(model, anim, smoothing, model.leftArmRot, model.leftArmPos);
        } else if (!anim.reloading) {
            if(gunType.useLeftArmGLTFAnimation){
                RenderArms.renderArmDefault(model, anim, smoothing, model.leftArmRot, model.leftArmPos);
            } else {
                RenderArms.renderGLTFLeftArmDefault(model, anim, smoothing, model.leftArmRot, model.leftArmPos);
            }
        } else if (effectiveReloadAnimationProgress < 0.5 && model.stagedleftArmReloadPos.x != 0) {
            RenderArms.renderArmReload(model, anim, smoothing, model.leftArmReloadRot, model.leftArmReloadPos);
        } else if (effectiveReloadAnimationProgress > 0.5 && model.stagedleftArmReloadPos.x != 0) {
            RenderArms.renderArmReload(model, anim, smoothing, model.stagedleftArmReloadRot, model.stagedleftArmReloadPos);
        } else {
            RenderArms.renderArmReload(model, anim, smoothing, model.leftArmReloadRot, model.leftArmReloadPos);
        }

        GL11.glScalef(model.leftArmScale.x, model.leftArmScale.y, model.leftArmScale.z);
        modelBipedMain.bipedLeftArm.offsetY = 0F;
        if (model.leftHandAmmo && (!model.leftHandAmmoReloadOnly || anim.reloading)) {
            modelBipedMain.bipedLeftArm.render(0.0625F);
            renderFirstPersonArmour(player, false);
        }
        GL11.glPopMatrix();

        GL11.glPopMatrix();
    }

    private void renderFirstPersonArmour(EntityPlayer player, boolean right) {
        for (int slot = 2; slot >= 1; slot--) {
            ItemStack stack = player.inventory.armorInventory[slot];
            if (stack == null || !(stack.getItem() instanceof ItemTeamArmour)) {
                continue;
            }
            ItemTeamArmour armour = (ItemTeamArmour) stack.getItem();
            ModelCustomArmour model = armour.type.model;
            if (model == null) {
                continue;
            }
            ModelRenderer arm = right ? model.bipedRightArm : model.bipedLeftArm;
            ModelRendererTurbo[] parts = right ? model.rightArmModel : model.leftArmModel;
            if ((parts == null || parts.length == 0) &&
                    (arm.childModels == null || arm.childModels.isEmpty())) {
                continue;
            }
            renderEngine.bindTexture(armour.getArmorTextureLocation());
            GL11.glColor4f(1F, 1F, 1F, 1F);
            GL11.glPushAttrib(GL11.GL_POLYGON_BIT);
            try {
                if (slot == 1) {
                    // Vest shoulders can share a plane with uniform sleeves (notably CADPAT).
                    // Bias only this outer layer without changing its shape or the gun's depth state.
                    GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
                    GL11.glPolygonOffset(-1F, -1F);
                }
                if (model instanceof ModelGhillieBase) {
                    GL11.glPushMatrix();
                    GL11.glScalef(armour.type.modelScale, armour.type.modelScale, armour.type.modelScale);
                    ((ModelGhillieBase) model).renderFirstPersonSleeve(right,
                            right ? firstPersonArmModel.bipedRightArm : firstPersonArmModel.bipedLeftArm,
                            0.0625F);
                    GL11.glPopMatrix();
                } else if (parts != null && parts.length > 0) {
                    GL11.glPushMatrix();
                    GL11.glScalef(armour.type.modelScale, armour.type.modelScale, armour.type.modelScale);
                    model.render(parts, right ? firstPersonArmModel.bipedRightArm : firstPersonArmModel.bipedLeftArm,
                            0.0625F, armour.type.modelScale);
                    GL11.glPopMatrix();
                } else {
                    float x = arm.rotateAngleX, y = arm.rotateAngleY, z = arm.rotateAngleZ;
                    arm.rotateAngleX = arm.rotateAngleY = arm.rotateAngleZ = 0F;
                    GL11.glPushMatrix();
                    GL11.glScalef(armour.type.modelScale, armour.type.modelScale, armour.type.modelScale);
                    arm.render(0.0625F);
                    GL11.glPopMatrix();
                    arm.rotateAngleX = x;
                    arm.rotateAngleY = y;
                    arm.rotateAngleZ = z;
                }
            } finally {
                GL11.glPopAttrib();
            }
        }
        renderEngine.bindTexture(Minecraft.getMinecraft().thePlayer.getLocationSkin());
    }

    /**
     * Bridges the visible muzzle to the synchronized entity tracer without
     * predicting a separate projectile path.
     */
    private void renderMuzzleTracer(float flashScale, BulletType tracerAmmo) {
        boolean greenTracer = tracerAmmo.greenTracer;
        boolean blueTracer = tracerAmmo.blueTracer;
        float tracerScale = tracerAmmo.tracerScale;
        float length = 0.65F * tracerScale / Math.max(0.05F, Math.abs(flashScale));
        float glowRed = blueTracer || greenTracer ? 0F : 1F;
        float glowGreen = blueTracer ? 0.35F : (greenTracer ? 1F : 0F);
        float glowBlue = blueTracer ? 1F : 0F;
        float accentRed = blueTracer ? 0.08F : (greenTracer ? 0.22F : 1F);
        float coreGreen = blueTracer ? 0.72F : (greenTracer ? 1F : 0.22F);
        float coreBlue = blueTracer ? 1F : 0.08F;

        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            // The first-person shader program remains active here. Feed it valid
            // textured/lightmapped vertices so tracer rendering cannot poison hand state.
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
            GL11.glHint(GL11.GL_LINE_SMOOTH_HINT, GL11.GL_NICEST);
            renderEngine.bindTexture(blueTracer ? BLUE_TRACER_TEXTURE
                    : (greenTracer ? GREEN_TRACER_TEXTURE : RED_TRACER_TEXTURE));

            drawMuzzleTracerLine(length, 9F * tracerScale, glowRed, glowGreen, glowBlue, 0.12F);
            drawMuzzleTracerLine(length, 5F * tracerScale,
                    blueTracer ? 0.02F : (greenTracer ? 0.03F : 1F),
                    blueTracer ? 0.55F : (greenTracer ? 1F : 0.03F), glowBlue, 0.30F);
            drawMuzzleTracerLine(length, 2F * tracerScale, accentRed, coreGreen, coreBlue, 0.95F);
        } finally {
            GL11.glPopAttrib();
            GL11.glColor4f(1F, 1F, 1F, 1F);
        }
    }

    private BulletType getLoadedAmmo(ItemStack gunStack, GunType gunType) {
        ItemGun gun = (ItemGun)gunStack.getItem();
        for (int slot = 0; slot < gunType.getNumAmmoItemsInGun(gunStack); slot++) {
            ItemStack ammoStack = gun.getBulletItemStack(gunStack, slot);
            if (ammoStack != null && ammoStack.getItem() instanceof ItemBullet
                    && ammoStack.getItemDamage() < ammoStack.getMaxDamage()) {
                BulletType bulletType = ((ItemBullet)ammoStack.getItem()).type;
                return bulletType;
            }
        }
        for (ShootableType ammoType : gunType.ammo) {
            if (ammoType instanceof BulletType && ((BulletType)ammoType).internalProjectile) {
                return (BulletType)ammoType;
            }
        }
        return null;
    }

    private void drawMuzzleTracerLine(float length, float width,
                                      float red, float green, float blue, float alpha) {
        Tessellator tessellator = Tessellator.instance;
        GL11.glLineWidth(width);
        tessellator.startDrawing(GL11.GL_LINES);
        tessellator.setBrightness(15728880);
        tessellator.setColorRGBA_F(red, green, blue, alpha);
        tessellator.setNormal(0F, 1F, 0F);
        tessellator.addVertexWithUV(0F, 0F, 0F, 0.5D, 0.5D);
        tessellator.addVertexWithUV(length, 0F, 0F, 0.5D, 0.5D);
        tessellator.draw();
    }

    /**
     * Get the end loaded distance, based on ammo type to reload
     */
    private float getEndLoadedDistance(AttachmentType grip, GunType gun, ItemStack gunStack) {
        if (grip != null && gun.getSecondaryFire(gunStack))
            return grip.model.endLoadedAmmoDistance;
        else
            return gun.model.endLoadedAmmoDistance;
    }

    /**
     * Get the number of bullets to reload in animation, based on ammo type to
     * reload
     */

    private float getNumBulletsInReload(GunAnimations animations, AttachmentType grip, GunType gun, ItemStack gunStack) {
        // If this is a singles reload, we want to know the number of bullets already in the gun
        if (animations.singlesReload) {
            return animations.reloadAmmoCount;
        } else {
            return gun.model.numBulletsInReloadAnimation;

        }
		/*if (grip != null && gun.getSecondaryFire(gunStack))
			return grip.model.numBulletsInReloadAnimation;
		else
			return gun.model.numBulletsInReloadAnimation;*/
    }

    /**
     * Get the recoil distance, based on ammo type to reload
     */
    private float getRecoilDistance(AttachmentType grip, GunType gun, ItemStack gunStack) {
        if (grip != null && gun.getSecondaryFire(gunStack))
            return grip.model.recoilDistance;
        else
            return gun.getRecoilDistance(gunStack);
    }

    private float getRecoilDistanceHipFire(GunType gun, ItemStack gunStack) {
        return gun.getRecoilDistanceHipFire(gunStack);
    }

    /**
     * Get the recoil angle, based on ammo type to reload
     */
    private float getRecoilAngle(AttachmentType grip, GunType gun, ItemStack gunStack) {
        if (grip != null && gun.getSecondaryFire(gunStack))
            return grip.model.recoilAngle;
        else
            return gun.getRecoilAngle(gunStack);
    }

    private float getRecoilShakeDistance(GunType gun, ItemStack gunStack) {
        return gun.getShakeDistance(gunStack);
    }

    private float getRandomFloat(float min, float max) {
        return min + rand.nextFloat() * (max - min);
    }
}
