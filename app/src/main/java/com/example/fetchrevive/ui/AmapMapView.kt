package com.example.fetchrevive.ui

import android.Manifest
import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amap.api.maps.AMap
import com.amap.api.maps.AMapOptions
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.MarkerOptions
import com.example.fetchrevive.devices.FetchDevice
import com.example.fetchrevive.devices.iconNameForCategory
import com.example.fetchrevive.location.AmapLocator
import com.example.fetchrevive.location.LastLocationStore
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import com.kyant.shapes.Capsule
import ui.feice.mochi.icons.MochiIonicon
import com.example.fetchrevive.settings.AmapKeyManager
import com.example.fetchrevive.settings.AppSettingsStore
import com.example.fetchrevive.util.Permissions
import kotlinx.coroutines.delay

/**
 * 包裹 TextureMapView 的容器：在 View 层拦截落在面板可见区域内的触摸，
 * 避免点击/拖动面板空白处时事件穿透到底层地图。
 * 区域用 root 坐标（px）传入，随面板展开/收缩实时更新。
 */
private class MapTouchGuardLayout(context: Context) : FrameLayout(context) {
    var blockedRegion: () -> android.graphics.RectF? = { null }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val region = blockedRegion()
        if (region != null) {
            val x = ev.rawX - locationOnScreenX
            val y = ev.rawY - locationOnScreenY
            if (x >= region.left && x <= region.right && y >= region.top && y <= region.bottom) {
                // 关键：返回 false 且不调用 super。
                // 这样地图子 View 收不到事件，而父 AndroidComposeView 会继续把事件交给
                // Compose 手势链，手柄/卡片/开关等控件仍可正常点击。
                return false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private val locationOnScreenX: Float
        get() { val a = IntArray(2); getLocationOnScreen(a); return a[0].toFloat() }
    private val locationOnScreenY: Float
        get() { val a = IntArray(2); getLocationOnScreen(a); return a[1].toFloat() }
}

@Composable
private fun rememberAmapView(): TextureMapView {
    val context = LocalContext.current
    val key by AppSettingsStore.amapKey.collectAsStateWithLifecycle()
    LaunchedEffect(key) { AmapKeyManager.apply(context, key) }
    return remember(key) {
        TextureMapView(context, AMapOptions())
    }
}

@Composable
private fun AmapLifecycle(mapView: TextureMapView) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }
}

private fun AMap.applySystemMapTheme(darkMode: Boolean, satelliteMap: Boolean) {
    // 卫星图是影像图层，不随深浅主题变化；标准图跟随系统深浅色切换日间/夜间图层。
    val desired = when {
        satelliteMap -> AMap.MAP_TYPE_SATELLITE
        darkMode -> AMap.MAP_TYPE_NIGHT
        else -> AMap.MAP_TYPE_NORMAL
    }
    if (mapType != desired) setMapType(desired)
}

/**
 * 采样地图截图指定区域的平均相对亮度（0..1），用于卫星图下自动切换文字配色。
 * 只遍历稀疏采样点，10fps 调用也不会有明显开销。
 */
internal fun sampleRegionLuminance(
    bitmap: Bitmap,
    rect: android.graphics.RectF?
): Float? {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    // rect 为屏幕物理像素坐标，与截图同坐标系；未给出时取画面下半部（面板通常所在处）。
    val q = if (rect != null) {
        Quad(
            rect.left.toInt().coerceIn(0, w),
            rect.top.toInt().coerceIn(0, h),
            rect.right.toInt().coerceIn(0, w),
            rect.bottom.toInt().coerceIn(0, h)
        )
    } else {
        Quad(0, (h * 0.55f).toInt(), w, h)
    }
    val (x0, y0, x1, y1) = q
    if (x1 <= x0 || y1 <= y0) return null
    // 最多 12x12 采样点
    val steps = 12
    var sum = 0.0
    var count = 0
    for (i in 0 until steps) {
        for (j in 0 until steps) {
            val px = x0 + ((x1 - x0) * (i + 0.5f) / steps).toInt()
            val py = y0 + ((y1 - y0) * (j + 0.5f) / steps).toInt()
            val argb = bitmap.getPixel(px.coerceIn(0, w - 1), py.coerceIn(0, h - 1))
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            count++
        }
    }
    return if (count == 0) null else (sum / count).toFloat()
}

