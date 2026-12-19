package net.osmand.engine.render;

/**
 * Batched 3D building geometry for one building. Positions are tile-local pixels
 * in 1/8 px fixed point; shade is a baked per-vertex lighting value, so the GPU
 * backend needs no lights or shadows at draw time.
 *
 * Optional uv/material arrays let hand-made landmark models carry textures and
 * material groups through the same batch path as procedural buildings.
 */
public final class BuildingMesh {

	public static final BuildingMesh EMPTY = new BuildingMesh(new short[0], new byte[0], 0);

	public final short[] xy;
	public final byte[] shade;
	public final short[] uv;
	public final byte[] material;
	public final int materialCount;
	public final int vertexCount;

	public BuildingMesh(short[] xy, byte[] shade, int vertexCount) {
		this(xy, shade, null, null, 0, vertexCount);
	}

	public BuildingMesh(short[] xy, byte[] shade, short[] uv, byte[] material,
	                    int materialCount, int vertexCount) {
		this.xy = xy;
		this.shade = shade;
		this.uv = uv;
		this.material = material;
		this.materialCount = materialCount;
		this.vertexCount = vertexCount;
	}

	public long bytes() {
		return xy.length * 2L + shade.length
				+ (uv != null ? uv.length * 2L : 0)
				+ (material != null ? material.length : 0);
	}
}
