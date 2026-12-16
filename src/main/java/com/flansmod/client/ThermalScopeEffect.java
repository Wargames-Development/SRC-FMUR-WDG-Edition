package com.flansmod.client;

import com.flansmod.common.guns.IScope;
import com.flansmod.common.guns.ThermalProfile;
import com.flansmod.common.guns.type.AttachmentType;
import com.flansmod.common.guns.type.GunType;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.EXTFramebufferBlit;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import java.nio.FloatBuffer;

/** Client-only white-hot display for thermal scope attachments. */
@SideOnly(Side.CLIENT)
public final class ThermalScopeEffect {
    /** Full-ADS physical PiP lens diameter as a fraction of display height. */
    public static final float MODEL_SCOPE_LENS_DIAMETER_FRACTION = 0.48F;

    private static final ThermalCamera CAMERA = ThermalCamera.INSTANCE;
    private static final String VERTEX_SHADER = ThermalCamera.VERTEX_SHADER;

    /** Color PiP resolves to this sample when thermalDisplay is zero. */
    private static final String COLOR_LENS_FRAGMENT_SHADER =
            "#version 120\n" +
            "uniform sampler2D sceneTexture;\n" +
            "uniform float sourceAspect;\n" +
            "uniform float modelMagnification;\n" +
            "varying vec2 textureCoordinate;\n" +
            "void main() {\n" +
            "    vec2 sourceUv = textureCoordinate;\n" +
            "    sourceUv.x = 0.5 + (sourceUv.x - 0.5) / (max(sourceAspect, 1.0) * max(modelMagnification, 1.0));\n" +
            "    sourceUv.y = 0.5 + (sourceUv.y - 0.5) / max(modelMagnification, 1.0);\n" +
            "    gl_FragColor = vec4(texture2D(sceneTexture, sourceUv).rgb, 1.0);\n" +
            "}\n";

    private static final int MODEL_LENS_SIZE = 1024;
    private static final int MODEL_LENS_CAP_Y = 7;
    private static final int POST_COMPOSITE_LENS_SEGMENTS = 32;
    /** Keep the post-composite image just inside the physical model aperture. */
    private static final float POST_COMPOSITE_LENS_INSET = 0.97F;
    /** Thermal-only fallback for models that draw their own lens geometry. */
    private static final float POST_COMPOSITE_THERMAL_RADIUS_FRACTION = 0.23F;
    private static Framebuffer modelLensFramebuffer;
    private static Framebuffer sensorDisplayFramebuffer;
    private static Framebuffer sensorPresentationFramebuffer;
    private static boolean sensorPresentationValid;
    private static final ThermalSensorClock SENSOR_CLOCK = new ThermalSensorClock();
    private static Object sensorDevice;
    private static Object sensorViewer;
    private static boolean sensorDisplayValid;
    private static int colorSceneTexture;
    private static boolean cameraUnavailable;
    private static long cameraWaitingSince=Long.MIN_VALUE;
    private static final long CAMERA_STATUS_DELAY_NANOS=2_000_000_000L;
    private static int colorLensShaderProgram = -1;
    private static boolean colorLensShaderUnavailable;
    private static int colorLensSceneTextureUniform = -1;
    private static int colorLensSourceAspectUniform = -1;
    private static int colorLensModelMagnificationUniform = -1;












    private static boolean sceneCaptured;
    private static boolean modelLensValid;
    private static boolean scopedSceneCaptured;
    private static boolean renderingScopedWorld;
    private static boolean colorPictureInPictureActiveLastFrame;
    private static int colorPictureInPictureFrame;
    private static final FloatBuffer postCompositeLensProjection = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer postCompositeLensModelView = BufferUtils.createFloatBuffer(16);
    private static final float[] postCompositeLensNdcX =
            new float[POST_COMPOSITE_LENS_SEGMENTS + 2];
    private static final float[] postCompositeLensNdcY =
            new float[POST_COMPOSITE_LENS_SEGMENTS + 2];
    private static boolean postCompositeLensGeometryValid;
    private static boolean flirEnabled = true;
    private static ThermalProfile rateLabelProfile;
    private static boolean rateLabelShowsCap;
    private static String rateLabel;

    private ThermalScopeEffect() {
    }

    public static void prepareModelLensFrame(Minecraft mc, float partialTicks) {
        CameraRenderManager.INSTANCE.warmup(mc, MODEL_LENS_SIZE);
        if (isColorPictureInPictureDisplay() || !isActive(mc) || mc.theWorld == null
                || !GLContext.getCapabilities().OpenGL20 || !OpenGlHelper.isFramebufferEnabled()) return;
        if (!tryBeginThermalSample()) return;
        mc.mcProfiler.startSection("sensorCamera");
        try {
            renderScopedWorld(mc, partialTicks);
            if (sceneCaptured && !isThermalCapture()) {
                renderCameraDisplay(mc, isModelLensDisplay(), true, isBinocularDisplay(), isVehicleDisplay(),
                        flirEnabled, false, 1F, false, null, partialTicks);
            }
        } finally {
            mc.mcProfiler.endSection();
        }
    }

    public static void prepareColorPictureInPictureFrame(Minecraft mc, float partialTicks) {
        if (!isColorPictureInPictureDisplay() || !isActive(mc) || mc.theWorld == null
                || !GLContext.getCapabilities().OpenGL20 || !OpenGlHelper.isFramebufferEnabled()) {
            colorPictureInPictureActiveLastFrame = false;
            colorPictureInPictureFrame = 0;
            return;
        }
        boolean render = !colorPictureInPictureActiveLastFrame || !modelLensValid
                || ScopeZoom.isAdjusting(FlansModClient.currentScope) || (colorPictureInPictureFrame++ & 1) == 0;
        colorPictureInPictureActiveLastFrame = true;
        if (!render) return;
        renderScopedWorld(mc, partialTicks);
        if (sceneCaptured) renderCameraDisplay(mc, true, true, false, false, false, false, 1F);
    }

    /** Record the real world camera before GUI projection; acquisition runs after pack finalization. */
    public static void captureHeatMask(float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (renderingScopedWorld || mc.theWorld == null) return;
        // RenderTick START can see a temporary camera before the vehicle installs its actual view.
        synchronizeThermalSensor(mc);
        if (isActive(mc) && mc.renderViewEntity != null)
            CameraRenderManager.INSTANCE.capture(partialTicks);
        else if (mc.renderViewEntity != null)
            CameraRenderManager.INSTANCE.captureWarmupView(partialTicks);
    }

