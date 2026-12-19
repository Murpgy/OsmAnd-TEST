package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

public class LandmarkModelLoaderTest {

	@Test
	public void roundTripsLandmarkMesh() throws Exception {
		LandmarkMesh mesh = new LandmarkMesh(
				new float[] {0, 0, 0, 10, 0, 0, 0, 10, 5},
				new float[] {0, 0, 1, 0, 0, 1, 0, 0, 1},
				new short[] {0, 0, 256, 0, 0, 256},
				new byte[] {0, 1, 1}, 2, 3);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		LandmarkModelLoader.write(mesh, out);
		LandmarkMesh read = LandmarkModelLoader.read(new ByteArrayInputStream(out.toByteArray()));

		assertEquals(3, read.vertexCount);
		assertEquals(2, read.materialCount);
		assertArrayEquals(mesh.positions, read.positions, 0.0001f);
		assertArrayEquals(mesh.normals, read.normals, 0.0001f);
		assertArrayEquals(mesh.uv, read.uv);
		assertArrayEquals(mesh.material, read.material);
	}
}
