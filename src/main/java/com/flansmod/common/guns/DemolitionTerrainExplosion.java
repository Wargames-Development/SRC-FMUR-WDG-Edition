package com.flansmod.common.guns;

import com.flansmod.common.blocks.IBreakableBlock;
import com.flansmod.common.wgc.Integrations;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFence;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** MCHR's voxel traversal and blast attenuation, bounded to the two FMUR demolition profiles. */
final class DemolitionTerrainExplosion {
    enum Profile {
        // Scale the contact hit from seven observed charges to a four-charge target.
        M112(3.75D, 1.35D * 7.33D * 7.33D, 1365D),
        IED(6D, 2D * 1.35D * 3.5D * 3.5D, 0D);

        final double radius;
        final double sourceDamage;
        final double contactDamage;

        Profile(double radius, double sourceDamage, double contactDamage) {
            this.radius = radius;
            this.sourceDamage = sourceDamage;
            this.contactDamage = Math.max(sourceDamage, contactDamage);
        }
    }

    // MCHR's spherical sample count for strengths below 30. Contact damage uses a single block.
    private static final int RAY_COUNT = 20 * 20 * 6;
    private static final double GOLDEN_ANGLE = Math.PI * (3D - Math.sqrt(5D));
    private static final double MIN_INCOMING = 0.05D;
    private static final double MIN_BREAK_DAMAGE = 2.85D;
    private static final double SURFACE_OFFSET = 0.75D;
    private static final double SURFACE_INSET = 0.0001D;

    private final World world;
    private final FlansModExplosion explosion;
    private final Profile profile;
    private final double radiusSquared;
    private final boolean integrated = Integrations.isWGCoreIntegrationEnabled();
    private final Map<ChunkPosition, Double> resistanceByBlock = new HashMap<>();
    private final Map<ChunkPosition, Double> incomingByBlock = new LinkedHashMap<>();
    private final double rayX;
    private final double rayY;
    private final double rayZ;
    private final double surfaceOffset;

    DemolitionTerrainExplosion(World world, FlansModExplosion explosion, Profile profile,
            MovingObjectPosition hit) {
        this.world = world;
        this.explosion = explosion;
        this.profile = profile;
        this.radiusSquared = profile.radius * profile.radius;
        boolean attached = hit != null && world.blockExists(hit.blockX, hit.blockY, hit.blockZ)
                && !world.isAirBlock(hit.blockX, hit.blockY, hit.blockZ);
        ForgeDirection face = ForgeDirection.UNKNOWN;
        if (attached && !explosion.exploder.isInWater()) {
            face = ForgeDirection.getOrientation(hit.sideHit);
        }
        surfaceOffset = face == ForgeDirection.UNKNOWN ? 0D : SURFACE_OFFSET;
        rayX = explosion.explosionX + SURFACE_OFFSET * face.offsetX;
        rayY = explosion.explosionY + SURFACE_OFFSET * face.offsetY;
        rayZ = explosion.explosionZ + SURFACE_OFFSET * face.offsetZ;
        if (attached) {
            record(hit.blockX, hit.blockY, hit.blockZ, world.getBlock(hit.blockX, hit.blockY, hit.blockZ),
                    profile.contactDamage / Math.max(1D, distanceSquared(hit.blockX, hit.blockY, hit.blockZ)));
        }
        if (face != ForgeDirection.UNKNOWN) {
            traceSurface(hit, face);
        }
        double limit = profile.radius + surfaceOffset;
        for (int i = 0; i < RAY_COUNT; i++) {
            double dy = 1D - 2D * (i + 0.5D) / RAY_COUNT;
            double horizontal = Math.sqrt(1D - dy * dy);
            double angle = i * GOLDEN_ANGLE;
            trace(Math.cos(angle) * horizontal, dy, Math.sin(angle) * horizontal, limit);
        }
    }

    Map<ChunkPosition, Double> impacts() {
        return incomingByBlock;
    }

    private void traceSurface(MovingObjectPosition hit, ForgeDirection face) {
        double reachSquared = Math.min(radiusSquared, profile.sourceDamage / MIN_BREAK_DAMAGE);
        int reach = (int) Math.sqrt(reachSquared);
        double plane = 0.5D - SURFACE_INSET;
        for (int u = -reach; u <= reach; u++) {
            for (int v = -reach; v <= reach; v++) {
                int x = hit.blockX + (face.offsetX == 0 ? u : 0);
                int y = hit.blockY + (face.offsetY == 0 ? v : 0);
                int z = hit.blockZ + (face.offsetZ != 0 ? 0 : face.offsetX != 0 ? u : v);
                if (distanceSquared(x, y, z) > reachSquared) continue;
                double dx = x + 0.5D + face.offsetX * plane - rayX;
                double dy = y + 0.5D + face.offsetY * plane - rayY;
                double dz = z + 0.5D + face.offsetZ * plane - rayZ;
                double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (length > 0D) trace(dx / length, dy / length, dz / length, length);
            }
        }
    }

