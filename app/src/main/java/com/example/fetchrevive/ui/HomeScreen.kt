package com.example.fetchrevive.ui


import com.kyant.backdrop.highlight.Highlight

import com.kyant.backdrop.effects.vibrancy

import com.kyant.backdrop.effects.blur

import com.kyant.backdrop.drawBackdrop






import android.bluetooth.BluetoothAdapter

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fetchrevive.ble.FetchBleManager
import com.example.fetchrevive.devices.DeviceStore
import com.example.fetchrevive.devices.FetchDevice
import com.example.fetchrevive.devices.ItemPreset
import com.example.fetchrevive.devices.itemPresets
import com.example.fetchrevive.devices.iconNameForCategory
import com.example.fetchrevive.power.PowerProfile
import com.example.fetchrevive.push.PushManager
import com.kyant.backdrop.Backdrop
import com.kyant.capsule.ContinuousCapsule
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.example.fetchrevive.settings.AmapKeyManager
import com.example.fetchrevive.settings.AppSettingsStore
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs as CatalogLiquidBottomTabs
import com.kyant.backdrop.catalog.components.LiquidButton
import com.kyant.backdrop.catalog.components.LiquidSlider
import com.kyant.backdrop.catalog.components.LiquidToggle
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.LocalCouiTextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import ui.feice.mochi.icons.MochiIonicon

private enum class AppTab { ITEMS, MAP, SETTINGS }

