package net.osmand.engine.render;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Minimal glTF 2.0 to {@link LandmarkMesh} converter for landmark assets:
 * float POSITION/NORMAL/TEXCOORD_0 accessors, ubyte/ushort/uint indices,
 * external .bin buffers or embedded base64 data URIs, multiple primitives and
 * materials. Node transforms and animations are ignored (assets are expected
 * to be exported in place); this is build tooling, not a general glTF engine.
 */
public final class GltfModelConverter {

	private GltfModelConverter() {
	}

	public static LandmarkMesh convert(File gltfFile) throws IOException, JSONException {
		String json = new String(Files.readAllBytes(gltfFile.toPath()), StandardCharsets.UTF_8);
		JSONObject root = new JSONObject(json);
		JSONObject asset = root.optJSONObject("asset");
		if (asset == null || !asset.optString("version", "").startsWith("2")) {
			throw new IOException("Only glTF 2.0 is supported");
		}
		byte[][] buffers = readBuffers(root, gltfFile.getParentFile());
		List<Float> positions = new ArrayList<>();
		List<Float> normals = new ArrayList<>();
		List<Short> uvs = new ArrayList<>();
		List<Byte> materials = new ArrayList<>();
		int materialCount = 0;

		JSONArray nodes = root.optJSONArray("nodes");
		JSONArray meshes = root.optJSONArray("meshes");
		if (nodes != null && meshes != null) {
			for (int i = 0; i < nodes.length(); i++) {
				JSONObject node = nodes.getJSONObject(i);
				if (!node.has("mesh")) {
					continue;
				}
				materialCount = appendMesh(root, buffers, meshes.getJSONObject(node.getInt("mesh")),
						positions, normals, uvs, materials, materialCount);
			}
		}
		int vertexCount = positions.size() / 3;
		return new LandmarkMesh(toFloats(positions), toFloats(normals), toShorts(uvs),
				toBytes(materials), Math.max(1, materialCount), vertexCount);
	}

	private static int appendMesh(JSONObject root, byte[][] buffers, JSONObject mesh,
	                              List<Float> positions, List<Float> normals, List<Short> uvs,
	                              List<Byte> materials, int materialCount) throws JSONException {
		JSONArray primitives = mesh.optJSONArray("primitives");
		if (primitives == null) {
			return materialCount;
		}
		for (int p = 0; p < primitives.length(); p++) {
			JSONObject primitive = primitives.getJSONObject(p);
			JSONObject attributes = primitive.getJSONObject("attributes");
			float[] position = readFloats(root, buffers, attributes.getInt("POSITION"), 3);
			float[] normal = attributes.has("NORMAL")
					? readFloats(root, buffers, attributes.getInt("NORMAL"), 3) : null;
			float[] texCoord = attributes.has("TEXCOORD_0")
					? readFloats(root, buffers, attributes.getInt("TEXCOORD_0"), 2) : null;
			int[] indices = primitive.has("indices")
					? readIndices(root, buffers, primitive.getInt("indices")) : null;
			int material = primitive.optInt("material", -1);
			materialCount = Math.max(materialCount, material + 1);
			int vertexCount = position.length / 3;
			int indexCount = indices != null ? indices.length : vertexCount;
			for (int i = 0; i + 2 < indexCount; i += 3) {
				for (int k = 0; k < 3; k++) {
					int index = indices != null ? indices[i + k] : i + k;
					if (index < 0 || index >= vertexCount) {
						continue;
					}
					positions.add(position[index * 3]);
					positions.add(position[index * 3 + 1]);
					positions.add(position[index * 3 + 2]);
					if (normal != null) {
						normals.add(normal[index * 3]);
						normals.add(normal[index * 3 + 1]);
						normals.add(normal[index * 3 + 2]);
					} else {
						normals.add(0f);
						normals.add(0f);
						normals.add(1f);
					}
					if (texCoord != null) {
						uvs.add((short) Math.round(texCoord[index * 2] * 256));
						uvs.add((short) Math.round(texCoord[index * 2 + 1] * 256));
					} else {
						uvs.add((short) 0);
						uvs.add((short) 0);
					}
					materials.add((byte) Math.max(0, material));
				}
			}
		}
		return materialCount;
	}

