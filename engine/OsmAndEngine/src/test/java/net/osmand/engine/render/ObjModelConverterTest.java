package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

public class ObjModelConverterTest {

	@Test
	public void convertsTriangleWithUvAndMaterial() throws Exception {
		String obj = "v 0 0 0\n"
				+ "v 10 0 0\n"
				+ "v 0 10 0\n"
				+ "vt 0 0\n"
				+ "vt 1 0\n"
				+ "vt 0 1\n"
				+ "usemtl roof\n"
				+ "f 1/1 2/2 3/3\n";
		LandmarkMesh mesh = ObjModelConverter.convert(
				new ByteArrayInputStream(obj.getBytes(StandardCharsets.UTF_8)), 1f);
		assertEquals(3, mesh.vertexCount);
		assertEquals(1, mesh.materialCount);
		assertEquals(10f, mesh.positions[3], 0.0001f);
		assertEquals(256, mesh.uv[2]);
		assertEquals(1f, mesh.normals[2], 0.0001f);
	}

	@Test
	public void triangulatesQuadIntoTwoTriangles() throws Exception {
		String obj = "v 0 0 0\nv 10 0 0\nv 10 10 0\nv 0 10 0\nf 1 2 3 4\n";
		LandmarkMesh mesh = ObjModelConverter.convert(
				new ByteArrayInputStream(obj.getBytes(StandardCharsets.UTF_8)), 1f);
		assertEquals(6, mesh.vertexCount);
	}
}