@Composable
fun HomeScreen(
    onScan: () -> Unit,
    onDisconnectAll: () -> Unit
) {
    val devices by DeviceStore.devices.collectAsStateWithLifecycle()
    val runtime by FetchBleManager.state.collectAsStateWithLifecycle()
    val pushToken by PushManager.deviceToken.collectAsStateWithLifecycle()
    val pushProvider by PushManager.provider.collectAsStateWithLifecycle()
    // 高德地图标准/卫星显示模式，跨旋转与主题切换保留。
    var satelliteMap by rememberSaveable { mutableStateOf(false) }
    // 面板背后地图亮度（0..1），卫星图下据此自动切换文字配色。
    var panelBrightness by remember { mutableFloatStateOf(0.5f) }
    // 定位按钮点击计数，传给地图组件触发定位。
    var locateRequest by remember { mutableStateOf(0) }
    val baseColors = CouiPageDefaults.themeColors()
    // 卫星图影像明暗极端，面板 tint 很薄，固定文字色会随背后影像失去对比度。
    // 依据面板背后实时亮度在深/浅文字间插值，保证任意底图下都可读。
    val adaptiveInk: androidx.compose.ui.graphics.Color? = if (satelliteMap) {
        // 硬阈值切纯色：线性插值会得到灰字（对比度最差），必须在阈值处直接切到纯白/纯黑。
        // 阈值 0.5：背后偏暗用白字，偏亮用黑字；文字另加描边补足中等亮度下的对比度。
        if (panelBrightness < 0.5f) {
            androidx.compose.ui.graphics.Color(0xFFFFFFFF)
        } else {
            androidx.compose.ui.graphics.Color(0xFF0A0E12)
        }
    } else null
    val colors = if (adaptiveInk != null) {
        baseColors.copy(
            title = adaptiveInk,
            summary = adaptiveInk.copy(alpha = 0.82f),
            disabled = adaptiveInk.copy(alpha = 0.45f)
        )
    } else baseColors
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    // 蓝牙未开启提醒弹窗：点按扫描时若系统蓝牙关闭则弹出，可关闭。
    var showBtDialog by remember { mutableStateOf(false) }
    val handleScan: () -> Unit = {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            showBtDialog = true
        } else {
            onScan()
        }
    }
    val lowPower by PowerProfile.lowPower.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(AppTab.ITEMS) }
    var selectedAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var keyInput by rememberSaveable { mutableStateOf(AppSettingsStore.amapKey.value) }
    // 记录被清除的 Key，供“撤回”恢复，防止误触清空。
    var clearedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val initialCompact = LocalConfiguration.current.screenWidthDp < 600
    val defaultSheetFraction = if (initialCompact) 0.35f else 1f
    var defaultFraction by remember { mutableFloatStateOf(defaultSheetFraction) }
    var sheetDragging by remember { mutableStateOf(false) }
    var contentSheetFraction by remember { mutableFloatStateOf(defaultSheetFraction) }
    // 唯一真相源：sheetDragOffset。指针拖拽同步写入，吸附动画逐帧写入同一状态，
    // 不再用 snapshotFlow 回写，避免两套状态互相覆盖造成抽搐。
    val sheetDragOffsetState = remember { mutableFloatStateOf(0f) }
    var sheetDragOffset by sheetDragOffsetState
    // 面板可见区域（屏幕坐标 px），供地图 View 层拦截面板内的触摸，防止穿透。
    var panelScreenRect by remember { mutableStateOf<android.graphics.RectF?>(null) }
    val sheetDragScope = rememberCoroutineScope()
    val sheetSettleSpec = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)
    var sheetOffsetJob by remember { mutableStateOf<Job?>(null) }
    fun cancelSheetOffsetAnimation() {
        sheetOffsetJob?.cancel()
        sheetOffsetJob = null
    }
    fun animateSheetOffset(target: Float, targetFraction: Float) {
        cancelSheetOffsetAnimation()
        val start = sheetDragOffset
        sheetOffsetJob = sheetDragScope.launch {
            Animatable(start).animateTo(target, sheetSettleSpec) {
                sheetDragOffset = value
            }
            defaultFraction = targetFraction
            contentSheetFraction = targetFraction
            sheetOffsetJob = null
        }
    }
    fun setSheetImmediately(fraction: Float, offset: Float) {
        cancelSheetOffsetAnimation()
        defaultFraction = fraction
        contentSheetFraction = fraction
        sheetDragOffset = offset
    }
    fun expandSheetImmediately() {
        setSheetImmediately(1f, 0f)
    }
    var bottomTabClearancePx by remember { mutableFloatStateOf(0f) }
    var mapFocus by remember { mutableStateOf<String?>(null) }
    var deviceFilter by remember { mutableStateOf("全部") }
    val density = LocalDensity.current

    val selected = devices.firstOrNull { it.address == selectedAddress }
    val mapBackdrop = rememberLayerBackdrop()

    LaunchedEffect(selectedAddress) {
        if (selectedAddress != null) expandSheetImmediately()
    }

    fun navigateBack() {
        if (selectedAddress != null) selectedAddress = null
        else if (tab != AppTab.ITEMS) tab = AppTab.ITEMS
    }

    val backEnabled = selectedAddress != null || tab != AppTab.ITEMS
    if (Build.VERSION.SDK_INT >= 33) {
        PredictiveBackHandler(enabled = backEnabled) { events ->
            try {
                events.collect { event -> backProgress = event.progress }
                navigateBack()
            } catch (_: CancellationException) {
                backProgress = 0f
            } finally {
                backProgress = 0f
            }
        }
    } else {
        BackHandler(enabled = backEnabled) { navigateBack() }
    }

    CompositionLocalProvider(LocalAdaptiveInk provides adaptiveInk) {
    Box(Modifier.fillMaxSize()) {
    BoxWithConstraints(
        Modifier.fillMaxSize()
    ) {
        val compact = maxWidth < 600.dp
        val expanded = maxWidth >= 600.dp
        val visibleDevices = when (deviceFilter) {
            "需要关注" -> devices.filter { needsAttention(it) }
            "已连接" -> devices.filter { !needsAttention(it) && it.connected }
            "离线" -> devices.filter { !needsAttention(it) && !it.connected }
            else -> devices
        }
        val minSheet = 280.dp
        val sheetBottom = if (bottomTabClearancePx > 0f) {
            with(density) { bottomTabClearancePx.toDp() + 8.dp }
        } else if (compact) {
            120.dp
        } else if (expanded) {
            164.dp
        } else {
            32.dp
        }
        val fullSheetHeight = minOf(
            maxHeight * 0.68f,
            maxHeight - sheetBottom
        ).coerceAtLeast(280.dp)
        val effectiveMinSheet = minSheet.coerceAtMost(fullSheetHeight)
        // 收起态需完整容纳：标题(107dp)+筛选(48dp)+分组标题(24dp)+设备卡(~130dp)；底部贴边无留白
        // 280dp 会在设备卡最后一行文字处截断，提升到 360dp。
        val listCollapsedHeight = 360.dp.coerceAtMost(fullSheetHeight)
        val collapsedSheetHeight = when {
            selected != null -> effectiveMinSheet
            tab == AppTab.ITEMS || tab == AppTab.MAP -> listCollapsedHeight
            else -> effectiveMinSheet
        }
        val sheetOffsetRangePx = with(density) { (fullSheetHeight - collapsedSheetHeight).toPx() }.coerceAtLeast(1f)
        val sheetFractionState = remember(sheetOffsetRangePx) {
            derivedStateOf {
                if (sheetOffsetRangePx <= 0f) {
                    1f
                } else if (sheetDragOffset > sheetOffsetRangePx / 2f) {
                    0.35f
                } else {
                    1f
                }
            }
        }
        val sheetFraction by sheetFractionState
        // 四个页面面板共享同一套定位/测量修饰链，仅 sheetHeight 不同。
        fun panelModifier(sheetHeight: Dp): Modifier = Modifier
            .align(if (compact) Alignment.BottomCenter else Alignment.BottomStart)
            .padding(bottom = sheetBottom)
            .then(if (compact) Modifier.fillMaxWidth() else Modifier.width(380.dp))
            .onGloballyPositioned { coords ->
                val pos = coords.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
                val size = coords.size
                panelScreenRect = android.graphics.RectF(
                    pos.x, pos.y + sheetDragOffsetState.value,
                    pos.x + size.width, pos.y + size.height
                )
            }
            .sheetDragHeight(sheetDragOffsetState, sheetHeight)
            .padding(
                start = if (compact) 12.dp else if (expanded) 16.dp else 0.dp,
                end = if (compact) 12.dp else if (expanded) 0.dp else 16.dp,
                top = 0.dp
            )
        val sheetDragStart = {
            cancelSheetOffsetAnimation()
            sheetDragging = true
        }
        val sheetDragOffsetChange: (Float) -> Unit = { offset -> sheetDragOffset = offset }
        val sheetDragEnd: (Float) -> Unit = { target ->
            val targetFraction = if (target > sheetOffsetRangePx / 2f) 0.35f else 1f
            animateSheetOffset(target, targetFraction)
            sheetDragging = false
        }
        val visualContentFraction = contentSheetFraction
        // 只在首次拿到有效 range 时确定初始档位；之后 range 的微小变化不再重置拖拽值，
        // 否则拖拽中布局测量抖动会反复触发重置，表现为面板抽搐/回弹。
        LaunchedEffect(sheetOffsetRangePx > 1f) {
            if (sheetOffsetRangePx > 1f && sheetOffsetJob == null && !sheetDragging) {
                sheetDragOffset = ((1f - defaultFraction) * sheetOffsetRangePx / 0.65f)
                    .coerceIn(0f, sheetOffsetRangePx)
            }
        }

        // 先正常绘制地图，再记录到 LayerBackdrop；玻璃每帧读取同一图层，拖动时实时折射。
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(mapBackdrop)
        ) {
            AmapDevicesMapView(
                devices = devices,
                darkMode = dark,
                modifier = Modifier.fillMaxSize(),
                focusAddress = mapFocus ?: selectedAddress,
                gesturesEnabled = true,
                blockedRegion = { panelScreenRect },
                locateAtTopEnd = compact,
                locateRequest = locateRequest,
                satelliteMap = satelliteMap,
                onSatelliteMapChange = { satelliteMap = it },
                onBrightness = { panelBrightness = it },
                onClusterClick = { address ->
                    // 点击哪个图标就打开对应设备详情。
                    selectedAddress = address
                    mapFocus = address
                }
            )
        }

        Box(Modifier.fillMaxSize()) {
            // 右上角玻璃按钮放在外层（与面板/底栏同层），使用 mapBackdrop 每帧实时采样；
            // 若放在地图 layer 内部会造成 backdrop 自采样递归、RenderThread 栈溢出。
            run {
                MapGlassIconButton(
                    backdrop = mapBackdrop,
                    darkMode = dark,
                    icon = if (satelliteMap) "map" else "globe",
                    description = if (satelliteMap) "切换到标准地图" else "切换到卫星地图",
                    atTopEnd = true,
                    topOffset = 68.dp,
                    onClick = { satelliteMap = !satelliteMap }
                )
                MapGlassIconButton(
                    backdrop = mapBackdrop,
                    darkMode = dark,
                    icon = "locate",
                    description = "一键定位",
                    atTopEnd = true,
                    topOffset = 12.dp,
                    onClick = { locateRequest++ }
                )
            }
            if (!compact && !expanded) {
                AppRail(
                    modifier = Modifier.align(Alignment.BottomStart),
                    current = tab,
                    scanning = runtime.scanning,
                    backdrop = mapBackdrop,
                    lowPower = lowPower,
                    dark = dark,
                    onSelect = { next ->
                        tab = next
                        selectedAddress = null
                        setSheetImmediately(
                            defaultSheetFraction,
                            if (defaultSheetFraction == 1f) 0f else sheetOffsetRangePx
                        )
                    }
                )
            }

            when {
                selected != null -> {
                    Box(
                        Modifier
                            .then(panelModifier(fullSheetHeight))
                    ) {
                        GlassPanel(
                            backdrop = mapBackdrop,
                            lowPower = lowPower,
                            dark = dark,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = backProgress * 28.dp.toPx()
                                    alpha = 1f - backProgress * 0.12f
                                },
                            cornerRadius = 44.dp,
                            showLens = !sheetDragging && visualContentFraction > 0.5f,
                            collapsed = visualContentFraction <= 0.5f
                        ) {
                            SheetShell(
                                backdrop = mapBackdrop,
                                dark = dark,
                                lowPower = lowPower,
                                fraction = 1f,
                                dragRangePx = sheetOffsetRangePx,
                                currentOffset = { sheetDragOffset },
                                onDragStart = sheetDragStart,
                                 onDragOffset = sheetDragOffsetChange,
                                 onDragEnd = sheetDragEnd,
                                blurIntensity = 1f
                            ) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .statusBarsPadding()
                                        .padding(end = 16.dp, top = 6.dp)
                                        .zIndex(3f)
                                ) {
                                    CardIconButton(
                                        icon = "arrow-back",
                                        colors = colors,
                                        backdrop = mapBackdrop,
                                        dark = dark,
                                        onClick = { selectedAddress = null }
                                    )
                                }
                                key(selected.address) {
                                DeviceDetail(
                                    modifier = Modifier.fillMaxSize(),
                                    device = selected,
                                    backdrop = mapBackdrop,
                                    log = runtime.log,
                                    colors = colors,
                                    onBack = { selectedAddress = null },
                                    onRing = { FetchBleManager.ring(selected.address) },
                                    onRefresh = { FetchBleManager.refreshLocation(selected.address) },
                                    onRefreshBattery = { FetchBleManager.refreshBattery(selected.address) },
                                    onPreset = { DeviceStore.applyPreset(selected.address, it) },
                                    onCustomPreset = { label, icon ->
                                        DeviceStore.applyCustomPreset(selected.address, label, icon)
                                    },
                                    onConnect = { FetchBleManager.connectSaved(selected.address) },
                                    onDisconnect = { FetchBleManager.disconnect(selected.address) },
                                    onRename = { DeviceStore.rename(selected.address, it) },
                                    onFindPhone = { FetchBleManager.setFindPhone(selected.address, it) },
                                    onAwayAlert = { FetchBleManager.setAwayAlert(selected.address, it) },
                                    onThreshold = { FetchBleManager.setAwayThreshold(selected.address, it) },
                                    onRemove = {
                                        FetchBleManager.removeDevice(selected.address)
                                        selectedAddress = null
                                    }
                                )
                                }
                            }
                        }
                    }
                }

                tab == AppTab.ITEMS -> {
                    Box(
                        Modifier
                            .then(panelModifier(fullSheetHeight))
                    ) {
                        GlassPanel(
                            backdrop = mapBackdrop,
                            lowPower = lowPower,
                            dark = dark,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 44.dp,
                            showLens = !sheetDragging && visualContentFraction > 0.5f,
                            collapsed = visualContentFraction <= 0.5f
                        ) {
                            SheetShell(
                                backdrop = mapBackdrop,
                                dark = dark,
                                lowPower = lowPower,
                                fraction = sheetFraction,
                                dragRangePx = sheetOffsetRangePx,
                                currentOffset = { sheetDragOffset },
                                onDragStart = sheetDragStart,
                                 onDragOffset = sheetDragOffsetChange,
                                 onDragEnd = sheetDragEnd,
                                blurIntensity = 1f
                            ) {
                            ItemsPanel(
                                devices = devices,
                                scanning = runtime.scanning,
                                colors = colors,
                                backdrop = mapBackdrop,
                                lowPower = lowPower,
                                sheetFraction = visualContentFraction,
                                onScan = handleScan,
                                onSelect = { selectedAddress = it },
                                onConnect = { FetchBleManager.connectSaved(it) },
                                onRing = { FetchBleManager.ring(it) },
                                onLocate = { mapFocus = it },
                                currentFilter = deviceFilter,
                                onFilter = { deviceFilter = it },
                                onRefreshAll = {
                                    devices.forEach { FetchBleManager.refreshLocation(it.address) }
                                },
                                onDelete = { address ->
                                    if (selectedAddress == address) selectedAddress = null
                                    if (mapFocus == address) mapFocus = null
                                    FetchBleManager.removeDevice(address)
                                }
                            )
                            }
                        }
                    }
                }

                tab == AppTab.MAP -> {
                    Box(
                        Modifier
                            .then(panelModifier(fullSheetHeight))
                    ) {
                        GlassPanel(
                            backdrop = mapBackdrop,
                            lowPower = lowPower,
                            dark = dark,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 44.dp,
                            showLens = !sheetDragging && visualContentFraction > 0.5f,
                            collapsed = visualContentFraction <= 0.5f
                        ) {
                            SheetShell(
                                backdrop = mapBackdrop,
                                dark = dark,
                                lowPower = lowPower,
                                fraction = sheetFraction,
                                dragRangePx = sheetOffsetRangePx,
                                currentOffset = { sheetDragOffset },
                                onDragStart = sheetDragStart,
                                 onDragOffset = sheetDragOffsetChange,
                                 onDragEnd = sheetDragEnd,
                                blurIntensity = 1f
                            ) {
                            MapPanel(
                                devices = visibleDevices,
                                colors = colors,
                                backdrop = mapBackdrop,
                                lowPower = lowPower,
                                onSelect = { selectedAddress = it },
                                onLocate = { mapFocus = it },
                                currentFilter = deviceFilter,
                                onFilter = { deviceFilter = it },
                                onDelete = { address ->
                                    if (selectedAddress == address) selectedAddress = null
                                    if (mapFocus == address) mapFocus = null
                                    FetchBleManager.removeDevice(address)
                                }
                            )
                            }
                        }
                    }
                }

                else -> {
                    Box(
                        Modifier
                            .then(panelModifier(fullSheetHeight))
                    ) {
                        GlassPanel(
                            backdrop = mapBackdrop,
                            lowPower = lowPower,
                            dark = dark,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 44.dp,
                            showLens = !sheetDragging && visualContentFraction > 0.5f,
                            collapsed = visualContentFraction <= 0.5f
                        ) {
                            SheetShell(
                                backdrop = mapBackdrop,
                                dark = dark,
                                lowPower = lowPower,
                                fraction = sheetFraction,
                                dragRangePx = sheetOffsetRangePx,
                                currentOffset = { sheetDragOffset },
                                onDragStart = sheetDragStart,
                                 onDragOffset = sheetDragOffsetChange,
                                 onDragEnd = sheetDragEnd,
                                blurIntensity = 1f
                            ) {
                            SettingsTab(
                                keyInput = keyInput,
                                clearedKey = clearedKey,
                                onKeyInput = { keyInput = it },
                                lowPower = lowPower,
                                colors = colors,
                                backdrop = mapBackdrop,
                                context = context,
                                scanning = runtime.scanning,
                                log = runtime.log,
                                pushToken = pushToken,
                                pushProvider = pushProvider,
                                onScan = handleScan,
                                onConnect = { FetchBleManager.connectSaved(it) },
                                onDisconnectAll = onDisconnectAll,
                                onSaveKey = {
                                    AppSettingsStore.saveAmapKey(context, keyInput)
                                    AmapKeyManager.apply(context, keyInput)
                                },
                                onClearKey = {
                                    clearedKey = keyInput.takeIf { it.isNotBlank() }
                                    keyInput = ""
                                    AppSettingsStore.clearAmapKey(context)
                                },
                                onRestoreKey = {
                                    clearedKey?.let { restored ->
                                        keyInput = restored
                                        AppSettingsStore.saveAmapKey(context, restored)
                                        AmapKeyManager.apply(context, restored)
                                        clearedKey = null
                                    }
                                }
                            )
                        }
                    }
                }
            }
            }

            if (compact || expanded) {
                Box(
                    (if (compact) {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
                    } else {
                        Modifier
                            .align(Alignment.BottomStart)
                            .width(380.dp)
                            .padding(start = 16.dp, end = 0.dp, bottom = 64.dp)
                    }).onGloballyPositioned { coordinates ->
                        val parent = coordinates.parentLayoutCoordinates
                        if (parent != null) {
                            val clearance = (parent.size.height - coordinates.positionInParent().y)
                                .roundToInt()
                                .toFloat()
                                .coerceAtLeast(0f)
                            if (clearance != bottomTabClearancePx) {
                                bottomTabClearancePx = clearance
                            }
                        }
                    }
                ) {
                    FixedCardTabs(tab, mapBackdrop, dark) { next ->
                        tab = next
                        selectedAddress = null
                        setSheetImmediately(
                            defaultSheetFraction,
                            if (defaultSheetFraction == 1f) 0f else sheetOffsetRangePx
                        )
                    }
                }
            }
        }
    }

    // 蓝牙未开启提醒：主窗口内的 backdrop 玻璃弹窗（与地图同窗口，能正常采样折射）。
    // 不用 Compose Dialog：Dialog 是独立窗口，无法采样主窗口的图层，玻璃会退化成纯色。
    if (showBtDialog) {
        val dialogBlurPx = with(LocalDensity.current) { 8.dp.toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = null, indication = null) { showBtDialog = false },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .systemBarsPadding()
                    .padding(horizontal = 40.dp)
                    .fillMaxWidth()
                    .clip(RoundedRectangle(28.dp, RoundedCornerStyle.Continuous))
                    .clickable(interactionSource = null, indication = null) {}
            ) {
                Box(
                    Modifier
                        .drawBackdrop(
                            backdrop = mapBackdrop,
                            shape = { RoundedRectangle(28.dp, RoundedCornerStyle.Continuous) },
                            effects = {
                                vibrancy()
                                blur(dialogBlurPx)
                            },
                            highlight = { Highlight.Default },
                            onDrawSurface = {
                                drawRect(
                                    if (dark) Color(0xFF121212).copy(0.6f)
                                    else Color(0xFFFAFAFA).copy(0.72f)
                                )
                            }
                        )
                        .padding(24.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BasicText(
                            "蓝牙未开启",
                            style = LocalCouiTextStyle.current.copy(
                                color = colors.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            )
                        )
                        BasicText(
                            "请先在系统设置中打开蓝牙，然后返回应用重新扫描附近设备。",
                            style = LocalCouiTextStyle.current.copy(
                                color = colors.title.copy(alpha = 0.82f),
                                fontSize = 15.sp
                            )
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                Modifier
                                    .clip(ContinuousCapsule)
                                    .background(
                                        if (dark) Color.White.copy(0.12f) else Color.Black.copy(0.06f)
                                    )
                                    .clickable(interactionSource = null, indication = null) {
                                        showBtDialog = false
                                    }
                                    .height(48.dp)
                                    .weight(1f)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    "取消",
                                    style = LocalCouiTextStyle.current.copy(
                                        color = colors.title,
                                        fontSize = 16.sp
                                    )
                                )
                            }
                            Box(
                                Modifier
                                    .clip(ContinuousCapsule)
                                    .background(Color(0xFF0066CC))
                                    .clickable(interactionSource = null, indication = null) {
                                        showBtDialog = false
                                    }
                                    .height(48.dp)
                                    .weight(1f)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    "知道了",
                                    style = LocalCouiTextStyle.current.copy(
                                        color = Color.White,
                                        fontSize = 16.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
    }
}

/**
 * 拖拽跟手：面板高度固定不再逐帧 measure 整棵玻璃树（这是抽搐/卡顿的根因）。
 * 用 GPU 图层平移 offset，并在绘制阶段裁掉顶部 offset 区域，使可见顶边下移、底边固定。
 * 位移读取放在 graphicsLayer lambda 内，只触发重绘层，不触发组合与测量。
 */
private fun Modifier.sheetDragHeight(
    offsetState: State<Float>,
    maxHeight: Dp
): Modifier = composed {
    val density = LocalDensity.current
    val rangePx = with(density) { maxHeight.toPx() }
    // 面板高度按"收缩后的可见高度"测量：底边由外层 align+padding(bottom) 固定，
    // 顶边随 offset 下移，内容真实缩短且始终可见。
    // 用 0.68 屏高作为上限（maxHeight 已是该上限），offset 只缩减高度、不做整体平移，
    // 避免把内容推出可见区（compact 手机收起态曾因此整块不可见）。
    this.layout { measurable, constraints ->
        val offset = offsetState.value.coerceIn(0f, rangePx)
        val visibleHeight = (rangePx - offset).roundToInt().coerceAtLeast(1)
        val placeable = measurable.measure(
            constraints.copy(minHeight = visibleHeight, maxHeight = visibleHeight)
        )
        layout(placeable.width, visibleHeight) { placeable.place(0, 0) }
    }
}

@Composable
private fun SheetShell(
    backdrop: Backdrop,
    dark: Boolean,
    lowPower: Boolean,
    fraction: Float,
    dragRangePx: Float,
    currentOffset: () -> Float,
    onDragStart: () -> Unit,
    onDragOffset: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    handleEnabled: Boolean = true,
    blurIntensity: Float = 1f,
    dragOffsetState: State<Float>? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = adaptiveThemeColors()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            content()
        }
        // 模糊层常驻，仅调整强度。拖拽时不再增删 backdrop 节点，消除可见闪跳。
        LiquidProgressiveBlurEdges(
            backdrop = backdrop,
            lowPower = lowPower,
            intensity = blurIntensity
        )
        // 手柄的 pointerInput 固定在面板原始顶部坐标，不随面板平移；
        // 视觉横条单独用 graphicsLayer 下移，保证触点 delta 不被面板位移反馈抵消。
        Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp)) {
            Box(Modifier.graphicsLayer {
                if (dragOffsetState != null) translationY = dragOffsetState.value
            }) {
                DragHandle(
                    colors = colors,
                    backdrop = backdrop,
                    fraction = fraction,
                    dragRangePx = dragRangePx,
                    currentOffset = currentOffset,
                    onDragStart = onDragStart,
                    onDragOffset = onDragOffset,
                    onDragEnd = onDragEnd,
                    enabled = handleEnabled
                )
            }
        }
    }
}

