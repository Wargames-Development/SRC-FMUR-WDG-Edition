package com.flansmod.client.model.BFMCpack;

import com.flansmod.client.model.ModelAttachment;
import com.flansmod.common.FlansMod;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.AdvancedModelLoader;
import net.minecraftforge.client.model.IModelCustom;
import org.lwjgl.opengl.GL11;

public class ModelReapIR extends ModelAttachment {
    private static final ResourceLocation MODEL = new ResourceLocation(
            "flansmod", "models/BFMCpack/REAP-IR.obj");

    private IModelCustom scopeModel;
    private boolean modelLoadAttempted;

    @Override
    public void renderAttachment(float scale) {
        if (!modelLoadAttempted) {
            modelLoadAttempted = true;
            try {
                scopeModel = AdvancedModelLoader.loadModel(MODEL);
            } catch (RuntimeException exception) {
                FlansMod.logger.error("Failed to load the REAP-IR OBJ model", exception);
            }
        }
        if (scopeModel == null) return;

        GL11.glPushMatrix();
        try {
            GL11.glScalef(scale, scale, scale);
            scopeModel.renderAll();
        } finally {
            GL11.glPopMatrix();
        }
    }
}