    private static void renderScopedWorld(Minecraft mc, float partialTicks) {
        boolean thermal = isThermalCapture();
        ThermalProfile profile = activeProfile();
        int width = thermal ? profile.width : MODEL_LENS_SIZE;
        int height = thermal ? profile.height : MODEL_LENS_SIZE;
        float magnification = isModelLensDisplay() ? getSecondaryCameraMagnification(partialTicks) : 1F;
        sceneCaptured = false;
        scopedSceneCaptured = false;
        cameraUnavailable = true;
        renderingScopedWorld = true;
        MCHeliScopeMarkerCompat.beginScopedMarkers();
        boolean shaderScope = CameraRenderManager.INSTANCE.supportsShaderScope(thermal,
                isModelLensDisplay() || isColorPictureInPictureDisplay() || hasScopeThermalVision(), isVehicleDisplay());
        AutoCloseable isolated;
        try { isolated = shaderScope ? () -> { } : ThermalRenderApi.beginIsolatedGeometry(); }
        catch(RuntimeException | LinkageError unavailable) {
            MCHeliScopeMarkerCompat.endScopedMarkers();renderingScopedWorld=false;return;
        }
        int draw = GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = ThermalFramebuffers.canBlit() ? GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING) : draw;
        int matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix();
        if (thermal) mc.mcProfiler.startSection("scene");
        try {
            Framebuffer frame = CameraRenderManager.INSTANCE.render(mc, width, height, magnification,
                    thermal, isModelLensDisplay(), isVehicleDisplay(), shaderScope);
            if (frame == null) return;
            frame.bindFramebuffer(true);
            CameraView view = CameraRenderManager.INSTANCE.currentView();
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadMatrix(view.projection);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadMatrix(view.modelView);
            if (!thermal && isColorPictureInPictureDisplay()) AttachmentLightRenderer.renderScope(view);
            if (!thermal || isModelLensDisplay()) WGCoreScopeCompat.renderBorders(mc.theWorld, view);
            if (thermal) {
                mc.mcProfiler.endStartSection("depth");
                if (!CAMERA.prepareDepth(frame.framebufferObject, width, height)) return;
                mc.mcProfiler.endStartSection("heatAndParticles");
                CAMERA.updateSun(mc, partialTicks);
                if(!DistantActorCamera.begin(view,true)) return;
                try { CAMERA.renderHeat(partialTicks, isVehicleDisplay()); }
                finally { DistantActorCamera.end(); }
                mc.mcProfiler.endStartSection("resolve");
                sceneCaptured = CAMERA.captureColor(frame.framebufferObject, width, height);
            } else {
                WGMapScopeCompat.renderWaypoints(partialTicks);
                if (!mc.gameSettings.hideGUI)
                    MCHeliScopeMarkerCompat.renderCameraMarkers(mc, width, height);
                colorSceneTexture = frame.framebufferTexture;
                sceneCaptured = true;
            }
            scopedSceneCaptured = sceneCaptured && (!thermal || CAMERA.heatValid());
            cameraUnavailable = !scopedSceneCaptured;
            if (thermal && scopedSceneCaptured) {
                renderCameraDisplay(mc, isModelLensDisplay(), true, isBinocularDisplay(), isVehicleDisplay(),
                        true, true, 1F, false, view, partialTicks);
            }
        } finally {
            if (thermal) mc.mcProfiler.endSection();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix(); GL11.glMatrixMode(matrixMode);
            if (ThermalFramebuffers.canBlit()) {
                ThermalFramebuffers.bind(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, read);
                ThermalFramebuffers.bind(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, draw);
            } else ThermalFramebuffers.bind(org.lwjgl.opengl.GL30.GL_FRAMEBUFFER, draw);
            GL11.glPopAttrib();
            try { isolated.close(); }
            catch(Exception failure) { throw new IllegalStateException("Camera render-state cleanup",failure); }
            finally { MCHeliScopeMarkerCompat.endScopedMarkers();renderingScopedWorld=false; }
        }
    }

    public static void render(Minecraft mc, float partialTicks) {
        if (isModelLensDisplay() || !isActive(mc)) return;
        if (sensorDisplayValid) {
            renderCameraDisplay(mc, false, false, isBinocularDisplay(), isVehicleDisplay(),
                    isVehicleDisplay() || flirEnabled, isThermalCapture(), 1F);
        } else {
            boolean shaders = GLContext.getCapabilities().OpenGL20;
            int program = shaders ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0;
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            try {
                mc.entityRenderer.setupOverlayRendering();
                if (shaders) GL20.glUseProgram(0);
                GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_FOG);
                GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glDisable(GL11.GL_STENCIL_TEST);
                GL11.glColorMask(true, true, true, true);
                GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_BLEND);
                GL11.glColor4f(0, 0, 0, 1);
                ScaledResolution scaled = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
                drawFullscreenQuad(scaled.getScaledWidth(), scaled.getScaledHeight());
            } finally { if (shaders) GL20.glUseProgram(program); GL11.glPopAttrib(); }
        }
    }

    static void render(Minecraft mc, float partialTicks, boolean vehicleOverlay) {
        if (isVehicleDisplay() == vehicleOverlay) render(mc, partialTicks);
    }

    static boolean replacesPrimaryScene(Minecraft mc) {
        return isActive(mc) && !isModelLensDisplay();
    }

    /** Graphics boundary shared by sampled fullscreen sensors and physical lenses. */
    static void renderCameraDisplay(Minecraft mc, boolean modelDisplay, boolean refreshSensorDisplay,
                                    boolean binocularDisplay, boolean vehicleDisplay, boolean sensorEnabled,
                                    boolean thermalDisplay, float magnification) {
        renderCameraDisplay(mc, modelDisplay, refreshSensorDisplay, binocularDisplay, vehicleDisplay,
                sensorEnabled, thermalDisplay, magnification, true, null, 0F);
    }

    private static void renderCameraDisplay(Minecraft mc, boolean modelDisplay, boolean refreshSensorDisplay,
                                    boolean binocularDisplay, boolean vehicleDisplay, boolean sensorEnabled,
                                    boolean thermalDisplay, float magnification, boolean present,
                                    CameraView markerView, float partialTicks) {
        if (thermalDisplay ? !ensureShader() : !ensureColorLensShader()) return;
        boolean cachedSensorDisplay = !modelDisplay && (thermalDisplay || binocularDisplay || vehicleDisplay);
        if (cachedSensorDisplay && !ensureColorLensShader()) return;
        if (cachedSensorDisplay && !refreshSensorDisplay && !sensorDisplayValid) return;
        boolean colorLensShader = !thermalDisplay
                && ensureColorLensShader();
        int previousFramebuffer = GL11.glGetInteger(EXTFramebufferObject.GL_FRAMEBUFFER_BINDING_EXT);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int previousTexture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        int previousTexture2 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        int previousTexture3 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(previousActiveTexture);
        int previousMatrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        boolean modelMatricesPushed = false;
        int imageWidth = thermalDisplay ? CAMERA.width() : MODEL_LENS_SIZE;
        int imageHeight = thermalDisplay ? CAMERA.height() : MODEL_LENS_SIZE;
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            if (modelDisplay) {
                ensureModelLensFramebuffer(MODEL_LENS_SIZE, MODEL_LENS_SIZE);
            } else if (cachedSensorDisplay && refreshSensorDisplay) {
                if (sensorDisplayFramebuffer == null
                        || sensorDisplayFramebuffer.framebufferWidth != imageWidth
                        || sensorDisplayFramebuffer.framebufferHeight != imageHeight) {
                    if (sensorDisplayFramebuffer != null) sensorDisplayFramebuffer.deleteFramebuffer();
                    sensorDisplayFramebuffer = new Framebuffer(imageWidth, imageHeight, false);
                    sensorDisplayValid = false;
                }
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, thermalDisplay ? CAMERA.sceneTexture() : colorSceneTexture);
            int targetWidth = mc.displayWidth;
            int targetHeight = mc.displayHeight;
            if (modelDisplay) {
                modelLensFramebuffer.bindFramebuffer(true);
                GL11.glClearColor(0F, 0F, 0F, 1F);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                targetWidth = MODEL_LENS_SIZE;
                targetHeight = MODEL_LENS_SIZE;
                pushOrthoProjection(targetWidth, targetHeight);
                modelMatricesPushed = true;
            } else if (cachedSensorDisplay && refreshSensorDisplay) {
                sensorDisplayFramebuffer.bindFramebuffer(true);
                targetWidth = imageWidth;
                targetHeight = imageHeight;
                pushOrthoProjection(targetWidth, targetHeight);
                modelMatricesPushed = true;
            } else {
                mc.entityRenderer.setupOverlayRendering();
            }

            GL11.glColorMask(true, true, true, true);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            float sourceAspect = modelDisplay && thermalDisplay && scopedSceneCaptured
                    ? (float)CAMERA.width() / Math.max(CAMERA.height(), 1)
                    : scopedSceneCaptured ? 1F : (float)mc.displayWidth / Math.max(mc.displayHeight, 1);
            float sampledMagnification = scopedSceneCaptured
                    ? 1F : Math.max(1F, magnification);
            if (cachedSensorDisplay && !refreshSensorDisplay) {
                bindCachedSensorDisplay();
            } else if (colorLensShader) {
                GL20.glUseProgram(colorLensShaderProgram);
                GL20.glUniform1i(colorLensSceneTextureUniform, 0);
                GL20.glUniform1f(colorLensSourceAspectUniform, sourceAspect);
                GL20.glUniform1f(colorLensModelMagnificationUniform, sampledMagnification);
            } else {
                CAMERA.bindDisplay(targetWidth, targetHeight, modelDisplay, binocularDisplay,
                        vehicleDisplay, sensorEnabled, thermalDisplay,
                        sourceAspect, sampledMagnification);
            }
            if (modelDisplay) {
                drawFullscreenQuad(targetWidth, targetHeight);
                GL20.glUseProgram(0);
                if (markerView != null)
                    drawThermalMarkers(mc, markerView, partialTicks, targetWidth, targetHeight, true);
                pushOrthoProjection(targetWidth, targetHeight);
                try { drawModelLensHud(mc, targetWidth, targetHeight); }
                finally { popOrthoProjection(); }
                modelLensValid = true;
            } else {
                if (cachedSensorDisplay && refreshSensorDisplay) {
                    drawFullscreenQuad(targetWidth, targetHeight);
                    popOrthoProjection();
                    modelMatricesPushed = false;
                    sensorPresentationValid = false;
                    if (markerView != null) {
                        resolveSensorPresentation(mc, markerView, partialTicks);
                        sensorPresentationValid = true;
                    }
                    sensorDisplayValid = true;
                    OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, previousFramebuffer);
                    if (present) {
                        mc.entityRenderer.setupOverlayRendering();
                        bindCachedSensorDisplay();
                    }
                }
                if (present) {
                    ScaledResolution scaled = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
                    drawFullscreenQuad(scaled.getScaledWidth(), scaled.getScaledHeight());
                }
            }
        } finally {
            if (modelMatricesPushed) {
                popOrthoProjection();
            }
            if (modelDisplay || cachedSensorDisplay) {
                OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, previousFramebuffer);
            }
            GL20.glUseProgram(previousProgram);
            GL11.glPopAttrib();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture1);
            GL13.glActiveTexture(GL13.GL_TEXTURE2);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture2);
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture3);
            GL13.glActiveTexture(previousActiveTexture);
            GL11.glMatrixMode(previousMatrixMode);
        }
    }

    private static void resolveSensorPresentation(Minecraft mc, CameraView view, float partialTicks) {
        int width = mc.displayWidth;
        int height = mc.displayHeight;
        if (sensorPresentationFramebuffer == null) {
            sensorPresentationFramebuffer = new Framebuffer(width, height, false);
        } else if (sensorPresentationFramebuffer.framebufferWidth != width
                || sensorPresentationFramebuffer.framebufferHeight != height) {
            sensorPresentationFramebuffer.createBindFramebuffer(width, height);
        }
        sensorPresentationFramebuffer.bindFramebuffer(true);
        pushOrthoProjection(width, height);
        try {
            // Run the thermal shader at sensor resolution and rasterize markers at display resolution.
            bindColorDisplay(sensorDisplayFramebuffer.framebufferTexture);
            drawFullscreenQuad(width, height);
            GL20.glUseProgram(0);
            drawThermalMarkers(mc, view, partialTicks, width, height, false);
        } finally {
            popOrthoProjection();
        }
    }

    private static void drawThermalMarkers(Minecraft mc, CameraView view, float partialTicks,
            int width, int height, boolean modelDisplay) {
        // Match the centered crop used by the thermal shader for a square model lens.
        float aspect = modelDisplay ? (float)view.width / view.height : 1F;
        float cropX = Math.max(aspect, 1F);
        float cropY = Math.max(1F / aspect, 1F);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glScalef(cropX, cropY, 1F);
        GL11.glMultMatrix(view.projection);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadMatrix(view.modelView);
        WGMapScopeCompat.renderWaypoints(partialTicks, modelDisplay ? 0.8F : 0.4F);
        if (!mc.gameSettings.hideGUI)
            MCHeliScopeMarkerCompat.renderCameraMarkers(mc, width, height,
                    view.width, view.height, cropX, cropY, modelDisplay ? 2 : 1);
    }

    private static void bindCachedSensorDisplay() {
        bindColorDisplay((sensorPresentationValid ? sensorPresentationFramebuffer
                : sensorDisplayFramebuffer).framebufferTexture);
    }

    private static void bindColorDisplay(int texture) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL20.glUseProgram(colorLensShaderProgram);
        GL20.glUniform1i(colorLensSceneTextureUniform, 0);
        GL20.glUniform1f(colorLensSourceAspectUniform, 1F);
        GL20.glUniform1f(colorLensModelMagnificationUniform, 1F);
    }

    private static boolean tryBeginThermalSample() {
        if (!CameraRenderManager.INSTANCE.hasCapture()) return false;
        ThermalProfile profile = activeProfile();
        if (profile == null) return false;
        // Throttle acquisition, while the cached lens follows the weapon every frame.
        if (isVehicleDisplay()) {
            if (!SENSOR_CLOCK.tryAcquireVehicle(sensorDevice, profile.maxFramesPerSecond, System.nanoTime())) return false;
        } else if (isModelLensDisplay()
                && !SENSOR_CLOCK.tryAcquire(sensorDevice, profile.maxFramesPerSecond, System.nanoTime())) return false;
        CAMERA.beginSample(profile);
        return true;
    }

    private static ThermalProfile activeProfile() {
        if (isVehicleDisplay()) return ThermalRenderApi.vehicleSensorProfile();
        if (FlansModClient.currentScope instanceof AttachmentType)
            return ((AttachmentType)FlansModClient.currentScope).thermalProfile;
        if (FlansModClient.currentScope instanceof GunType)
            return ((GunType)FlansModClient.currentScope).thermalProfile;
        return ThermalProfile.DEFAULT;
    }

    private static boolean isActive(Minecraft mc) {
        if (mc.thePlayer == null) return false;
        if (mc.currentScreen != null) {
            return (mc.currentScreen instanceof GuiChat || mc.currentScreen instanceof net.minecraft.client.gui.GuiIngameMenu)
                    && isVehicleDisplay();
        }
        return isVehicleDisplay() || FlansModClient.zoomProgress > 0.9F
                && (hasScopeThermalVision() || usesModelScopeLens(FlansModClient.currentScope));
    }

    private static boolean hasThermalVision() {
        return isVehicleDisplay() || hasScopeThermalVision();
    }

    private static boolean isThermalCapture() {
        return thermalCapture(hasScopeThermalVision(), isVehicleDisplay(), flirEnabled);
    }

    /** Device capability keeps controls/lens geometry active; the switch selects acquisition. */
    static boolean thermalCapture(boolean capable, boolean vehicle, boolean enabled) {
        return vehicle || capable && enabled;
    }

    private static boolean hasScopeThermalVision() {
        if (FlansModClient.currentScope instanceof AttachmentType) {
            return ((AttachmentType)FlansModClient.currentScope).hasThermalVision;
        }
        return FlansModClient.currentScope instanceof GunType
                && ((GunType)FlansModClient.currentScope).hasThermalVision;
    }

    private static boolean isBinocularDisplay() {
        return isVehicleDisplay() || FlansModClient.currentScope instanceof GunType
                && ((GunType)FlansModClient.currentScope).hasThermalVision;
    }

    private static boolean isModelLensDisplay() {
		return !isVehicleDisplay() && usesModelScopeLens(FlansModClient.currentScope);
    }

    private static boolean isVehicleDisplay() {
        return ThermalRenderApi.isVehicleCameraActive()
                && !(FlansModClient.zoomProgress > 0.9F && (hasScopeThermalVision()
                || usesModelScopeLens(FlansModClient.currentScope)));
    }

    private static float getSecondaryCameraMagnification(float partialTicks) {
        IScope scope = FlansModClient.currentScope;
        float desiredMagnification = scope == null ? 1F
                : Math.max(1F, ScopeZoom.factor(scope, partialTicks) * scope.getFOVFactor());
        if (!usesExplicitMagnification()) {
            return desiredMagnification;
        }

        // The centered thermal fallback is drawn without the model aperture inset.
        float fallbackDiameter=hasThermalVision() && !hasPictureInPictureLensGeometry(scope)
                ? POST_COMPOSITE_THERMAL_RADIUS_FRACTION*2F
                : MODEL_SCOPE_LENS_DIAMETER_FRACTION*POST_COMPOSITE_LENS_INSET;
        return modelLensMagnification(desiredMagnification,fallbackDiameter);
    }

    private static float modelLensMagnification(float desiredMagnification,float fallbackDiameter) {
        // Use the aperture that the late pass actually draws. Custom model scale
        // and ADS projection can change its diameter independently of the nominal lens.
        float lensDiameterFraction;
        if (postCompositeLensGeometryValid) {
            float low=Float.POSITIVE_INFINITY, high=Float.NEGATIVE_INFINITY;
            for(int i=1;i<=POST_COMPOSITE_LENS_SEGMENTS;i++) {
                low=Math.min(low,postCompositeLensNdcY[i]);
                high=Math.max(high,postCompositeLensNdcY[i]);
            }
            lensDiameterFraction=(high-low)*0.5F;
        } else lensDiameterFraction=fallbackDiameter;
        return Float.isFinite(lensDiameterFraction) && lensDiameterFraction>0.0001F
                ? desiredMagnification/lensDiameterFraction : desiredMagnification;
    }

    private static boolean usesExplicitMagnification() {
        if (FlansModClient.currentScope instanceof AttachmentType) {
            return ((AttachmentType)FlansModClient.currentScope).magnification > 0F;
        }
        return FlansModClient.currentScope instanceof GunType
                && ((GunType)FlansModClient.currentScope).magnification > 0F;
    }

    static boolean isColorPictureInPictureDisplay() {
        if (isVehicleDisplay()) return false;
        if (hasThermalVision()) {
            return false;
        }
        if (FlansModClient.currentScope instanceof AttachmentType) {
            AttachmentType attachment = (AttachmentType)FlansModClient.currentScope;
            return attachment.pictureInPicture && !attachment.thermalOnModel;
        }
        return FlansModClient.currentScope instanceof GunType
                && ((GunType)FlansModClient.currentScope).pictureInPicture;
    }

	public static boolean usesModelScopeLens(IScope scope) {
		if (scope instanceof AttachmentType) {
			AttachmentType attachment = (AttachmentType)scope;
			return attachment.thermalOnModel || attachment.pictureInPicture;
		}
		return scope instanceof GunType && ((GunType)scope).pictureInPicture;
    }

    public static boolean isModelLensActive() {
        return isActive(Minecraft.getMinecraft()) && isModelLensDisplay();
    }

    public static boolean isRenderingScopedWorld() {
        return renderingScopedWorld;
    }

    public static void beginModelLensFrame() {
        postCompositeLensGeometryValid = false;
        AttachmentLightRenderer.beginFrame();
        Minecraft mc = Minecraft.getMinecraft();
        CameraRenderManager.INSTANCE.beginFrame(mc);
        SENSOR_CLOCK.setWorld(mc.theWorld);
        if (!isActive(mc)) cameraWaitingSince = Long.MIN_VALUE;
    }

    static void invalidateCameraResources() {
        cameraWaitingSince=Long.MIN_VALUE;
        sceneCaptured = false; scopedSceneCaptured = false; modelLensValid = false; sensorDisplayValid = false;
        colorSceneTexture = 0;
        cameraUnavailable = false;
        if (modelLensFramebuffer != null) modelLensFramebuffer.deleteFramebuffer();
        if (sensorDisplayFramebuffer != null) sensorDisplayFramebuffer.deleteFramebuffer();
        if (sensorPresentationFramebuffer != null) sensorPresentationFramebuffer.deleteFramebuffer();
        modelLensFramebuffer = null; sensorDisplayFramebuffer = null;
        sensorPresentationFramebuffer = null; sensorPresentationValid = false;
        CAMERA.destroy();
    }

    private static void synchronizeThermalSensor(Minecraft mc) {
        Object device = isVehicleDisplay() ? ThermalRenderApi.vehicleSensorDevice() : FlansModClient.currentScope;
        boolean worldChanged = SENSOR_CLOCK.setWorld(mc.theWorld);
        if (worldChanged || device != sensorDevice || sensorViewer != mc.renderViewEntity) {
            cameraWaitingSince=Long.MIN_VALUE;
            cameraUnavailable = false;
            sceneCaptured = false;
            scopedSceneCaptured = false;
            modelLensValid = false;
            sensorDisplayValid = false;
        }
        sensorDevice = device;
        sensorViewer = mc.renderViewEntity;
    }

    /** Window coordinates use the same bottom-left origin as MCHR projections. */
    static boolean isInsideModelLens(float windowX, float windowY) {
        if (!postCompositeLensGeometryValid || !isModelLensActive()) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        float x = windowX * 2F / mc.displayWidth - 1F;
        float y = windowY * 2F / mc.displayHeight - 1F;
        boolean inside = false;
        for (int i = 1, j = POST_COMPOSITE_LENS_SEGMENTS;
                i <= POST_COMPOSITE_LENS_SEGMENTS; j = i++) {
            float xi = postCompositeLensNdcX[i];
            float yi = postCompositeLensNdcY[i];
            float xj = postCompositeLensNdcX[j];
            float yj = postCompositeLensNdcY[j];
            if ((yi > y) != (yj > y)
                    && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
                inside = !inside;
            }
        }
        return inside;
    }

    public static int getModelLensTexture() {
        return modelLensValid && modelLensFramebuffer != null
                ? modelLensFramebuffer.framebufferTexture : -1;
    }

    /** Every camera feed is composited after primary pack finalization. */
    public static boolean usesPostCompositeModelLens() {
        return isModelLensActive() && modelLensValid
                && (hasThermalVision() || hasPictureInPictureLensGeometry(FlansModClient.currentScope));
    }

    /**
     * Capture the projected aperture for primary HUD marker filtering and the
     * late shader PiP pass. The latter cannot use depth to clip the scope housing,
     * so it follows the model-space aperture while ADS alignment is still moving.
     */
    public static void capturePostCompositeModelLensGeometry(float lensX, float lensY,
            float lensZ, float lensRadius, float scale) {
        captureModelLensGeometry(lensX * scale, lensY * scale, lensZ * scale,
                0F, 0F, 1F, 0F, 1F, 0F, lensRadius * scale);
    }

    /** Model-local right/up vectors let custom optics share the exact late aperture. */
    public static void captureModelLensGeometry(float x, float centerY, float centerZ,
            float rightX, float rightY, float rightZ, float upX, float upY, float upZ, float radius) {
        // Replayed targets can carry the same optic as the viewer. Their weapon
        // transforms must never replace the primary first-person aperture.
        if (renderingScopedWorld || ThermalRenderApi.isHeatPass()) return;
        if (!isModelLensActive() || radius <= 0F) {
            postCompositeLensGeometryValid = false;
            return;
        }

        postCompositeLensModelView.clear();
        postCompositeLensProjection.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, postCompositeLensModelView);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, postCompositeLensProjection);

        radius *= POST_COMPOSITE_LENS_INSET;
        if (!projectPostCompositeLensVertex(x, centerY, centerZ, 0)) {
            postCompositeLensGeometryValid = false;
            return;
        }

        for (int index = 0; index <= POST_COMPOSITE_LENS_SEGMENTS; index++) {
            double angle = Math.PI * 2D * index / POST_COMPOSITE_LENS_SEGMENTS;
            float horizontal = (float)Math.cos(angle);
            float vertical = (float)Math.sin(angle);
            if (!projectPostCompositeLensVertex(x + (horizontal * rightX + vertical * upX) * radius,
                    centerY + (horizontal * rightY + vertical * upY) * radius,
                    centerZ + (horizontal * rightZ + vertical * upZ) * radius, index + 1)) {
                postCompositeLensGeometryValid = false;
                return;
            }
        }
        postCompositeLensGeometryValid = true;
    }

    private static boolean projectPostCompositeLensVertex(float x, float y, float z,
            int index) {
        float eyeX = postCompositeLensModelView.get(0) * x
                + postCompositeLensModelView.get(4) * y
                + postCompositeLensModelView.get(8) * z
                + postCompositeLensModelView.get(12);
        float eyeY = postCompositeLensModelView.get(1) * x
                + postCompositeLensModelView.get(5) * y
                + postCompositeLensModelView.get(9) * z
                + postCompositeLensModelView.get(13);
        float eyeZ = postCompositeLensModelView.get(2) * x
                + postCompositeLensModelView.get(6) * y
                + postCompositeLensModelView.get(10) * z
                + postCompositeLensModelView.get(14);
        float eyeW = postCompositeLensModelView.get(3) * x
                + postCompositeLensModelView.get(7) * y
                + postCompositeLensModelView.get(11) * z
                + postCompositeLensModelView.get(15);

        float clipX = postCompositeLensProjection.get(0) * eyeX
                + postCompositeLensProjection.get(4) * eyeY
                + postCompositeLensProjection.get(8) * eyeZ
                + postCompositeLensProjection.get(12) * eyeW;
        float clipY = postCompositeLensProjection.get(1) * eyeX
                + postCompositeLensProjection.get(5) * eyeY
                + postCompositeLensProjection.get(9) * eyeZ
                + postCompositeLensProjection.get(13) * eyeW;
        float clipW = postCompositeLensProjection.get(3) * eyeX
                + postCompositeLensProjection.get(7) * eyeY
                + postCompositeLensProjection.get(11) * eyeZ
                + postCompositeLensProjection.get(15) * eyeW;
        if (clipW <= 0.00001F) {
            return false;
        }

        float ndcX = clipX / clipW;
        float ndcY = clipY / clipW;
        if (Float.isNaN(ndcX) || Float.isInfinite(ndcX)
                || Float.isNaN(ndcY) || Float.isInfinite(ndcY)) {
            return false;
        }
        postCompositeLensNdcX[index] = ndcX;
        postCompositeLensNdcY[index] = ndcY;
        return true;
    }

    public static boolean hasPictureInPictureLensGeometry(IScope scope) {
        if (scope instanceof AttachmentType) {
            return ((AttachmentType)scope).pictureInPicture;
        }
        return scope instanceof GunType && ((GunType)scope).pictureInPicture;
    }

    public static void renderPostCompositeModelLens(Minecraft mc, float partialTicks) {
        if (!usesPostCompositeModelLens() || mc.currentScreen != null
                || modelLensFramebuffer == null) {
            return;
        }

        // Use the physical aperture, including custom thermal optics. The centered
        // fallback supports older content models that do not report an aperture.
        boolean useProjectedGeometry = postCompositeLensGeometryValid;
        if (!useProjectedGeometry && !hasThermalVision()) {
            return;
        }

        ScaledResolution scaled = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        Framebuffer target = mc.getFramebuffer();
        renderLensImage(target.framebufferObject, target.framebufferWidth, target.framebufferHeight,
                scaled.getScaledWidth(), scaled.getScaledHeight(), modelLensFramebuffer.framebufferTexture,
                useProjectedGeometry, mc, NightVisionGogglesEffect.getIntensity(mc, partialTicks));
    }

    /** Pure graphics boundary; camera selection and ADS state stay in the caller. */
    static void renderLensImage(int targetFramebuffer, int targetWidth, int targetHeight,
            int width, int height, int texture, boolean useProjectedGeometry) {
        renderLensImage(targetFramebuffer, targetWidth, targetHeight, width, height,
                texture, useProjectedGeometry, null, 0F);
    }

    static void renderLensImage(int targetFramebuffer, int targetWidth, int targetHeight,
            int width, int height, int texture, boolean useProjectedGeometry,
            Minecraft minecraft, float nightVisionIntensity) {
        int previousFramebuffer = GL11.glGetInteger(EXTFramebufferObject.GL_FRAMEBUFFER_BINDING_EXT);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousMatrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        boolean separateRead = ThermalFramebuffers.canBlit();
        int previousReadFramebuffer = separateRead ? GL11.glGetInteger(
                EXTFramebufferBlit.GL_READ_FRAMEBUFFER_BINDING_EXT) : previousFramebuffer;

        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        pushOrthoProjection(width, height);
        try {
            ThermalFramebuffers.bind(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, targetFramebuffer);
            GL11.glViewport(0, 0, targetWidth, targetHeight);
            if (!bindPostCompositeLens(texture)) return;
            if (nightVisionIntensity > 0.001F
                    && !NightVisionGogglesEffect.bindScopeLens(minecraft, nightVisionIntensity)) return;

            GL11.glBegin(GL11.GL_TRIANGLE_FAN);
            GL11.glTexCoord2f(0.5F, 0.5F);
            if (useProjectedGeometry) {
                GL11.glVertex3f(toOverlayX(postCompositeLensNdcX[0], width),
                        toOverlayY(postCompositeLensNdcY[0], height), -90F);
                for (int index = 0; index <= POST_COMPOSITE_LENS_SEGMENTS; index++) {
                    double angle = Math.PI * 2D * index / POST_COMPOSITE_LENS_SEGMENTS;
                    float horizontal = (float)Math.cos(angle);
                    float vertical = (float)Math.sin(angle);
                    GL11.glTexCoord2f(0.5F + horizontal * 0.5F,
                            0.5F + vertical * 0.5F);
                    GL11.glVertex3f(toOverlayX(postCompositeLensNdcX[index + 1], width),
                            toOverlayY(postCompositeLensNdcY[index + 1], height), -90F);
                }
            } else {
                float centerX = width * 0.5F;
                float centerY = height * 0.5F;
                float radius = height * POST_COMPOSITE_THERMAL_RADIUS_FRACTION;
                GL11.glVertex3f(centerX, centerY, -90F);
                for (int index = 0; index <= 64; index++) {
                    double angle = Math.PI * 2D * index / 64D;
                    float horizontal = (float)Math.cos(angle);
                    float vertical = (float)Math.sin(angle);
                    GL11.glTexCoord2f(0.5F + horizontal * 0.5F,
                            0.5F + vertical * 0.5F);
                    GL11.glVertex3f(centerX + horizontal * radius,
                            centerY - vertical * radius, -90F);
                }
            }
            GL11.glEnd();
            HitmarkerScopeCompat.renderAfterLens(minecraft);
        } finally {
            postCompositeLensGeometryValid = false;
            popOrthoProjection();
            GL20.glUseProgram(previousProgram);
            // Draw-buffer attributes belong to the caller's FBO (GL_BACK on a window).
            if (separateRead) {
                ThermalFramebuffers.bind(EXTFramebufferBlit.GL_READ_FRAMEBUFFER_EXT, previousReadFramebuffer);
                ThermalFramebuffers.bind(EXTFramebufferBlit.GL_DRAW_FRAMEBUFFER_EXT, previousFramebuffer);
            } else OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, previousFramebuffer);
            GL11.glPopAttrib();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
            GL13.glActiveTexture(previousActiveTexture);
            GL11.glMatrixMode(previousMatrixMode);
        }
    }

    /** Shader packs leave unrelated samplers enabled; fixed-function texturing
     * multiplies those into the lens. An explicit pass samples only this image. */
    static boolean bindPostCompositeLens(int texture) {
        if (!ensureColorLensShader()) return false;
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL20.glUseProgram(colorLensShaderProgram);
        GL20.glUniform1i(colorLensSceneTextureUniform, 0);
        GL20.glUniform1f(colorLensSourceAspectUniform, 1F);
        GL20.glUniform1f(colorLensModelMagnificationUniform, 1F);
        GL11.glColorMask(true, true, true, true);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColor4f(1F, 1F, 1F, 1F);
        return true;
    }

    private static float toOverlayX(float ndcX, int width) {
        return (ndcX * 0.5F + 0.5F) * width;
    }

    private static float toOverlayY(float ndcY, int height) {
        return (0.5F - ndcY * 0.5F) * height;
    }

    public static boolean isFlirEnabled() {
        return flirEnabled;
    }

    public static boolean toggleFlir() {
        flirEnabled = !flirEnabled;
        cameraWaitingSince=Long.MIN_VALUE;
        // A cached heat frame cannot be presented as a colour frame (or vice versa).
        // Keep device admission deadlines so toggling cannot bypass the sensor budget.
        sceneCaptured = false; scopedSceneCaptured = false; modelLensValid = false; sensorDisplayValid = false;
        return flirEnabled;
    }

    public static boolean isThermalScopeActive(Minecraft mc) {
		return isActive(mc) && hasThermalVision();
    }

    // Acquisition/mode-switch failures are transient. Only a continuous failure
    // for this viewing session merits an on-screen warning; logs remain immediate.
    static boolean showCameraFailure(boolean active,boolean waiting,long now) {
        if(!active || !waiting) { cameraWaitingSince=Long.MIN_VALUE;return false; }
        if(cameraWaitingSince==Long.MIN_VALUE) cameraWaitingSince=now;
        return now-cameraWaitingSince>=CAMERA_STATUS_DELAY_NANOS;
    }

    public static void renderStatus(Minecraft mc) {
        if (!isActive(mc)) { cameraWaitingSince=Long.MIN_VALUE;return; }
        boolean imageValid = isModelLensDisplay() ? modelLensValid : sensorDisplayValid;
        boolean waiting = cameraUnavailable || !imageValid;
        boolean showFailure=showCameraFailure(true,waiting,System.nanoTime());
        if(waiting && !showFailure) return;
        if (!waiting && (isModelLensDisplay() || isVehicleDisplay())) return;
        ScaledResolution scaled = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        String key = GameSettings.getKeyDisplayString(KeyInputHandler.thermalScopeKey.getKeyCode());
        String text = cameraUnavailable ? "CAMERA UNAVAILABLE" : !imageValid ? "ACQUIRING CAMERA"
                : (flirEnabled ? "FLIR ON" : "FLIR OFF") + " [" + key + "]";
        int x = (scaled.getScaledWidth() - mc.fontRenderer.getStringWidth(text)) / 2;
        float displayTop = isBinocularDisplay() ? 0.145F : 0.3535F;
        int y = Math.max(2, Math.round(scaled.getScaledHeight() * displayTop) - 12);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            mc.entityRenderer.setupOverlayRendering();
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            mc.fontRenderer.drawStringWithShadow(text, x, y,
                    cameraUnavailable ? 0xFF6666 : flirEnabled ? 0xFFF4D0 : 0xC9C9C9);
        } finally {
            GL11.glPopAttrib();
        }
    }

    /** Draw after other mods' vehicle/sight HUDs, which can cover the helmet overlay. */
    public static void renderRefreshRate(Minecraft mc) {
        if (!isActive(mc) || isModelLensDisplay() || !hasThermalVision() || !sensorDisplayValid) return;
        ScaledResolution scaled = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        drawRefreshRate(mc, activeProfile(), scaled.getScaledWidth(), scaled.getScaledHeight(),
                isVehicleDisplay(), isBinocularDisplay());
    }

    static void drawRefreshRate(Minecraft mc, ThermalProfile profile, int width, int height,
                                boolean vehicle, boolean binocular) {
        String label = refreshRateLabel(profile, vehicle);
        if (label == null) return;
        float scale = vehicle ? 1.5F : 1F;
        float x = vehicle ? (width - mc.fontRenderer.getStringWidth(label) * scale) * 0.5F
                : binocular ? 4 : Math.max(4, Math.round(width * 0.5F - height * 0.30F));
        int y = vehicle || binocular ? 4 : Math.round(height * 0.36F);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousMatrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        pushOrthoProjection(width, height);
        try {
            GL20.glUseProgram(0);
            // Thermal and shader passes leave samplers on these units enabled.
            for (int unit = 1; unit <= 3; unit++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                GL11.glDisable(GL11.GL_TEXTURE_2D);
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glTranslatef(x, y, 0F);
            GL11.glScalef(scale, scale, 1F);
            mc.fontRenderer.drawStringWithShadow(label, 0, 0, 0xFFFFFF);
        } finally {
            popOrthoProjection();
            GL20.glUseProgram(previousProgram);
            GL11.glPopAttrib();
            GL13.glActiveTexture(previousActiveTexture);
            GL11.glMatrixMode(previousMatrixMode);
        }
    }

    private static String refreshRateLabel(ThermalProfile profile, boolean showCap) {
        if (profile == null) return null;
        if (profile != rateLabelProfile || showCap != rateLabelShowsCap) {
            rateLabelProfile = profile;
            rateLabelShowsCap = showCap;
            rateLabel = showCap ? "CAP: " + profile.maxFramesPerSecond + "hz" : profile.maxFramesPerSecond + "Hz";
        }
        return rateLabel;
    }

    private static void ensureModelLensFramebuffer(int width, int height) {
        if (modelLensFramebuffer == null) {
            modelLensFramebuffer = new Framebuffer(width, height, false);
            modelLensFramebuffer.setFramebufferFilter(GL11.GL_LINEAR);
        } else if (modelLensFramebuffer.framebufferWidth != width
                || modelLensFramebuffer.framebufferHeight != height) {
            modelLensFramebuffer.createBindFramebuffer(width, height);
            modelLensFramebuffer.setFramebufferFilter(GL11.GL_LINEAR);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, modelLensFramebuffer.framebufferTexture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    static boolean ensureShader() { return ThermalCamera.ensureShader(); }

    static boolean ensureColorLensShader() {
        if (colorLensShaderProgram >= 0) {
            return true;
        }
        if (colorLensShaderUnavailable) {
            return false;
        }
        int vertex = compileShader(GL20.GL_VERTEX_SHADER, VERTEX_SHADER);
        int fragment = compileShader(GL20.GL_FRAGMENT_SHADER, COLOR_LENS_FRAGMENT_SHADER);
        if (vertex < 0 || fragment < 0) {
            if (vertex >= 0) GL20.glDeleteShader(vertex);
            if (fragment >= 0) GL20.glDeleteShader(fragment);
            colorLensShaderUnavailable = true;
            return false;
        }
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertex);
        GL20.glAttachShader(program, fragment);
        GL20.glLinkProgram(program);
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            GL20.glDeleteProgram(program);
            colorLensShaderUnavailable = true;
            return false;
        }
        colorLensShaderProgram = program;
        colorLensSceneTextureUniform = GL20.glGetUniformLocation(program, "sceneTexture");
        colorLensSourceAspectUniform = GL20.glGetUniformLocation(program, "sourceAspect");
        colorLensModelMagnificationUniform = GL20.glGetUniformLocation(program, "modelMagnification");
        return true;
    }

    private static int compileShader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            com.flansmod.common.FlansMod.log("[Thermal] shader compile failed: " + GL20.glGetShaderInfoLog(shader, 4096));
            GL20.glDeleteShader(shader);
            return -1;
        }
        return shader;
    }

    private static void drawFullscreenQuad(int width, int height) {
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(0D, height, -90D, 0D, 0D);
        tessellator.addVertexWithUV(width, height, -90D, 1D, 0D);
        tessellator.addVertexWithUV(width, 0D, -90D, 1D, 1D);
        tessellator.addVertexWithUV(0D, 0D, -90D, 0D, 1D);
        tessellator.draw();
    }

    private static void pushOrthoProjection(int width, int height) {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0D, width, height, 0D, -1000D, 1000D);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
    }

    private static void popOrthoProjection() {
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
    }

    private static void drawModelLensHud(Minecraft mc, int width, int height) {
		if (!hasThermalVision()) {
			drawScopeReticle(mc, width, height);
			return;
		}

        String key = GameSettings.getKeyDisplayString(KeyInputHandler.thermalScopeKey.getKeyCode());
        String text = (flirEnabled ? "FLIR ON" : "FLIR OFF") + " [" + key + "]";

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        float textScale = width / 192F;
        GL11.glPushMatrix();
        GL11.glScalef(textScale, textScale, 1F);
        int scaledWidth = (int)(width / textScale);
        int textX = (scaledWidth - mc.fontRenderer.getStringWidth(text)) / 2;
        int textY = MODEL_LENS_CAP_Y + mc.fontRenderer.FONT_HEIGHT + 5;
        mc.fontRenderer.drawStringWithShadow(text, textX, textY,
                flirEnabled ? 0xFFF4D0 : 0xC9C9C9);
        drawModelLensRefreshRate(mc, activeProfile(), scaledWidth);
        GL11.glPopMatrix();

        if (drawScopeReticle(mc, width, height)) return;

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(0.3F, 1F, 0.35F, 1F);
        float reticleScale = width / 768F;
        GL11.glLineWidth(5F);
        int centerX = width / 2;
        int centerY = height / 2;
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex2f(centerX - 112F * reticleScale, centerY);
        GL11.glVertex2f(centerX - 12F * reticleScale, centerY);
        GL11.glVertex2f(centerX + 12F * reticleScale, centerY);
        GL11.glVertex2f(centerX + 112F * reticleScale, centerY);
        GL11.glVertex2f(centerX, centerY + 12F * reticleScale);
        GL11.glVertex2f(centerX, centerY + 112F * reticleScale);
        for (int offset = 32; offset <= 80; offset += 16) {
            float scaledOffset = offset * reticleScale;
            float tick = 5F * reticleScale;
            GL11.glVertex2f(centerX - scaledOffset, centerY - tick);
            GL11.glVertex2f(centerX - scaledOffset, centerY + tick);
            GL11.glVertex2f(centerX + scaledOffset, centerY - tick);
            GL11.glVertex2f(centerX + scaledOffset, centerY + tick);
            GL11.glVertex2f(centerX - tick, centerY + scaledOffset);
            GL11.glVertex2f(centerX + tick, centerY + scaledOffset);
        }
        GL11.glEnd();
        GL11.glBegin(GL11.GL_LINE_LOOP);
        for (int index = 0; index < 24; index++) {
            double angle = Math.PI * 2D * index / 24D;
            GL11.glVertex2d(centerX + Math.cos(angle) * 9D * reticleScale,
                    centerY + Math.sin(angle) * 9D * reticleScale);
        }
        GL11.glEnd();
        GL11.glColor4f(1F, 1F, 1F, 1F);
    }

    static void drawModelLensRefreshRate(Minecraft mc, ThermalProfile profile, int width) {
        String label = refreshRateLabel(profile, true);
        if (label == null) return;
        // Leave enough room for both ends of the label inside the circular aperture.
        int x = (width - mc.fontRenderer.getStringWidth(label)) / 2;
        mc.fontRenderer.drawStringWithShadow(label, x, MODEL_LENS_CAP_Y, 0xFFFFFF);
    }

	private static boolean drawScopeReticle(Minecraft mc, int width, int height) {
		String reticle = getPictureInPictureReticle(FlansModClient.currentScope);
		if (!TickHandlerClient.bindScopeOverlay(mc, reticle)) {
			return false;
		}

		GL11.glEnable(GL11.GL_TEXTURE_2D);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		float reticleScale = getPictureInPictureReticleScale(FlansModClient.currentScope);
		double left = width * (1D - reticleScale) * 0.5D;
		double top = height * (1D - reticleScale) * 0.5D;
		double right = left + width * reticleScale;
		double bottom = top + height * reticleScale;
		Tessellator tessellator = Tessellator.instance;
		boolean colorApplied = ScopeReticle.beginTexture(reticle);
		try {
			tessellator.startDrawingQuads();
			tessellator.addVertexWithUV(left, bottom, -89D, 0D, 1D);
			tessellator.addVertexWithUV(right, bottom, -89D, 1D, 1D);
			tessellator.addVertexWithUV(right, top, -89D, 1D, 0D);
			tessellator.addVertexWithUV(left, top, -89D, 0D, 0D);
			tessellator.draw();
		} finally {
			if (colorApplied) GL11.glPopAttrib();
		}
		return true;
	}

	static String getPictureInPictureReticle(IScope scope) {
		if (scope instanceof AttachmentType) {
			return ((AttachmentType)scope).pictureInPictureReticle;
		}
		if (scope instanceof GunType) {
			return ((GunType)scope).pictureInPictureReticle;
		}
		return null;
	}

	private static float getPictureInPictureReticleScale(IScope scope) {
		if (scope instanceof AttachmentType) {
			return Math.max(0.1F, ((AttachmentType)scope).pictureInPictureReticleScale);
		}
		if (scope instanceof GunType) {
			return Math.max(0.1F, ((GunType)scope).pictureInPictureReticleScale);
		}
		return 1F;
	}
}