	private static byte[][] readBuffers(JSONObject root, File directory) throws IOException, JSONException {
		JSONArray array = root.optJSONArray("buffers");
		if (array == null) {
			return new byte[0][];
		}
		byte[][] buffers = new byte[array.length()][];
		for (int i = 0; i < array.length(); i++) {
			JSONObject buffer = array.getJSONObject(i);
			String uri = buffer.optString("uri", null);
			if (uri == null) {
				buffers[i] = new byte[buffer.optInt("byteLength", 0)];
			} else if (uri.startsWith("data:")) {
				buffers[i] = decodeBase64(uri.substring(uri.indexOf(',') + 1));
			} else {
				buffers[i] = Files.readAllBytes(new File(directory, uri).toPath());
			}
		}
		return buffers;
	}

	private static float[] readFloats(JSONObject root, byte[][] buffers, int accessorIndex,
	                                 int components) throws JSONException {
		JSONObject accessor = root.getJSONArray("accessors").getJSONObject(accessorIndex);
		int count = accessor.getInt("count");
		if (accessor.getInt("componentType") != 5126) {
			throw new JSONException("Expected float accessor");
		}
		int viewIndex = accessor.optInt("bufferView", -1);
		float[] result = new float[count * components];
		if (viewIndex < 0) {
			return result;
		}
		JSONObject view = root.getJSONArray("bufferViews").getJSONObject(viewIndex);
		ByteBuffer buffer = ByteBuffer.wrap(buffers[view.getInt("buffer")]).order(ByteOrder.LITTLE_ENDIAN);
		int offset = view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0);
		int stride = view.optInt("byteStride", components * 4);
		for (int i = 0; i < count; i++) {
			for (int c = 0; c < components; c++) {
				result[i * components + c] = buffer.getFloat(offset + i * stride + c * 4);
			}
		}
		return result;
	}

	private static int[] readIndices(JSONObject root, byte[][] buffers, int accessorIndex)
			throws JSONException {
		JSONObject accessor = root.getJSONArray("accessors").getJSONObject(accessorIndex);
		int count = accessor.getInt("count");
		int componentType = accessor.getInt("componentType");
		int viewIndex = accessor.optInt("bufferView", -1);
		int[] result = new int[count];
		if (viewIndex < 0) {
			return result;
		}
		JSONObject view = root.getJSONArray("bufferViews").getJSONObject(viewIndex);
		ByteBuffer buffer = ByteBuffer.wrap(buffers[view.getInt("buffer")]).order(ByteOrder.LITTLE_ENDIAN);
		int offset = view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0);
		for (int i = 0; i < count; i++) {
			switch (componentType) {
				case 5121:
					result[i] = buffer.get(offset + i) & 0xFF;
					break;
				case 5123:
					result[i] = buffer.getShort(offset + i * 2) & 0xFFFF;
					break;
				case 5125:
					result[i] = buffer.getInt(offset + i * 4);
					break;
				default:
					throw new JSONException("Unsupported index component type " + componentType);
			}
		}
		return result;
	}

	private static byte[] decodeBase64(String value) {
		final String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
		int[] table = new int[128];
		Arrays.fill(table, -1);
		for (int i = 0; i < alphabet.length(); i++) {
			table[alphabet.charAt(i)] = i;
		}
		int length = value.length();
		while (length > 0 && value.charAt(length - 1) == '=') {
			length--;
		}
		byte[] result = new byte[length * 6 / 8];
		int buffer = 0;
		int bits = 0;
		int index = 0;
		for (int i = 0; i < length; i++) {
			int v = value.charAt(i) < 128 ? table[value.charAt(i)] : -1;
			if (v < 0) {
				continue;
			}
			buffer = (buffer << 6) | v;
			bits += 6;
			if (bits >= 8) {
				bits -= 8;
				result[index++] = (byte) (buffer >> bits);
			}
		}
		return result;
	}

	private static float[] toFloats(List<Float> values) {
		float[] result = new float[values.size()];
		for (int i = 0; i < result.length; i++) {
			result[i] = values.get(i);
		}
		return result;
	}

	private static short[] toShorts(List<Short> values) {
		short[] result = new short[values.size()];
		for (int i = 0; i < result.length; i++) {
			result[i] = values.get(i);
		}
		return result;
	}

	private static byte[] toBytes(List<Byte> values) {
		byte[] result = new byte[values.size()];
		for (int i = 0; i < result.length; i++) {
			result[i] = values.get(i);
		}
		return result;
	}
}
