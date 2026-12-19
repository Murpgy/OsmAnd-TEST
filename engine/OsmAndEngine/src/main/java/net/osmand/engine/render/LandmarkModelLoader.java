package net.osmand.engine.render;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Binary container for {@link LandmarkMesh} ("OML3"). Landmarks are converted
 * offline from OBJ/glTF; the runtime only reads this compact form.
 */
public final class LandmarkModelLoader {

	private static final int MAGIC = 0x4F4D4C33; // OML3
	private static final int VERSION = 1;
	private static final int FLAG_NORMALS = 1;
	private static final int FLAG_UV = 2;
	private static final int FLAG_MATERIAL = 4;
	private static final int MAX_VERTICES = 4_000_000;

	private LandmarkModelLoader() {
	}

	public static void write(LandmarkMesh mesh, OutputStream out) throws IOException {
		DataOutputStream data = new DataOutputStream(out);
		data.writeInt(MAGIC);
		data.writeInt(VERSION);
		data.writeInt(mesh.vertexCount);
		data.writeInt(mesh.materialCount);
		int flags = (mesh.normals != null ? FLAG_NORMALS : 0)
				| (mesh.uv != null ? FLAG_UV : 0)
				| (mesh.material != null ? FLAG_MATERIAL : 0);
		data.writeInt(flags);
		for (int i = 0; i < mesh.vertexCount * 3; i++) {
			data.writeFloat(mesh.positions[i]);
		}
		if (mesh.normals != null) {
			for (int i = 0; i < mesh.vertexCount * 3; i++) {
				data.writeFloat(mesh.normals[i]);
			}
		}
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

	public static LandmarkMesh read(InputStream in) throws IOException {
		DataInputStream data = new DataInputStream(in);
		if (data.readInt() != MAGIC) {
			throw new IOException("Not an OML3 model");
		}
		int version = data.readInt();
		if (version != VERSION) {
			throw new IOException("Unsupported OML3 version " + version);
		}
		int vertexCount = data.readInt();
		int materialCount = data.readInt();
		int flags = data.readInt();
		if (vertexCount < 0 || vertexCount > MAX_VERTICES) {
			throw new IOException("Bad OML3 vertex count " + vertexCount);
		}
		float[] positions = new float[vertexCount * 3];
		for (int i = 0; i < positions.length; i++) {
			positions[i] = data.readFloat();
		}
		float[] normals = null;
		if ((flags & FLAG_NORMALS) != 0) {
			normals = new float[vertexCount * 3];
			for (int i = 0; i < normals.length; i++) {
				normals[i] = data.readFloat();
			}
		}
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
		return new LandmarkMesh(positions, normals, uv, material, materialCount, vertexCount);
	}
}