private data class Quad(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

/**
 * 高频获取地图截图，仅用于浮层背后的近实时高斯模糊。
 * 使用 TextureMapView 并直接绘制，避免 SurfaceView 穿透到 Compose 浮层上方，也不套 graphicsLayer。
 */
@Composable
private fun MapSnapshotScheduler(
    mapRef: androidx.compose.runtime.MutableState<AMap?>,
    enabled: Boolean,
    onSnapshot: (Bitmap) -> Unit
) {
    val currentCallback by rememberUpdatedState(onSnapshot)
    LaunchedEffect(enabled) {
        while (enabled) {
            delay(100)
            val map = mapRef.value ?: continue
            map.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                override fun onMapScreenShot(bitmap: Bitmap?) = Unit
                override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                    if (bitmap != null && status == 1) currentCallback(bitmap)
                }
            })
        }
    }
}

/** 单个设备的最后已知位置。 */
@Composable
fun AmapMapView(
    lastLocation: LastLocationStore.LastLocation?,
    modifier: Modifier = Modifier,
    darkMode: Boolean = isSystemInDarkTheme()
) {
    val mapView = rememberAmapView()
    var renderedLocation by remember { mutableStateOf<LastLocationStore.LastLocation?>(null) }
    AndroidView(
        modifier = modifier,
        factory = {
            mapView.onCreate(null)
            mapView.apply {
                map.uiSettings.isZoomControlsEnabled = false
                map.uiSettings.isMyLocationButtonEnabled = false
            }
        },
        update = { view ->
            val aMap = view.map
            aMap.applySystemMapTheme(darkMode, satelliteMap = false)
            if (renderedLocation != lastLocation) {
                renderedLocation = lastLocation
                aMap.clear()
                lastLocation?.let { loc ->
                    val latLng = LatLng(loc.latitude, loc.longitude)
                    aMap.addMarker(MarkerOptions().position(latLng).title(loc.address ?: "最后已知位置"))
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng, 15f))
                }
            }
        }
    )
    AmapLifecycle(mapView)
}

private data class MapEntry(
    val address: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val category: String
)

private data class ClusterOverlay(
    val address: String,
    val entries: List<MapEntry>,
    val x: Int,
    val y: Int,
    val count: Int
)

