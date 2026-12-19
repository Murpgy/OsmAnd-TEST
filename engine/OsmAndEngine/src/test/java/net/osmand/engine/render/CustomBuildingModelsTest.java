package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class CustomBuildingModelsTest {

	private static final int[] X = {0, 1024, 1024, 0};
	private static final int[] Y = {0, 0, 1024, 1024};

	@Test
	public void selectsHighestDetailModelForZoom() {
		CustomBuildingModels models = new CustomBuildingModels();
		BuildingMesh low = BuildingMeshBuilder.build(X, Y, 40f);
		BuildingMesh high = BuildingMeshBuilder.build(X, Y, 80f);
		models.register(42L, 14, low);
		models.register(42L, 17, high);

		assertSame(high, models.get(42L, 17));
		assertSame(high, models.get(42L, 18));
		assertSame(low, models.get(42L, 14));
		assertSame(low, models.get(42L, 16));
		assertNull(models.get(42L, 13));
		assertNull(models.get(43L, 17));
	}

	@Test
	public void selectsModelByScreenSize() {
		CustomBuildingModels models = new CustomBuildingModels();
		BuildingMesh small = BuildingMeshBuilder.build(X, Y, 40f);
		BuildingMesh detailed = BuildingMeshBuilder.build(X, Y, 80f);
		models.register(7L, 12, 0, small);
		models.register(7L, 12, 120, detailed);

		assertSame(small, models.get(7L, 12, 50));
		assertSame(detailed, models.get(7L, 12, 200));
	}

	@Test
	public void emptyMeshesAreIgnored() {
		CustomBuildingModels models = new CustomBuildingModels();
		models.register(1L, 10, BuildingMesh.EMPTY);
		assertEquals(0, models.size());
		assertNull(models.get(1L, 18));
	}
}
