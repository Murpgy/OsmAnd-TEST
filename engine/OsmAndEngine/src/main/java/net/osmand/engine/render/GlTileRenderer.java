package net.osmand.engine.render;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.data.QuadRect;
import net.osmand.engine.TileKey;
import net.osmand.util.MapUtils;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * GPU vector backend. Tessellates the same OBF objects the CPU renderer uses into
 * one interleaved vertex buffer (position + RGBA) and draws them with a single
 * GLES2 pass into an offscreen pbuffer, then reads the tile back for the tile cache.
 *
 * The pbuffer is a bring-up target: the production path renders the same buffers
 * directly into the map window surface, which needs the surface/input integration.
 * All the reusable parts - shader, batching, tessellation, vertex format - live here.
 *
 * Experimental and opt-in. Must be used from one thread at a time (EGL context).
 */
public class GlTileRenderer implements TileRenderer {

	private static final int TILE = 256;
	private static final int FLOATS_PER_VERTEX = 6;
	private static final int MAX_VERTICES = 60_000;
	private static final int EGL_OPENGL_ES2_BIT = 4;
	private static final int EGL_CONTEXT_CLIENT_VERSION = 0x3098;

	private static final String VERTEX_SHADER =
			"attribute vec2 aPosition;\n" +
			"attribute vec4 aColor;\n" +
			"varying vec4 vColor;\n" +
			"void main() {\n" +
			"  vColor = aColor;\n" +
			"  gl_Position = vec4(aPosition.x / 128.0 - 1.0, aPosition.y / 128.0 - 1.0, 0.0, 1.0);\n" +
			"}";

	private static final String FRAGMENT_SHADER =
			"precision mediump float;\n" +
			"varying vec4 vColor;\n" +
			"void main() { gl_FragColor = vColor; }";

	private EGLDisplay eglDisplay = EGL14.EGL_NO_DISPLAY;
	private EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
	private EGLSurface eglSurface = EGL14.EGL_NO_SURFACE;
	private int program;
	private int aPosition;
	private int aColor;
	private final int[] vbo = new int[1];
	private final float[] vertices = new float[MAX_VERTICES * FLOATS_PER_VERTEX];
	private int floatCount;
	private final FloatBuffer uploadBuffer;
	private final ByteBuffer readBuffer;

	public GlTileRenderer() {
		uploadBuffer = ByteBuffer.allocateDirect(vertices.length * 4)
				.order(ByteOrder.nativeOrder()).asFloatBuffer();
		readBuffer = ByteBuffer.allocateDirect(TILE * TILE * 4).order(ByteOrder.nativeOrder());
	}

