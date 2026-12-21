package com.drivedeck.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONException
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionDefinition
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

data class OfflineMapArea(
    val id: String,
    val name: String,
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double,
    val maxZoom: Int,
)

data class SavedOfflineMap(val id: Long, val name: String)

data class OfflineMapProgress(
    val completedTiles: Long,
    val expectedTiles: Long,
    val downloadedBytes: Long,
)

interface OfflineMapDownloadListener {
    fun onProgress(progress: OfflineMapProgress)
    fun onComplete(progress: OfflineMapProgress)
    fun onError(message: String)
}

object OfflineMapCatalog {
    const val MIN_ZOOM = 5
    const val MAX_TILES = 5_000L
    private const val TILE_SIZE_ESTIMATE_BYTES = 25_000L

    val areas = listOf(
        OfflineMapArea("syria", "سوريا كاملة — تفاصيل عامة", 32.31, 35.55, 37.32, 42.38, 11),
        OfflineMapArea("damascus", "دمشق ومحيطها", 33.25, 36.00, 34.40, 37.30, 13),
        OfflineMapArea("homs", "حمص ومحيطها", 33.00, 36.10, 35.40, 39.20, 12),
        OfflineMapArea("aleppo", "حلب ومحيطها", 35.40, 36.10, 37.40, 38.20, 13),
        OfflineMapArea("coast", "الساحل — اللاذقية وطرطوس", 34.10, 35.50, 36.00, 36.80, 13),
    )

    fun estimatedTileCount(area: OfflineMapArea): Long {
        var total = 0L
        for (zoom in MIN_ZOOM..area.maxZoom) {
            val worldSize = 1L shl zoom
            val west = tileX(area.west, zoom, worldSize)
            val east = tileX(area.east, zoom, worldSize)
            val north = tileY(area.north, zoom, worldSize)
            val south = tileY(area.south, zoom, worldSize)
            total += (east - west + 1) * (south - north + 1)
        }
        return total
    }

    fun estimatedSizeBytes(area: OfflineMapArea): Long =
        estimatedTileCount(area) * TILE_SIZE_ESTIMATE_BYTES

    private fun tileX(longitude: Double, zoom: Int, worldSize: Long): Long =
        floor((longitude + 180.0) / 360.0 * worldSize)
            .toLong()
            .coerceIn(0, worldSize - 1)

    private fun tileY(latitude: Double, zoom: Int, worldSize: Long): Long {
        val radians = Math.toRadians(latitude.coerceIn(-85.05112878, 85.05112878))
        val y = (1.0 - ln(tan(radians) + 1.0 / kotlin.math.cos(radians)) / PI) / 2.0 * worldSize
        return floor(y).toLong().coerceIn(0, worldSize - 1)
    }
}

object OfflineMaps {
    const val DOWNLOADS_ENABLED = false
    private const val METADATA_OWNER = "drivedeck"
    private const val STYLE_FILENAME = "drivedeck-osm-dark-offline-v1.json"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile
    private var downloadActive = false

    @Volatile
    private var activeRegion: OfflineRegion? = null

    @Volatile
    private var listener: OfflineMapDownloadListener? = null

