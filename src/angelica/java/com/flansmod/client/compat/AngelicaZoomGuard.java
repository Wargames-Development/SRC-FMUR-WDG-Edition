package com.flansmod.client.compat;

import com.flansmod.common.FlansMod;
import com.flansmod.common.guns.item.ItemGun;
import com.gtnewhorizons.angelica.config.AngelicaConfig;
import com.gtnewhorizons.angelica.zoom.Zoom;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.ObfuscationReflectionHelper;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;

import java.lang.reflect.Field;

public final class AngelicaZoomGuard {
    private final Field pressed = ReflectionHelper.findField(KeyBinding.class,
            ObfuscationReflectionHelper.remapFieldNames(KeyBinding.class.getName(), "pressed", "field_74513_e"));
    private final Field currentZoom = ReflectionHelper.findField(Zoom.class, "currentZoom");

    public static void register() {
        if (AngelicaConfig.enableZoom) {
            FMLCommonHandler.instance().bus().register(new AngelicaZoomGuard());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onInput(InputEvent event) {
        suppressZoom();
    }

    // Also cover switching slots while zoom is already held.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) suppressZoom();
    }

    private void suppressZoom() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemGun)) return;

        try {
            // Angelica reads the binding directly for scrolling and mouse sensitivity.
            KeyBinding key = Zoom.getZoomKey();
            if (key.getIsKeyPressed()) pressed.setBoolean(key, false);
            if (Zoom.isZoomedIn()) Zoom.resetZoom();
            // resetZoom leaves smooth zoom active until the interpolation finishes.
            if (Zoom.getCurrentZoom() != 1.0F) currentZoom.setFloat(null, 1.0F);
        } catch (IllegalAccessException | LinkageError incompatible) {
            FMLCommonHandler.instance().bus().unregister(this);
            FlansMod.logger.warn("Disabling incompatible Angelica zoom guard", incompatible);
        }
    }
}
