package net.osmand.engine;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EngineSelfTestTest {

	@Test
	public void selfTestReportsEveryComponent() {
		String report = EngineSelfTest.run();
		assertTrue(report.contains("cover:"));
		assertTrue(report.contains("frame: idle=0"));
		assertTrue(report.contains("labels:"));
		assertTrue(report.contains("building mesh:"));
		assertTrue(report.contains("landmark: 3 verts"));
		assertTrue(report.contains("frame metrics:"));
		assertFalse(report.contains("FAILED"));
	}
}
