package com.flansmod.client;

import com.flansmod.common.FlansMod;
import com.wdg.wgcore.client.territory.OrbitalBoundaryClientState;
import com.wdg.wgcore.client.territory.TerritoryBorderClientState;
import com.wdg.wgcore.client.territory.TerritoryBorderClientState.BorderColumn;
import com.wdg.wgcore.network.packet.OrbitalBoundarySnapshotPacket.LineData;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.multiplayer.WorldClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

/** Draws WGCore's synchronized borders using the PiP camera's matrices and depth. */
@SideOnly(Side.CLIENT)
final class WGCoreScopeCompat {
    private static boolean columnsChecked;
    private static Method columnsSnapshot;
    private static boolean orbitalUnavailable;

    private WGCoreScopeCompat() { }

    static void renderBorders(WorldClient world, CameraView view) {
        if (!Loader.isModLoaded("wgcore")) return;
        List<BorderColumn> columns = getColumns(world);
        List<LineData> orbitalLines = getOrbitalLines();
        if (!columns.isEmpty() || !orbitalLines.isEmpty()) drawBorders(view, columns, orbitalLines);
    }

    @SuppressWarnings("unchecked")
    private static List<BorderColumn> getColumns(WorldClient world) {
        try {
            if (!columnsChecked) {
                columnsChecked = true;
                // Current WGCore caches terrain-sampled columns per world.
                // Older releases expose the already-synchronized columns directly.
                try {
                    Method snapshot = TerritoryBorderClientState.class.getDeclaredMethod(
                            "getColumnsSnapshot", WorldClient.class);
                    snapshot.setAccessible(true);
                    columnsSnapshot = snapshot;
                } catch (NoSuchMethodException olderWGCore) {
                    columnsSnapshot = TerritoryBorderClientState.class.getMethod("getColumnsSnapshot");
                }
            }
            if (columnsSnapshot != null) {
                return (List<BorderColumn>) (columnsSnapshot.getParameterCount() == 0
                        ? columnsSnapshot.invoke(null) : columnsSnapshot.invoke(null, world));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            columnsSnapshot = null;
            FlansMod.logger.warn("WGCore territory borders are unavailable in PiP.", failure);
        }
        return Collections.emptyList();
    }

    private static List<LineData> getOrbitalLines() {
        if (!orbitalUnavailable) {
            try {
                if (OrbitalBoundaryClientState.hasLines()) return OrbitalBoundaryClientState.getSnapshot();
            } catch (LinkageError failure) {
                orbitalUnavailable = true;
                FlansMod.logger.warn("WGCore orbital boundaries are unavailable in PiP.", failure);
            }
        }
        return Collections.emptyList();
    }

    private static void drawBorders(CameraView view, List<BorderColumn> columns, List<LineData> orbitalLines) {
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            GL20.glUseProgram(0);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glColorMask(true, true, true, true);
            GL11.glEnable(GL11.GL_BLEND);
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            // Both snapshots are in world coordinates. Use the origin of the
            // captured PiP matrices and depth buffer.
            if (!columns.isEmpty()) drawColumns(view, columns);
            for (LineData line : orbitalLines) {
                if (line == null) continue;
                GL11.glLineWidth(Math.max(1.0F, line.getLineWidth()));
                GL11.glColor4f(line.getRed(), line.getGreen(), line.getBlue(), line.getAlpha());
                GL11.glBegin(GL11.GL_LINES);
                try {
                    GL11.glVertex3d(line.getStartX() - view.x, line.getStartY() - view.y, line.getStartZ() - view.z);
                    GL11.glVertex3d(line.getEndX() - view.x, line.getEndY() - view.y, line.getEndZ() - view.z);
                } finally {
                    GL11.glEnd();
                }
            }
        } finally {
            GL11.glPopAttrib();
            GL13.glActiveTexture(activeTexture);
            GL20.glUseProgram(program);
        }
    }

    private static void drawColumns(CameraView view, List<BorderColumn> columns) {
        GL11.glLineWidth(2.0F);
        GL11.glBegin(GL11.GL_LINES);
        try {
            for (BorderColumn column : columns) {
                if (column == null) continue;
                double x = column.getX() - view.x;
                double y = column.getY() - view.y;
                double z = column.getZ() - view.z;
                GL11.glColor4f(column.getRed(), column.getGreen(), column.getBlue(), 0.85F);
                GL11.glVertex3d(x, y, z);
                GL11.glVertex3d(x, y + column.getHeight(), z);
            }
        } finally {
            GL11.glEnd();
        }
    }
}
