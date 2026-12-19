package net.osmand.engine.render;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

public class BuildingModelLoaderTest {

	private static final int[] X = {0, 1024, 1024, 0};
	private static final int[] Y = {0, 0, 1024, 1024};

	@Test
	public void roundTripsProceduralMesh() throws Exception {
		BuildingMesh mesh = BuildingMeshBuilder.build(X, Y, 80f);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		BuildingModelLoader.write(mesh, out);

		BuildingMesh read = BuildingModelLoader.read(new ByteArrayInputStream(out.toByteArray()));
		assertEquals(mesh.vertexCount, read.vertexCount);
		assertArrayEquals(mesh.xy, read.xy);
		assertArrayEquals(mesh.shade, read.shade);
		assertNull(read.uv);
		assertNull(read.material);
	}

	@Test
	public void roundTripsLandmarkMeshWithUvAndMaterials() throws Exception {
		short[] xy = {0, 0, 100, 0, 100, 100};
		byte[] shade = {(byte) 200, (byte) 220, (byte) 230};
		short[] uv = {0, 0, 255, 0, 255, 255};
		byte[] material = {0, 1, 2};
		BuildingMesh mesh = new BuildingMesh(xy, shade, uv, material, 3, 3);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		BuildingModelLoader.write(mesh, out);

		BuildingMesh read = BuildingModelLoader.read(new ByteArrayInputStream(out.toByteArray()));
		assertEquals(3, read.vertexCount);
		assertEquals(3, read.materialCount);
		assertArrayEquals(xy, read.xy);
		assertArrayEquals(uv, read.uv);
		assertArrayEquals(material, read.material);
		assertNotNull(read.shade);
	}
}
