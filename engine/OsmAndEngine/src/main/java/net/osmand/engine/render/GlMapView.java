package net.osmand.engine.render;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;

import net.osmand.engine.TileKey;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * GL window path: a GLSurfaceView that draws the engine's cached tile bitmaps
 * directly to the map window (no readback). The UI thread computes the rotated
 * screen quads and submits them; the GL thread only uploads textures and draws.
 *
 * Input and camera stay with OsmAnd's existing map view underneath the overlay,
 * which is why the view is inserted below the canvas overlay.
 */
public class GlMapView extends GLSurfaceView {

	public static final class DrawTile {
		public final TileKey key;
		public final Bitmap bitmap;
		public final float[] corners;
		public final int alpha;

		public DrawTile(TileKey key, Bitmap bitmap, float[] corners, int alpha) {
			this.key = key;
			this.bitmap = bitmap;
			this.corners = corners;
			this.alpha = alpha;
		}
	}

	private final Renderer renderer;

	public GlMapView(Context context) {
		super(context);
		setEGLContextClientVersion(2);
		renderer = new Renderer();
		setRenderer(renderer);
		setRenderMode(RENDERMODE_WHEN_DIRTY);
	}

	public void submit(int width, int height, boolean nightMode, List<DrawTile> tiles) {
		renderer.submit(width, height, nightMode, tiles);
		requestRender();
	}

	private static final class Renderer implements GLSurfaceView.Renderer {

		private static final int MAX_TEXTURES = 128;

		private static final String VERTEX_SHADER =
				"attribute vec2 aPos;\n" +
				"attribute vec2 aTex;\n" +
				"varying vec2 vTex;\n" +
				"uniform vec2 uViewport;\n" +
				"void main() {\n" +
				"  vTex = aTex;\n" +
				"  gl_Position = vec4(aPos.x / uViewport.x * 2.0 - 1.0," +
				"                     1.0 - aPos.y / uViewport.y * 2.0, 0.0, 1.0);\n" +
				"}";

		private static final String FRAGMENT_SHADER =
				"precision mediump float;\n" +
				"varying vec2 vTex;\n" +
				"uniform sampler2D uTex;\n" +
				"uniform float uAlpha;\n" +
				"void main() {\n" +
				"  vec4 c = texture2D(uTex, vTex);\n" +
				"  gl_FragColor = vec4(c.rgb, c.a * uAlpha);\n" +
				"}";

		private final Object lock = new Object();
		private List<DrawTile> pendingTiles = new ArrayList<>();
		private int pendingWidth;
		private int pendingHeight;
		private boolean pendingNightMode;
		private boolean hasPending;

		private int program;
		private int aPos;
		private int aTex;
		private int uViewport;
		private int uTex;
		private int uAlpha;
		private final FloatBuffer quad = ByteBuffer.allocateDirect(4 * 4 * 4)
				.order(ByteOrder.nativeOrder()).asFloatBuffer();
		private final Map<TileKey, Integer> textures =
				new LinkedHashMap<>(64, 0.75f, true);

		void submit(int width, int height, boolean nightMode, List<DrawTile> tiles) {
			synchronized (lock) {
				pendingTiles = new ArrayList<>(tiles);
				pendingWidth = width;
				pendingHeight = height;
				pendingNightMode = nightMode;
				hasPending = true;
			}
		}

		@Override
		public void onSurfaceCreated(GL10 gl, EGLConfig config) {
			program = createProgram();
			aPos = GLES20.glGetAttribLocation(program, "aPos");
			aTex = GLES20.glGetAttribLocation(program, "aTex");
			uViewport = GLES20.glGetUniformLocation(program, "uViewport");
			uTex = GLES20.glGetUniformLocation(program, "uTex");
			uAlpha = GLES20.glGetUniformLocation(program, "uAlpha");

			GLES20.glDisable(GLES20.GL_DEPTH_TEST);
			GLES20.glEnable(GLES20.GL_BLEND);
			GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
		}

		@Override
		public void onSurfaceChanged(GL10 gl, int width, int height) {
			GLES20.glViewport(0, 0, width, height);
		}

		@Override
		public void onDrawFrame(GL10 gl) {
			List<DrawTile> tiles;
			int width;
			int height;
			boolean nightMode;
			synchronized (lock) {
				if (!hasPending) {
					return;
				}
				tiles = pendingTiles;
				pendingTiles = new ArrayList<>();
				width = pendingWidth;
				height = pendingHeight;
				nightMode = pendingNightMode;
				hasPending = false;
			}
			if (nightMode) {
				GLES20.glClearColor(0.10f, 0.10f, 0.10f, 1f);
			} else {
				GLES20.glClearColor(0.949f, 0.937f, 0.914f, 1f);
			}
			GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
			if (tiles.isEmpty() || program == 0) {
				return;
			}
			GLES20.glUseProgram(program);
			GLES20.glUniform2f(uViewport, width, height);
			GLES20.glUniform1i(uTex, 0);
			GLES20.glEnableVertexAttribArray(aPos);
			GLES20.glEnableVertexAttribArray(aTex);
			for (DrawTile tile : tiles) {
				int texture = textureFor(tile.key, tile.bitmap);
				if (texture == 0) {
					continue;
				}
				GLES20.glUniform1f(uAlpha, tile.alpha / 255f);
				GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
				fillQuad(tile.corners);
				GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad);
				quad.position(2);
				GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quad);
				quad.position(0);
				GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4);
			}
			GLES20.glDisableVertexAttribArray(aPos);
			GLES20.glDisableVertexAttribArray(aTex);
		}

		private void fillQuad(float[] corners) {
			float[] tex = {0, 0, 1, 0, 1, 1, 0, 1};
			quad.position(0);
			for (int i = 0; i < 4; i++) {
				quad.put(corners[i * 2]);
				quad.put(corners[i * 2 + 1]);
				quad.put(tex[i * 2]);
				quad.put(tex[i * 2 + 1]);
			}
			quad.position(0);
		}

		private int textureFor(TileKey key, Bitmap bitmap) {
			Integer existing = textures.get(key);
			if (existing != null) {
				return existing;
			}
			int[] ids = new int[1];
			GLES20.glGenTextures(1, ids, 0);
			if (ids[0] == 0) {
				return 0;
			}
			GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0]);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
			GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
			GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
			textures.put(key, ids[0]);
			while (textures.size() > MAX_TEXTURES) {
				Iterator<Map.Entry<TileKey, Integer>> iterator = textures.entrySet().iterator();
				Map.Entry<TileKey, Integer> eldest = iterator.next();
				int[] old = {eldest.getValue()};
				GLES20.glDeleteTextures(1, old, 0);
				iterator.remove();
			}
			return ids[0];
		}

		private int createProgram() {
			int vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER);
			int fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
			if (vertexShader == 0 || fragmentShader == 0) {
				return 0;
			}
			int program = GLES20.glCreateProgram();
			GLES20.glAttachShader(program, vertexShader);
			GLES20.glAttachShader(program, fragmentShader);
			GLES20.glLinkProgram(program);
			GLES20.glDeleteShader(vertexShader);
			GLES20.glDeleteShader(fragmentShader);
			int[] status = new int[1];
			GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
			if (status[0] == 0) {
				GLES20.glDeleteProgram(program);
				return 0;
			}
			return program;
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
	}
}
