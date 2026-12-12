package com.flansmod.client.model.BFMCpack;

import com.flansmod.client.model.EnumAnimationType;
import com.flansmod.client.model.ModelGun;
import com.flansmod.client.tmt.ModelRendererTurbo;
import com.flansmod.client.tmt.PositionTextureVertex;
import com.flansmod.client.tmt.TexturedPolygon;
import com.flansmod.common.vector.Vector3f;
import org.lwjgl.opengl.GL11;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

public class ModelPGMHecateII extends ModelGun {
    private static final String MESH = "/assets/flansmod/models/pgm_hecate_ii.bin";
    private static final int ATLAS_SIZE = 2048;
    private static final float BOLT_AXIS_Y = 6.12F / 16F;
    private static final float BOLT_THROW = 4.48F / 16F;

    public ModelPGMHecateII() {
        loadMesh();
        mirrorThirdPerson = false;
        // The BFMC 8x underside sits 0.1 model pixels above its attachment origin.
        scopeAttachPoint = new Vector3f(6.40F / 16F, 7.155F / 16F, 0F);
        flashScale = 0.4F;
        hasFlash = true;
        setMuzzleFlashPoint(38.14F, 5.90F, 0F);

        thirdPersonOffset = new Vector3f(-0.32F, -0.07F, 0F);
        itemFrameOffset = new Vector3f(-0.90F, 0F, 0F);
        hasArms = true;
        rightArmPos = new Vector3f(0.179F, -0.778F, 0.140F);
        rightArmRot = new Vector3f(0F, 10F, -85F);
        rightArmScale = new Vector3f(0.75F, 1F, 0.75F);
        rightArmReloadPos = new Vector3f(rightArmPos);
        rightArmReloadRot = new Vector3f(rightArmRot);
        leftArmPos = new Vector3f(0.239F, -0.161F, -0.007F);
        leftArmRot = new Vector3f(73F, 55F, 0F);
        leftArmScale = new Vector3f(0.73F, 1.03F, 0.73F);
        leftArmReloadPos = new Vector3f(0.133F, -0.359F, 0.011F);
        leftArmReloadRot = new Vector3f(75F, 51F, 0F);
        leftHandAmmo = true;
        leftHandAmmoReloadOnly = true;

        animationType = EnumAnimationType.CUSTOM;
        tiltGunTime = 0.15F;
        unloadClipTime = 0.24F;
        loadClipTime = 0.24F;
        untiltGunTime = 0.37F;
        rotateGunVertical = 12F;
        rotateGunHorizontal = 18F;
        tiltGun = 26F;
        translateGun = new Vector3f(0.05F, -0.02F, -0.15F);
        translateClip = new Vector3f(0F, -0.90F, 0F);
        pumpDelay = 4;
        pumpTime = 16;
        pumpDelayAfterReload = 64;
    }

    @Override
    public void applyPumpTransform(float pumpProgress) {
        float travel = Math.max(0F, 1F - Math.abs(pumpProgress));
        // Lift around the bore axis before pulling back, then seat before rotating closed.
        float lift = Math.min(1F, travel / 0.30F);
        float stroke = Math.max(0F, (travel - 0.30F) / 0.70F);
        GL11.glTranslatef(-stroke * BOLT_THROW, BOLT_AXIS_Y, 0F);
        GL11.glRotatef(-58F * lift, 1F, 0F, 0F);
        GL11.glTranslatef(0F, -BOLT_AXIS_Y, 0F);
    }

    private void loadMesh() {
        InputStream resource = getClass().getResourceAsStream(MESH);
        if (resource == null) throw new IllegalStateException("Missing PGM Hecate II mesh " + MESH);
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(resource))) {
            if (input.readInt() != 0x50474D32) throw new IOException("Invalid mesh signature");
            gunModel = readPart(input);
            pumpModel = readPart(input);
            ammoModel = readPart(input);
            if (input.read() != -1) throw new IOException("Trailing mesh data");
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot load PGM Hecate II mesh", exception);
        }
    }

    private ModelRendererTurbo[] readPart(DataInputStream input) throws IOException {
        int count = input.readInt();
        if (count < 1 || count > 5000) throw new IOException("Invalid triangle count " + count);
        PositionTextureVertex[] vertices = new PositionTextureVertex[count * 3];
        TexturedPolygon[] faces = new TexturedPolygon[count];
        for (int face = 0; face < count; face++) {
            PositionTextureVertex[] triangle = new PositionTextureVertex[3];
            for (int corner = 0; corner < triangle.length; corner++) {
                triangle[corner] = new PositionTextureVertex(input.readFloat(), input.readFloat(),
                        input.readFloat(), input.readFloat(), input.readFloat());
                vertices[face * 3 + corner] = triangle[corner];
            }
            faces[face] = new TexturedPolygon(triangle);
        }
        ModelRendererTurbo part = new ModelRendererTurbo(this, 0, 0, ATLAS_SIZE, ATLAS_SIZE);
        part.copyTo(vertices, faces);
        return new ModelRendererTurbo[]{part};
    }
}
