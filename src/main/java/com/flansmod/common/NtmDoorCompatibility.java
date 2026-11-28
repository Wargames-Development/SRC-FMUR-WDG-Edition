package com.flansmod.common;

import net.minecraft.block.Block;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

public final class NtmDoorCompatibility {
    private enum DoorKind { NONE, MULTIBLOCK, LEGACY }

    // Class names keep this optional and let the installed NTM build own the door geometry.
    private static final ClassValue<DoorKind> DOOR_KIND = new ClassValue<DoorKind>() {
        @Override
        protected DoorKind computeValue(Class<?> type) {
            for (Class<?> current = type; current != null && current != Block.class; current = current.getSuperclass()) {
                switch (current.getName()) {
                    case "com.hbm.blocks.generic.BlockDoorGeneric":
                        return DoorKind.MULTIBLOCK;
                    case "com.hbm.blocks.generic.BlockFenceGate":
                        return DoorKind.NONE;
                    case "com.hbm.blocks.generic.BlockModDoor":
                    case "com.hbm.blocks.machine.BlastDoor":
                    case "com.hbm.blocks.machine.DummyBlockBlast":
                        return DoorKind.LEGACY;
                }
            }
            return DoorKind.NONE;
        }
    };

    private NtmDoorCompatibility() {}

    public static boolean isDoor(Block block) {
        return DOOR_KIND.get(block.getClass()) != DoorKind.NONE;
    }

    public static MovingObjectPosition projectileImpact(Block block, World world, MovingObjectPosition selection,
                                                         Vec3 start, Vec3 end) {
        if (DOOR_KIND.get(block.getClass()) != DoorKind.MULTIBLOCK) {
            return selection;
        }

        int x = selection.blockX, y = selection.blockY, z = selection.blockZ;
        AxisAlignedBB box = block.getCollisionBoundingBoxFromPool(world, x, y, z);
        if (box == null || box.minY == y && box.maxY == y) {
            return null;
        }
        // Rotated NTM doors can return bounds with their min and max reversed.
        AxisAlignedBB physical = AxisAlignedBB.getBoundingBox(
                Math.min(box.minX, box.maxX), Math.min(box.minY, box.maxY), Math.min(box.minZ, box.maxZ),
                Math.max(box.minX, box.maxX), Math.max(box.minY, box.maxY), Math.max(box.minZ, box.maxZ));
        MovingObjectPosition hit = physical.calculateIntercept(start, end);
        return hit == null ? null : new MovingObjectPosition(x, y, z, hit.sideHit, hit.hitVec);
    }
}
