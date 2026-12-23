package com.flansmod.client;

import com.flansmod.client.gui.GuiDriveableController;
import com.flansmod.client.gui.GuiTeamScores;
import com.flansmod.client.model.RenderFlag;
import com.flansmod.client.model.RenderGun;
import com.flansmod.client.model.GunAnimations;
import com.flansmod.common.FlansMod;
import com.flansmod.common.NtmDoorCompatibility;
import com.flansmod.common.PlayerData;
import com.flansmod.common.PlayerHandler;
import com.flansmod.common.driveables.*;
import com.flansmod.common.driveables.mechas.EntityMecha;
import com.flansmod.common.guns.EntityShootable;
import com.flansmod.common.guns.EnumFireMode;
import com.flansmod.common.guns.FlashlightState;
import com.flansmod.common.guns.IScope;
import com.flansmod.common.guns.item.ItemGrenade;
import com.flansmod.common.guns.item.ItemGun;
import com.flansmod.common.guns.item.ItemShootable;
import com.flansmod.common.guns.type.AttachmentType;
import com.flansmod.common.guns.type.GunType;
import com.flansmod.common.guns.type.ShootableType;
import com.flansmod.common.network.PacketParticle;
import com.flansmod.common.network.PacketTeamInfo;
import com.flansmod.common.network.PacketZZZDoorUse;
import com.flansmod.common.teams.ArmourType;
import com.flansmod.common.teams.ItemTeamArmour;
import com.flansmod.common.teams.PlayerEquipmentInventory;
import com.flansmod.common.types.InfoType;
import com.flansmod.common.vector.Vector3f;
import com.flansmod.common.vector.Vector3i;
import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MouseHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

@SuppressWarnings({"unused", "WeakerAccess"})
public class TickHandlerClient implements IResourceManagerReloadListener {
    private static final float MAX_ALLOWED_GAMMA = 1F;
    public static final ResourceLocation offHand = new ResourceLocation("flansmod", "gui/offHand.png");
    public static final ResourceLocation aps = new ResourceLocation("flansmod", "gui/aps.png");
    public static final ResourceLocation tvm = new ResourceLocation("flansmod", "gui/TVM.png");
    private static final RenderItem itemRenderer = new RenderItem();
    private static final List<KillMessage> killMessages = new ArrayList<>();
    public static ArrayList<Vector3i> blockLightOverrides = new ArrayList<>();
    public static ArrayList<Vector3i> vehicleLightOverrides = new ArrayList<>();
    private static final Map<Integer, MuzzleFlash> muzzleFlashes = new HashMap<>();
    private static final Map<ChunkPosition, MuzzleFlashLight> muzzleFlashLights = new HashMap<>();
    private static final Set<ChunkPosition> muzzleFlashLightNeighbors = new HashSet<>();
    private static World muzzleFlashWorld;
    private static boolean retryMuzzleFlashPropagation;
    private static final int MUZZLE_FLASH_DURATION_TICKS = 3;
    private static final int MUZZLE_FLASH_LIGHT_LEVEL = 6;
    private static float localMuzzleFlashExposure;
    private static float localMuzzleFlashBaseLightExposure = -1F;
    private static final Random SCREEN_SHAKE_RANDOM = new Random();
    private static final long SHOT_SHAKE_DURATION_NANOS = 110000000L;
    private static final long EXPLOSION_SHAKE_DURATION_NANOS = SHOT_SHAKE_DURATION_NANOS * 2L;
    private static final float EXPLOSION_SHAKE_DEGREES_PER_SIZE = 0.35F;
    private static final float EXPLOSION_SHAKE_MAX_DEGREES = 10F;
    private static final float EXPLOSION_SHAKE_RANGE_BASE = 12F;
    private static final float EXPLOSION_SHAKE_RANGE_SCALE = 4F;
    private static final double EXPLOSION_SHAKE_RANGE_POWER = 0.75D;
    private static final float MCHELI_EXPLOSION_SHAKE_MAX_DEGREES = 12F;
    private static final float VANILLA_EXPLOSION_TINNITUS_RANGE = 10F;
    private static net.minecraft.client.audio.ISound activeTinnitus;
    private static long shotShakeStartNanos = Long.MIN_VALUE;
    private static long shotShakeDurationNanos = SHOT_SHAKE_DURATION_NANOS;
    private static float shotShakePitchAmplitude;
    private static float shotShakeYawAmplitude;
    private static boolean shotShakeApplied;
    private static Entity shotShakeViewEntity;
    private static float appliedShotShakePitch;
    private static float appliedShotShakeYaw;
    public static int lightOverrideRefreshRate = 5;
    public static int vehicleLightOverrideRefreshRate = 1;
    public static boolean enableDefaultCrossHair = true;
    public static boolean enableSprintCrossHair = true;
    public static boolean showVehicleCrossHair = false;
    public static boolean showKillMessages = true;
    public static float crosshairR = 1.0F;
    public static float crosshairG = 1.0F;
    public static float crosshairB = 1.0F;
    public static float crosshairA = 0.2F;
    public static float dotR = 1.0F;
    public static float dotG = 0.0F;
    public static float dotB = 0.0F;
    public static float dotA = 1.0F;
    public static boolean blackFlash = false;
    static ResourceLocation sprintCross = new ResourceLocation("flansmod", "textures/items/cross2.png");
    static ResourceLocation genericCross = new ResourceLocation("flansmod", "textures/items/cross.png");
    static ResourceLocation circleCross = new ResourceLocation("flansmod", "textures/items/cross3.png");
    static ResourceLocation grenadeCross = new ResourceLocation("flansmod", "textures/items/cross4.png");
    static ResourceLocation vehicleCross = new ResourceLocation("flansmod", "textures/items/cross5.png");
    static ResourceLocation flash = new ResourceLocation("flansmod", "gui/flash.png");
    static ResourceLocation flashBlack = new ResourceLocation("flansmod", "gui/flash2.png");
    private static final ResourceLocation[] BUILTIN_OVERLAYS = {
            offHand, aps, tvm, sprintCross, genericCross, circleCross, grenadeCross, vehicleCross, flash, flashBlack
    };
    private static final ClientTextureWarmup SCOPE_TEXTURES = new ClientTextureWarmup("FMUR scope texture decoder");
    private static GuiScreen guiDriveableController = null;
    int tickCount = 0;
    int tickCountFlash = 0;
    EntityPlayer entityPlayerFlash;
    private boolean isInFlash;
    private int flashTime;
    public static int apsMarkerTime;
    private int deathScreenDisplayWidth = -1;
    private int deathScreenDisplayHeight = -1;
    private boolean overlayReloadListenerRegistered;
    private IScope preloadedScope;
    private ArmourType preloadedHelmet;


    public TickHandlerClient() {
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
        if (Loader.isModLoaded("angelica")) {
            try {
                com.flansmod.client.compat.AngelicaZoomGuard.register();
            } catch (LinkageError | RuntimeException incompatible) {
                FlansMod.logger.warn("Angelica zoom controls unavailable", incompatible);
            }
        }
    }

    private void registerOverlayReloadListener(Minecraft mc) {
        if (overlayReloadListenerRegistered || mc.getTextureManager() == null) return;
        IResourceManager resources = mc.getResourceManager();
        if (resources instanceof IReloadableResourceManager) {
            // Registration invokes the listener immediately. The texture manager must be ready first.
            overlayReloadListenerRegistered = true;
            ((IReloadableResourceManager) resources).registerReloadListener(this);
        }
    }

    @Override
    public void onResourceManagerReload(IResourceManager resources) {
        TextureManager manager = Minecraft.getMinecraft().getTextureManager();
        if (manager == null) return;
        SCOPE_TEXTURES.reset();
        preloadedScope = null;
        preloadedHelmet = null;
        for (ResourceLocation overlay : BUILTIN_OVERLAYS) {
            ITextureObject loaded = manager.getTexture(overlay);
            if (loaded == null || loaded == TextureUtil.missingTexture) {
                manager.loadTexture(overlay, new SimpleTexture(overlay));
            }
        }
        for (GunType gun : GunType.guns.values()) preloadScope(manager, gun, false);
        for (AttachmentType attachment : AttachmentType.attachments) preloadScope(manager, attachment, false);
        for (ArmourType armour : ArmourType.armours) preloadOverlay(manager, armour.overlay, false);
    }

    private void preloadActiveOverlay(Minecraft mc) {
        if (mc.thePlayer == null || mc.currentScreen != null) return;
        TextureManager manager = mc.getTextureManager();
        IScope scope = FlansModClient.currentScope;
        if (scope != preloadedScope) {
            preloadedScope = scope;
            preloadScope(manager, scope, true);
        }
        ItemStack helmet = mc.thePlayer.inventory.armorInventory[3];
        ArmourType type = helmet != null && helmet.getItem() instanceof ItemTeamArmour
                ? ((ItemTeamArmour) helmet.getItem()).type : null;
        if (type != preloadedHelmet) {
            preloadedHelmet = type;
            if (type != null) preloadOverlay(manager, type.overlay, true);
        }
    }

    private static void preloadScope(TextureManager manager, IScope scope, boolean urgent) {
        if (scope == null) return;
        if (ThermalScopeEffect.usesModelScopeLens(scope)) {
            preloadOverlay(manager, ThermalScopeEffect.getPictureInPictureReticle(scope), urgent);
        } else {
            if (scope.hasZoomOverlay()) preloadOverlay(manager, scope.getZoomOverlay(), urgent);
            preloadOverlay(manager, scope.getDotOverlayTexture(), urgent);
        }
    }

    private static boolean preloadOverlay(TextureManager manager, String name, boolean urgent) {
        if (name == null || name.isEmpty()) return false;
        return SCOPE_TEXTURES.request(manager, FlansModResourceHandler.getScope(name), urgent);
    }

    static boolean bindScopeOverlay(Minecraft mc, String name) {
        if (!preloadOverlay(mc.getTextureManager(), name, true)) return false;
        mc.getTextureManager().bindTexture(FlansModResourceHandler.getScope(name));
        return true;
    }

    /**
     * 禁用着色器
     */
    public static void deactivateShader() {
        Minecraft.getMinecraft().getFramebuffer().unbindFramebuffer();
    }

    public static void addKillMessage(boolean headshot, InfoType infoType, int itmDmg, String killer, String killed) {
        for (KillMessage killMessage : killMessages) {
            killMessage.line++;
            if (killMessage.line > 10)
                killMessage.timer = 0;
        }
        killMessages.add(new KillMessage(headshot, infoType, itmDmg, killer, killed));
    }

    /** Starts a brief render-only camera impulse for the local player. */
    public static void triggerScreenShake(float degrees) {
        triggerScreenShake(degrees, SHOT_SHAKE_DURATION_NANOS);
    }

    public static void triggerExplosionScreenShake(float degrees) {
        if(degrees > 0F)
            triggerScreenShake(degrees, EXPLOSION_SHAKE_DURATION_NANOS);
    }

    public static void triggerExplosionScreenShake(EntityPlayer player, double x, double y, double z,
                                                   float explosionSize) {
        float distance = (float)Math.sqrt(player.getDistanceSq(x, y, z));
        triggerExplosionScreenShake(getExplosionScreenShakeDegrees(
                distance, explosionSize, getExplosionScreenShakeRange(explosionSize)));
    }

