package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class GltfModelConverterTest {

	@Test
	public void convertsTexturedTriangle() throws Exception {
		File dir = Files.createTempDirectory("gltf").toFile();
		ByteBuffer buffer = ByteBuffer.allocate(102).order(ByteOrder.LITTLE_ENDIAN);
		buffer.putFloat(0).putFloat(0).putFloat(0);
		buffer.putFloat(10).putFloat(0).putFloat(0);
		buffer.putFloat(0).putFloat(10).putFloat(0);
		for (int i = 0; i < 3; i++) {
			buffer.putFloat(0).putFloat(0).putFloat(1);
		}
		buffer.putFloat(0).putFloat(0);
		buffer.putFloat(1).putFloat(0);
		buffer.putFloat(0).putFloat(1);
		buffer.putShort((short) 0).putShort((short) 1).putShort((short) 2);
		Files.write(new File(dir, "triangle.bin").toPath(), buffer.array());

		String gltf = "{\"asset\":{\"version\":\"2.0\"},"
				+ "\"buffers\":[{\"uri\":\"triangle.bin\",\"byteLength\":102}],"
				+ "\"bufferViews\":["
				+ "{\"buffer\":0,\"byteOffset\":0,\"byteLength\":36},"
				+ "{\"buffer\":0,\"byteOffset\":36,\"byteLength\":36},"
				+ "{\"buffer\":0,\"byteOffset\":72,\"byteLength\":24},"
				+ "{\"buffer\":0,\"byteOffset\":96,\"byteLength\":6}],"
				+ "\"accessors\":["
				+ "{\"bufferView\":0,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
				+ "{\"bufferView\":1,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
				+ "{\"bufferView\":2,\"componentType\":5126,\"count\":3,\"type\":\"VEC2\"},"
				+ "{\"bufferView\":3,\"componentType\":5123,\"count\":3,\"type\":\"SCALAR\"}],"
				+ "\"meshes\":[{\"primitives\":[{\"attributes\":"
				+ "{\"POSITION\":0,\"NORMAL\":1,\"TEXCOORD_0\":2},\"indices\":3,\"material\":0}]}],"
				+ "\"nodes\":[{\"mesh\":0}]}";
		File gltfFile = new File(dir, "triangle.gltf");
		Files.write(gltfFile.toPath(), gltf.getBytes(StandardCharsets.UTF_8));

		LandmarkMesh mesh = GltfModelConverter.convert(gltfFile);
		assertEquals(3, mesh.vertexCount);
		assertEquals(1, mesh.materialCount);
		assertEquals(10f, mesh.positions[3], 0.0001f);
		assertEquals(1f, mesh.normals[2], 0.0001f);
		assertEquals(256, mesh.uv[2]);
	}
}