@Composable
private fun SheetHeader(
    title: String,
    subtitle: String,
    titleColor: Color = Color.Unspecified,
    subtitleColor: Color = Color.Unspecified,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val resolvedTitleColor = if (titleColor.isSpecified) {
        titleColor
    } else {
        LocalAdaptiveInk.current ?: (if (isSystemInDarkTheme()) Color.White else Color(0xFF11151B))
    }
    val resolvedSubtitleColor = if (subtitleColor.isSpecified) {
        subtitleColor
    } else {
        resolvedTitleColor.copy(alpha = 0.82f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 0.dp, end = 0.dp, top = 0.dp)
            // 标题行的扫描/刷新按钮必须能点击：手柄命中区 zIndex=2 覆盖面板顶部，
            // 这里提到 3 让按钮优先接收触点，避免点扫描被折叠/展开吞掉。
            .zIndex(3f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            BasicText(
                text = title,
                style = LocalCouiTextStyle.current.copy(
                    color = resolvedTitleColor,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            BasicText(
                text = subtitle,
                style = LocalCouiTextStyle.current.copy(
                    color = resolvedSubtitleColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
private fun BoxScope.FixedCardTabs(
    current: AppTab,
    backdrop: Backdrop,
    dark: Boolean,
    onSelect: (AppTab) -> Unit
) {
    val tabs = listOf(AppTab.ITEMS, AppTab.MAP, AppTab.SETTINGS)
    CatalogLiquidBottomTabs(
        selectedTabIndex = { tabs.indexOf(current).coerceAtLeast(0) },
        onTabSelected = { onSelect(tabs[it]) },
        backdrop = backdrop,
        tabsCount = tabs.size,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        tabs.forEach { item ->
            LiquidBottomTab(onClick = { onSelect(item) }) {
                MochiIonicon(
                    name = when (item) {
                        AppTab.ITEMS -> if (item == current) "key" else "key-outline"
                        AppTab.MAP -> if (item == current) "map" else "map-outline"
                        AppTab.SETTINGS -> if (item == current) "settings" else "settings-outline"
                    },
                    modifier = Modifier.size(22.dp),
                    tint = if (item == current) Color(0xFF0066CC) else if (dark) Color.White else Color(0xFF11151B)
                )
                HeavyLabel(
                    text = when (item) {
                        AppTab.ITEMS -> "物品"
                        AppTab.MAP -> "地图"
                        AppTab.SETTINGS -> "设置"
                    },
                    color = if (item == current) Color(0xFF0066CC) else if (dark) Color.White else Color(0xFF11151B)
                )
            }
        }
    }
}

@Composable
private fun GlassPanel(
    backdrop: Backdrop,
    lowPower: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    showLens: Boolean = true,
    collapsed: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    LiquidGlassContainer(
        backdrop = backdrop,
        dark = dark,
        modifier = modifier,
        shape = RoundedRectangle(cornerRadius, RoundedCornerStyle.Continuous),
        lowPower = lowPower,
        showLens = showLens,
        collapsed = collapsed,
        tintAlpha = LiquidGlassSpec.SurfaceAlpha,
        content = content
    )
}

@Composable
private fun GlassActionButton(
    text: String,
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier
    ) {
        Text(
            text = text,
            kind = CouiTextKind.ItemTitle,
            color = if (dark) Color.White else Color(0xFF11151B)
        )
    }
}

private fun Modifier.noRipple(onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    clickable(
        interactionSource = source,
        indication = null,
        onClick = onClick
    )
}

@Composable
private fun DragHandle(
    colors: CouiPageColors,
    backdrop: Backdrop,
    fraction: Float = 1f,
    dragRangePx: Float = 0f,
    currentOffset: () -> Float,
    onDragStart: () -> Unit,
    onDragOffset: (Float) -> Unit = {},
    onDragEnd: (Float) -> Unit = {},
    enabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val currentFraction by rememberUpdatedState(fraction)
    val currentRange by rememberUpdatedState(dragRangePx)
    val currentOffsetProvider by rememberUpdatedState(currentOffset)
    val currentDragStart by rememberUpdatedState(onDragStart)
    val currentDragOffset by rememberUpdatedState(onDragOffset)
    val currentDragEnd by rememberUpdatedState(onDragEnd)
    var dragging by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .width(240.dp)
            .height(40.dp)
            .zIndex(2f)
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val pointerId = down.id
                            val startY = down.position.y
                            val startVisualOffset = currentOffsetProvider()
                            val range = currentRange.coerceAtLeast(0f)
                            var startOffset = 0f
                            var currentOffset = 0f
                            var hasDragged = false
                            pressed = true
                            currentDragStart()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                // 面板随 offset 下移，graphicsLayer 会把这段位移算进指针局部坐标，
                                // 导致 delta 被抵消形成振荡。这里把视觉位移补偿回去。
                                val visualShift = currentOffsetProvider() - startVisualOffset
                                val delta = (change.position.y - startY) + visualShift
                                if (!hasDragged && abs(delta) > 6f) {
                                    startOffset = currentOffsetProvider().coerceIn(0f, range)
                                    currentOffset = startOffset
                                    hasDragged = true
                                    dragging = true
                                }
                                if (hasDragged) {
                                    currentOffset = (startOffset + delta).coerceIn(0f, range)
                                    currentDragOffset(currentOffset)
                                }
                                change.consume()
                            }
                            pressed = false
                            dragging = false
                            if (hasDragged) {
                                val targetFraction = if (currentOffset > range / 2f) 0.35f else 1f
                                val targetOffset = if (targetFraction == 1f) 0f else range
                                currentDragEnd(targetOffset)
                            } else {
                                val targetFraction = if (currentFraction < 0.65f) 1f else 0.35f
                                val targetOffset = if (targetFraction == 1f) 0f else range
                                currentDragEnd(targetOffset)
                            }
                        }
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .width(48.dp)
                .height(5.dp)
                .clip(RoundedRectangle(3.dp, RoundedCornerStyle.Continuous))
                .liquidGlassSurface(
                    backdrop = backdrop,
                    dark = isSystemInDarkTheme(),
                    shape = RoundedRectangle(3.dp, RoundedCornerStyle.Continuous),
                    tintColor = if (pressed || dragging) colors.accent else colors.summary.copy(alpha = 0.34f),
                    showLens = false,
                    cornerHighlight = false
                )
        )
    }
}

@Composable
private fun AppRail(
    modifier: Modifier = Modifier,
    current: AppTab,
    scanning: Boolean,
    backdrop: Backdrop,
    lowPower: Boolean,
    dark: Boolean,
    onSelect: (AppTab) -> Unit
) {
    val colors = adaptiveThemeColors()
    val items = listOf(
        Triple(AppTab.ITEMS, "物品", "key"),
        Triple(AppTab.MAP, "地图", "map"),
        Triple(AppTab.SETTINGS, if (scanning) "设置 ·" else "设置", "settings")
    )
    Box(
        modifier
            .padding(start = 10.dp, top = 88.dp)
            .navigationBarsPadding()
            .padding(bottom = 32.dp)
            .width(68.dp)
            .fillMaxHeight()
    ) {
        GlassPanel(
            backdrop = backdrop,
            lowPower = lowPower,
            dark = dark,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 28.dp
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { (tab, label, iconName) ->
                    val selected = tab == current
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                        .clip(RoundedRectangle(22.dp, RoundedCornerStyle.Continuous))
                        .noRipple { onSelect(tab) }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MochiIonicon(
                            name = if (selected) iconName else "$iconName-outline",
                            modifier = Modifier.size(24.dp),
                            tint = if (selected) colors.accent else colors.title.copy(alpha = 0.82f)
                        )
                        HeavyLabel(
                            text = label,
                            color = if (selected) colors.accent else colors.title.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeavyLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = LocalCouiTextStyle.current.copy(
            color = color,
            fontWeight = FontWeight.Black
        )
    )
}

@Composable
private fun PrimaryButton(
    text: String,
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassActionButton(
        text = text,
        backdrop = backdrop,
        dark = isSystemInDarkTheme(),
        modifier = modifier,
        onClick = onClick
    )
}

@Composable
private fun CardIconButton(
    icon: String,
    colors: CouiPageColors,
    backdrop: Backdrop,
    dark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier,
        height = 36.dp,
        horizontalPadding = 10.dp,
        surfaceColor = if (dark) Color.Black.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.66f)
    ) {
        MochiIonicon(name = icon, modifier = Modifier.size(18.dp), tint = colors.title)
    }
}

@Composable
private fun FilterRow(
    current: String,
    onFilter: (String) -> Unit,
    colors: CouiPageColors,
    backdrop: Backdrop,
    dark: Boolean
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("全部", "需要关注", "已连接", "离线").forEach { item ->
            val selected = item == current
            LiquidButton(
                onClick = { onFilter(item) },
                backdrop = backdrop,
                height = 32.dp,
                horizontalPadding = 10.dp,
                surfaceColor = when {
                    selected -> Color(0xFF0066CC).copy(alpha = 0.78f)
                    dark -> Color.Black.copy(alpha = 0.58f)
                    else -> Color.White.copy(alpha = 0.72f)
                }
            ) {
                Text(
                    text = item,
                    kind = CouiTextKind.ItemTitle,
                    // 芯片有独立白/黑底（surfaceColor），文字须按自身底色取值，
                    // 不能跟随面板的自适应 title（卫星图下会被改成白字导致白底白字）。
                    color = if (selected) Color.White else (if (dark) Color.White else Color(0xFF11151B))
                )
            }
        }
    }
}

@Composable
private fun ItemsPanel(
    devices: List<FetchDevice>,
    scanning: Boolean,
    colors: CouiPageColors,
    backdrop: Backdrop,
    lowPower: Boolean,
    sheetFraction: Float,
    onScan: () -> Unit,
    onSelect: (String) -> Unit,
    onConnect: (String) -> Unit,
    onRing: (String) -> Unit,
    onLocate: (String) -> Unit,
    currentFilter: String,
    onFilter: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDelete: (String) -> Unit
) {
    val ordered = devices.sortedWith(
        compareByDescending<FetchDevice> { it.connected }.thenByDescending { it.lastSeen }
    )
    val detailProgress by animateFloatAsState(
        targetValue = ((sheetFraction - 0.40f) / 0.25f).coerceIn(0f, 1f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "cardDetailProgress"
    )
    val dark = isSystemInDarkTheme()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SheetHeader(
            title = "设备",
            subtitle = if (scanning) "正在扫描附近设备…" else "${ordered.size} 台设备"
        ) {
            CardIconButton(icon = "radio", colors = colors, backdrop = backdrop, dark = dark, onClick = onScan)
            CardIconButton(icon = "refresh", colors = colors, backdrop = backdrop, dark = dark, onClick = onRefreshAll)
        }
        FilterRow(currentFilter, onFilter, colors, backdrop, dark)

        if (ordered.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ItemGlyph("radio", colors, backdrop, dark, 58)
                Text(text = "还没有添加 Fetch", kind = CouiTextKind.ItemTitle, color = colors.title)
                Text(
                    text = "打开设备后点击扫描；首次连接会记录当前位置与电量",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.title.copy(alpha = 0.82f)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groupDevices(ordered).forEach { group ->
                    Text(
                        text = "${group.title} · ${group.devices.size}",
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                        modifier = Modifier.padding(top = 0.dp)
                    )
                    group.devices.forEach { device ->
                        key(device.address) {
                            SwipeToDeleteItem(
                                modifier = Modifier.fillMaxWidth(),
                                backdrop = backdrop,
                                lowPower = lowPower,
                                onDelete = { onDelete(device.address) }
                            ) {
                                DeviceMapCard(
                                    device = device,
                                    colors = colors,
                                    backdrop = backdrop,
                                    modifier = Modifier.fillMaxWidth(),
                                    detailProgress = detailProgress,
                                    onSelect = { onSelect(device.address) },
                                    onConnect = { onConnect(device.address) },
                                    onRing = { onRing(device.address) },
                                    onLocate = { onLocate(device.address) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassItem(
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    summary: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedRectangle(20.dp, RoundedCornerStyle.Continuous))
            .liquidGlassSurface(
                backdrop = backdrop,
                dark = dark,
                shape = RoundedRectangle(20.dp, RoundedCornerStyle.Continuous),
                tintAlpha = 0.20f,
                cornerHighlight = false
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content
        )
        if (summary != null) {
            summary()
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun GlassGroup(
    title: String,
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = adaptiveThemeColors()
    Column(modifier.fillMaxWidth()) {
        // 与一级页面分组一致：标题在玻璃框外，卡片内容在框内。
        Text(text = title, kind = CouiTextKind.ItemTitle, color = colors.title)
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedRectangle(32.dp, RoundedCornerStyle.Continuous))
                .liquidGlassSurface(
                    backdrop = backdrop,
                    dark = dark,
                    shape = RoundedRectangle(32.dp, RoundedCornerStyle.Continuous),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

private data class DeviceGroup(val title: String, val devices: List<FetchDevice>)

private fun needsAttention(device: FetchDevice): Boolean = (device.battery ?: 100) <= 20

private fun groupDevices(devices: List<FetchDevice>): List<DeviceGroup> {
    val attention = devices.filter { needsAttention(it) }
    val online = devices.filter { !needsAttention(it) && it.connected }
    val offline = devices.filter { !needsAttention(it) && !it.connected }
    return listOf(
        DeviceGroup("需要关注", attention),
        DeviceGroup("已连接", online),
        DeviceGroup("离线", offline)
    ).filter { it.devices.isNotEmpty() }
}

@Composable
private fun DeviceMapCard(
    device: FetchDevice,
    colors: CouiPageColors,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    detailProgress: Float = 1f,
    onSelect: () -> Unit,
    onConnect: () -> Unit,
    onRing: () -> Unit,
    onLocate: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val expanded = detailProgress > 0.5f
    val radius = androidx.compose.ui.unit.lerp(20.dp, 28.dp, detailProgress)
    val glyphSize = androidx.compose.ui.unit.lerp(36.dp, 48.dp, detailProgress).value.roundToInt()

    // 主体信息行始终存在，尺寸/圆角随进度连续变化，不再二值突变。
    Column(
        modifier = modifier
            .clip(RoundedRectangle(radius, RoundedCornerStyle.Continuous))
            .liquidGlassSurface(
                backdrop = backdrop,
                dark = dark,
                shape = RoundedRectangle(radius, RoundedCornerStyle.Continuous),
            )
            .noRipple(onClick = onSelect)
            .padding(androidx.compose.ui.unit.lerp(10.dp, 12.dp, detailProgress)),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemGlyph(device.category, colors, backdrop, dark, glyphSize)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(text = device.name, kind = CouiTextKind.ItemTitle, color = colors.title, maxLines = 1)
                Text(
                    text = if (device.connected) "已连接 · ${formatTime(device.lastSeen)}" else "未连接 · ${formatTime(device.lastSeen)}",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.title.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = when {
                    device.battery != null -> "${device.battery}%"
                    device.connected -> "读取中"
                    else -> "--"
                },
                kind = CouiTextKind.ItemSummary,
                color = if ((device.battery ?: 100) <= 20) Color(0xFFD85A46) else colors.accent,
                maxLines = 1
            )
            // 收起态的展开箭头，随进度淡出
            Text(
                text = "›",
                kind = CouiTextKind.ItemTitle,
                color = colors.title.copy(alpha = 0.82f * (1f - detailProgress)),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .graphicsLayer { alpha = 1f - detailProgress }
            )
        }
        // 详情区：高度与透明度随进度连续展开/收起，形态平滑过渡。
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = tween(220)) + expandVertically(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(180)) + shrinkVertically(animationSpec = tween(180))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = device.lastLocation?.address ?: "暂无位置记录，连接后可记录设备位置",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.title.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CardAction("定位", backdrop, Modifier.weight(1f), onLocate)
                    CardAction("响铃", backdrop, Modifier.weight(1f), onRing)
                    CardAction("连接", backdrop, Modifier.weight(1f), onConnect)
                }
            }
        }
    }
}

/** 地图页专用卡片：只呈现位置信息，避免与物品页的连接管理卡片重复。 */
@Composable
private fun DeviceLocationCard(
    device: FetchDevice,
    colors: CouiPageColors,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onLocate: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val location = device.lastLocation
    Column(
        modifier = modifier
            .clip(RoundedRectangle(20.dp, RoundedCornerStyle.Continuous))
            .liquidGlassSurface(
                backdrop = backdrop,
                dark = dark,
                shape = RoundedRectangle(20.dp, RoundedCornerStyle.Continuous)
            )
            .noRipple(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemGlyph(device.category, colors, backdrop, dark, 36)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(text = device.name, kind = CouiTextKind.ItemTitle, color = colors.title, maxLines = 1)
                Text(
                    text = if (location != null) "位置记录于 ${formatTime(location.timestamp)}" else "暂无位置记录",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.title.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = location?.address ?: "连接设备后自动记录最后已知位置",
            kind = CouiTextKind.ItemSummary,
            color = colors.title.copy(alpha = 0.82f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (location != null) {
                "%.5f, %.5f".format(LocalLocale.current.platformLocale, location.latitude, location.longitude)
            } else {
                "--"
            },
            kind = CouiTextKind.ItemSummary,
            color = colors.title.copy(alpha = 0.62f),
            maxLines = 1
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardAction("定位", backdrop, Modifier.weight(1f), onLocate)
        }
    }
}

@Composable
private fun CardAction(
    label: String,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier,
        height = 32.dp,
        horizontalPadding = 8.dp,
        surfaceColor = if (dark) Color.Black.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.74f)
    ) {
        Text(
            text = label,
            kind = CouiTextKind.ItemTitle,
            color = if (dark) Color.White else Color(0xFF11151B)
        )
    }
}

@Composable
private fun ItemGlyph(
    category: String,
    colors: CouiPageColors,
    backdrop: Backdrop,
    dark: Boolean,
    size: Int
) {
    val iconName = iconNameForCategory(category)
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .liquidGlassSurface(
                backdrop = backdrop,
                dark = dark,
                shape = CircleShape,
                tintColor = colors.accent.copy(alpha = 0.16f),
                cornerHighlight = false
            ),
        contentAlignment = Alignment.Center
    ) {
        MochiIonicon(
            name = iconName,
            modifier = Modifier.size((size * 0.52f).dp),
            tint = colors.accent
        )
    }
}

@Composable
private fun DeviceDetail(
    modifier: Modifier = Modifier,
    device: FetchDevice,
    backdrop: Backdrop,
    log: List<String>,
    colors: CouiPageColors,
    onBack: () -> Unit,
    onRing: () -> Unit,
    onRefresh: () -> Unit,
    onRefreshBattery: () -> Unit,
    onPreset: (ItemPreset) -> Unit,
    onCustomPreset: (String, String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRename: (String) -> Unit,
    onFindPhone: (Boolean) -> Unit,
    onAwayAlert: (Boolean) -> Unit,
    onThreshold: (Int) -> Unit,
    onRemove: () -> Unit
) {
    var renameInput by remember(device.address, device.name) { mutableStateOf(device.name) }
    var saved by remember(device.address) { mutableStateOf(false) }
    var customEditorOpen by remember(device.address) { mutableStateOf(false) }
    var customName by remember(device.address) {
        mutableStateOf(if (device.category.startsWith("custom:")) device.name else "")
    }
    var customIcon by remember(device.address) {
        mutableStateOf(if (device.category.startsWith("custom:")) iconNameForCategory(device.category) else "star")
    }
    val dark = isSystemInDarkTheme()

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlassGroup(title = "设备", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ItemGlyph(device.category, colors, backdrop, dark, 64)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(text = device.name, kind = CouiTextKind.ItemTitle, color = colors.title)
                        Text(
                            text = buildString {
                                append(if (device.connected) "已连接" else "未连接")
                                device.battery?.let { append(" · 电量 $it%") }
                                device.rssi?.let { append(" · $it dBm") }
                            },
                            kind = CouiTextKind.ItemSummary,
                            color = colors.title.copy(alpha = 0.82f)
                        )
                        Text(
                            text = if (device.connected) "电量自动刷新中" else "连接后自动刷新电量",
                            kind = CouiTextKind.ItemSummary,
                            color = colors.accent
                        )
                    }
                    CardAction(
                        label = "刷新电量",
                        backdrop = backdrop,
                        onClick = onRefreshBattery
                    )
                }
            }
        }

        GlassGroup(title = "常用物品", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "选择后会同时更新名称和首页图标",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title.copy(alpha = 0.82f)
                    )
                    val customSelected = device.category.startsWith("custom:")
                    val presetTiles = itemPresets + ItemPreset("custom", "自定义", "create")
                    presetTiles.chunked(3).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { preset ->
                                val isCustomTile = preset.id == "custom"
                                PresetTile(
                                    preset = preset,
                                    selected = if (isCustomTile) customSelected else preset.id == device.category,
                                    colors = colors,
                                    backdrop = backdrop,
                                    dark = dark,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (isCustomTile) {
                                            val opening = !customEditorOpen
                                            if (opening) {
                                                customName = if (customSelected) device.name else device.name
                                                customIcon = if (customSelected) iconNameForCategory(device.category) else "star"
                                                // 点自定义立即把分类切过去，选中态随之转移，不再停留在上一个预设。
                                                onCustomPreset(customName, customIcon)
                                            }
                                            customEditorOpen = opening
                                        } else {
                                            onPreset(preset)
                                        }
                                    }
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    if (customEditorOpen) {
                        Text(
                            text = "自定义名称与图标",
                            kind = CouiTextKind.ItemSummary,
                            color = colors.title.copy(alpha = 0.82f)
                        )
                        InputField(
                            value = customName,
                            onValueChange = { customName = it },
                            backdrop = backdrop,
                            dark = dark
                        )
                        val iconChoices = listOf(
                            "star", "heart", "home", "key", "car", "bicycle",
                            "bag", "wallet", "umbrella", "camera", "gift", "rocket",
                            "paw", "person", "planet", "compass", "trophy", "sparkles"
                        )
                        iconChoices.chunked(4).forEach { row ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { icon ->
                                    val selectedIcon = icon == customIcon
                                    LiquidButton(
                                        onClick = {
                                            customIcon = icon
                                            // 选图标立即应用，选中态与首页图标同步更新。
                                            onCustomPreset(customName.ifBlank { device.name }, icon)
                                        },
                                        backdrop = backdrop,
                                        modifier = Modifier.weight(1f),
                                        height = 56.dp,
                                        horizontalPadding = 8.dp,
                                        surfaceColor = when {
                                            selectedIcon -> Color(0xFF0066CC).copy(alpha = 0.72f)
                                            dark -> Color.Black.copy(alpha = 0.56f)
                                            else -> Color.White.copy(alpha = 0.72f)
                                        }
                                    ) {
                                        MochiIonicon(
                                            name = icon,
                                            modifier = Modifier.size(24.dp),
                                            tint = if (selectedIcon) Color.White else colors.title.copy(alpha = 0.82f)
                                        )
                                    }
                                }
                            }
                        }
                        PrimaryButton(
                            text = "保存自定义",
                            backdrop = backdrop,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (customName.isNotBlank()) {
                                    onCustomPreset(customName.trim(), customIcon)
                                    customEditorOpen = false
                                }
                            }
                        )
                    }
                }
            }
        }

        GlassGroup(title = "位置", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .clip(RoundedRectangle(14.dp, RoundedCornerStyle.Continuous))
                            .liquidGlassSurface(
                                backdrop = backdrop,
                                dark = dark,
                                shape = RoundedRectangle(14.dp, RoundedCornerStyle.Continuous),
                                tintAlpha = 0.20f,
                                cornerHighlight = false
                            )
                    ) {
                        AmapMapView(
                            lastLocation = device.lastLocation,
                            modifier = Modifier.fillMaxWidth().height(224.dp)
                        )
                    }
                    Text(
                        text = device.lastLocation?.let {
                            "${it.address ?: "经纬度 ${it.latitude}, ${it.longitude}"} · ${formatTime(it.timestamp)}"
                        } ?: "连接后自动记录当前位置",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title.copy(alpha = 0.82f),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }

        GlassGroup(title = "操作", backdrop = backdrop, dark = dark) {
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onRing) {
                Text(text = "播放声音", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onConnect) {
                Text(text = "连接 / 重试", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onRefresh) {
                Text(text = "刷新位置", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onDisconnect) {
                Text(text = "断开连接", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
        }

        GlassGroup(title = "名称", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth()) {
                    BasicTextField(
                        value = renameInput,
                        onValueChange = { renameInput = it; saved = false },
                        singleLine = true,
                        textStyle = LocalCouiTextStyle.current,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PrimaryButton(
                            text = "保存名称",
                            backdrop = backdrop,
                            onClick = { onRename(renameInput); saved = true }
                        )
                        if (saved) {
                            Text(text = "已保存", kind = CouiTextKind.ItemSummary, color = colors.title.copy(alpha = 0.82f))
                        }
                    }
                }
            }
        }

        GlassGroup(title = "设置", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark, trailing = {
                LiquidToggle(
                    selected = { device.findPhoneEnabled },
                    onSelect = onFindPhone,
                    backdrop = backdrop
                )
            }) { Text(text = "按下设备时让手机响铃", kind = CouiTextKind.ItemTitle, color = colors.title) }
            GlassItem(backdrop = backdrop, dark = dark, trailing = {
                LiquidToggle(
                    selected = { device.awayAlertEnabled },
                    onSelect = onAwayAlert,
                    backdrop = backdrop
                )
            }) { Text(text = "离开与回到范围提醒", kind = CouiTextKind.ItemTitle, color = colors.title) }
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "远离阈值 ${device.awayThreshold} dBm", kind = CouiTextKind.ItemTitle, color = colors.title)
                    LiquidSlider(
                        value = { device.awayThreshold.toFloat() },
                        onValueChange = { onThreshold(it.toInt()) },
                        valueRange = -95f..-50f,
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth().height(36.dp)
                    )
                }
            }
        }

        GlassGroup(title = "管理", backdrop = backdrop, dark = dark) {
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onRemove) {
                Text(text = "移除此设备", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onBack) {
                Text(text = "返回物品列表", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
            log.takeLast(4).forEach { line ->
                GlassItem(backdrop = backdrop, dark = dark) { Text(text = line, kind = CouiTextKind.ItemSummary, color = colors.title.copy(alpha = 0.82f)) }
            }
        }
    }
}

@Composable
private fun PresetTile(
    preset: ItemPreset,
    selected: Boolean,
    colors: CouiPageColors,
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier,
        height = 68.dp,
        horizontalPadding = 8.dp,
        surfaceColor = when {
            selected -> Color(0xFF0066CC).copy(alpha = 0.72f)
            dark -> Color.Black.copy(alpha = 0.56f)
            else -> Color.White.copy(alpha = 0.72f)
        }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MochiIonicon(
                name = preset.iconName,
                modifier = Modifier.size(24.dp),
                tint = if (selected) Color.White else colors.title.copy(alpha = 0.82f)
            )
            Text(
                text = preset.label,
                kind = CouiTextKind.ItemTitle,
                color = if (selected) Color.White else colors.title
            )
        }
    }
}

