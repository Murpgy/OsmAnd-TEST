package net.osmand.engine.render;

/**
 * True 3D geometry for landmark buildings (churches, towers): float positions and
 * normals, optional UVs and per-vertex material ids. Unlike the quantized 2.5D
 * {@link BuildingMesh}, this carries a full xyz coordinate space for a perspective
 * camera and a real lighting model.
 */
public final class LandmarkMesh {

	public static final LandmarkMesh EMPTY = new LandmarkMesh(new float[0], null, null, null, 0, 0);

	public final float[] positions; // x,y,z per vertex
	public final float[] normals;   // x,y,z per vertex, may be null
	public final short[] uv;        // fixed point 1/256, may be null
	public final byte[] material;   // per vertex, may be null
	public final int materialCount;
	public final int vertexCount;

	public LandmarkMesh(float[] positions, float[] normals, short[] uv, byte[] material,
	                    int materialCount, int vertexCount) {
		this.positions = positions;
		this.normals = normals;
		this.uv = uv;
		this.material = material;
		this.materialCount = materialCount;
		this.vertexCount = vertexCount;
	}

	public long bytes() {
		return positions.length * 4L
				+ (normals != null ? normals.length * 4L : 0)
				+ (uv != null ? uv.length * 2L : 0)
				+ (material != null ? material.length : 0);
	}
}
