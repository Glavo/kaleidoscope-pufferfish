// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.test;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/// Counts emitted geometry without allocating a framebuffer or depending on artwork pixels.
/// Enforces single-active-buffer lifecycle semantics matching vanilla MultiBufferSource.BufferSource.
public final class RenderCapture implements MultiBufferSource {
    private final Map<RenderType, Vertices> buffers = new HashMap<>();
    private RenderType activeType;

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        activeType = type;
        return buffers.computeIfAbsent(type, Vertices::new);
    }

    public int count() { return buffers.values().stream().mapToInt(vertices -> vertices.count).sum(); }

    public net.minecraft.world.phys.AABB bounds() {
        return buffers.values().stream().filter(vertices -> vertices.count > 0)
                .map(vertices -> new net.minecraft.world.phys.AABB(vertices.minX, vertices.minY, vertices.minZ, vertices.maxX, vertices.maxY, vertices.maxZ))
                .reduce(net.minecraft.world.phys.AABB::minmax).orElseThrow();
    }

    /// Fingerprints the submitted UV sequence independently of the model transform.
    public long textureCoordinateHash(RenderType type) {
        @Nullable var vertices = buffers.get(type);
        if (vertices == null || vertices.count == 0) throw new IllegalStateException("No geometry for " + type);
        return vertices.uvHash;
    }

    public int count(RenderType type) {
        var vertices = buffers.get(type);
        return vertices == null ? 0 : vertices.count;
    }

    /// Returns the axis-aligned bounds of vertices emitted for a specific render type.
    public net.minecraft.world.phys.AABB bounds(RenderType type) {
        var vertices = buffers.get(type);
        if (vertices == null || vertices.count == 0) {
            throw new IllegalStateException("No geometry emitted for " + type);
        }
        return new net.minecraft.world.phys.AABB(
                vertices.minX, vertices.minY, vertices.minZ, vertices.maxX, vertices.maxY, vertices.maxZ);
    }

    /// Returns the maximum horizontal span of vertices whose Y coordinate lies in {@code [minY, maxY]}.
    public double sectionWidth(double minY, double maxY) {
        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        boolean found = false;
        for (var vertices : buffers.values()) {
            for (var point : vertices.points) {
                if (point.y < minY || point.y > maxY) continue;
                minX = Math.min(minX, point.x);
                maxX = Math.max(maxX, point.x);
                minZ = Math.min(minZ, point.z);
                maxZ = Math.max(maxZ, point.z);
                found = true;
            }
        }
        if (!found) {
            throw new IllegalStateException("No vertices in Y range [" + minY + ", " + maxY + "]");
        }
        return Math.max(maxX - minX, maxZ - minZ);
    }

    private final class Vertices implements VertexConsumer {
        private final RenderType type;
        private final List<Vector3f> points = new ArrayList<>();
        private int count;
        /// Rolling hash of this render type's texture coordinates.
        private long uvHash = 1;
        private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

        private Vertices(RenderType type) {
            this.type = type;
        }

        private void ensureBuilding() {
            if (activeType != type) {
                throw new IllegalStateException("Not building! Buffer for " + type + " was ended when switching to " + activeType);
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            ensureBuilding();
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
                throw new IllegalStateException("Renderer emitted a non-finite vertex");
            }
            points.add(new Vector3f(x, y, z));
            minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
            count++;
            return this;
        }

        @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { ensureBuilding(); return this; }

        /// Records texture changes without retaining a second copy of every vertex.
        @Override
        public VertexConsumer setUv(float u, float v) {
            ensureBuilding();
            uvHash = (31 * uvHash + Float.floatToIntBits(u)) * 31 + Float.floatToIntBits(v);
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) { ensureBuilding(); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { ensureBuilding(); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { ensureBuilding(); return this; }
    }
}