    private void trace(double dx, double dy, double dz, double limit) {
        int x = MathHelper.floor_double(rayX);
        int y = MathHelper.floor_double(rayY);
        int z = MathHelper.floor_double(rayZ);
        int stepX = dx >= 0D ? 1 : -1;
        int stepY = dy >= 0D ? 1 : -1;
        int stepZ = dz >= 0D ? 1 : -1;
        double deltaX = dx == 0D ? Double.POSITIVE_INFINITY : 1D / Math.abs(dx);
        double deltaY = dy == 0D ? Double.POSITIVE_INFINITY : 1D / Math.abs(dy);
        double deltaZ = dz == 0D ? Double.POSITIVE_INFINITY : 1D / Math.abs(dz);
        double nextX = firstCrossing(rayX, x, stepX, deltaX);
        double nextY = firstCrossing(rayY, y, stepY, deltaY);
        double nextZ = firstCrossing(rayZ, z, stepZ, deltaZ);
        double transmission = 1D;
        double distance = 0D;
        while (distance < limit && world.blockExists(x, y, z)) {
            double near = Math.max(0D, distance - surfaceOffset);
            if (incoming(near * near, transmission) < MIN_INCOMING) break;
            double exit = Math.min(nextX, Math.min(nextY, nextZ));
            double length = Math.min(limit, exit) - distance;
            if (length > 0D) {
                Block block = world.getBlock(x, y, z);
                if (!block.isAir(world, x, y, z)) {
                    double squared = distanceSquared(x, y, z);
                    double resistance = record(x, y, z, block,
                            squared <= radiusSquared ? incoming(squared, transmission) : 0D);
                    double materialLength = block instanceof BlockFence ? length * 0.25D : length;
                    transmission *= Math.exp(-0.35D * resistance * materialLength);
                }
            }
            distance = exit;
            if (nextX == exit) {
                x += stepX;
                nextX += deltaX;
            }
            if (nextY == exit) {
                y += stepY;
                nextY += deltaY;
            }
            if (nextZ == exit) {
                z += stepZ;
                nextZ += deltaZ;
            }
        }
    }

    private double record(int x, int y, int z, Block block, double incoming) {
        ChunkPosition pos = new ChunkPosition(x, y, z);
        Double cachedResistance = resistanceByBlock.get(pos);
        double resistance;
        if (cachedResistance == null) {
            double nativeResistance = explosion.exploder.func_145772_a(explosion, world, x, y, z, block);
            double effective = Integrations.terrainResistanceWGC(world, x, y, z, nativeResistance);
            resistance = Double.isNaN(effective) ? Double.POSITIVE_INFINITY : Math.max(0D, effective);
            resistanceByBlock.put(pos, resistance);
        } else {
            resistance = cachedResistance;
        }
        if (incoming < MIN_INCOMING || incoming <= incomingByBlock.getOrDefault(pos, 0D)
                || block.getMaterial().isLiquid()
                || (!explosion.breakBlocks && !(block instanceof IBreakableBlock
                    && ((IBreakableBlock) block).canBreakableByExplosion()))
                || !explosion.exploder.func_145774_a(explosion, world, x, y, z, block, (float) incoming)) {
            return resistance;
        }
        if (integrated || breaksWithoutWGCore(block, x, y, z, resistance, incoming)) {
            incomingByBlock.put(pos, incoming);
        }
        return resistance;
    }

    private boolean breaksWithoutWGCore(Block block, int x, int y, int z, double resistance, double incoming) {
        double hardness = block.getBlockHardness(world, x, y, z);
        if (hardness < 0D) return false;
        double damage = incoming / (1D + hardness + 0.2D * resistance);
        return damage >= 2.5D * (hardness + 1D) + 0.35D * (resistance + 1D);
    }

    private double incoming(double distanceSquared, double transmission) {
        return profile.sourceDamage * transmission / Math.max(1D, distanceSquared);
    }

    private double distanceSquared(int x, int y, int z) {
        double dx = x + 0.5D - explosion.explosionX;
        double dy = y + 0.5D - explosion.explosionY;
        double dz = z + 0.5D - explosion.explosionZ;
        return dx * dx + dy * dy + dz * dz;
    }

    private static double firstCrossing(double start, int block, int step, double delta) {
        if (Double.isInfinite(delta)) return delta;
        return (step > 0 ? block + 1D - start : start - block) * delta;
    }
}