/** 所有设备的位置总览。地图跟随系统深浅色，聚合气泡用 Compose + CanvasBackdrop 实现真实折射。 */
@Composable
fun AmapDevicesMapView(
    devices: List<FetchDevice>,
    modifier: Modifier = Modifier,
    darkMode: Boolean = isSystemInDarkTheme(),
    snapshotEnabled: Boolean = true,
    onSnapshot: (Bitmap) -> Unit = {},
    onBrightness: (Float) -> Unit = {},
    focusAddress: String? = null,
    gesturesEnabled: Boolean = true,
    blockedRegion: (() -> android.graphics.RectF?)? = null,
    locateBottomPadding: Dp = 16.dp,
    locateAtTopEnd: Boolean = false,
    satelliteMap: Boolean = false,
    onSatelliteMapChange: ((Boolean) -> Unit)? = null,
    onClusterClick: ((String) -> Unit)? = null
) {
    val mapView = rememberAmapView()
    // 地图单独记录到实时图层；按钮/气泡在该图层之外采样，得到每帧更新的折射，而非快照。
    val mapLayerBackdrop = rememberLayerBackdrop()
    val mapRef = remember { mutableStateOf<AMap?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var cameraAddress by remember { mutableStateOf<String?>(null) }
    var initialCameraApplied by remember { mutableStateOf(false) }
    var clusterOverlays by remember { mutableStateOf<List<ClusterOverlay>>(emptyList()) }
    var currentLocation by remember { mutableStateOf<LastLocationStore.LastLocation?>(null) }
    var locating by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun startLocation() {
        locating = true
        AmapLocator.getCurrentLocation(
            context = context,
            callback = { location ->
                locating = false
                if (location != null) {
                    currentLocation = location
                    mapRef.value?.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(location.latitude, location.longitude), 16f
                        ),
                        450,
                        null
                    )
                }
            },
            onError = { locating = false }
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startLocation() else locating = false
    }

    fun locateCurrentPosition() {
        if (Permissions.hasLocation(context)) {
            startLocation()
        } else {
            locating = true
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val entries = devices.mapNotNull { device ->
        val loc = device.lastLocation ?: return@mapNotNull null
        MapEntry(
            address = device.address,
            name = device.name,
            latitude = loc.latitude,
            longitude = loc.longitude,
            label = loc.address ?: "最后已知位置",
            category = device.category
        )
    }

    MapSnapshotScheduler(mapRef, snapshotEnabled) { bitmap ->
        onSnapshot(bitmap)
        // 采样面板背后区域亮度，供卫星图下自动切换文字配色。
        sampleRegionLuminance(bitmap, blockedRegion?.invoke())?.let { onBrightness(it) }
    }

    fun refreshOverlays(aMap: AMap) {
        val clusters = entries
            .groupBy { Pair((it.latitude * 1000).toInt(), (it.longitude * 1000).toInt()) }
            .values
        clusterOverlays = clusters.mapNotNull { cluster ->
            val first = cluster.first()
            val point = aMap.projection.toScreenLocation(LatLng(first.latitude, first.longitude))
                ?: return@mapNotNull null
            ClusterOverlay(
                address = first.address,
                entries = cluster,
                x = point.x,
                y = point.y,
                count = cluster.size
            )
        }
    }

    Box(modifier) {
        // 地图单独成层并记录到实时 backdrop；下面的按钮/气泡位于该层之外，
        // 采样到的是纯地图图层的每帧画面（不是快照），且不会把自身画进采样源。
        Box(Modifier.fillMaxSize().layerBackdrop(mapLayerBackdrop)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                mapView.onCreate(null)
                mapRef.value = mapView.map
                mapView.apply {
                    map.uiSettings.isZoomControlsEnabled = false
                    map.uiSettings.isMyLocationButtonEnabled = false
                    map.uiSettings.isRotateGesturesEnabled = false
                }
                MapTouchGuardLayout(it).apply {
                    addView(mapView, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ))
                }
            },
            update = { view ->
                val guard = view as MapTouchGuardLayout
                guard.blockedRegion = blockedRegion ?: { null }
                val aMap = mapView.map
                mapRef.value = aMap
                aMap.applySystemMapTheme(darkMode, satelliteMap)
                aMap.uiSettings.isTiltGesturesEnabled = gesturesEnabled
                aMap.uiSettings.isScrollGesturesEnabled = gesturesEnabled
                aMap.uiSettings.isZoomGesturesEnabled = gesturesEnabled
                aMap.clear()
                currentLocation?.let { location ->
                    aMap.addMarker(
                        MarkerOptions()
                            .position(LatLng(location.latitude, location.longitude))
                            .title("当前位置")
                    )
                }
                if (focusAddress == null) {
                    cameraAddress = null
                    if (!initialCameraApplied && entries.isNotEmpty()) {
                        val first = entries.first()
                        initialCameraApplied = true
                        aMap.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(LatLng(first.latitude, first.longitude), 12f)
                        )
                    }
                } else if (focusAddress != cameraAddress) {
                    entries.firstOrNull { it.address == focusAddress }?.let { entry ->
                        cameraAddress = focusAddress
                        initialCameraApplied = true
                        aMap.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(LatLng(entry.latitude, entry.longitude), 16f),
                            450L,
                            null
                        )
                    }
                }
                aMap.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
                    override fun onCameraChange(position: com.amap.api.maps.model.CameraPosition?) {
                        refreshOverlays(aMap)
                    }
                    override fun onCameraChangeFinish(position: com.amap.api.maps.model.CameraPosition?) {
                        refreshOverlays(aMap)
                    }
                })
                refreshOverlays(aMap)
            }
        )
        }  // end map-layer Box

        clusterOverlays.forEach { cluster ->
            GlassClusterBubble(
                cluster = cluster,
                backdrop = mapLayerBackdrop,
                darkMode = darkMode,
                onClick = { onClusterClick?.invoke(cluster.address) },
                onEntryClick = { address -> onClusterClick?.invoke(address) }
            )
        }

        // 标准图/卫星图切换，与一键定位同款玻璃按钮。
        if (onSatelliteMapChange != null) {
            MapGlassIconButton(
                backdrop = mapLayerBackdrop,
                darkMode = darkMode,
                icon = if (satelliteMap) "map" else "globe",
                description = if (satelliteMap) "切换到标准地图" else "切换到卫星地图",
                bottomPadding = locateBottomPadding + 60.dp,
                atTopEnd = locateAtTopEnd,
                topOffset = 68.dp,
                onClick = { onSatelliteMapChange(!satelliteMap) }
            )
        }
        MapLocateButton(
            backdrop = mapLayerBackdrop,
            darkMode = darkMode,
            locating = locating,
            bottomPadding = locateBottomPadding,
            atTopEnd = locateAtTopEnd,
            onClick = { locateCurrentPosition() }
        )
    }
    AmapLifecycle(mapView)
}