    public static void triggerMCHeliExplosionScreenShake(double x, double y, double z,
                                                         float explosionSize) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player != null && player.ridingEntity == null) {
            float distance = (float)Math.sqrt(player.getDistanceSq(x, y, z));
            triggerExplosionScreenShake(getExplosionScreenShakeDegreesFromAmplitude(
                    distance, getMCHeliExplosionShakeMaxDegrees(explosionSize),
                    getExplosionScreenShakeRange(explosionSize)));
        }
    }

    public static void triggerVanillaExplosionEffects(EntityPlayer player, double x, double y, double z,
                                                      float explosionSize) {
        float distance = (float)Math.sqrt(player.getDistanceSq(x, y, z));
        triggerExplosionScreenShake(getExplosionScreenShakeDegrees(
                distance, explosionSize, getExplosionScreenShakeRange(explosionSize)));
        if(distance <= VANILLA_EXPLOSION_TINNITUS_RANGE)
        {
            playTinnitus(PositionedSoundRecord.func_147673_a(
                    FlansModResourceHandler.getSound("flash")));
        }
    }

    public static void playTinnitus(net.minecraft.client.audio.ISound sound) {
        playTinnitus(Minecraft.getMinecraft().getSoundHandler(), sound);
    }

    static synchronized void playTinnitus(net.minecraft.client.audio.SoundHandler handler,
                                          net.minecraft.client.audio.ISound sound) {
        if (activeTinnitus != null && handler.isSoundPlaying(activeTinnitus)) return;
        activeTinnitus = sound;
        handler.playSound(sound);
    }

    private static float getExplosionScreenShakeRange(float explosionSize) {
        if (explosionSize <= 0F || Float.isNaN(explosionSize) || Float.isInfinite(explosionSize)) {
            return 0F;
        }
        // Larger blasts carry farther, but sub-linearly so ordinary explosive rounds stay local.
        return Math.min(PacketParticle.EXPLOSION_EFFECT_RANGE,
                EXPLOSION_SHAKE_RANGE_BASE + EXPLOSION_SHAKE_RANGE_SCALE
                        * (float)Math.pow(explosionSize, EXPLOSION_SHAKE_RANGE_POWER));
    }

    private static float getExplosionScreenShakeDegrees(float distance, float explosionSize,
                                                         float range) {
        if (explosionSize <= 0F || Float.isNaN(explosionSize) || Float.isInfinite(explosionSize)) {
            return 0F;
        }
        return getExplosionScreenShakeDegreesFromAmplitude(distance,
                Math.min(EXPLOSION_SHAKE_MAX_DEGREES,
                        explosionSize * EXPLOSION_SHAKE_DEGREES_PER_SIZE), range);
    }

    private static float getExplosionScreenShakeDegreesFromAmplitude(float distance, float maxDegrees,
                                                                      float range) {
        if (maxDegrees <= 0F || range <= 0F || distance >= range
                || Float.isNaN(distance) || Float.isInfinite(distance)) {
            return 0F;
        }
        float normalizedDistance = Math.max(0F, Math.min(1F, distance / range));
        float distanceFalloff = 1F - normalizedDistance;
        // Concussive effects fall away much faster than a linear interpolation with distance.
        distanceFalloff *= distanceFalloff;
        return maxDegrees * distanceFalloff;
    }

    private static float getMCHeliExplosionShakeMaxDegrees(float explosionSize) {
        if (explosionSize <= 0F || Float.isNaN(explosionSize) || Float.isInfinite(explosionSize)) {
            return 0F;
        }
        if (explosionSize <= 3F) {
            // MCHeli 20 mm and 30 mm HE rounds: always shake nearby, but only very subtly.
            return explosionSize * 0.12F;
        }
        if (explosionSize <= 5F) {
            // MCHeli 120 mm HE (size 5) remains clearly noticeable without a violent camera snap.
            return 0.36F + (explosionSize - 3F) * 1.07F;
        }
        if (explosionSize <= 20F) {
            return 2.5F + (explosionSize - 5F) * 0.25F;
        }
        // Large bombs stay imposing, but cap well below the old 50-degree camera impulse.
        return Math.min(MCHELI_EXPLOSION_SHAKE_MAX_DEGREES,
                6.25F + (explosionSize - 20F) * 0.1F);
    }

    private static void triggerScreenShake(float degrees, long durationNanos) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player != null && player.ridingEntity != null) {
            return;
        }
        shotShakeStartNanos = System.nanoTime();
        shotShakeDurationNanos = durationNanos;
        shotShakePitchAmplitude = (SCREEN_SHAKE_RANDOM.nextBoolean() ? 1F : -1F) * degrees;
        shotShakeYawAmplitude = (SCREEN_SHAKE_RANDOM.nextBoolean() ? 1F : -1F) * degrees;
    }

    public static void triggerShotScreenShake(float degrees) {
        triggerScreenShake(degrees);
    }

    private static void renderHeatBar(Minecraft mc, ItemStack gunStack, GunType gunType,
                                      int screenWidth, int screenHeight) {
        float heatRatio = MathHelper.clamp_float(ItemGun.getHeat(gunStack) / gunType.maxHeat, 0F, 1F);
        int lockoutTicks = ItemGun.getOverheatTicks(gunStack);
        float displayRatio = lockoutTicks > 0
                ? MathHelper.clamp_float(lockoutTicks / (float) gunType.overheatLockoutTicks, 0F, 1F)
                : heatRatio;
        int fade = Math.round(220F * heatRatio);
        int color = lockoutTicks > 0 ? 0xA0FF3030
                : 0xA0000000 | 0x00FF0000 | ((255 - fade) << 8) | (255 - fade);

        int top = drawCenterBar(screenWidth, screenHeight, displayRatio, color);

        if (lockoutTicks > 0) {
            if (!ItemGun.hasActiveCoolingAttempted(gunStack)) {
                int timingMarker = screenWidth / 2;
                Gui.drawRect(timingMarker, top - 1, timingMarker + 1, top + 5, 0xE0FFFFFF);
            }
            String label = String.format("OVERHEATED %.1fs", lockoutTicks / 20F);
            mc.fontRenderer.drawStringWithShadow(label,
                    screenWidth / 2 - mc.fontRenderer.getStringWidth(label) / 2,
                    top + 6, 0xC0FF5555);
        }
    }

    private static int drawCenterBar(int screenWidth, int screenHeight, float progress, int color) {
        int width = 54;
        int left = screenWidth / 2 - width / 2;
        int top = screenHeight / 2 + 13;
        int filled = Math.round((width - 2) * progress);
        Gui.drawRect(left, top, left + width, top + 4, 0x60000000);
        Gui.drawRect(left + 1, top + 1, left + 1 + filled, top + 3, color);
        return top;
    }

    private static void renderInjectorBars(Minecraft mc, int screenWidth, int screenHeight) {
        if (mc.gameSettings.hideGUI) return;
        PlayerData data = PlayerHandler.getPlayerData(mc.thePlayer);
        float remaining = data.getInjectorCooldownRemaining();
        float hold = ClientProxy.grenadeRenderer == null ? -1F : ClientProxy.grenadeRenderer.getInjectorHoldProgress(mc);
        if (remaining <= 0F && hold < 0F) return;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (remaining > 0F) {
                int bottom = screenHeight - 3;
                int top = bottom - (int)Math.ceil(16F * remaining);
                for (int slot = 0; slot < 9; slot++) {
                    ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
                    if (stack != null && stack.stackSize > 0 && stack.getItem() instanceof ItemGrenade
                            && ((ItemGrenade) stack.getItem()).isInjector()) {
                        int left = screenWidth / 2 - 88 + slot * 20;
                        Gui.drawRect(left, top, left + 16, bottom, 0x7FFFFFFF);
                    }
                }
            }
            if (hold >= 0F) {
                int pale = 255 - Math.round(220F * Math.max(0F, hold * 2F - 1F));
                drawCenterBar(screenWidth, screenHeight, hold, 0xA0FF0000 | (pale << 8) | pale);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    @SubscribeEvent
    public void clearInjectorCooldownOnDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().func_152344_a(() ->
                PlayerHandler.clientSideData.values().forEach(PlayerData::clearInjectorCooldown));
    }

    private static final int DOOR_REPLY_TICKS = 40;
    private static int aimClick;
    private static int aimTick;
    private static boolean aimPressed;
    private static boolean doorConsumedPress;
    private static DoorClick doorClick;

    private static final class DoorClick {
        final World world;
        final EntityPlayer player;
        final int slot;
        final Item gun;
        final int gunDamage;
        final int expiresAt;
        final AimType aimMode;
        boolean denied;

        DoorClick(Minecraft mc) {
            world = mc.theWorld;
            player = mc.thePlayer;
            slot = player.inventory.currentItem;
            ItemStack held = player.getHeldItem();
            gun = held.getItem();
            gunDamage = held.getItemDamage();
            expiresAt = aimTick + DOOR_REPLY_TICKS;
            aimMode = FlansModClient.aimType;
        }

        boolean matches(Minecraft mc) {
            if (mc.theWorld != world || mc.thePlayer != player || mc.currentScreen != null
                    || !mc.inGameHasFocus || player.inventory.currentItem != slot
                    || FlansModClient.aimType != aimMode || !sharesUseButton(mc)) return false;
            // Vanilla/WGCore can resync the stack on denial, replacing it and its NBT.
            ItemStack held = player.getHeldItem();
            return held != null && held.getItem() == gun && held.getItemDamage() == gunDamage;
        }
    }

    private static void updateAimInput(Minecraft mc) {
        aimTick++;
        aimPressed = false;
        if (FlansModClient.aimButton == null) return;
        int button = FlansModClient.aimButton.getButton();
        boolean held = Mouse.isButtonDown(button);
        if (!held) {
            doorConsumedPress = false;
            if (FlansModClient.aimType == AimType.HOLD) doorClick = null;
        }
        if (doorClick != null && (!doorClick.matches(mc)
                || ((!doorClick.denied || FlansModClient.aimType == AimType.TOGGLE)
                    && aimTick - doorClick.expiresAt >= 0))) {
            doorClick = null;
        }
        if (held && sharesUseButton(mc) && (doorConsumedPress || doorTarget(mc) != null)) {
            clearUseBinding(mc);
        }
    }

    private static boolean sharesUseButton(Minecraft mc) {
        return FlansModClient.aimButton != null
                && FlansModClient.aimButton.getButton() - 100 == mc.gameSettings.keyBindUseItem.getKeyCode();
    }

    private static MovingObjectPosition doorTarget(Minecraft mc) {
        MovingObjectPosition hit = mc.objectMouseOver;
        if (mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null
                || !ItemGun.canAim(mc.thePlayer.getHeldItem()) || hit == null
                || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK || hit.hitVec == null
                || hit.sideHit < 0 || hit.sideHit > 5) return null;
        return NtmDoorCompatibility.isDoor(mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ)) ? hit : null;
    }

    private static void clearUseBinding(Minecraft mc) {
        KeyBinding use = mc.gameSettings.keyBindUseItem;
        KeyBinding.setKeyBindState(use.getKeyCode(), false);
        while (use.isPressed()) {
            // Drain vanilla's queued presses as well as its held state.
        }
    }

    public static boolean isAimRequested(Minecraft mc, boolean toggle) {
        boolean denied = doorClick != null && doorClick.denied && doorClick.matches(mc);
        if (toggle) {
            if (denied) doorClick = null;
            return aimPressed || denied;
        }
        return Mouse.isButtonDown(FlansModClient.aimButton.getButton()) && (!doorConsumedPress || denied);
    }

    public static void onDoorUseResult(int click, boolean denied) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.func_152345_ab()) {
            mc.func_152344_a(() -> onDoorUseResult(click, denied));
            return;
        }
        if (click != aimClick || doorClick == null || aimTick - doorClick.expiresAt >= 0
                || !doorClick.matches(mc)) return;
        if (denied) doorClick.denied = true;
        else doorClick = null;
    }

    private static void handleAimMouse(Minecraft mc, MouseEvent event) {
        if (FlansModClient.aimButton == null || event.button != FlansModClient.aimButton.getButton()) return;
        if (!event.buttonstate) {
            doorConsumedPress = false;
            if (FlansModClient.aimType != AimType.TOGGLE) doorClick = null;
            return;
        }
        ++aimClick;
        doorClick = null;
        doorConsumedPress = false;
        if (mc.currentScreen != null || !mc.inGameHasFocus) return;
        aimPressed = true;
        if (!sharesUseButton(mc)) return;
        MovingObjectPosition hit = doorTarget(mc);
        if (hit == null) return;

        event.setCanceled(true);
        clearUseBinding(mc);
        doorConsumedPress = true;
        if (FlansModClient.currentScope == null) {
            aimPressed = false;
            // Sync the held slot before sending the click. The server runs the door interaction.
            mc.playerController.updateController();
            if (doorTarget(mc) != hit) return;
            doorClick = new DoorClick(mc);
            FlansMod.getPacketHandler().sendToServer(new PacketZZZDoorUse(aimClick, mc.thePlayer, hit));
        }
    }

    @SubscribeEvent
    public void eventHandler(MouseEvent event) {
        Minecraft minecraft = Minecraft.getMinecraft();
        handleAimMouse(minecraft, event);
        if (event.isCanceled()) return;
        EntityPlayer player = minecraft.thePlayer;
        if (player != null && minecraft.theWorld != null && minecraft.currentScreen == null
                && player.capabilities.isCreativeMode && event.buttonstate
                && event.button - 100 == minecraft.gameSettings.keyBindPickBlock.getKeyCode()
                && player.inventoryContainer instanceof PlayerEquipmentInventory.EquipmentContainerPlayer) {
            event.setCanceled(true);
            if (minecraft.objectMouseOver != null
                    && ForgeHooks.onPickBlock(minecraft.objectMouseOver, player, minecraft.theWorld)) {
                // Forge derives this ID from container size and is two slots late when
                // the equipment slots are appended, so resolve the real slot instead.
                Slot selectedSlot = player.inventoryContainer.getSlotFromInventory(
                        player.inventory, player.inventory.currentItem);
                if (selectedSlot != null) {
                    minecraft.playerController.sendSlotPacket(player.inventory.getCurrentItem(),
                            selectedSlot.slotNumber);
                }
            }
            return;
        }
        if (event.dwheel == 0 || player == null) return;
        ItemStack held = player.getHeldItem();
        if (held != null && held.getItem() instanceof ItemGun) {
            GunType gun = ((ItemGun) held.getItem()).type;
            IScope scope = FlansModClient.currentScope;
            if (scope != null && minecraft.currentScreen == null && player.ridingEntity == null
                    && gun.getCurrentScope(held) == scope && GameSettings.isKeyDown(KeyInputHandler.zoomSwitchKey)
                    && ScopeZoom.scroll(scope, event.dwheel, Loader.isModLoaded("lwjgl3ify"),
                            FlansMod.scopeZoomScrollSpeed)) {
                event.setCanceled(true);
                return;
            }
            if (gun.oneHanded && GameSettings.isKeyDown(minecraft.gameSettings.keyBindSneak))
                event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void eventHandler(RenderGameOverlayEvent event) {
        if (event.type == ElementType.CROSSHAIRS && event.isCancelable()) {
            Minecraft mc = Minecraft.getMinecraft();
            EntityPlayer player = mc.thePlayer;
            if (player != null) {
                ItemStack held = player.getHeldItem();
                if (FlashlightState.hasEnabledLaser(held)
                        || (held != null && held.getItem() instanceof ItemGun
                        && (!FlansMod.crosshairEnable || !((ItemGun) held.getItem()).type.showCrosshair
                        || FlansModClient.currentScope != null
                        || NightVisionGogglesEffect.getIntensity(mc, event.partialTicks) > 0.001F))) {
                    event.setCanceled(true);
                }
            }
        } else if (!event.isCancelable() && (event.type == ElementType.HELMET || event.type == ElementType.HOTBAR)) {
            renderHud(event, Minecraft.getMinecraft());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void renderVehicleThermal(RenderGameOverlayEvent.Pre event) {
        if (event.type == ElementType.ALL) {
            // The vehicle sensor is the scene behind the HUD, even if HELMET is skipped.
            ThermalScopeEffect.render(Minecraft.getMinecraft(), event.partialTicks, true);
        }
    }

    private void renderHud(RenderGameOverlayEvent event, Minecraft mc) {
        int i = event.resolution.getScaledWidth();
        int j = event.resolution.getScaledHeight();

        Tessellator tessellator = Tessellator.instance;

        //TODO
        if (event.type == ElementType.HELMET) {
            ThermalScopeEffect.render(mc, event.partialTicks, false);
            //Scopes and helmet overlays
            String overlayTexture = null;
            if (FlansModClient.currentScope != null && FlansModClient.currentScope.hasZoomOverlay()
                    && !ThermalScopeEffect.usesModelScopeLens(FlansModClient.currentScope)
                    && FMLClientHandler.instance().getClient().currentScreen == null
                    && FlansModClient.zoomProgress > 0.9F) {
                overlayTexture = FlansModClient.currentScope.getZoomOverlay();
            } else if (mc.thePlayer != null) {
                ItemStack stack = mc.thePlayer.inventory.armorInventory[3];
                if (stack != null && stack.getItem() instanceof ItemTeamArmour) {
                    overlayTexture = ((ItemTeamArmour) stack.getItem()).type.overlay;
                }
            }

            String dotTexture = null;
            if (FlansModClient.currentScope != null
                    && !ThermalScopeEffect.usesModelScopeLens(FlansModClient.currentScope)
                    && FMLClientHandler.instance().getClient().currentScreen == null
                    && FlansModClient.zoomProgress > 0.95F) {
                dotTexture = FlansModClient.currentScope.getDotOverlayTexture();
            }

            //绘制瞄具贴图
            if (bindScopeOverlay(mc, overlayTexture)) {
                FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                GL11.glEnable(3042 /* GL_BLEND */);
                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                GL11.glDepthMask(false);
                GL11.glBlendFunc(770, 771);
                GL11.glColor4f(1F, 1F, 1F, 1.0F);
                GL11.glDisable(3008 /* GL_ALPHA_TEST */);

                float shakeOffsetX = (float) (Math.abs(Math.sin(FlansModClient.playerRecoilPitch * 3)) * 20.0F);
                float shakeOffsetY = shakeOffsetX / 2.0F;

                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV((i / 2D - 2 * j) - shakeOffsetX, j + shakeOffsetY, -90D, 0.0D, 1.0D);
                tessellator.addVertexWithUV((i / 2D + 2 * j) + shakeOffsetX, j + shakeOffsetY, -90D, 1.0D, 1.0D);
                tessellator.addVertexWithUV((i / 2D + 2 * j) + shakeOffsetX, 0 - shakeOffsetY, -90D, 1.0D, 0.0D);
                tessellator.addVertexWithUV((i / 2D - 2 * j) - shakeOffsetX, 0 - shakeOffsetY, -90D, 0.0D, 0.0D);
                tessellator.draw();
                GL11.glDepthMask(true);
                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                GL11.glEnable(3008 /* GL_ALPHA_TEST */);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }
            ThermalScopeEffect.renderStatus(mc);

            //TVM
            if (FlansModClient.enabledCameraFollowBullet && FlansModClient.isBulletTrackingActive) {
                FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                GL11.glEnable(3042 /* GL_BLEND */);
                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                GL11.glDepthMask(false);
                GL11.glBlendFunc(770, 771);
                GL11.glColor4f(1F, 1F, 1F, 1.0F);
                GL11.glDisable(3008 /* GL_ALPHA_TEST */);
                mc.renderEngine.bindTexture(tvm);
                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV((i / 2D - 2 * j), j, -90D, 0.0D, 1.0D);
                tessellator.addVertexWithUV((i / 2D + 2 * j), j, -90D, 1.0D, 1.0D);
                tessellator.addVertexWithUV((i / 2D + 2 * j), 0, -90D, 1.0D, 0.0D);
                tessellator.addVertexWithUV((i / 2D - 2 * j), 0, -90D, 0.0D, 0.0D);
                tessellator.draw();
                GL11.glDepthMask(true);
                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                GL11.glEnable(3008 /* GL_ALPHA_TEST */);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }

            //瞄具准心
            if (dotTexture != null
                    && NightVisionGogglesEffect.getIntensity(mc, event.partialTicks) <= 0.001F) {
                renderScopeReticle(mc, i, j, dotTexture);
            }

            //载具准心
            if(mc.thePlayer != null && showVehicleCrossHair && enableDefaultCrossHair){
                FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                GL11.glEnable(3042 /* GL_BLEND */);
                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                GL11.glDepthMask(false);
                GL11.glBlendFunc(770, 771);
                GL11.glColor4f(crosshairR, crosshairG, crosshairB, crosshairA);
                GL11.glDisable(3008 /* GL_ALPHA_TEST */);

                mc.renderEngine.bindTexture(vehicleCross);
                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV((i / 2D - 2 * j), j, -90D, 0.0D, 1.0D);
                tessellator.addVertexWithUV((i / 2D + 2 * j), j, -90D, 1.0D, 1.0D);
                tessellator.addVertexWithUV((i / 2D + 2 * j), 0, -90D, 1.0D, 0.0D);
                tessellator.addVertexWithUV((i / 2D - 2 * j), 0, -90D, 0.0D, 0.0D);
                tessellator.draw();

                GL11.glDepthMask(true);
                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                GL11.glEnable(3008);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }

            //准心
            if (mc.thePlayer != null && mc.thePlayer.getCurrentEquippedItem() != null && mc.thePlayer.ridingEntity == null) {

                //手雷
                if (mc.thePlayer.getCurrentEquippedItem().getItem() instanceof ItemGrenade) {
                    ItemGrenade grenade = (ItemGrenade) mc.thePlayer.getCurrentEquippedItem().getItem();
                    if (enableDefaultCrossHair && !grenade.type.hideCrosshair) {

                        FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                        GL11.glEnable(3042 /* GL_BLEND */);
                        GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                        GL11.glDepthMask(false);
                        GL11.glBlendFunc(770, 771);
                        GL11.glColor4f(crosshairR, crosshairG, crosshairB, crosshairA);
                        GL11.glDisable(3008 /* GL_ALPHA_TEST */);

                        mc.renderEngine.bindTexture(grenadeCross);
                        tessellator.startDrawingQuads();
                        tessellator.addVertexWithUV((i / 2D - 2 * j), j, -90D, 0.0D, 1.0D);
                        tessellator.addVertexWithUV((i / 2D + 2 * j), j, -90D, 1.0D, 1.0D);
                        tessellator.addVertexWithUV((i / 2D + 2 * j), 0, -90D, 1.0D, 0.0D);
                        tessellator.addVertexWithUV((i / 2D - 2 * j), 0, -90D, 0.0D, 0.0D);
                        tessellator.draw();

                        GL11.glDepthMask(true);
                        GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                        GL11.glEnable(3008);
                        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                    }
                }

                //枪械
                else if (mc.thePlayer.getCurrentEquippedItem().getItem() instanceof ItemGun) {
                    ItemGun gun = (ItemGun) mc.thePlayer.getCurrentEquippedItem().getItem();
                    //冲刺时准心
                    if (mc.thePlayer.isSprinting()) {
                        if (enableSprintCrossHair && !gun.type.hideCrosshair
                                && !FlashlightState.hasEnabledLaser(mc.thePlayer.getHeldItem())) {

                            FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                            GL11.glEnable(3042 /* GL_BLEND */);
                            GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                            GL11.glDepthMask(false);
                            GL11.glBlendFunc(770, 771);
                            GL11.glColor4f(crosshairR, crosshairG, crosshairB, crosshairA);
                            GL11.glDisable(3008 /* GL_ALPHA_TEST */);

                            mc.renderEngine.bindTexture(sprintCross);
                            tessellator.startDrawingQuads();
                            tessellator.addVertexWithUV((i / 2D - 2 * j), j, -90D, 0.0D, 1.0D);
                            tessellator.addVertexWithUV((i / 2D + 2 * j), j, -90D, 1.0D, 1.0D);
                            tessellator.addVertexWithUV((i / 2D + 2 * j), 0, -90D, 1.0D, 0.0D);
                            tessellator.addVertexWithUV((i / 2D - 2 * j), 0, -90D, 0.0D, 0.0D);
                            tessellator.draw();

                            GL11.glDepthMask(true);
                            GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                            GL11.glEnable(3008);
                            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                        }
                    }

                    //腰射准心
                    else if (FlansModClient.zoomProgress < 0.3F
                            && NightVisionGogglesEffect.getIntensity(mc, event.partialTicks) <= 0.001F) {
                        if (enableDefaultCrossHair && !gun.type.hideCrosshair) {
                            renderHipFireCrosshair(mc, gun, i, j);
                        }
                    }
                }

            }


            //闪光弹
            if (FlansModClient.isInFlash) {
                float progress = FlansModClient.flashProgress;
                FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                GL11.glEnable(3042 /* GL_BLEND */);
                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                GL11.glDepthMask(false);
                GL11.glBlendFunc(770, 771);
                GL11.glColor4f(1F, 1F, 1F, progress);
                GL11.glDisable(3008 /* GL_ALPHA_TEST */);

                if(blackFlash){
                    mc.renderEngine.bindTexture(flashBlack);
                }
                else {
                    mc.renderEngine.bindTexture(flash);
                }

                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV(i / 2D - 2 * j, j, -90D, 0.0D, 1.0D);
                tessellator.addVertexWithUV(i / 2D + 2 * j, j, -90D, 1.0D, 1.0D);
                tessellator.addVertexWithUV(i / 2D + 2 * j, 0.0D, -90D, 1.0D, 0.0D);
                tessellator.addVertexWithUV(i / 2D - 2 * j, 0.0D, -90D, 0.0D, 0.0D);
                tessellator.draw();
                GL11.glDepthMask(true);
                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                GL11.glEnable(3008 /* GL_ALPHA_TEST */);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }

        }

        if (event.type == ElementType.HOTBAR && mc.thePlayer != null) {
            renderInjectorBars(mc, i, j);
            ItemStack heldStack = mc.thePlayer.inventory.getCurrentItem();
            if (heldStack != null && heldStack.getItem() instanceof ItemGun) {
                GunType heldGunType = ((ItemGun) heldStack.getItem()).type;
                if (heldGunType.useHeatSystem)
                    renderHeatBar(mc, heldStack, heldGunType, i, j);
            }
        }

        // Player ammo overlay
        if (event.type == ElementType.HOTBAR && FlansMod.bulletGuiEnable) {
            if (mc.thePlayer != null) {
                ItemStack stack = mc.thePlayer.inventory.getCurrentItem();
                if (stack != null && stack.getItem() instanceof ItemGun) {
                    ItemGun gunItem = (ItemGun) stack.getItem();
                    GunType gunType = gunItem.type;
                    if (!gunType.useHeatSystem && gunType.showAmmoHud && !gunType.ammo.isEmpty())
                        renderAmmoHud(mc, stack, gunItem, gunType, i, j);

                    //Render secondary gun
//                    PlayerData data = PlayerHandler.getPlayerData(mc.thePlayer, Side.CLIENT);
//                    if (gunType.oneHanded && data.offHandGunSlot != 0) {
//                        ItemStack offHandStack = mc.thePlayer.inventory.getStackInSlot(data.offHandGunSlot - 1);
//                        if (offHandStack != null && offHandStack.getItem() instanceof ItemGun) {
//                            GunType offHandGunType = ((ItemGun) offHandStack.getItem()).type;
//                            x = 0;
//                            for (int n = 0; n < offHandGunType.getNumAmmoItemsInGun(offHandStack); n++) {
//                                ItemStack bulletStack = ((ItemGun) offHandStack.getItem()).getBulletItemStack(offHandStack, n);
//                                if (bulletStack != null && bulletStack.getItem() != null && bulletStack.getItemDamage() < bulletStack.getMaxDamage()) {
//                                    //Find the string we are displaying next to the ammo item
//                                    String s = (bulletStack.getMaxDamage() - bulletStack.getItemDamage()) + "/" + bulletStack.getMaxDamage();
//                                    if (gunType.submode.length >= 2) {
//                                        s = s + "[" + gunType.getFireMode(offHandStack) + "]";
//                                    }
//                                    if (bulletStack.getMaxDamage() == 1)
//                                        s = "";
//
//                                    //Draw the slot and then move leftwards
//                                    RenderHelper.enableGUIStandardItemLighting();
//                                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
//                                    GL11.glEnable(GL12.GL_RESCALE_NORMAL);
//                                    OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240F, 240F);
//                                    drawSlotInventory(mc.fontRenderer, bulletStack, i / 2 - 32 - x, j - 65);
//                                    x += 16 + mc.fontRenderer.getStringWidth(s);
//
//                                    //Draw the string
//                                    GL11.glDisable(GL12.GL_RESCALE_NORMAL);
//                                    RenderHelper.disableStandardItemLighting();
//                                    mc.fontRenderer.drawString(s, i / 2 - 16 - x, j - 59, 0x000000);
//                                    mc.fontRenderer.drawString(s, i / 2 - 17 - x, j - 60, 0xffffff);
//                                }
//                            }
//                        }
//                    }

                }
            }

//            PacketTeamInfo teamInfo = FlansModClient.teamInfo;
//
//            if (teamInfo != null && FlansModClient.minecraft.thePlayer != null && (PacketTeamInfo.numTeams > 0 || !PacketTeamInfo.sortedByTeam) && PacketTeamInfo.getPlayerScoreData(FlansModClient.minecraft.thePlayer.getCommandSenderName()) != null) {
//                GL11.glEnable(3042 /* GL_BLEND */);
//                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
//                GL11.glDepthMask(false);
//                GL11.glBlendFunc(770, 771);
//                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
//                GL11.glDisable(3008 /* GL_ALPHA_TEST */);
//
//                mc.renderEngine.bindTexture(GuiTeamScores.texture);
//
//                tessellator.startDrawingQuads();
//                tessellator.addVertexWithUV(i / 2D - 43, 27, -90D, 85D / 256D, 27D / 256D);
//                tessellator.addVertexWithUV(i / 2D + 43, 27, -90D, 171D / 256D, 27D / 256D);
//                tessellator.addVertexWithUV(i / 2D + 43, 0D, -90D, 171D / 256D, 0D / 256D);
//                tessellator.addVertexWithUV(i / 2D - 43, 0D, -90D, 85D / 256D, 0D / 256D);
//                tessellator.draw();
//
//
//                boolean twoTeamMode = PacketTeamInfo.numTeams == 2 && PacketTeamInfo.sortedByTeam &&
//                        PacketTeamInfo.teamData.length == 2 && PacketTeamInfo.teamData[0] != null && PacketTeamInfo.teamData[1] != null
//                        && PacketTeamInfo.teamData[0].team != null && PacketTeamInfo.teamData[1].team != null;
//                //If we are in a two team gametype, draw the team scores at the top of the screen
//                if (twoTeamMode) {
//                    //Draw team 1 colour bit
//                    int colour = PacketTeamInfo.teamData[0].team.teamColour;
//                    GL11.glColor4f(((colour >> 16) & 0xff) / 256F, ((colour >> 8) & 0xff) / 256F, (colour & 0xff) / 256F, 1.0F);
//                    tessellator.startDrawingQuads();
//                    tessellator.addVertexWithUV(i / 2D - 43, 27, -90D, 0D / 256D, 125D / 256D);
//                    tessellator.addVertexWithUV(i / 2D - 19, 27, -90D, 24D / 256D, 125D / 256D);
//                    tessellator.addVertexWithUV(i / 2D - 19, 0D, -90D, 24D / 256D, 98D / 256D);
//                    tessellator.addVertexWithUV(i / 2D - 43, 0D, -90D, 0D / 256D, 98D / 256D);
//                    tessellator.draw();
//                    //Draw team 2 colour bit
//                    colour = PacketTeamInfo.teamData[1].team.teamColour;
//                    GL11.glColor4f(((colour >> 16) & 0xff) / 256F, ((colour >> 8) & 0xff) / 256F, (colour & 0xff) / 256F, 1.0F);
//                    tessellator.startDrawingQuads();
//                    tessellator.addVertexWithUV(i / 2D + 19, 27, -90D, 62D / 256D, 125D / 256D);
//                    tessellator.addVertexWithUV(i / 2D + 43, 27, -90D, 86D / 256D, 125D / 256D);
//                    tessellator.addVertexWithUV(i / 2D + 43, 0D, -90D, 86D / 256D, 98D / 256D);
//                    tessellator.addVertexWithUV(i / 2D + 19, 0D, -90D, 62D / 256D, 98D / 256D);
//                    tessellator.draw();
//
//                    GL11.glDepthMask(true);
//                    GL11.glEnable(2929 /* GL_DEPTH_TEST */);
//                    GL11.glEnable(3008 /* GL_ALPHA_TEST */);
//                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
//
//                    //Draw the team scores
//                    mc.fontRenderer.drawString(PacketTeamInfo.teamData[0].score + "", i / 2 - 35, 9, 0x000000);
//                    mc.fontRenderer.drawString(PacketTeamInfo.teamData[0].score + "", i / 2 - 36, 8, 0xffffff);
//                    mc.fontRenderer.drawString(PacketTeamInfo.teamData[1].score + "", i / 2 + 35 - mc.fontRenderer.getStringWidth(PacketTeamInfo.teamData[1].score + ""), 9, 0x000000);
//                    mc.fontRenderer.drawString(PacketTeamInfo.teamData[1].score + "", i / 2 + 34 - mc.fontRenderer.getStringWidth(PacketTeamInfo.teamData[1].score + ""), 8, 0xffffff);
//                }
//
//                mc.fontRenderer.drawString(PacketTeamInfo.gametype + "", i / 2 + 48, 9, 0x000000);
//                mc.fontRenderer.drawString(PacketTeamInfo.gametype + "", i / 2 + 47, 8, 0xffffff);
//                mc.fontRenderer.drawString(PacketTeamInfo.map + "", i / 2 - 47 - mc.fontRenderer.getStringWidth(PacketTeamInfo.map + ""), 9, 0x000000);
//                mc.fontRenderer.drawString(PacketTeamInfo.map + "", i / 2 - 48 - mc.fontRenderer.getStringWidth(PacketTeamInfo.map + ""), 8, 0xffffff);
//
//                int secondsLeft = PacketTeamInfo.timeLeft / 20;
//                int minutesLeft = secondsLeft / 60;
//                secondsLeft = secondsLeft % 60;
//                String timeLeft = minutesLeft + ":" + (secondsLeft < 10 ? "0" + secondsLeft : secondsLeft);
//                mc.fontRenderer.drawString(timeLeft, i / 2 - mc.fontRenderer.getStringWidth(timeLeft) / 2 - 1, 29, 0x000000);
//                mc.fontRenderer.drawString(timeLeft, i / 2 - mc.fontRenderer.getStringWidth(timeLeft) / 2, 30, 0xffffff);
//
//
//                GL11.glDepthMask(true);
//                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
//                GL11.glEnable(3008 /* GL_ALPHA_TEST */);
//                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
//                String playerUsername = FlansModClient.minecraft.thePlayer.getCommandSenderName();
//
//
//                PacketTeamInfo.PlayerScoreData pScoreData = PacketTeamInfo.getPlayerScoreData(playerUsername);
//                if (pScoreData != null) {
//                    mc.fontRenderer.drawString(pScoreData.score + "", i / 2 - 7, 1, 0x000000);
//                    mc.fontRenderer.drawString(pScoreData.kills + "", i / 2 - 7, 9, 0x000000);
//                    mc.fontRenderer.drawString(pScoreData.deaths + "", i / 2 - 7, 17, 0x000000);
//                }
//            }

            //击杀信息
            if(showKillMessages) {
                for (KillMessage killMessage : killMessages) {

                    String message = "\u00a7" + killMessage.killerName + (killMessage.headshot ? "          " : "     ") + "\u00a7" + killMessage.killedName;
                    FlansModClient.minecraft.fontRenderer.drawString(message, i - FlansModClient.minecraft.fontRenderer.getStringWidth(message) - 6, j - 32 - killMessage.line * 16, 16777215);

                    RenderHelper.enableGUIStandardItemLighting();
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                    GL11.glEnable(GL12.GL_RESCALE_NORMAL);
                    OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240F, 240F);
                    drawSlotInventory(FlansModClient.minecraft.fontRenderer, new ItemStack(killMessage.weapon.item, 1, killMessage.itemDamage), i - FlansModClient.minecraft.fontRenderer
                            .getStringWidth((killMessage.headshot ? "         " : "     ") + killMessage.killedName), j - 36 - killMessage.line * 16);
                    if (killMessage.headshot)
                        drawSlotInventory(FlansModClient.minecraft.fontRenderer, new ItemStack(FlansMod.crosshairsymbol), i - FlansModClient.minecraft.fontRenderer
                                .getStringWidth("     " + killMessage.killedName), j - 36 - killMessage.line * 16);
                    GL11.glDisable(3042 /*GL_BLEND*/);
                    RenderHelper.disableStandardItemLighting();
                }
            }

            ItemStack currentStack = mc.thePlayer.inventory.getCurrentItem();
            PlayerData data = PlayerHandler.getPlayerData(mc.thePlayer, Side.CLIENT);

            if (currentStack != null && currentStack.getItem() instanceof ItemGun && ((ItemGun) currentStack.getItem()).type.oneHanded) {
                mc.renderEngine.bindTexture(offHand);
                for (int n = 0; n < 9; n++) {
                    if (data.offHandGunSlot == n + 1) {
                        tessellator.startDrawingQuads();
                        tessellator.addVertexWithUV(i / 2D - 88 + 20 * n, j - 3, -90D, 16D / 64D, 16D / 32D);
                        tessellator.addVertexWithUV(i / 2D - 72 + 20 * n, j - 3, -90D, 32D / 64D, 16D / 32D);
                        tessellator.addVertexWithUV(i / 2D - 72 + 20 * n, j - 19, -90D, 32D / 64D, 0D / 32D);
                        tessellator.addVertexWithUV(i / 2D - 88 + 20 * n, j - 19, -90D, 16D / 64D, 0D / 32D);
                        tessellator.draw();
                    } else if (data.isValidOffHandWeapon(mc.thePlayer, n + 1)) {
                        tessellator.startDrawingQuads();
                        tessellator.addVertexWithUV(i / 2D - 88 + 20 * n, j - 3, -90D, 0D / 64D, 16D / 32D);
                        tessellator.addVertexWithUV(i / 2D - 72 + 20 * n, j - 3, -90D, 16D / 64D, 16D / 32D);
                        tessellator.addVertexWithUV(i / 2D - 72 + 20 * n, j - 19, -90D, 16D / 64D, 0D / 32D);
                        tessellator.addVertexWithUV(i / 2D - 88 + 20 * n, j - 19, -90D, 0D / 64D, 0D / 32D);
                        tessellator.draw();
                    }
                }
            }

            if(FlansModClient.dpsDisplay != 0) {
                mc.fontRenderer.drawString(String.format("DPS: %.1f", FlansModClient.dpsDisplay), 450, 200, 0xffffff, true);
            }


            //RenderHitCrossHair
//            if (FlansModClient.hitMarker) {
//                tickCount = 20;
//                FlansModClient.hitMarker = false;
//            }
            if(FlansModClient.apsMarker) {
                apsMarkerTime = 20;
                FlansModClient.apsMarker = false;
            }
//            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
//            ItemStack currentHeldItem = player.getCurrentEquippedItem();
//            if (tickCount > 0 && FlansMod.hitCrossHairEnable) {
//                FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
//                GL11.glEnable(3042 /* GL_BLEND */);
//                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
//                GL11.glDepthMask(false);
//                GL11.glBlendFunc(770, 771);
//                // Rendering of fancy crosshair.
//                if (FlansMod.fancyCrosshair) {
//                    if (FlansModClient.hitMarkerExplosion) {
//                        // Headshot - blue.
//                        GL11.glColor4f(
//                                0.95F,
//                                0.85F,
//                                0.3F,
//                                FlansMod.hitCrossHairColor[0] * (float) tickCount / 20
//                        );
//                    } else if (FlansModClient.hitMarkerHeadshot) {
//                        // Headshot - blue.
//                        GL11.glColor4f(
//                                0,
//                                0.5F,
//                                1,
//                                FlansMod.hitCrossHairColor[0] * (float) tickCount / 20
//                        );
//                    } else {
//                        // Two stage transition between red and green, to avoid going into yellow.
//                        // Green = full pen.
//                        // Red = 0 .
//                        if (FlansModClient.hitMarkerPenAmount < 0.5) {
//                            GL11.glColor4f(
//                                    1,
//                                    2 * FlansModClient.hitMarkerPenAmount,
//                                    0,
//                                    FlansMod.hitCrossHairColor[0] * (float) tickCount / 20
//                            );
//                        } else {
//                            GL11.glColor4f(
//                                    2 * (1 - FlansModClient.hitMarkerPenAmount),
//                                    1,
//                                    0,
//                                    FlansMod.hitCrossHairColor[0] * (float) tickCount / 20
//                            );
//                        }
//
//                    }
//                } else {
//                    GL11.glColor4f(
//                            FlansMod.hitCrossHairColor[1],
//                            FlansMod.hitCrossHairColor[2],
//                            FlansMod.hitCrossHairColor[3],
//                            FlansMod.hitCrossHairColor[0] * (float) tickCount / 20);
//                }
//
//                GL11.glDisable(3008 /* GL_ALPHA_TEST */);
//                //Custom hit marker GUI if set in gun config
//
//                ResourceLocation crosshair = null;
//
//                if (currentHeldItem != null && currentHeldItem.getItem() instanceof ItemGun) {
//                    ItemStack stack = mc.thePlayer.inventory.getCurrentItem();
//                    ItemGun gunItem = (ItemGun) stack.getItem();
//                    GunType gunType = gunItem.type;
//                    if (gunType.hitTexture != null) {
//                        crosshair = FlansModResourceHandler.getAuxiliaryTexture(gunType.hitTexture);
//                    }
//                }
//
//                if (crosshair == null) {
//                    crosshair = new ResourceLocation("flansmod", FlansMod.hdHitCrosshair ? "gui/HDCrossHair.png" : "gui/CrossHair.png");
//                }
//
//                mc.renderEngine.bindTexture(crosshair);
//
//                tessellator.startDrawingQuads();
//                tessellator.addVertexWithUV(i / 2D - 2 * j, j, -90D, 0.0D, 1.0D);
//                tessellator.addVertexWithUV(i / 2D + 2 * j, j, -90D, 1.0D, 1.0D);
//                tessellator.addVertexWithUV(i / 2D + 2 * j, 0.0D, -90D, 1.0D, 0.0D);
//                tessellator.addVertexWithUV(i / 2D - 2 * j, 0.0D, -90D, 0.0D, 0.0D);
//                tessellator.draw();
//                GL11.glDepthMask(true);
//                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
//                GL11.glEnable(3008 /* GL_ALPHA_TEST */);
//                GL11.glColor4f(1F, 1F, 1F, 1F);
//            }

            if (apsMarkerTime > 0) {
                FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
                GL11.glEnable(3042 /* GL_BLEND */);
                GL11.glDisable(2929 /* GL_DEPTH_TEST */);
                GL11.glDepthMask(false);
                GL11.glBlendFunc(770, 771);
                GL11.glColor4f(1F, 1F, 1F, apsMarkerTime / 20F);
                GL11.glDisable(3008 /* GL_ALPHA_TEST */);
                mc.renderEngine.bindTexture(aps);
                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV(i / 2D - 2 * j, j, -90D, 0.0D, 1.0D);
                tessellator.addVertexWithUV(i / 2D + 2 * j, j, -90D, 1.0D, 1.0D);
                tessellator.addVertexWithUV(i / 2D + 2 * j, 0.0D, -90D, 1.0D, 0.0D);
                tessellator.addVertexWithUV(i / 2D - 2 * j, 0.0D, -90D, 0.0D, 0.0D);
                tessellator.draw();
                GL11.glDepthMask(true);
                GL11.glEnable(2929 /* GL_DEPTH_TEST */);
                GL11.glEnable(3008 /* GL_ALPHA_TEST */);
                GL11.glColor4f(1F, 1F, 1F, 1F);
            }

            //DEBUG vehicles
            if (mc.thePlayer.ridingEntity instanceof EntitySeat) {
                EntityDriveable driveable = ((EntitySeat) mc.thePlayer.ridingEntity).driveable;
                EntitySeat playerSeat = ((EntitySeat) mc.thePlayer.ridingEntity);
                float dx = (float) (driveable.posX - driveable.lastTickPosX);
                float dy = (float) (driveable.posY - driveable.lastTickPosY);
                float dz = (float) (driveable.posZ - driveable.lastTickPosZ);

                float speed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 20F;

                int healthP = (int) (driveable.getDriveableData().parts.get(EnumDriveablePart.core).health / driveable.getDriveableData().parts.get(EnumDriveablePart.core).maxHealth * 100);
                int healthColor;
                if (healthP > 75) {
                    healthColor = 0xffffff;
                } else if (healthP < 75 && healthP > 50) {
                    healthColor = 0x00ff00;
                } else if (healthP < 50 && healthP > 25) {
                    healthColor = 0xdaa520;
                } else {
                    healthColor = 0xff0000;
                }

                float fuelP = driveable.driveableData.fuelInTank / driveable.getDriveableType().fuelTankSize * 100;
                int fuelColor = 0xffffff;
                if (fuelP < 50)
                    fuelColor = 0xffe100;
                if (fuelP < 15)
                    fuelColor = 0xff9900;
                if (fuelP <= 2)
                    fuelColor = 0xff0000;

                mc.fontRenderer.drawString(String.format("Throttle : %.0f%%", driveable.throttle * 100), 2, 2, 0xffffff);
//				mc.fontRenderer.drawString("Throttle : " + driveable.throttle, 2, 2, 0xffffff);
                //mc.fontRenderer.drawString("Health : " + driveable.getDriveableData().parts.get(EnumDriveablePart.core).health+ " / " +driveable.getDriveableData().parts.get(EnumDriveablePart.core).maxHealth, 2, 12, 0xffffff);
                mc.fontRenderer.drawString("Health : " + healthP + "%", 2, 12, healthColor);
                mc.fontRenderer.drawString(String.format("Speed : %.2f 方块/秒", speed), 2, 22, 0xffffff);
                if (driveable instanceof EntityVehicle) {
                    mc.fontRenderer.drawString(String.format("Rudder : %.0f%%", playerSeat.looking.getYaw()), 92, 2,
                            0xffffff);
                    mc.fontRenderer.drawString(String.format("Elevator : %.0f%%", playerSeat.looking.getPitch()), 92, 12,
                            0xffffff);
                } else {
                    mc.fontRenderer.drawString(String.format("Yaw : %.2f", driveable.prevRotationYaw), 92, 2, 0xffffff);
                    mc.fontRenderer.drawString(String.format("Pitch : %.2f", -driveable.prevRotationPitch), 92, 12, 0xffffff);
                }
                mc.fontRenderer.drawString(String.format("Fuel : %.0f%%", fuelP), 2, 32, fuelColor);
                if (driveable instanceof EntityPlane) {
                    if (driveable.getDriveableType().hasFlare) {
                        if (driveable.ticksFlareUsing <= 0 && driveable.flareDelay <= 0)
                            mc.fontRenderer.drawString("Flares : Ready", 2, 42, 0x00ff00);

                        if (driveable.ticksFlareUsing > 0)
                            mc.fontRenderer.drawString("Flares : Firing", 2, 52, 0xff0000);

                        if (driveable.flareDelay > 0)
                            mc.fontRenderer.drawString("Flares : Reloading", 2, 62, 0xdaa520);
                    }
                    Vector3f up2 = (Vector3f) driveable.axes.getYAxis().normalise();
                    mc.fontRenderer.drawString(String.format("Lift : %.0f%%", (float) driveable.getSpeedXYZ() * (float) driveable.getSpeedXYZ() * up2.y), 92, 22, 0xffffff);

                }
                if (driveable instanceof EntityVehicle) {
                    if (driveable.getDriveableType().hasFlare) {
                        if (driveable.ticksFlareUsing <= 0 && driveable.flareDelay <= 0)
                            mc.fontRenderer.drawString("Smoke : Ready", 2, 42, 0x00ff00);

                        if (driveable.ticksFlareUsing > 0)
                            mc.fontRenderer.drawString("Smoke : Deploying", 2, 52, 0xff0000);

                        if (driveable.flareDelay > 0)
                            mc.fontRenderer.drawString("Smoke : Reloading", 2, 62, 0xdaa520);
                    }

                    if (((EntityVehicle) driveable).getVehicleType().shootWithOpenDoor) {
                        if (((EntityVehicle) driveable).varDoor) {
                            mc.fontRenderer.drawString("Weapon : READY", 2, 72, 0x00ff00);
                            mc.fontRenderer.drawString("[" + Keyboard.getKeyName(KeyInputHandler.doorKey.getKeyCode()) + " to disable]", 100, 62, 0x00ff00);
                        }

                        if (!((EntityVehicle) driveable).varDoor) {
                            mc.fontRenderer.drawString("Weapon : DISABLED", 2, 62, 0xff0000);
                            mc.fontRenderer.drawString("[" + Keyboard.getKeyName(KeyInputHandler.doorKey.getKeyCode()) + " to activate]", 100, 62, 0xff0000);
                        }
                    }
                }
            }
        }
    }

    private static void renderScopeReticle(Minecraft minecraft, int screenWidth,
                                            int screenHeight, String dotTexture) {
        if (FlansModClient.currentScope == null || !bindScopeOverlay(minecraft, dotTexture)) {
            return;
        }
        double x = screenWidth * 0.5D, y = screenHeight * 0.5D;
        if (RenderGun.hasModelReticle(FlansModClient.currentScope)) {
            x += RenderGun.dotReticleX * screenWidth * 0.5D;
            y -= RenderGun.dotReticleY * screenHeight * 0.5D;
        }
        double size = 10D * FlansModClient.currentScope.getDotOverlayTextureScale();
        if (!DotReticleLens.prepare(FlansModClient.currentScope, screenWidth, screenHeight, x, y, size)) return;

        minecraft.entityRenderer.setupOverlayRendering();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST);

        boolean greenReticle = isOkp7Scope();
        float reticleRed = greenReticle ? 0F : dotR;
        float reticleGreen = greenReticle ? 1F : dotG;
        float reticleBlue = greenReticle ? 0F : dotB;
        float redStrength = MathHelper.clamp_float(
                reticleRed - Math.max(reticleGreen, reticleBlue), 0F, 1F) * dotA;
        float greenStrength = MathHelper.clamp_float(
                reticleGreen - Math.max(reticleRed, reticleBlue), 0F, 1F) * dotA;
        float glowStrength = Math.max(redStrength, greenStrength);
        Tessellator tessellator = Tessellator.instance;

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(reticleRed, reticleGreen, reticleBlue, dotA);
        DotReticleLens.draw(tessellator);

        if (glowStrength > 0F) {
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glColor4f(redStrength, greenStrength, 0F, glowStrength * 0.5F);
            DotReticleLens.draw(tessellator);
        }

        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1F, 1F, 1F, 1F);
    }

    private static boolean isOkp7Scope() {
        if (!(FlansModClient.currentScope instanceof InfoType)) {
            return false;
        }
        String shortName = ((InfoType) FlansModClient.currentScope).shortName;
        return shortName != null
                && "okp7".equalsIgnoreCase(shortName.replace("_", "").replace("-", ""));
    }

    private static void renderHipFireCrosshair(Minecraft minecraft, ItemGun gun,
                                                int screenWidth, int screenHeight) {
        if (FlashlightState.hasEnabledLaser(minecraft.thePlayer.getHeldItem())) return;
        minecraft.entityRenderer.setupOverlayRendering();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(crosshairR, crosshairG, crosshairB, crosshairA);
        GL11.glDisable(GL11.GL_ALPHA_TEST);

        Tessellator tessellator = Tessellator.instance;
        double width = 10D;
        double height = 10D;
        if (gun.type.useCircleCrosshair) {
            minecraft.renderEngine.bindTexture(circleCross);
            double radius = Math.min(gun.currentSpread, 30F) * 2D;
            if (!minecraft.thePlayer.onGround) {
                radius *= 1.5F * FlansModClient.springProgress;
            }
            width += radius;
            height += radius;
            double x = (screenWidth - width) / 2D;
            double y = (screenHeight - height) / 2D;
            tessellator.startDrawingQuads();
            tessellator.addVertexWithUV(x, y + height, -90D, 0D, 1D);
            tessellator.addVertexWithUV(x + width, y + height, -90D, 1D, 1D);
            tessellator.addVertexWithUV(x + width, y, -90D, 1D, 0D);
            tessellator.addVertexWithUV(x, y, -90D, 0D, 0D);
            tessellator.draw();
        } else {
            minecraft.renderEngine.bindTexture(genericCross);
            double radius = Math.min(gun.currentSpread, 40F) * 2D;
            radius *= 1F - FlansModClient.zoomProgress;
            if (!minecraft.thePlayer.onGround) {
                radius *= 2F * FlansModClient.springProgress;
            }

            double[] xOffset = new double[]{0D, 0D, -radius - 5D, radius + 5D};
            double[] yOffset = new double[]{-radius - 5D, radius + 5D, 0D, 0D};
            double[] uvOffset = new double[]{0.5D, 0.5D, 0D, 0D};
            double x1 = (screenWidth - width) / 2D;
            double x2 = (screenWidth + width) / 2D;
            double y1 = (screenHeight - height) / 2D;
            double y2 = (screenHeight + height) / 2D;
            for (int n = 0; n < 4; n++) {
                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV(x1 + xOffset[n], y2 + yOffset[n], -90D,
                        0D, 0.5D + uvOffset[n]);
                tessellator.addVertexWithUV(x2 + xOffset[n], y2 + yOffset[n], -90D,
                        0.5D, 0.5D + uvOffset[n]);
                tessellator.addVertexWithUV(x2 + xOffset[n], y1 + yOffset[n], -90D,
                        0.5D, uvOffset[n]);
                tessellator.addVertexWithUV(x1 + xOffset[n], y1 + yOffset[n], -90D,
                        0D, uvOffset[n]);
                tessellator.draw();
            }
        }

        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1F, 1F, 1F, 1F);
    }

    private static void renderHipFireCrosshairAfterNightVision(Minecraft minecraft,
                                                                int screenWidth,
                                                                int screenHeight) {
        if (minecraft.thePlayer == null || minecraft.thePlayer.ridingEntity != null
                || minecraft.thePlayer.isSprinting() || FlansModClient.zoomProgress >= 0.3F) {
            return;
        }
        ItemStack heldItem = minecraft.thePlayer.getCurrentEquippedItem();
        if (heldItem == null || !(heldItem.getItem() instanceof ItemGun)) {
            return;
        }
        ItemGun gun = (ItemGun)heldItem.getItem();
        if (enableDefaultCrossHair && !gun.type.hideCrosshair) {
            renderHipFireCrosshair(minecraft, gun, screenWidth, screenHeight);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void filterScopeMarkers(RenderGameOverlayEvent.Pre event) {
        if (event.type == ElementType.HELMET) {
            MCHeliScopeMarkerCompat.hidePrimaryMarkersBehindScope(Minecraft.getMinecraft());
        }
    }

    @SubscribeEvent
    public void renderNightVisionFog(EntityViewRenderEvent.RenderFogEvent event) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (event.fogMode < 0 || event.entity != minecraft.thePlayer
                || NightVisionGogglesEffect.getIntensity(minecraft, (float) event.renderPartialTicks) <= 0F) {
            return;
        }
        // Delay only normal terrain fog. Keep the fade at the chunk boundary
        // and leave dimension-specific fog and other renderers' overrides intact.
        if (GL11.glGetFloat(GL11.GL_FOG_START) == event.farPlaneDistance * 0.75F) {
            GL11.glFogf(GL11.GL_FOG_START, event.farPlaneDistance * 0.90F);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void renderNightVisionAfterScope(RenderGameOverlayEvent.Post event) {
        if (event.type != ElementType.HELMET || Minecraft.getMinecraft().gameSettings.hideGUI) {
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        FirstPersonNightVisionGogglesRenderer.render(minecraft, event.partialTicks);
        float intensity = NightVisionGogglesEffect.getIntensity(minecraft, event.partialTicks);
        NightVisionGogglesEffect.renderBeforeHud(minecraft, intensity);
        if (intensity > 0.001F || ThermalScopeEffect.replacesPrimaryScene(minecraft)) {
            MCHeliScopeMarkerCompat.renderMarkers(minecraft);
        }
        NightVisionGogglesEffect.renderAfterHud(minecraft, intensity);
        if (intensity > 0.001F) {
            ScaledResolution resolution = event.resolution;
            if (FlansModClient.currentScope != null
                    && !ThermalScopeEffect.usesModelScopeLens(FlansModClient.currentScope)
                    && minecraft.currentScreen == null && FlansModClient.zoomProgress > 0.95F) {
                renderScopeReticle(minecraft, resolution.getScaledWidth(),
                        resolution.getScaledHeight(),
                        FlansModClient.currentScope.getDotOverlayTexture());
            }
            renderHipFireCrosshairAfterNightVision(minecraft,
                    resolution.getScaledWidth(), resolution.getScaledHeight());
        }
        AltynHelmetOverlay.render(minecraft);
    }

    @SubscribeEvent
    public void renderBallisticNearMissVignette(RenderGameOverlayEvent.Post event) {
        if (event.type != ElementType.ALL || !SuppressionScreenEffect.isActive()) {
            return;
        }
        SuppressionScreenEffect.render(Minecraft.getMinecraft(), event.partialTicks);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void stabilizeAdsHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (!ThermalScopeEffect.isRenderingScopedWorld() && !ThermalRenderApi.isHeatPass()) {
            Minecraft mc = Minecraft.getMinecraft();
            if (ClientProxy.grenadeRenderer != null
                    && ClientProxy.grenadeRenderer.renderLastInjectorDrop(mc, event.partialTicks, event.renderPass)) {
                event.setCanceled(true);
            } else {
                RenderGun.stabilizeAdsHand(mc);
            }
        }
    }

    @SubscribeEvent
    public void renderWorldLast(RenderWorldLastEvent event) {
        if (ThermalScopeEffect.isRenderingScopedWorld()) {
            return;
        }
        // The lightmap is ready. Restore normal gamma before GUI code can save options.
        NightVisionGogglesBrightness.endFrame(Minecraft.getMinecraft());
        BulletHoleDecalRenderer.render(event);
        TracerRicochetRenderer.render(event);
        AttachmentLightRenderer.render(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void captureScopeWorldLast(RenderWorldLastEvent event) {
        // WGE zones render at NORMAL priority and must be in the scene that the
        // thermal overlay replaces. Keep the world matrices/depth valid here.
        ThermalScopeEffect.captureHeatMask(event.partialTicks);
    }

    @SubscribeEvent
    public void suppressThermalNameplates(net.minecraftforge.client.event.RenderLivingEvent.Specials.Pre event) {
        if (ThermalRenderApi.isHeatPass()) event.setCanceled(true);
    }

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent event) {
        switch (event.phase) {
            case START:
                SCOPE_TEXTURES.uploadReady(Minecraft.getMinecraft());
                RenderGun.beginReticleFrame();
                DotReticleLens.beginFrame();
                ThermalScopeEffect.beginModelLensFrame();
                NightVisionGogglesBrightness.beginFrame(Minecraft.getMinecraft());
                RenderGun.smoothing = event.renderTickTime;
                renderTickStart(Minecraft.getMinecraft(), event.renderTickTime);
                applyShotScreenShake(Minecraft.getMinecraft());
                break;
            case END:
                Minecraft minecraft = Minecraft.getMinecraft();
                RenderGun.restoreAdsHand();
                try {
                    renderTickEnd(minecraft, event.renderTickTime);
                    renderEquipmentEffectsWithHiddenHud(minecraft, event.renderTickTime);
                    // Keep the exact camera pose used by the primary world render through
                    // the PiP pass. Restoring recoil shake before PiP makes Celeritas see a
                    // different yaw/pitch and schedule a second terrain visibility update
                    // on shot frames.
                    ThermalScopeEffect.prepareModelLensFrame(
                            minecraft, event.renderTickTime);
                    ThermalScopeEffect.prepareColorPictureInPictureFrame(
                            minecraft, event.renderTickTime);
                    restoreShotScreenShake(minecraft);
                    ThermalScopeEffect.renderPostCompositeModelLens(minecraft, event.renderTickTime);
                    ThermalScopeEffect.renderRefreshRate(minecraft);
                } finally {
                    // A failed/aborted PiP pass must never leave its temporary recoil
                    // contribution on the real player camera.
                    restoreShotScreenShake(minecraft);
                    NightVisionGogglesBrightness.endFrame(minecraft);
                }
                break;
        }
    }

    /** RenderGameOverlayEvent is skipped while F1 hides the HUD. */
    private void renderEquipmentEffectsWithHiddenHud(Minecraft minecraft, float partialTicks) {
        if (!minecraft.gameSettings.hideGUI
                || minecraft.currentScreen != null
                || minecraft.theWorld == null) {
            return;
        }
        FirstPersonNightVisionGogglesRenderer.render(minecraft, partialTicks);
        float intensity = NightVisionGogglesEffect.getIntensity(minecraft, partialTicks);
        NightVisionGogglesEffect.renderBeforeHud(minecraft, intensity);
        AltynHelmetOverlay.render(minecraft);
        NightVisionGogglesEffect.renderAfterHud(minecraft, intensity);
        SuppressionScreenEffect.render(minecraft, partialTicks);
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        switch (event.phase) {
            case START:
                clientTickStart(Minecraft.getMinecraft());
                break;
            case END:
                clientTickEnd(Minecraft.getMinecraft());
                break;
        }
    }

    /**
     * Handle client ticks and remaining projectile/vehicle block light overrides.
     */
    public void clientTickStart(Minecraft mc) {
        updateAimInput(mc);
        registerOverlayReloadListener(mc);
        enforceGammaLimit(mc);
        if (ClientProxy.grenadeRenderer != null) ClientProxy.grenadeRenderer.tick(mc);
        KeyInputHandler.checkLightKeyBinding(mc);
        MCHeliExplosionCompat.clientTick();
        updateMuzzleFlashLights(mc);
        updateBallisticNearMiss(mc);
        if (mc.currentScreen instanceof GuiGameOver) {
            if (deathScreenDisplayWidth > 0
                    && deathScreenDisplayHeight > 0
                    && (deathScreenDisplayWidth != mc.displayWidth
                    || deathScreenDisplayHeight != mc.displayHeight)) {
                ScaledResolution resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
                mc.currentScreen.setWorldAndResolution(mc, resolution.getScaledWidth(), resolution.getScaledHeight());
            }
            deathScreenDisplayWidth = mc.displayWidth;
            deathScreenDisplayHeight = mc.displayHeight;
        } else {
            deathScreenDisplayWidth = -1;
            deathScreenDisplayHeight = -1;
        }
        if (tickCount > 0) {
            tickCount--;
        }
        if (apsMarkerTime > 0) {
            apsMarkerTime--;
        }
        BulletHoleDecalRenderer.tick();
        TracerRicochetRenderer.tick();
        updateProjectileAndVehicleLights(mc);
    }

    private static void updateProjectileAndVehicleLights(Minecraft mc) {
        if (FlansMod.ticker % lightOverrideRefreshRate == 0 && mc.theWorld != null) {
            //Check graphics setting and adjust refresh rate
            lightOverrideRefreshRate = mc.gameSettings.fancyGraphics ? 10 : 20;

            //Reset old light values
            for (Vector3i v : blockLightOverrides) {
                mc.theWorld.updateLightByType(EnumSkyBlock.Block, v.x, v.y, v.z);
            }
            //Clear the list
            blockLightOverrides.clear();

            for (Object obj : mc.theWorld.loadedEntityList) {
                if (obj instanceof EntityShootable) {
                    EntityShootable bullet = (EntityShootable) obj;
                    if (bullet.isDead) continue;
                    ShootableType bulletType = bullet.getType();
                    if (bulletType != null && bulletType.hasDynamicLight) {
                        int x = (int) bullet.posX;
                        int y = (int) bullet.posY;
                        int z = (int) bullet.posZ;
                        blockLightOverrides.add(new Vector3i(bullet.posX, bullet.posY, bullet.posZ));

                        mc.theWorld.setLightValue(EnumSkyBlock.Block, x, y, z,
                                Math.max(mc.theWorld.getBlockLightValue(x, y, z), 10));
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x + 1, y, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x - 1, y + 1, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y + 1, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y - 1, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y, z + 1);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y, z - 1);
                    }
                } else if (obj instanceof EntityMecha) {
                    EntityMecha mecha = (EntityMecha) obj;
                    int x = MathHelper.floor_double(mecha.posX);
                    int y = MathHelper.floor_double(mecha.posY);
                    int z = MathHelper.floor_double(mecha.posZ);
                    int lightLevel = mecha.lightLevel();
                    if (lightLevel > 0) {
                        blockLightOverrides.add(new Vector3i(x, y, z));
                        mc.theWorld.setLightValue(EnumSkyBlock.Block, x, y, z, Math.max(mc.theWorld.getBlockLightValue(x, y, z), lightLevel));
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x + 1, y, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x - 1, y + 1, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y + 1, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y - 1, z);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y, z + 1);
                        mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, y, z - 1);
                    }
                    if (mecha.forceDark()) {
                        for (int i = -3; i <= 3; i++) {
                            for (int j = -3; j <= 3; j++) {
                                for (int k = -3; k <= 3; k++) {
                                    int xd = i + x;
                                    int yd = j + y;
                                    int zd = k + z;
                                    blockLightOverrides.add(new Vector3i(xd, yd, zd));
                                    mc.theWorld.setLightValue(EnumSkyBlock.Sky, xd, yd, zd, Math.abs(i) + Math.abs(j) + Math.abs(k));
                                }
                            }
                        }
                    }
                }
            }
        }

        if (FlansMod.ticker % vehicleLightOverrideRefreshRate == 0 && mc.theWorld != null) {
            //Check graphics setting and adjust refresh rate
            vehicleLightOverrideRefreshRate = mc.gameSettings.fancyGraphics ? 1 : 2;

            //Reset old light values
            for (Vector3i v : vehicleLightOverrides) {
                mc.theWorld.updateLightByType(EnumSkyBlock.Block, v.x, v.y, v.z);
            }
            //Clear the list
            vehicleLightOverrides.clear();
        }
    }

    public static void triggerMuzzleFlashLight(int playerEntityId, World packetWorld) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.func_152345_ab()) {
            recordMuzzleFlashLight(minecraft, playerEntityId, packetWorld);
        } else {
            minecraft.func_152344_a(() -> recordMuzzleFlashLight(minecraft, playerEntityId, packetWorld));
        }
    }

    private static void recordMuzzleFlashLight(Minecraft minecraft, int playerEntityId, World packetWorld) {
        if (packetWorld == null || packetWorld != minecraft.theWorld || minecraft.thePlayer == null) {
            return;
        }
        resetMuzzleFlashWorld(packetWorld);
        MuzzleFlash flash = muzzleFlashes.computeIfAbsent(playerEntityId, id -> new MuzzleFlash());
        flash.ticks = MUZZLE_FLASH_DURATION_TICKS;
        if (minecraft.thePlayer.getEntityId() == playerEntityId) {
            if (localMuzzleFlashExposure <= 0F) {
                ChunkPosition position = flash.updatePosition(minecraft.thePlayer);
                MuzzleFlashLight light = muzzleFlashLights.get(position);
                int base = light == null ? getBlockLight(packetWorld, position) : light.base;
                localMuzzleFlashBaseLightExposure = base / 15F;
            }
            localMuzzleFlashExposure = 1F;
        }
    }

    public static float getLocalMuzzleFlashExposure() {
        return localMuzzleFlashExposure;
    }

    public static float getLocalMuzzleFlashBaseLightExposure(float measuredExposure) {
        if (localMuzzleFlashExposure > 0F && localMuzzleFlashBaseLightExposure >= 0F) {
            return localMuzzleFlashBaseLightExposure;
        }
        return measuredExposure;
    }

    static void enforceGammaLimit(Minecraft minecraft) {
        float gamma = minecraft.gameSettings.gammaSetting;
        if (gamma >= 0F && gamma <= MAX_ALLOWED_GAMMA) {
            return;
        }
        minecraft.gameSettings.gammaSetting = Float.isNaN(gamma) ? 0F
                : MathHelper.clamp_float(gamma, 0F, MAX_ALLOWED_GAMMA);
        minecraft.gameSettings.saveOptions();
    }

    public static void triggerBallisticNearMiss(float strength) {
        SuppressionScreenEffect.triggerNearMiss(strength);
    }

    private static void updateBallisticNearMiss(Minecraft minecraft) {
        SuppressionScreenEffect.tick(minecraft);
    }

    private static void applyShotScreenShake(Minecraft minecraft) {
        if (minecraft.thePlayer != null && minecraft.thePlayer.ridingEntity != null) {
            shotShakeStartNanos = Long.MIN_VALUE;
            return;
        }
        Entity viewEntity = minecraft.renderViewEntity != null
                ? minecraft.renderViewEntity : minecraft.thePlayer;
        if (viewEntity == null || shotShakeApplied || shotShakeStartNanos == Long.MIN_VALUE) {
            return;
        }

        long elapsedNanos = System.nanoTime() - shotShakeStartNanos;
        if (elapsedNanos < 0L || elapsedNanos >= shotShakeDurationNanos) {
            shotShakeStartNanos = Long.MIN_VALUE;
            return;
        }

        float progress = elapsedNanos / (float) shotShakeDurationNanos;
        float decay = 1F - progress;
        appliedShotShakePitch = shotShakePitchAmplitude * decay
                * (float) Math.sin(progress * Math.PI * 3D);
        appliedShotShakeYaw = shotShakeYawAmplitude * decay
                * (float) Math.cos(progress * Math.PI * 4D);

        viewEntity.rotationPitch += appliedShotShakePitch;
        viewEntity.prevRotationPitch += appliedShotShakePitch;
        viewEntity.rotationYaw += appliedShotShakeYaw;
        viewEntity.prevRotationYaw += appliedShotShakeYaw;
        shotShakeViewEntity = viewEntity;
        shotShakeApplied = true;
    }

    private static void restoreShotScreenShake(Minecraft minecraft) {
        if (!shotShakeApplied) {
            return;
        }
        if (shotShakeViewEntity != null) {
            // Subtract only our contribution so mouse movement made during this frame is preserved.
            shotShakeViewEntity.rotationPitch -= appliedShotShakePitch;
            shotShakeViewEntity.prevRotationPitch -= appliedShotShakePitch;
            shotShakeViewEntity.rotationYaw -= appliedShotShakeYaw;
            shotShakeViewEntity.prevRotationYaw -= appliedShotShakeYaw;
        }
        shotShakeViewEntity = null;
        shotShakeApplied = false;
    }

    private static void resetMuzzleFlashWorld(World world) {
        if (muzzleFlashWorld != world) {
            muzzleFlashWorld = world;
            muzzleFlashes.clear();
            muzzleFlashLights.clear();
            retryMuzzleFlashPropagation = false;
            localMuzzleFlashExposure = 0F;
            localMuzzleFlashBaseLightExposure = -1F;
        }
    }

    private static void updateMuzzleFlashLights(Minecraft minecraft) {
        World world = minecraft.theWorld;
        resetMuzzleFlashWorld(world);
        if (world == null || (muzzleFlashes.isEmpty() && muzzleFlashLights.isEmpty())) {
            return;
        }
        localMuzzleFlashExposure = 0F;
        localMuzzleFlashBaseLightExposure = -1F;
        MuzzleFlashLight localLight = null;

        Iterator<Map.Entry<Integer, MuzzleFlash>> iterator = muzzleFlashes.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, MuzzleFlash> entry = iterator.next();
            Entity entity = world.getEntityByID(entry.getKey());
            if (!(entity instanceof EntityPlayer) || entity.isDead) {
                iterator.remove();
                continue;
            }

            MuzzleFlash flash = entry.getValue();
            ChunkPosition position = flash.updatePosition((EntityPlayer) entity);
            MuzzleFlashLight light = muzzleFlashLights.computeIfAbsent(position, key -> new MuzzleFlashLight());
            light.active = true;
            if (entity == minecraft.thePlayer) {
                localLight = light;
                localMuzzleFlashExposure = flash.ticks / (float) MUZZLE_FLASH_DURATION_TICKS;
            }
            if (--flash.ticks == 0) {
                iterator.remove();
            }
        }

        removeExpiredMuzzleFlashLights(world);
        for (Map.Entry<ChunkPosition, MuzzleFlashLight> entry : muzzleFlashLights.entrySet()) {
            ChunkPosition position = entry.getKey();
            MuzzleFlashLight light = entry.getValue();
            light.active = false;
            int existing = getBlockLight(world, position);
            if (!light.overridden || existing != MUZZLE_FLASH_LIGHT_LEVEL) {
                light.base = existing;
            }
            boolean needsLight = existing < MUZZLE_FLASH_LIGHT_LEVEL;
            if (needsLight) {
                world.setLightValue(EnumSkyBlock.Block, position.chunkPosX, position.chunkPosY, position.chunkPosZ,
                        MUZZLE_FLASH_LIGHT_LEVEL);
                light.overridden = true;
            } else if (existing > MUZZLE_FLASH_LIGHT_LEVEL) {
                light.overridden = false;
            }
            if (light.overridden && (needsLight || retryMuzzleFlashPropagation)) {
                int x = position.chunkPosX, y = position.chunkPosY, z = position.chunkPosZ;
                muzzleFlashLightNeighbors.add(new ChunkPosition(x + 1, y, z));
                muzzleFlashLightNeighbors.add(new ChunkPosition(x - 1, y, z));
                muzzleFlashLightNeighbors.add(new ChunkPosition(x, y + 1, z));
                muzzleFlashLightNeighbors.add(new ChunkPosition(x, y - 1, z));
                muzzleFlashLightNeighbors.add(new ChunkPosition(x, y, z + 1));
                muzzleFlashLightNeighbors.add(new ChunkPosition(x, y, z - 1));
            }
        }
        retryMuzzleFlashPropagation = false;
        if (!muzzleFlashLightNeighbors.isEmpty()) {
            propagateMuzzleFlashLights(world);
        }
        if (localLight != null) {
            localMuzzleFlashBaseLightExposure = localLight.base / 15F;
        }
    }

    private static void removeExpiredMuzzleFlashLights(World world) {
        Iterator<Map.Entry<ChunkPosition, MuzzleFlashLight>> iterator = muzzleFlashLights.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ChunkPosition, MuzzleFlashLight> entry = iterator.next();
            MuzzleFlashLight light = entry.getValue();
            if (!light.active) {
                if (light.overridden) {
                    relightBlock(world, entry.getKey());
                }
                iterator.remove();
            }
        }
    }

    private static void propagateMuzzleFlashLights(World world) {
        // A vanilla neighbor update can derive light from all the installed origins.
        // Recalculating an active origin itself would discard its synthetic light.
        for (ChunkPosition position : muzzleFlashLightNeighbors) {
            if (!muzzleFlashLights.containsKey(position)) {
                retryMuzzleFlashPropagation |= !relightBlock(world, position);
            }
        }
        muzzleFlashLightNeighbors.clear();
    }

    private static int getBlockLight(World world, ChunkPosition position) {
        return world.getSavedLightValue(EnumSkyBlock.Block, position.chunkPosX, position.chunkPosY, position.chunkPosZ);
    }

    private static boolean relightBlock(World world, ChunkPosition position) {
        return world.updateLightByType(EnumSkyBlock.Block, position.chunkPosX, position.chunkPosY, position.chunkPosZ);
    }

    private static final class MuzzleFlash {
        private int ticks;
        private ChunkPosition position;

        private ChunkPosition updatePosition(EntityPlayer shooter) {
            int x = MathHelper.floor_double(shooter.posX);
            int y = MathHelper.floor_double(shooter.posY + shooter.getEyeHeight());
            int z = MathHelper.floor_double(shooter.posZ);
            if (position == null || x != position.chunkPosX || y != position.chunkPosY || z != position.chunkPosZ) {
                position = new ChunkPosition(x, y, z);
            }
            return position;
        }
    }

    private static final class MuzzleFlashLight {
        private int base;
        private boolean active;
        private boolean overridden;
    }

    public void clientTickEnd(Minecraft minecraft) { /* Client side only */
        NightVisionGogglesAnimation.tick(minecraft);
        for (int i = 0; i < killMessages.size(); i++) {
            killMessages.get(i).timer--;
            if (killMessages.get(i).timer == 0) {
                killMessages.remove(i);
            }
        }
        RenderFlag.angle += 2F;
        FlansModClient.tick();
        preloadActiveOverlay(minecraft);
    }

    public void renderTickStart(Minecraft mc, float smoothing) {
        // CAPTURE MOUSE INPUT!
        if (mc.currentScreen == null && FlansModClient.controlModeMouse) {
            MouseHelper mouse = mc.mouseHelper;
            Entity ridden = mc.thePlayer.ridingEntity;

            if (ridden instanceof EntityDriveable) {
                EntityDriveable entity = (EntityDriveable) ridden;
                entity.onMouseMoved(mouse.deltaX, mouse.deltaY);
            }
        }
        FlansModClient.renderTick(smoothing);
        if (mc.currentScreen instanceof GuiDriveableController) {
            guiDriveableController = mc.currentScreen;
            mc.currentScreen = null;
        } else {
            guiDriveableController = null;
        }
    }

    public void renderTickEnd(Minecraft mc, float smoothing) {
        if (mc.currentScreen == null && guiDriveableController != null) {
            mc.currentScreen = guiDriveableController;
            guiDriveableController = null;
        }

        Tessellator tessellator = Tessellator.instance;
        ScaledResolution scaledresolution = new ScaledResolution(FlansModClient.minecraft, FlansModClient.minecraft.displayWidth, FlansModClient.minecraft.displayHeight);
        int i = scaledresolution.getScaledWidth();
        int j = scaledresolution.getScaledHeight();

		/*
		ScaledResolution scaledresolution = new ScaledResolution(FlansModClient.minecraft, FlansModClient.minecraft.displayWidth, FlansModClient.minecraft.displayHeight);
		int i = scaledresolution.getScaledWidth();
		int j = scaledresolution.getScaledHeight();

		String overlayTexture = null;
		if (FlansModClient.currentScope != null && FlansModClient.currentScope.hasZoomOverlay() && FMLClientHandler.instance().getClient().currentScreen == null && FlansModClient.zoomProgress > 0.8F)
		{
			overlayTexture = FlansModClient.currentScope.getZoomOverlay();
		}
		else if(mc.thePlayer != null)
		{
			ItemStack stack = mc.thePlayer.inventory.armorInventory[3];
			if(stack != null && stack.getItem() instanceof ItemTeamArmour)
			{
				overlayTexture = ((ItemTeamArmour)stack.getItem()).type.overlay;
			}
		}

		if(overlayTexture != null)
		{
			FlansModClient.minecraft.entityRenderer.setupOverlayRendering();
			GL11.glEnable(3042);
			GL11.glDisable(2929);
			GL11.glDepthMask(false);
			GL11.glBlendFunc(770, 771);
			GL11.glColor4f(mc.ingameGUI.prevVignetteBrightness, mc.ingameGUI.prevVignetteBrightness, mc.ingameGUI.prevVignetteBrightness, 1.0F);
			GL11.glDisable(3008);

			mc.renderEngine.bindTexture(FlansModResourceHandler.getScope(overlayTexture));

			Tessellator tessellator = Tessellator.instance;
			tessellator.startDrawingQuads();
			tessellator.addVertexWithUV(i / 2 - 2 * j, j, -90D, 0.0D, 1.0D);
			tessellator.addVertexWithUV(i / 2 + 2 * j, j, -90D, 1.0D, 1.0D);
			tessellator.addVertexWithUV(i / 2 + 2 * j, 0.0D, -90D, 1.0D, 0.0D);
			tessellator.addVertexWithUV(i / 2 - 2 * j, 0.0D, -90D, 0.0D, 0.0D);
			tessellator.draw();
			GL11.glDepthMask(true);
			GL11.glEnable(2929);
			GL11.glEnable(3008);
			GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
		}
		*/
    }

    private String ammoHudLoadedText = "0", ammoHudReserveText = "0";
    private int ammoHudLoaded, ammoHudReserve;

    private void renderAmmoHud(Minecraft mc, ItemStack gunStack, ItemGun gunItem, GunType gunType,
                               int screenWidth, int screenHeight) {
        int loaded = 0;
        int capacity = 0;
        int ammoSlots = gunType.getNumAmmoItemsInGun(gunStack);
        for (int slot = 0; slot < ammoSlots; slot++) {
            ItemStack ammo = gunItem.getBulletItemStack(gunStack, slot);
            if (ammo != null) {
                loaded += Math.max(0, ammo.getMaxDamage() - ammo.getItemDamage());
                capacity += Math.max(1, ammo.getMaxDamage());
            } else {
                capacity++;
            }
        }
        if (gunItem.getChamberedRound(gunStack) != null) {
            loaded++;
            capacity++;
        }

        int reserve = 0;
        for (ItemStack ammo : mc.thePlayer.inventory.mainInventory) {
            if (ammo != null && ammo.stackSize > 0 && ammo.getItem() instanceof ItemShootable
                    && ammo.getItemDamage() < ammo.getMaxDamage()
                    && gunType.isAmmo(((ItemShootable) ammo.getItem()).type, gunStack)) {
                reserve += ammo.stackSize * (ammo.getMaxDamage() - ammo.getItemDamage());
                capacity = Math.max(capacity,
                        ammo.getMaxDamage() * ammoSlots);
            }
        }
        boolean empty = loaded == 0;
        boolean lowAmmo = !empty && loaded * 4 <= capacity;
        int countColor = empty || lowAmmo ? 0xD0EF7474 : 0xC058E2D4;
        int accentColor = empty ? 0x887F3838 : 0x8876BA62;
        int detailColor = empty ? 0xB0D58B8B : 0xB0A2DDD6;
        int bulletColor = empty ? 0xA0CB6868 : 0xA052D5C8;

        FontRenderer font = mc.fontRenderer;
        if (loaded != ammoHudLoaded) {
            ammoHudLoaded = loaded;
            ammoHudLoadedText = Integer.toString(loaded);
        }
        if (reserve != ammoHudReserve) {
            ammoHudReserve = reserve;
            ammoHudReserveText = Integer.toString(reserve);
        }
        int loadedTextWidth = font.getStringWidth(ammoHudLoadedText);
        int reserveTextWidth = font.getStringWidth(ammoHudReserveText);
        float countScale = Math.min(2F, 55F / Math.max(1, loadedTextWidth));
        int loadedWidth = (int) (loadedTextWidth * countScale);
        int dividerOffset = 59 + loadedWidth;
        int reserveWidth = Math.max(30, reserveTextWidth) + 12;
        int panelWidth = dividerOffset + reserveWidth;
        int panelHeight = 49;
        int x = screenWidth - panelWidth - 8;
        int y = screenHeight - panelHeight - 8;
        int reserveX = x + dividerOffset
                + (reserveWidth - reserveTextWidth) / 2;

        int dividerColor = empty ? 0x887F3838 : 0x8844CFC5;
        Tessellator quads = Tessellator.instance;
        beginAmmoHudRects(quads);
        addAmmoHudRect(quads, x, y, x + panelWidth, y + panelHeight, empty ? 0x90402125 : 0x900A2428);
        addAmmoHudRect(quads, x, y, x + panelWidth, y + 2, accentColor);
        addAmmoHudRect(quads, x + 4, y + 4, x + dividerOffset - 4, y + 45,
                empty ? 0x304D2020 : 0x2832DCCB);
        addAmmoHudRect(quads, x + dividerOffset, y + 7, x + dividerOffset + 1, y + 42, dividerColor);
        endAmmoHudRects(quads, dividerColor);

        RenderHelper.enableGUIStandardItemLighting();
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240F, 240F);
        GL11.glPushMatrix();
        GL11.glTranslatef(x + 7, y + 7, 0F);
        GL11.glScalef(2F, 2F, 1F);
        itemRenderer.renderItemIntoGUI(font, mc.renderEngine, gunStack, 0, 0);
        GL11.glPopMatrix();
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        RenderHelper.disableStandardItemLighting();
        GL11.glColor4f(1F, 1F, 1F, 1F);
        if (empty)
            Gui.drawRect(x + 4, y + 4, x + dividerOffset - 4, y + 45, 0x50BB5050);

        GL11.glPushMatrix();
        GL11.glTranslatef(x + 43 + (dividerOffset - 47 - loadedWidth) / 2F,
                y + (panelHeight - font.FONT_HEIGHT * countScale) / 2F, 0F);
        GL11.glScalef(countScale, countScale, 1F);
        font.drawStringWithShadow(ammoHudLoadedText, 0, 0, countColor);
        GL11.glPopMatrix();

        font.drawStringWithShadow(ammoHudReserveText, reserveX, y + 11, detailColor);

        EnumFireMode mode = gunType.getFireMode(gunStack);
        int bulletCount = mode == EnumFireMode.BURST ? 2
                : mode == EnumFireMode.FULLAUTO || mode == EnumFireMode.MINIGUN ? 3 : 1;
        String modeLetter = mode == EnumFireMode.BURST ? "B"
                : mode == EnumFireMode.FULLAUTO || mode == EnumFireMode.MINIGUN ? "A" : "S";
        int bulletsX = x + dividerOffset + (reserveWidth - (bulletCount * 8 - 2)) / 2;
        font.drawStringWithShadow(modeLetter,
                bulletsX + (bulletCount * 8 - 2 - font.getStringWidth(modeLetter)) / 2,
                y + 26, empty ? 0xA0C07070 : 0xA0A2CF86);
        beginAmmoHudRects(quads);
        for (int bullet = 0; bullet < bulletCount; bullet++) {
            int bulletX = bulletsX + bullet * 8;
            addAmmoHudRect(quads, bulletX + 2, y + 35, bulletX + 4, y + 37, bulletColor);
            addAmmoHudRect(quads, bulletX + 1, y + 37, bulletX + 5, y + 44, bulletColor);
            addAmmoHudRect(quads, bulletX, y + 44, bulletX + 6, y + 46, bulletColor);
        }
        endAmmoHudRects(quads, bulletColor);
    }

    private static void beginAmmoHudRects(Tessellator quads) {
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        quads.startDrawingQuads();
    }

    private static void addAmmoHudRect(Tessellator quads, int left, int top, int right, int bottom, int color) {
        quads.setColorRGBA_I(color & 0xFFFFFF, color >>> 24);
        quads.addVertex(right, top, 0);
        quads.addVertex(left, top, 0);
        quads.addVertex(left, bottom, 0);
        quads.addVertex(right, bottom, 0);
    }

    private static void endAmmoHudRects(Tessellator quads, int color) {
        quads.draw();
        GL11.glColor4f((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F,
                (color & 255) / 255F, (color >>> 24) / 255F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }

    private void drawSlotInventory(FontRenderer fontRenderer, ItemStack itemstack, int i, int j) {
        if (itemstack == null || itemstack.getItem() == null)
            return;
        itemRenderer.renderItemIntoGUI(fontRenderer, FlansModClient.minecraft.renderEngine, itemstack, i, j);
        itemRenderer.renderItemOverlayIntoGUI(fontRenderer, FlansModClient.minecraft.renderEngine, itemstack, i, j);
    }

    private static class KillMessage {
        public String killerName;
        public String killedName;
        public InfoType weapon;
        public int itemDamage;
        public int timer;
        public int line;
        public boolean headshot;

        public KillMessage(boolean head, InfoType infoType, int itmDmg, String killer, String killed) {
            headshot = head;
            killerName = killer;
            killedName = killed;
            weapon = infoType;
            itemDamage = itmDmg;
            line = 0;
            timer = 200;
        }
    }

}