@Composable
private fun MapPanel(
    devices: List<FetchDevice>,
    colors: CouiPageColors,
    backdrop: Backdrop,
    lowPower: Boolean,
    onSelect: (String) -> Unit,
    onLocate: (String) -> Unit,
    currentFilter: String,
    onFilter: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    val ordered = devices.sortedWith(
        compareByDescending<FetchDevice> { it.connected }.thenByDescending { it.lastSeen }
    )
    val dark = isSystemInDarkTheme()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SheetHeader(
            title = "地图",
            subtitle = if (ordered.isEmpty()) "添加 Fetch 后会在这里显示位置标记" else "${ordered.count { it.lastLocation != null }} 个物品有位置记录"
        )
        FilterRow(currentFilter, onFilter, colors, backdrop, dark)
        if (ordered.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groupDevices(ordered).forEach { group ->
                    Text(
                        text = "${group.title} · ${group.devices.size}",
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title
                    )
                    group.devices.forEach { device ->
                        key(device.address) {
                            SwipeToDeleteItem(
                                modifier = Modifier.fillMaxWidth(),
                                backdrop = backdrop,
                                lowPower = lowPower,
                                onDelete = { onDelete(device.address) }
                            ) {
                                DeviceLocationCard(
                                    device = device,
                                    colors = colors,
                                    backdrop = backdrop,
                                    modifier = Modifier.fillMaxWidth(),
                                    onSelect = { onSelect(device.address) },
                                    onLocate = { onLocate(device.address) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InputField(
    value: String,
    onValueChange: (String) -> Unit,
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    LiquidGlassContainer(
        backdrop = backdrop,
        dark = dark,
        modifier = modifier.fillMaxWidth(),
        shape = Capsule(),
        tintAlpha = 0.40f,
        cornerHighlight = true
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = LocalCouiTextStyle.current,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun SettingsTab(
    keyInput: String,
    clearedKey: String?,
    onKeyInput: (String) -> Unit,
    lowPower: Boolean,
    colors: CouiPageColors,
    backdrop: Backdrop,
    context: android.content.Context,
    scanning: Boolean,
    log: List<String>,
    pushToken: String?,
    pushProvider: String,
    onScan: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnectAll: () -> Unit,
    onSaveKey: () -> Unit,
    onClearKey: () -> Unit,
    onRestoreKey: () -> Unit
) {
    var manualAddress by rememberSaveable { mutableStateOf("") }
    var keySaved by remember { mutableStateOf(false) }
    val dark = isSystemInDarkTheme()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SheetHeader(title = "设置", subtitle = "连接、推送与开源声明") {
            CardIconButton(
                icon = if (scanning) "close" else "radio",
                colors = colors,
                backdrop = backdrop,
                dark = dark,
                onClick = onScan
            )
        }
        GlassGroup(title = "高德地图 Key", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = "已预置开发 Key，可直接编辑并保存。Key 绑定包名 com.example.fetchrevive 与签名 SHA-1。",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title.copy(alpha = 0.82f)
                    )
                    InputField(
                        value = keyInput,
                        onValueChange = { onKeyInput(it); keySaved = false },
                        backdrop = backdrop,
                        dark = dark
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PrimaryButton(text = "保存 Key", backdrop = backdrop, onClick = { onSaveKey(); keySaved = true })
                        if (clearedKey != null) {
                            Text(text = "撤回", kind = CouiTextKind.ItemSummary, color = Color(0xFF0066CC),
                                modifier = Modifier.noRipple { onRestoreKey(); keySaved = false })
                        } else {
                            Text(text = "清除", kind = CouiTextKind.ItemSummary, color = colors.title.copy(alpha = 0.82f),
                                modifier = Modifier.noRipple { onClearKey(); keySaved = false })
                        }
                        if (keySaved) {
                            Text(text = "已保存", kind = CouiTextKind.ItemSummary, color = colors.title.copy(alpha = 0.82f))
                        }
                    }
                }
            }
        }

        GlassGroup(title = "设备连接", backdrop = backdrop, dark = dark) {
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onScan) {
                Text(
                    text = if (scanning) "停止扫描" else "扫描并添加 Fetch",
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    modifier = Modifier.weight(1f)
                )
            }
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth()) {
                    InputField(
                        value = manualAddress,
                        onValueChange = { manualAddress = it },
                        backdrop = backdrop,
                        dark = dark
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        text = "按 MAC 地址连接",
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onConnect(manualAddress) }
                    )
                }
            }
            LiquidActionRow(backdrop = backdrop, dark = dark, onClick = onDisconnectAll) {
                Text(text = "断开全部连接", kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
            }
        }

        GlassGroup(title = "功耗与性能", backdrop = backdrop, dark = dark) {
            GlassItem(backdrop = backdrop, dark = dark) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = if (lowPower) "当前处于省电、温控或低内存模式" else "当前处于前台均衡模式",
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title
                    )
                    Text(
                        text = if (lowPower) {
                            "已降低 BLE 遥测频率并关闭实时玻璃模糊；回到前台或解除省电后自动恢复。"
                        } else {
                            "BLE 遥测、定位与玻璃渲染按屏幕、省电模式和热状态自适应调整。"
                        },
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title.copy(alpha = 0.82f)
                    )
                    Text(
                        text = "平台：${android.os.Build.MANUFACTURER} ${android.os.Build.SOC_MODEL}",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title.copy(alpha = 0.82f)
                    )
                }
            }
        }

        GlassGroup(title = "推送通道", backdrop = backdrop, dark = dark) {
            GlassItem(
                backdrop = backdrop,
                dark = dark,
                summary = {
                    Text(
                        text = if (pushToken.isNullOrBlank()) "未注册 · 回到范围将使用本地通知回退" else pushToken.take(12) + "…",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title.copy(alpha = 0.82f)
                    )
                }
            ) { Text(text = "通道：$pushProvider", kind = CouiTextKind.ItemTitle, color = colors.title) }
        }

        GlassGroup(title = "开源声明", backdrop = backdrop, dark = dark) {
            val licenses = listOf(
                "COUI-Kit" to "https://github.com/itoseo/COUI-Kit",
                "Mochi Compose / Ionicons" to "https://github.com/feice11/mochi-compose",
                "AndroidLiquidGlass" to "https://github.com/Kyant0/AndroidLiquidGlass",
                "Quicksand 字体 (OFL)" to "https://fonts.google.com/specimen/Quicksand",
                "Jetpack Compose" to "https://developer.android.com/jetpack/compose",
                "高德地图 SDK" to "https://lbs.amap.com/",
                "友盟 U-Push" to "https://www.umeng.com/"
            )
            licenses.forEach { (name, url) ->
                LiquidActionRow(
                    backdrop = backdrop,
                    dark = dark,
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                ) {
                    Text(text = name, kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
                }
            }
            GlassItem(backdrop = backdrop, dark = dark) {
                Text(
                    text = "Mochi Compose、AndroidLiquidGlass 使用 Apache-2.0；Ionicons 使用 MIT；Quicksand 使用 SIL OFL；COUI-Kit 以其仓库声明为准。",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.title.copy(alpha = 0.82f)
                )
            }
        }

        GlassGroup(title = "运行日志", backdrop = backdrop, dark = dark) {
            log.takeLast(8).forEach { line ->
                GlassItem(backdrop = backdrop, dark = dark) { Text(text = line, kind = CouiTextKind.ItemSummary, color = colors.title.copy(alpha = 0.82f)) }
            }
        }
    }
}

private fun formatTime(time: Long): String {
    if (time <= 0L) return "从未"
    val diff = System.currentTimeMillis() - time
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000} 分钟前"
        diff < 86_400_000 -> "${diff / 3_600_000} 小时前"
        else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(time))
    }
}


// 卫星图下依据背后亮度自适应生成的文字色；null 表示用主题默认色。
private val LocalAdaptiveInk = compositionLocalOf<androidx.compose.ui.graphics.Color?> { null }

// 子页面统一入口：读取自适应色并覆盖 CouiPageColors 的文字相关字段。
@Composable
private fun adaptiveThemeColors(): CouiPageColors {
    val base = CouiPageDefaults.themeColors()
    val ink = LocalAdaptiveInk.current
    return if (ink != null) {
        base.copy(
            title = ink,
            summary = ink.copy(alpha = 0.82f),
            disabled = ink.copy(alpha = 0.45f)
        )
    } else base
}