	@Override
	public TileRenderResult render(TileKey key, QuadRect bounds, List<BinaryMapDataObject> objects) {
		if (!ensureContext()) {
			return null;
		}
		floatCount = 0;
		double span31 = 1L << (31 - key.zoom);
		double scale = TILE / span31;
		double originX = key.x * span31;
		double originY = key.y * span31;

		if (objects != null) {
			for (BinaryMapDataObject object : objects) {
				if (object.getPointsLength() < 2 || object.getPointsLength() > 512
						|| floatCount > vertices.length - 64 * FLOATS_PER_VERTEX) {
					continue;
				}
				SimpleCanvasRenderer.Styled styled = SimpleCanvasRenderer.styleOf(object);
				if (styled == null) {
					continue;
				}
				if (object.isArea()) {
					addPolygon(object, styled, originX, originY, scale, key);
				} else {
					addPolyline(object, styled, originX, originY, scale);
				}
			}
		}

		GLES20.glViewport(0, 0, TILE, TILE);
		GLES20.glDisable(GLES20.GL_DEPTH_TEST);
		GLES20.glEnable(GLES20.GL_BLEND);
		GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
		GLES20.glClearColor(242 / 255f, 239 / 255f, 233 / 255f, 1f);
		GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

		if (floatCount > 0) {
			uploadBuffer.clear();
			uploadBuffer.put(vertices, 0, floatCount);
			uploadBuffer.position(0);

			GLES20.glUseProgram(program);
			GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[0]);
			GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, floatCount * 4, uploadBuffer,
					GLES20.GL_DYNAMIC_DRAW);
			GLES20.glEnableVertexAttribArray(aPosition);
			GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false,
					FLOATS_PER_VERTEX * 4, 0);
			GLES20.glEnableVertexAttribArray(aColor);
			GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false,
					FLOATS_PER_VERTEX * 4, 2 * 4);
			GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, floatCount / FLOATS_PER_VERTEX);
			GLES20.glDisableVertexAttribArray(aPosition);
			GLES20.glDisableVertexAttribArray(aColor);
			GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
		}

		readBuffer.position(0);
		GLES20.glReadPixels(0, 0, TILE, TILE, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, readBuffer);
		Bitmap bitmap = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888);
		readBuffer.position(0);
		bitmap.copyPixelsFromBuffer(readBuffer);
		return new TileRenderResult(bitmap, java.util.Collections.emptyList());
	}

	private void addPolygon(BinaryMapDataObject object, SimpleCanvasRenderer.Styled styled,
	                        double originX, double originY, double scale, TileKey key) {
		if (styled.building && key.zoom >= 16) {
			addBuilding(object, originX, originY, scale, key);
			return;
		}
		int length = object.getPointsLength();
		float x0 = (float) ((object.getPoint31XTile(0) - originX) * scale);
		float y0 = (float) ((object.getPoint31YTile(0) - originY) * scale);
		for (int i = 1; i < length - 1; i++) {
			float x1 = (float) ((object.getPoint31XTile(i) - originX) * scale);
			float y1 = (float) ((object.getPoint31YTile(i) - originY) * scale);
			float x2 = (float) ((object.getPoint31XTile(i + 1) - originX) * scale);
			float y2 = (float) ((object.getPoint31YTile(i + 1) - originY) * scale);
			addVertex(x0, y0, styled.color);
			addVertex(x1, y1, styled.color);
			addVertex(x2, y2, styled.color);
		}
	}

	/** GPU consumer of the extruded building meshes: append them to the same batched VBO. */
	private void addBuilding(BinaryMapDataObject object, double originX, double originY,
	                         double scale, TileKey key) {
		double latitude = MapUtils.getLatitudeFromTile(key.zoom, key.y + 0.5);
		double metersPerPixel = 156543.03392 * Math.cos(Math.toRadians(latitude))
				/ Math.pow(2, key.zoom);
		BuildingMesh mesh = BuildingMeshBuilder.build(object, originX, originY, scale,
				(float) Math.max(0.05, metersPerPixel));
		for (int i = 0; i + 2 < mesh.vertexCount; i += 3) {
			int color = SimpleCanvasRenderer.shadeColor(mesh.shade[i] & 0xFF);
			for (int v = i; v < i + 3; v++) {
				addVertex(mesh.xy[v * 2] / 8f, mesh.xy[v * 2 + 1] / 8f, color);
			}
		}
	}

	private void addPolyline(BinaryMapDataObject object, SimpleCanvasRenderer.Styled styled,
	                         double originX, double originY, double scale) {
		float half = Math.max(0.5f, styled.width / 2f);
		for (int i = 0; i < object.getPointsLength() - 1; i++) {
			float x1 = (float) ((object.getPoint31XTile(i) - originX) * scale);
			float y1 = (float) ((object.getPoint31YTile(i) - originY) * scale);
			float x2 = (float) ((object.getPoint31XTile(i + 1) - originX) * scale);
			float y2 = (float) ((object.getPoint31YTile(i + 1) - originY) * scale);
			float dx = x2 - x1;
			float dy = y2 - y1;
			float length = (float) Math.hypot(dx, dy);
			if (length < 0.01f) {
				continue;
			}
			float nx = -dy / length * half;
			float ny = dx / length * half;
			addVertex(x1 + nx, y1 + ny, styled.color);
			addVertex(x2 + nx, y2 + ny, styled.color);
			addVertex(x2 - nx, y2 - ny, styled.color);
			addVertex(x1 + nx, y1 + ny, styled.color);
			addVertex(x2 - nx, y2 - ny, styled.color);
			addVertex(x1 - nx, y1 - ny, styled.color);
		}
	}

	private void addVertex(float x, float y, int color) {
		if (floatCount > vertices.length - FLOATS_PER_VERTEX) {
			return;
		}
		vertices[floatCount++] = x;
		vertices[floatCount++] = y;
		vertices[floatCount++] = ((color >> 16) & 0xFF) / 255f;
		vertices[floatCount++] = ((color >> 8) & 0xFF) / 255f;
		vertices[floatCount++] = (color & 0xFF) / 255f;
		vertices[floatCount++] = ((color >>> 24) & 0xFF) / 255f;
	}

	private boolean ensureContext() {
		if (eglContext != EGL14.EGL_NO_CONTEXT && program != 0) {
			return true;
		}
		eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
		if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
			return false;
		}
		int[] version = new int[2];
		if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
			return false;
		}
		int[] configAttribs = {
				EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
				EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
				EGL14.EGL_RED_SIZE, 8,
				EGL14.EGL_GREEN_SIZE, 8,
				EGL14.EGL_BLUE_SIZE, 8,
				EGL14.EGL_ALPHA_SIZE, 8,
				EGL14.EGL_NONE
		};
		EGLConfig[] configs = new EGLConfig[1];
		int[] numConfigs = new int[1];
		if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
				|| numConfigs[0] == 0) {
			return false;
		}
		int[] contextAttribs = {EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
		eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT,
				contextAttribs, 0);
		if (eglContext == EGL14.EGL_NO_CONTEXT) {
			return false;
		}
		int[] surfaceAttribs = {
				EGL14.EGL_WIDTH, TILE,
				EGL14.EGL_HEIGHT, TILE,
				EGL14.EGL_NONE
		};
		eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, configs[0], surfaceAttribs, 0);
		if (eglSurface == EGL14.EGL_NO_SURFACE) {
			return false;
		}
		if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
			return false;
		}
		return initProgram();
	}

	private boolean initProgram() {
		int vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER);
		int fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
		if (vertexShader == 0 || fragmentShader == 0) {
			return false;
		}
		program = GLES20.glCreateProgram();
		GLES20.glAttachShader(program, vertexShader);
		GLES20.glAttachShader(program, fragmentShader);
		GLES20.glLinkProgram(program);
		int[] linkStatus = new int[1];
		GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0);
		GLES20.glDeleteShader(vertexShader);
		GLES20.glDeleteShader(fragmentShader);
		if (linkStatus[0] == 0) {
			GLES20.glDeleteProgram(program);
			program = 0;
			return false;
		}
		aPosition = GLES20.glGetAttribLocation(program, "aPosition");
		aColor = GLES20.glGetAttribLocation(program, "aColor");
		GLES20.glGenBuffers(1, vbo, 0);
		return aPosition >= 0 && aColor >= 0;
	}

	private int compileShader(int type, String source) {
		int shader = GLES20.glCreateShader(type);
		GLES20.glShaderSource(shader, source);
		GLES20.glCompileShader(shader);
		int[] status = new int[1];
		GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
		if (status[0] == 0) {
			GLES20.glDeleteShader(shader);
			return 0;
		}
		return shader;
	}

	@Override
	public void close() {
		if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
			if (program != 0) {
				GLES20.glDeleteProgram(program);
				program = 0;
			}
			if (vbo[0] != 0) {
				GLES20.glDeleteBuffers(1, vbo, 0);
				vbo[0] = 0;
			}
			EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
					EGL14.EGL_NO_CONTEXT);
			if (eglSurface != EGL14.EGL_NO_SURFACE) {
				EGL14.eglDestroySurface(eglDisplay, eglSurface);
				eglSurface = EGL14.EGL_NO_SURFACE;
			}
			if (eglContext != EGL14.EGL_NO_CONTEXT) {
				EGL14.eglDestroyContext(eglDisplay, eglContext);
				eglContext = EGL14.EGL_NO_CONTEXT;
			}
			EGL14.eglReleaseThread();
			EGL14.eglTerminate(eglDisplay);
			eglDisplay = EGL14.EGL_NO_DISPLAY;
		}
	}
}
