# Independent map engine

Prototype of a map-rendering engine that lives beside OsmAnd's stock renderer and can be
toggled at runtime from a bundled plugin. The engine has its own namespace
(`net.osmand.engine`) and does not modify the native core.

## Goals

- Smooth, Google-Maps-like interaction on mid-range hardware.
- Battery efficiency: render only when the map changes, scale the frame rate to the motion.
- Bounded memory and no re-rendering of content that is already cached.
- A narrow seam so upstream OsmAnd can be merged with minimal work.

## Layout

```
engine/OsmAndEngine/                    engine library (Java, Android library module)
  src/main/java/net/osmand/engine/
    MapEngine.java                      orchestration: cover, queue, workers, caches, fade
    ViewportTileCover.java              pure viewport -> tile cover (unit-testable)
    AdaptiveFrameRateController.java    motion-based frame pacing
    VsyncFrameScheduler.java            Choreographer-driven, frame-at-a-time loop
    EngineConfig.java, TileKey.java, TileBitmap.java, EngineStats.java
    cache/BitmapLruCache.java           byte-budgeted LRU
    cache/TileDiskCache.java            persistent PNG tile cache
    data/MapDataSource.java             data seam
    data/ObfMapDataSource.java          pooled .obf readers, one set per worker
    render/TileRenderer.java            backend seam (CPU or GLES)
    render/SimpleCanvasRenderer.java    cartography + labels + 3D building pass
    render/GlTileRenderer.java          GLES vector backend (offscreen bring-up)
    render/GlMapView.java               GL window path (textured tile quads, texture LRU)
    LocaleProvider.java                 map language seam for labels
    render/LabelPlacer.java             greedy collision grid (pure Java)
    render/LabelLayoutCache.java        memoized text measurement
    render/BuildingMesh.java             quantized mesh, baked per-vertex shade
    render/BuildingMeshBuilder.java      footprint -> walls + roof, no lights/shadows
    render/CustomBuildingModels.java     OSM-id keyed landmark models with LODs
  src/test/java/...                     JUnit tests + JVM benchmarks
OsmAnd/src/net/osmand/plus/plugins/engine/
    EnginePlugin.java                   toggle + preferences
    EngineMapLayer.java                 OsmAnd glue (viewport, map files, redraw, fade frames)
    EngineSettingsFragment.java         cache/prefetch settings
```

## Data flow

```
onDraw (UI thread)
  AdaptiveFrameRateController  -- skip frame when idle or below target rate
  MapEngine.draw
    ViewportTileCover.compute  -- visible tiles (center first) + prefetch ring
    BitmapLruCache.get         -- hit: blit (fading in); miss: nearest ancestor (<= 3)
    ensureRequested/setWanted  -- priority queue, visible before prefetch, cancellable
        |
        v
worker pool (EngineConfig.workerThreads)
  memory cache -> disk cache -> OBF search (pooled readers) -> TileRenderer.render
  BitmapLruCache.put + TileDiskCache.put
  main-thread callback -> refreshMap() only if the tile is visible
```

## Memory policy

- Memory cache is a byte-budgeted LRU (default 64 MB), not a tile-count cache.
- Disk cache is PNG on disk (default 256 MB), written asynchronously and pruned oldest-first.
- `TileKey` includes a style version, so a style change invalidates instead of showing stale tiles.
- Missing tiles fall back to the nearest cached ancestor; visible tiles evicted from memory are re-queued.
- Bitmaps are not recycled on eviction - draw may still hold a reference; the GC handles them.
- OBF readers are pooled per worker (each set opens its own file handles), bounded by `workerThreads`.

## Battery / frame policy

- No timers and no continuous invalidation: a frame is requested only for camera motion, new
  visible tile content, or a short tile cross-fade.
- `AdaptiveFrameRateController`: 0 FPS when idle, 20 FPS minimum under slow motion, up to the
  display refresh rate (60) under fast pan/zoom/rotation, with an EMA-smoothed motion metric.
- `VsyncFrameScheduler`: Choreographer-aligned, one frame at a time; used for fade frames
  instead of a sleep/postDelayed loop.
- Stale tile requests are cancelled when the viewport moves.
- Prefetch is a one-tile ring and can be disabled in settings.
- Render workers run at reduced thread priority and block when the queue is empty.

## Rendering

- Two tile backends behind `TileRenderer`: CPU Canvas (default) and a GLES2 vector backend
  (`GlTileRenderer`, opt-in in settings). The GL path batches a whole tile into one VBO with
  vertex colors and one draw call; its pbuffer readback is a bring-up target, the production
  path renders the same buffers into the map window surface.
- Labels: per-tile greedy placement (`LabelPlacer`) in priority order, with memoized
  measurement/ellipsizing (`LabelLayoutCache`) and a halo + fill draw.
- Buildings: at z>=16 each building is extruded into a batched mesh with baked face shading
  (`BuildingMeshBuilder`) - no shadows, no dynamic lights. `CustomBuildingModels` overrides
  procedural geometry for hand-made landmarks, with zoom and screen-size LOD selection.
- Fractional zoom blends the next tile level over its cached ancestor, in addition to the
  time-based fade of newly rendered tiles.
- Everything else is the first-pass Canvas cartography (water, landuse, roads, boundaries).

## Benchmarks

JVM (fast, runs in CI with `engine-tests.yml`):

```
./gradlew :engine:OsmAndEngine:test
```

Printed by the test suite:

- `ViewportTileCover`: us/op and tiles/op for zooms 5, 10, 15, 18.
- `LabelPlacer`: us/op and labels placed per 200 candidates.
- `BuildingMesh`: us/op and bytes/op for a 4-point footprint.
- `Building3dBenchmarkTest`: extrusion cost per footprint size and a 500-building tile batch.
- `AdaptiveFrameRateControllerTest`: pins frame-rate behavior.

The CI workflows print the benchmark lines after every test run.

On-device metrics to add with the GL backend: frame time p50/p95/p99, jank %, cache hit ratio,
render ms per tile, PSS, battery/thermal over a scripted pan-zoom path.

## Roadmap

1. GL backend: vector pipeline and GL window path are in place; next is hiding the stock
   surface once the GL view owns it, and moving input/camera ownership native.
2. Reader pool: done (`ObfMapDataSource`, one reader set per worker).
3. Multi-level pyramid with cross-fade: done (zoom blend + bounded fade frames).
4. 3D buildings: extrusion, baked shading, custom landmark models and LODs are done; a model
   loader (glTF -> binary with materials/UVs) is still missing.
5. On-device benchmark harness and stock-vs-engine comparison (stats logging is in place;
   frame-time/PSS/battery capture still to do).
6. Terrain (hillshade, contours, 3D terrain) and raster-map rendering remain.

## Fork maintenance

- Engine code lives only in `engine/` and the new plugin package.
- The only upstream files touched: `settings.gradle`, `OsmAnd/build.gradle`,
  `PluginsHelper.java`, `SettingsScreenType.java`.
- Merge `upstream/master` regularly; never rebase shared history.
- CI workflows are new files, so they never conflict.
