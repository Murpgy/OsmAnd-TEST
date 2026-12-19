package net.osmand.engine;

import net.osmand.data.LatLon;
import net.osmand.data.QuadRect;
import net.osmand.engine.render.BuildingMeshBuilder;
import net.osmand.engine.render.LabelPlacer;
import net.osmand.engine.render.LandmarkMesh;
import net.osmand.engine.render.LandmarkModelLoader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Locale;

/**
 * On-device smoke test and micro-benchmark for the engine. Runs the pure-Java
 * components, times them and returns a report that the app logs and shows.
 * Also runs as a JVM unit test so its numbers are checked in CI.
 */
public final class EngineSelfTest {

	private EngineSelfTest() {
	}

	public static String run() {
		StringBuilder report = new StringBuilder("engine self-test\n");
		QuadRect bounds = new QuadRect(13.39, 52.53, 13.41, 52.51);
		LatLon center = new LatLon(52.52, 13.40);
		int iterations = 5_000;

		for (int i = 0; i < 1_000; i++) {
			ViewportTileCover.compute(bounds, 15, 17, 1, 400, center, true);
		}
		long tiles = 0;
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			tiles += ViewportTileCover.compute(bounds, 15, 17, 1, 400, center, true).visible.size();
		}
		report.append(String.format(Locale.ROOT, "cover: %.2f us/op, %.1f tiles/op%n",
				(System.nanoTime() - start) / 1000.0 / iterations, tiles / (double) iterations));

		AdaptiveFrameRateController frame = AdaptiveFrameRateController.forDisplay(60);
		int idle = frame.getTargetFps();
		frame.onMotion(100, 0, 0);
		report.append("frame: idle=").append(idle).append(", fast=").append(frame.getTargetFps())
				.append('\n');

		LabelPlacer placer = new LabelPlacer(256, 256, 16, 1);
		int iterationsLabels = 10_000;
		int placed = 0;
		start = System.nanoTime();
		for (int i = 0; i < iterationsLabels; i++) {
			placer.reset();
			for (int l = 0; l < 200; l++) {
				if (placer.place((l * 37) % 220, (l * 53) % 240, 40, 10)) {
					placed++;
				}
			}
		}
		report.append(String.format(Locale.ROOT, "labels: %.2f us/op, %.1f placed/200%n",
				(System.nanoTime() - start) / 1000.0 / iterationsLabels,
				placed / (double) iterationsLabels));

		int[] xs = {0, 1024, 1024, 0};
		int[] ys = {0, 0, 1024, 1024};
		int iterationsMesh = 10_000;
		long bytes = 0;
		start = System.nanoTime();
		for (int i = 0; i < iterationsMesh; i++) {
			bytes += BuildingMeshBuilder.build(xs, ys, 80f).bytes();
		}
		report.append(String.format(Locale.ROOT, "building mesh: %.2f us/op, %.0f bytes%n",
				(System.nanoTime() - start) / 1000.0 / iterationsMesh, bytes / (double) iterationsMesh));

		try {
			LandmarkMesh mesh = new LandmarkMesh(
					new float[] {0, 0, 0, 10, 0, 0, 0, 10, 5},
					new float[] {0, 0, 1, 0, 0, 1, 0, 0, 1},
					new short[] {0, 0, 256, 0, 0, 256},
					new byte[] {0, 0, 0}, 1, 3);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			LandmarkModelLoader.write(mesh, out);
			LandmarkMesh read = LandmarkModelLoader.read(new ByteArrayInputStream(out.toByteArray()));
			report.append("landmark: ").append(read.vertexCount).append(" verts, ")
					.append(read.bytes()).append(" bytes, roundtrip=")
					.append(read.vertexCount == 3).append('\n');
		} catch (Exception e) {
			report.append("landmark: FAILED ").append(e).append('\n');
		}

		FrameMetrics metrics = new FrameMetrics(100);
		for (int i = 1; i <= 100; i++) {
			metrics.record(i * 1_000_000L);
		}
		report.append("frame metrics: ").append(metrics.summary()).append('\n');
		return report.toString();
	}
}
