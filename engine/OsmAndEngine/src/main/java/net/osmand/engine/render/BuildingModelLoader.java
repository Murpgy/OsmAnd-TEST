package net.osmand.engine.render;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Compact binary container for {@link BuildingMesh} assets: magic, version,
 * counts, flags, then the raw arrays. This is the on-disk format for converted
 * landmark models (glTF/OBJ -> OMSH); the runtime only reads it.
 */
public final class BuildingModelLoader {

	private static final int MAGIC = 0x4F4D5348; // OMSH
	private static final int VERSION = 1;
	private static final int FLAG_UV = 1;
	private static final int FLAG_MATERIAL = 2;
	private static final int MAX_VERTICES = 4_000_000;

	private BuildingModelLoader() {
	}

	public static void write(BuildingMesh mesh, OutputStream out) throws IOException {
		DataOutputStream data = new DataOutputStream(out);
		data.writeInt(MAGIC);
		data.writeInt(VERSION);
		data.writeInt(mesh.vertexCount);
		data.writeInt(mesh.materialCount);
		int flags = (mesh.uv != null ? FLAG_UV : 0) | (mesh.material != null ? FLAG_MATERIAL : 0);
		data.writeInt(flags);
		for (int i = 0; i < mesh.vertexCount * 2; i++) {
			data.writeShort(mesh.xy[i]);
		}
		data.write(mesh.shade, 0, mesh.vertexCount);
		if (mesh.uv != null) {
			for (int i = 0; i < mesh.vertexCount * 2; i++) {
				data.writeShort(mesh.uv[i]);
			}
		}
		if (mesh.material != null) {
			data.write(mesh.material, 0, mesh.vertexCount);
		}
		data.flush();
	}

	public static BuildingMesh read(InputStream in) throws IOException {
		DataInputStream data = new DataInputStream(in);
		if (data.readInt() != MAGIC) {
			throw new IOException("Not an OMSH model");
		}
		int version = data.readInt();
		if (version != VERSION) {
			throw new IOException("Unsupported OMSH version " + version);
		}
		int vertexCount = data.readInt();
		int materialCount = data.readInt();
		int flags = data.readInt();
		if (vertexCount < 0 || vertexCount > MAX_VERTICES) {
			throw new IOException("Bad OMSH vertex count " + vertexCount);
		}
		short[] xy = new short[vertexCount * 2];
		for (int i = 0; i < xy.length; i++) {
			xy[i] = data.readShort();
		}
		byte[] shade = new byte[vertexCount];
		data.readFully(shade);
		short[] uv = null;
		if ((flags & FLAG_UV) != 0) {
			uv = new short[vertexCount * 2];
			for (int i = 0; i < uv.length; i++) {
				uv[i] = data.readShort();
			}
		}
		byte[] material = null;
		if ((flags & FLAG_MATERIAL) != 0) {
			material = new byte[vertexCount];
			data.readFully(material);
		}
		return new BuildingMesh(xy, shade, uv, material, materialCount, vertexCount);
	}
}