@Composable
private fun BoxScope.MapGlassIconButton(
    backdrop: Backdrop,
    darkMode: Boolean,
    icon: String,
    description: String,
    bottomPadding: Dp = 16.dp,
    atTopEnd: Boolean = false,
    topOffset: Dp = 12.dp,
    tint: Color? = null,
    onClick: () -> Unit
) {
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = Modifier
            .align(if (atTopEnd) Alignment.TopEnd else Alignment.BottomEnd)
            .then(
                if (atTopEnd) {
                    Modifier.statusBarsPadding().padding(top = topOffset, end = 16.dp)
                } else {
                    Modifier.navigationBarsPadding().padding(bottom = bottomPadding, end = 16.dp)
                }
            )
            .semantics { contentDescription = description },
        height = 48.dp,
        horizontalPadding = 12.dp,
        surfaceColor = if (darkMode) Color.Black.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.66f)
    ) {
        MochiIonicon(
            name = icon,
            modifier = Modifier.size(22.dp),
            tint = tint ?: (if (darkMode) Color.White else Color(0xFF11151B))
        )
    }
}

@Composable
private fun BoxScope.MapLocateButton(
    backdrop: Backdrop,
    darkMode: Boolean,
    locating: Boolean,
    bottomPadding: Dp = 16.dp,
    atTopEnd: Boolean = false,
    onClick: () -> Unit
) {
    MapGlassIconButton(
        backdrop = backdrop,
        darkMode = darkMode,
        icon = "locate",
        description = "一键定位",
        bottomPadding = bottomPadding,
        atTopEnd = atTopEnd,
        tint = if (locating) Color(0xFF0066CC) else null,
        onClick = onClick
    )
}

@Composable
private fun GlassClusterBubble(
    cluster: ClusterOverlay,
    backdrop: Backdrop,
    darkMode: Boolean,
    onClick: () -> Unit,
    onEntryClick: (String) -> Unit
) {
    val shownEntries = cluster.entries.take(3)
    val iconCount = shownEntries.size.coerceAtLeast(1)
    val capsuleWidth = (56 + (iconCount - 1) * 42).dp
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = Modifier.offset {
            IntOffset(
                cluster.x - (capsuleWidth / 2).roundToPx(),
                cluster.y - 32.dp.roundToPx()
            )
        },
        height = 64.dp,
        horizontalPadding = 8.dp,
        surfaceColor = if (darkMode) Color.Black.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.66f)
    ) {
        shownEntries.forEachIndexed { index, entry ->
            val iconName = iconNameForCategory(entry.category)
            val tint = when (index % 3) {
                0 -> Color(0xFF2E9E5B)
                1 -> Color(0xFF1976D2)
                else -> Color(0xFFF5A524)
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(Capsule())
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onEntryClick(entry.address) },
                contentAlignment = Alignment.Center
            ) {
                MochiIonicon(
                    name = iconName,
                    modifier = Modifier.size(24.dp),
                    tint = if (darkMode) Color.White else tint
                )
            }
        }
    }
}
