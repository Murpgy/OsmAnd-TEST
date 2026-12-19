package net.osmand.engine.render;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Converts Wavefront OBJ to {@link LandmarkMesh}: triangulates faces, flattens
 * normals per triangle, keeps UVs and material groups. Landmark assets are
 * converted offline; this runs in the build tooling, not on the render path.
 */
public final class ObjModelConverter {

	private ObjModelConverter() {
	}

	public static LandmarkMesh convert(InputStream in, float scale) throws IOException {
		List<float[]> positions = new ArrayList<>();
		List<float[]> texCoords = new ArrayList<>();
		FloatList outPositions = new FloatList();
		FloatList outNormals = new FloatList();
		ShortList outUvs = new ShortList();
		ByteList outMaterials = new ByteList();
		Map<String, Integer> materials = new LinkedHashMap<>();
		int currentMaterial = 0;

		try (BufferedReader reader = new BufferedReader(new InputStreamReader(in))) {
			String line;
			while ((line = reader.readLine()) != null) {
				line = line.trim();
				if (line.isEmpty() || line.startsWith("#")) {
					continue;
				}
				String[] parts = line.split("\\s+");
				switch (parts[0]) {
					case "v":
						if (parts.length >= 4) {
							positions.add(new float[] {
									Float.parseFloat(parts[1]) * scale,
									Float.parseFloat(parts[2]) * scale,
									Float.parseFloat(parts[3]) * scale});
						}
						break;
					case "vt":
						if (parts.length >= 3) {
							texCoords.add(new float[] {Float.parseFloat(parts[1]), Float.parseFloat(parts[2])});
						}
						break;
					case "usemtl":
						currentMaterial = materials.computeIfAbsent(
								parts.length > 1 ? parts[1] : "default", key -> materials.size());
						break;
					case "f":
						addFace(parts, positions, texCoords, currentMaterial,
								outPositions, outNormals, outUvs, outMaterials);
						break;
					default:
						break;
				}
			}
		}

		int vertexCount = outPositions.size() / 3;
		return new LandmarkMesh(outPositions.toArray(), outNormals.toArray(),
				outUvs.toArray(), outMaterials.toArray(), Math.max(1, materials.size()), vertexCount);
	}

	private static void addFace(String[] parts, List<float[]> positions, List<float[]> texCoords,
	                            int material, FloatList outPositions, FloatList outNormals,
	                            ShortList outUvs, ByteList outMaterials) {
		int count = parts.length - 1;
		if (count < 3) {
			return;
		}
		int[] positionIndex = new int[count];
		int[] uvIndex = new int[count];
		for (int i = 0; i < count; i++) {
			String[] ref = parts[i + 1].split("/");
			positionIndex[i] = resolve(Integer.parseInt(ref[0]), positions.size());
			uvIndex[i] = ref.length > 1 && !ref[1].isEmpty()
					? resolve(Integer.parseInt(ref[1]), texCoords.size()) : -1;
		}
		for (int i = 1; i < count - 1; i++) {
			addTriangle(positions, texCoords, material,
					positionIndex[0], positionIndex[i], positionIndex[i + 1],
					uvIndex[0], uvIndex[i], uvIndex[i + 1],
					outPositions, outNormals, outUvs, outMaterials);
		}
	}

	private static int resolve(int index, int size) {
		return index < 0 ? size + index : index - 1;
	}

	private static void addTriangle(List<float[]> positions, List<float[]> texCoords, int material,
	                                int a, int b, int c, int ua, int ub, int uc,
	                                FloatList outPositions, FloatList outNormals,
	                                ShortList outUvs, ByteList outMaterials) {
		float[] pa = positions.get(a);
		float[] pb = positions.get(b);
		float[] pc = positions.get(c);
		float ux = pb[0] - pa[0];
		float uy = pb[1] - pa[1];
		float uz = pb[2] - pa[2];
		float vx = pc[0] - pa[0];
		float vy = pc[1] - pa[1];
		float vz = pc[2] - pa[2];
		float nx = uy * vz - uz * vy;
		float ny = uz * vx - ux * vz;
		float nz = ux * vy - uy * vx;
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len > 0.000001f) {
			nx /= len;
			ny /= len;
			nz /= len;
		}
		appendVertex(pa, nx, ny, nz, ua, texCoords, material, outPositions, outNormals, outUvs, outMaterials);
		appendVertex(pb, nx, ny, nz, ub, texCoords, material, outPositions, outNormals, outUvs, outMaterials);
		appendVertex(pc, nx, ny, nz, uc, texCoords, material, outPositions, outNormals, outUvs, outMaterials);
	}

	private static void appendVertex(float[] position, float nx, float ny, float nz, int uvIndex,
	                                 List<float[]> texCoords, int material, FloatList outPositions,
	                                 FloatList outNormals, ShortList outUvs, ByteList outMaterials) {
		outPositions.add(position[0]);
		outPositions.add(position[1]);
		outPositions.add(position[2]);
		outNormals.add(nx);
		outNormals.add(ny);
		outNormals.add(nz);
		if (uvIndex >= 0 && uvIndex < texCoords.size()) {
			float[] uv = texCoords.get(uvIndex);
			outUvs.add((short) Math.round(uv[0] * 256));
			outUvs.add((short) Math.round(uv[1] * 256));
		} else {
			outUvs.add((short) 0);
			outUvs.add((short) 0);
		}
		outMaterials.add((byte) material);
	}

	private static final class FloatList {
		private float[] data = new float[64];
		private int size;

		void add(float value) {
			if (size == data.length) {
				float[] next = new float[data.length * 2];
				System.arraycopy(data, 0, next, 0, size);
				data = next;
			}
			data[size++] = value;
		}

		int size() {
			return size;
		}

		float[] toArray() {
			float[] result = new float[size];
			System.arraycopy(data, 0, result, 0, size);
			return result;
		}
	}

	private static final class ShortList {
		private short[] data = new short[64];
		private int size;

		void add(short value) {
			if (size == data.length) {
				short[] next = new short[data.length * 2];
				System.arraycopy(data, 0, next, 0, size);
				data = next;
			}
			data[size++] = value;
		}

		short[] toArray() {
			short[] result = new short[size];
			System.arraycopy(data, 0, result, 0, size);
			return result;
		}
	}

	private static final class ByteList {
		private byte[] data = new byte[64];
		private int size;

		void add(byte value) {
			if (size == data.length) {
				byte[] next = new byte[data.length * 2];
				System.arraycopy(data, 0, next, 0, size);
				data = next;
			}
			data[size++] = value;
		}

		byte[] toArray() {
			byte[] result = new byte[size];
			System.arraycopy(data, 0, result, 0, size);
			return result;
		}
	}
}
