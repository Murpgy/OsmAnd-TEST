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
    MapEngine.java                      orchestration: cover, queue, worker, caches
    ViewportTileCover.java              pure viewport -> tile cover (unit-testable)
    AdaptiveFrameRateController.java    motion-based frame pacing
    EngineConfig.java, TileKey.java, TileBitmap.java, EngineStats.java
    cache/BitmapLruCache.java           byte-budgeted LRU
    cache/TileDiskCache.java            persistent PNG tile cache
    data/ObfMapDataSource.java          reads .obf directly
    render/TileRenderer.java            backend seam (CPU now, GL later)
    render/SimpleCanvasRenderer.java    first-pass cartography
  src/test/java/...                     JUnit tests + JVM benchmark
OsmAnd/src/net/osmand/plus/plugins/engine/
    EnginePlugin.java                   toggle + preferences
    EngineMapLayer.java                 OsmAnd glue (viewport, map files, redraw)
    EngineSettingsFragment.java         cache/prefetch settings
```

## Data flow

```
onDraw (UI thread)
  AdaptiveFrameRateController  -- skip frame when idle or below target rate
  MapEngine.draw
    ViewportTileCover.compute  -- visible tiles (center first) + prefetch ring
    BitmapLruCache.get         -- hit: blit; miss: nearest cached ancestor (<= 3 levels)
    ensureRequested/setWanted  -- priority queue, visible before prefetch, cancellable
        |
        v
worker thread
  memory cache -> disk cache -> OBF search -> TileRenderer.render
  BitmapLruCache.put + TileDiskCache.put
  main-thread callback -> refreshMap() only if the tile is visible
```

## Memory policy

- Memory cache is a byte-budgeted LRU (default 64 MB), not a tile-count cache.
- Disk cache is PNG on disk (default 256 MB), written asynchronously and pruned oldest-first.
- `TileKey` includes a style version, so a style change invalidates instead of showing stale tiles.
- Missing tiles fall back to a cached ancestor; visible tiles evicted from memory are re-queued.
- Bitmaps are not recycled on eviction - draw may still hold a reference; the GC handles them.

## Battery / frame policy

- No timers and no continuous invalidation: a frame is requested only for camera motion or
  new visible tile content.
- `AdaptiveFrameRateController`: 0 FPS when idle, 20 FPS minimum under slow motion, up to the
  display refresh rate (60) under fast pan/zoom/rotation, with an EMA-smoothed motion metric.
- Stale tile requests are cancelled when the viewport moves.
- Prefetch is a one-tile ring and can be disabled in settings.
- The render worker runs at reduced thread priority and blocks when the queue is empty.

## Benchmarks

JVM (fast, runs in CI with `engine-tests.yml`):

```
./gradlew :engine:OsmAndEngine:test
```

`ViewportTileCoverTest` prints `us/op` and `tiles/op` for the cover computation.
`AdaptiveFrameRateControllerTest` pins the frame-rate behavior.

On-device metrics to add next to the GL backend: frame time p50/p95/p99, jank %,
cache hit ratio, render ms per tile, PSS, and battery/thermal over a scripted pan-zoom path.

## Roadmap

1. GL `TileRenderer` backend (the current one is CPU Canvas).
2. Label/text subsystem: glyph atlas, collision, priority.
3. Reader pool so tiles can render in parallel (one OBF reader per worker).
4. Multi-level tile pyramid with cross-fade between zoom levels.
5. 3D buildings: pre-extruded, batched, quantized meshes cached per tile.
6. On-device benchmark harness and a stock-vs-engine comparison.

## Fork maintenance

- Engine code lives only in `engine/` and the new plugin package.
- The only upstream files touched: `settings.gradle`, `OsmAnd/build.gradle`,
  `PluginsHelper.java`, `SettingsScreenType.java`.
- Merge `upstream/master` regularly; never rebase shared history.
- CI workflows are new files, so they never conflict.