    fun startDownload(
        context: Context,
        area: OfflineMapArea,
        downloadListener: OfflineMapDownloadListener,
    ) {
        if (!DOWNLOADS_ENABLED) {
            deliverError(downloadListener, "تنزيل الخرائط متوقف مؤقتاً حتى نتأكد من سماح مزوّد البلاطات بالاستخدام دون اتصال.")
            return
        }
        val tileCount = OfflineMapCatalog.estimatedTileCount(area)
        if (tileCount > OfflineMapCatalog.MAX_TILES) {
            deliverError(downloadListener, "المنطقة أكبر من الحد المسموح. اختر منطقة أصغر أو دقة أقل.")
            return
        }
        synchronized(lock) {
            if (downloadActive) {
                deliverError(downloadListener, "يوجد تنزيل خريطة جارٍ بالفعل.")
                return
            }
            downloadActive = true
            listener = downloadListener
        }

        try {
            MapLibre.getInstance(context.applicationContext)
            val manager = OfflineManager.getInstance(context.applicationContext)
            val definition = regionDefinition(context, area)
            val metadata = JSONObject()
                .put("owner", METADATA_OWNER)
                .put("areaId", area.id)
                .put("name", area.name)
                .toString()
                .toByteArray(Charsets.UTF_8)

            manager.createOfflineRegion(
                definition,
                metadata,
                object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(region: OfflineRegion) {
                        activeRegion = region
                        val terminal = AtomicBoolean(false)
                        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                            override fun onStatusChanged(status: org.maplibre.android.offline.OfflineRegionStatus) {
                                val progress = OfflineMapProgress(
                                    status.completedTileCount,
                                    tileCount,
                                    status.completedTileSize,
                                )
                                if (status.isComplete && terminal.compareAndSet(false, true)) {
                                    val callback = listener
                                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    clearActiveDownload(region)
                                    callback?.let { deliverComplete(it, progress) }
                                } else if (!terminal.get()) {
                                    listener?.let { deliverProgress(it, progress) }
                                }
                            }

                            override fun onError(error: org.maplibre.android.offline.OfflineRegionError) {
                                if (terminal.compareAndSet(false, true)) {
                                    val callback = listener
                                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    clearActiveDownload(region)
                                    callback?.let {
                                        deliverError(it, error.message.ifBlank { "تعذّر تنزيل بلاطات الخريطة." })
                                    }
                                }
                            }

                            override fun mapboxTileCountLimitExceeded(limit: Long) {
                                if (terminal.compareAndSet(false, true)) {
                                    val callback = listener
                                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    clearActiveDownload(region)
                                    callback?.let {
                                        deliverError(it, "تجاوز التنزيل حد البلاطات في MapLibre ($limit).")
                                    }
                                }
                            }
                        })
                        region.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    }

                    override fun onError(error: String) {
                        val callback = listener
                        clearActiveDownload(null)
                        callback?.let { deliverError(it, "تعذّر بدء تنزيل الخريطة: $error") }
                    }
                },
            )
        } catch (e: IOException) {
            val callback = listener
            clearActiveDownload(null)
            callback?.let { deliverError(it, "تعذّر تجهيز ملف الخريطة: ${e.message}") }
        } catch (e: IllegalStateException) {
            val callback = listener
            clearActiveDownload(null)
            callback?.let { deliverError(it, "تعذّر بدء تنزيل الخريطة: ${e.message}") }
        }
    }

    fun listSaved(context: Context, callback: (List<SavedOfflineMap>) -> Unit, onError: (String) -> Unit) {
        MapLibre.getInstance(context.applicationContext)
        OfflineManager.getInstance(context.applicationContext).listOfflineRegions(
            object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(regions: Array<OfflineRegion>?) {
                    val saved = regions.orEmpty().mapNotNull { region ->
                        val metadata = metadataFor(region) ?: return@mapNotNull null
                        val name = metadata.optString("name").takeIf(String::isNotBlank)
                            ?: return@mapNotNull null
                        SavedOfflineMap(region.id, name)
                    }
                    mainHandler.post { callback(saved) }
                }

                override fun onError(error: String) {
                    mainHandler.post { onError("تعذّر قراءة الخرائط المحفوظة: $error") }
                }
            },
        )
    }

    fun delete(context: Context, savedMap: SavedOfflineMap, onComplete: () -> Unit, onError: (String) -> Unit) {
        MapLibre.getInstance(context.applicationContext)
        OfflineManager.getInstance(context.applicationContext).listOfflineRegions(
            object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(regions: Array<OfflineRegion>?) {
                    val region = regions.orEmpty().firstOrNull { it.id == savedMap.id && metadataFor(it) != null }
                    if (region == null) {
                        mainHandler.post { onError("لم أجد هذه الخريطة المحفوظة.") }
                        return
                    }
                    region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                        override fun onDelete() {
                            mainHandler.post { onComplete() }
                        }

                        override fun onError(error: String) {
                            mainHandler.post { onError("تعذّر حذف الخريطة: $error") }
                        }
                    })
                }

                override fun onError(error: String) {
                    mainHandler.post { onError("تعذّر قراءة الخرائط المحفوظة: $error") }
                }
            },
        )
    }

    fun clearListener() {
        listener = null
    }

    private fun regionDefinition(context: Context, area: OfflineMapArea): OfflineRegionDefinition {
        val bounds = LatLngBounds.Builder()
            .include(LatLng(area.north, area.east))
            .include(LatLng(area.south, area.west))
            .build()
        return OfflineTilePyramidRegionDefinition(
            styleUri(context),
            bounds,
            OfflineMapCatalog.MIN_ZOOM.toDouble(),
            area.maxZoom.toDouble(),
            1f,
        )
    }

    private fun styleUri(context: Context): String {
        val styleFile = File(context.filesDir, STYLE_FILENAME)
        val styleJson = OsmNavigationView.OSM_STYLE
        if (!styleFile.exists() || styleFile.readText(Charsets.UTF_8) != styleJson) {
            styleFile.writeText(styleJson, Charsets.UTF_8)
        }
        return Uri.fromFile(styleFile).toString()
    }

    private fun metadataFor(region: OfflineRegion): JSONObject? = try {
        JSONObject(String(region.metadata, Charsets.UTF_8))
            .takeIf { it.optString("owner") == METADATA_OWNER }
    } catch (_: JSONException) {
        null
    }

    private fun clearActiveDownload(region: OfflineRegion?) {
        synchronized(lock) {
            if (region == null || activeRegion?.id == region.id) {
                activeRegion = null
                downloadActive = false
                listener = null
            }
        }
    }

    private fun deliverProgress(listener: OfflineMapDownloadListener, progress: OfflineMapProgress) {
        mainHandler.post { listener.onProgress(progress) }
    }

    private fun deliverComplete(listener: OfflineMapDownloadListener, progress: OfflineMapProgress) {
        mainHandler.post { listener.onComplete(progress) }
    }

    private fun deliverError(listener: OfflineMapDownloadListener, message: String) {
        mainHandler.post { listener.onError(message) }
    }
}
