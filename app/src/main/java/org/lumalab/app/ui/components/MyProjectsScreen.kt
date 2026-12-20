package org.lumalab.app.ui.components
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.lumalab.app.engine.MyProjectsRepository
import org.lumalab.app.engine.PixelLabStorage
import org.lumalab.app.model.ExportFormat
import org.lumalab.app.model.ProjectSource
import org.lumalab.app.model.SavedProjectMeta
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MyProjectsSort(val label: String) {
    DATE_DESC("Date descending"),
    DATE_ASC("Date ascending"),
    NAME_DESC("Name descending"),
    NAME_ASC("Name ascending")
}

private enum class MyProjectsTab { ALL, LUMALAB, PIXELLAB, PHOTOSHOP, ILLUSTRATOR, VECTOR }

/**
 * PixelLab-grade dark "My Projects" Browser:
 * - Combines LumaLab presets (/LumaLab/presets/, /LumaLab/plp/) and PixelLab presets (/PixelLab/presets/, *.plp)
 * - Top Tabs: All (N) | LumaLab (N) | PixelLab (N)
 * - Top Action Bar: PLP / + Import, Sort (radio dialog), Multi-Select (Checkmark), Refresh
 * - Full-width Search Bar (`Search projects...`)
 * - 60fps LazyColumn rows with LRU cached square thumbnail, project name + Rename, Share (.plp/formats), Delete
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyProjectsScreen(
    projects: List<SavedProjectMeta>,
    hasStorageAccess: Boolean,
    isScanning: Boolean = false,
    onRefresh: () -> Unit,
    onRequestStorageAccess: () -> Unit,
    onLoadPreset: (String) -> Unit,
    onRenamePreset: (fileKey: String, newName: String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onDeletePresets: (Collection<String>) -> Unit = { keys -> keys.forEach(onDeletePreset) },
    onSharePreset: (fileKey: String, format: ExportFormat) -> Unit,
    onImportExternal: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var didInitialMount by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (projects.isEmpty() && !isScanning) {
            onRefresh()
        }
        didInitialMount = true
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && didInitialMount && projects.isEmpty()) {
                onRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(MyProjectsTab.ALL) }
    var sortMode by remember { mutableStateOf(MyProjectsSort.DATE_DESC) }
    var showSortDialog by remember { mutableStateOf(false) }

    var isMultiSelectMode by remember { mutableStateOf(false) }
    val selectedKeys = remember { mutableStateMapOf<String, Boolean>() }

    var pendingShare by remember { mutableStateOf<SavedProjectMeta?>(null) }
    var pendingDelete by remember { mutableStateOf<SavedProjectMeta?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var pendingRename by remember { mutableStateOf<SavedProjectMeta?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }

    val lumaCount = remember(projects) { projects.count { it.source == ProjectSource.LUMALAB } }
    val pixelCount = remember(projects) { projects.count { it.source == ProjectSource.PIXELLAB } }
    val psdCount = remember(projects) { projects.count { it.source == ProjectSource.PHOTOSHOP } }
    val aiCount = remember(projects) { projects.count { it.source == ProjectSource.ILLUSTRATOR } }
    val svgCount = remember(projects) { projects.count { it.source == ProjectSource.VECTOR } }

    val displayed = remember(projects, activeTab, query, sortMode) {
        val byTab = when (activeTab) {
            MyProjectsTab.ALL -> projects
            MyProjectsTab.LUMALAB -> projects.filter { it.source == ProjectSource.LUMALAB }
            MyProjectsTab.PIXELLAB -> projects.filter { it.source == ProjectSource.PIXELLAB }
            MyProjectsTab.PHOTOSHOP -> projects.filter { it.source == ProjectSource.PHOTOSHOP }
            MyProjectsTab.ILLUSTRATOR -> projects.filter { it.source == ProjectSource.ILLUSTRATOR }
            MyProjectsTab.VECTOR -> projects.filter { it.source == ProjectSource.VECTOR }
        }
        val byQuery = if (query.isBlank()) byTab else byTab.filter {
            it.projectName.contains(query, ignoreCase = true)
        }
        val sorted = when (sortMode) {
            MyProjectsSort.DATE_DESC -> byQuery.sortedByDescending { it.updatedAtMs }
            MyProjectsSort.DATE_ASC -> byQuery.sortedBy { it.updatedAtMs }
            MyProjectsSort.NAME_DESC -> byQuery.sortedByDescending { it.projectName.lowercase() }
            MyProjectsSort.NAME_ASC -> byQuery.sortedBy { it.projectName.lowercase() }
        }
        sorted.distinctBy { it.fileName }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }

    LumaFullScreenScaffoldOverlay(
        onBack = {
            if (isMultiSelectMode) {
                isMultiSelectMode = false
                selectedKeys.clear()
            } else {
                onDismiss()
            }
        },
        containerColor = Color(0xFF0A0A0A),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E10))) {
                // Top Action Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (isMultiSelectMode) {
                                isMultiSelectMode = false
                                selectedKeys.clear()
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = if (isMultiSelectMode) "${selectedKeys.count { it.value }} Selected" else "My Projects",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    // PLP / + Import button
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF2680EB))
                            .clickable(onClick = onImportExternal)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Add, "Import PLP", tint = Color.White, modifier = Modifier.size(14.dp))
                        Text("PLP", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }

                    // Sort button
                    IconButton(
                        onClick = { showSortDialog = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(LumaLabIcons.SortBars, "Sort", tint = Color.White, modifier = Modifier.size(19.dp))
                    }

                    // Multi-Select (Checkmark) button
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isMultiSelectMode) Color(0xFF162B4D) else Color.Transparent)
                            .border(
                                width = if (isMultiSelectMode) 1.dp else 0.dp,
                                color = if (isMultiSelectMode) Color(0xFF2680EB) else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable {
                                isMultiSelectMode = !isMultiSelectMode
                                if (!isMultiSelectMode) selectedKeys.clear()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Multi-Select",
                            tint = if (isMultiSelectMode) Color(0xFF2680EB) else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                    }
                }

                // Batch Action Bar when Multi-Select is active
                if (isMultiSelectMode) {
                    val activeSelCount = selectedKeys.count { it.value }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF162032))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (activeSelCount == displayed.size && displayed.isNotEmpty()) "Clear All" else "Select All",
                            color = Color(0xFF38BDF8),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    if (activeSelCount == displayed.size && displayed.isNotEmpty()) {
                                        selectedKeys.clear()
                                    } else {
                                        displayed.forEach { selectedKeys[it.fileName] = true }
                                    }
                                }
                                .padding(vertical = 4.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        if (activeSelCount > 0) {
                            val firstSelected = displayed.firstOrNull { selectedKeys[it.fileName] == true }
                            if (firstSelected != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1E293B))
                                        .clickable { onSharePreset(firstSelected.fileName, ExportFormat.PLP) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Share, "Share", tint = Color.White, modifier = Modifier.size(14.dp))
                                    Text("Share .plp", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF7F1D1D))
                                    .clickable { showBatchDeleteConfirm = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Delete, "Delete", tint = Color.White, modifier = Modifier.size(14.dp))
                                Text("Delete ($activeSelCount)", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Full-Width Search Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF17171A))
                        .border(1.dp, Color(0xFF28282E), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Search, "Search", tint = LumaColors.TextMuted, modifier = Modifier.size(16.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Search projects...", color = LumaColors.TextMuted, fontSize = 12.5.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                            cursorBrush = SolidColor(LumaColors.AccentBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Default.Close,
                            "Clear",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp).clickable { query = "" }
                        )
                    }
                }

                // Tabs: All (Pinned Left) | Scrollable: LumaLab | PixelLab | Photoshop | Illustrator | Vector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val allSelected = activeTab == MyProjectsTab.ALL
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (allSelected) Color(0xFF2680EB) else Color(0xFF17171A))
                            .border(
                                1.dp,
                                if (allSelected) Color(0xFF2680EB) else Color(0xFF2A2A32),
                                RoundedCornerShape(7.dp)
                            )
                            .clickable { activeTab = MyProjectsTab.ALL }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "All (${projects.size})",
                            color = if (allSelected) Color.White else LumaColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (allSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val formatTabs = listOf(
                            Triple(MyProjectsTab.LUMALAB, "LumaLab ($lumaCount)", Color(0xFF2680EB)),
                            Triple(MyProjectsTab.PIXELLAB, "PixelLab ($pixelCount)", Color(0xFF3F3F46)),
                            Triple(MyProjectsTab.PHOTOSHOP, "Photoshop ($psdCount)", Color(0xFF0066CC)),
                            Triple(MyProjectsTab.ILLUSTRATOR, "Illustrator ($aiCount)", Color(0xFFD97706)),
                            Triple(MyProjectsTab.VECTOR, "Vector ($svgCount)", Color(0xFF059669))
                        )
                        formatTabs.forEach { (tab, label, activeColor) ->
                            val selected = activeTab == tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (selected) activeColor else Color(0xFF17171A))
                                    .border(
                                        1.dp,
                                        if (selected) activeColor else Color(0xFF2A2A32),
                                        RoundedCornerShape(7.dp)
                                    )
                                    .clickable { activeTab = tab }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.White else LumaColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                FlatHDivider()
            }
        }
    ) {
        val granted = PixelLabStorage.hasAllFilesAccess(context)
        val diagLine = remember(projects.size, granted) { MyProjectsRepository.buildScanDiagnostic(context) }
        Column(modifier = Modifier.fillMaxSize()) {
            if (!granted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF162032))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Allow All Files Access to scan /LumaLab/ & /PixelLab/",
                        color = Color(0xFFE2E8F0),
                        fontSize = 10.5.sp,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF2680EB))
                            .clickable(onClick = onRequestStorageAccess)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Grant Access", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                FlatHDivider()
            }

            if (isScanning) {
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = Color(0xFF2680EB),
                    trackColor = Color(0xFF1F2937)
                )
            }

            if (displayed.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = when {
                                isScanning -> "Scanning presets in /LumaLab/ & /PixelLab/..."
                                query.isNotBlank() -> "No projects match \"$query\""
                                activeTab == MyProjectsTab.LUMALAB -> "No projects in /LumaLab/presets/"
                                activeTab == MyProjectsTab.PIXELLAB -> "No presets found in /PixelLab/"
                                activeTab == MyProjectsTab.PHOTOSHOP -> "No Photoshop (.psd / .psb) files yet"
                                activeTab == MyProjectsTab.ILLUSTRATOR -> "No Illustrator (.ai / .eps) files yet"
                                activeTab == MyProjectsTab.VECTOR -> "No Vector (.svg) files yet"
                                else -> "No presets found yet"
                            },
                            color = LumaColors.TextMuted,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "Tap + PLP to import .plp / .psd / .ai / .svg files",
                            color = LumaColors.TextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                        if (projects.isEmpty()) {
                            Text(
                                text = diagLine,
                                color = Color(0xFF94A3B8),
                                fontSize = 9.5.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(displayed, key = { it.fileName }, contentType = { "project_row" }) { meta ->
                        val thumbKey = "${meta.fileName}@${meta.updatedAtMs}"
                        val cachedThumb = remember(thumbKey) { MyProjectsRepository.getCachedThumbnailSync(meta) }
                        val thumbBmp by produceState<Bitmap?>(initialValue = cachedThumb, key1 = thumbKey) {
                            if (value == null) {
                                value = MyProjectsRepository.loadThumbnail(context, meta)
                            }
                        }
                        val thumbImgBmp = remember(thumbBmp) { thumbBmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
                        val isChecked = selectedKeys[meta.fileName] == true
                        val rowReveal = remember(meta.fileName) { Animatable(0f) }
                        LaunchedEffect(meta.fileName) {
                            rowReveal.animateTo(1f, animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val v = rowReveal.value
                                    alpha = 0.55f + 0.45f * v
                                    val sc = 0.975f + 0.025f * v
                                    scaleX = sc
                                    scaleY = sc
                                    translationY = (1f - v) * 10f
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isChecked) Color(0xFF16243A) else Color(0xFF151518))
                                .border(
                                    width = 1.dp,
                                    color = if (isChecked) Color(0xFF2680EB) else Color(0xFF26262C),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .combinedClickable(
                                    onClick = {
                                        if (isMultiSelectMode) {
                                            selectedKeys[meta.fileName] = !isChecked
                                        } else {
                                            onLoadPreset(meta.fileName)
                                        }
                                    },
                                    onLongClick = {
                                        if (!isMultiSelectMode) {
                                            isMultiSelectMode = true
                                            selectedKeys[meta.fileName] = true
                                        }
                                    }
                                )
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isMultiSelectMode) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (isChecked) Color(0xFF2680EB) else Color(0xFF232328))
                                        .border(1.dp, if (isChecked) Color(0xFF2680EB) else Color(0xFF52525B), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isChecked) {
                                        Icon(Icons.Default.Check, "Selected", tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }

                            // Left: Square project thumbnail preview
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF0E0E10))
                                    .border(1.dp, Color(0xFF2C2C34), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                val imgBmp = thumbImgBmp
                                if (imgBmp != null) {
                                    Image(
                                        bitmap = imgBmp,
                                        contentDescription = meta.projectName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = meta.projectName.take(2).uppercase(),
                                        color = Color(0xFF475569),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Center: Project name in white text + metadata + Rename
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = meta.projectName,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                renameInput = meta.projectName
                                                renameError = null
                                                pendingRename = meta
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Edit, "Rename", tint = Color(0xFF94A3B8), modifier = Modifier.size(13.dp))
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val (badgeBg, badgeFg) = when (meta.source) {
                                        ProjectSource.LUMALAB -> Color(0xFF1E3A5F) to Color(0xFF60A5FA)
                                        ProjectSource.PIXELLAB -> Color(0xFF27272A) to Color(0xFFA1A1AA)
                                        ProjectSource.PHOTOSHOP -> Color(0xFF001E36) to Color(0xFF31A8FF)
                                        ProjectSource.ILLUSTRATOR -> Color(0xFF331800) to Color(0xFFFF9A00)
                                        ProjectSource.VECTOR -> Color(0xFF064E3B) to Color(0xFF34D399)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(badgeBg)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = meta.source.label,
                                            color = badgeFg,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = remember(meta.updatedAtMs) { dateFormatter.format(Date(meta.updatedAtMs)) },
                                        color = Color(0xFF71717A),
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }

                            // Right: Share (.plp) and Delete icon buttons
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { pendingShare = meta },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Share, "Share", tint = Color(0xFFE2E8F0), modifier = Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = { pendingDelete = meta },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        "Delete",
                                        tint = if (meta.source == ProjectSource.LUMALAB) Color(0xFFEF4444) else Color(0xFF64748B),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Radio-Button Sort Dialog
    if (showSortDialog) {
        RootFullScreenOverlay(onBack = { showSortDialog = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showSortDialog = false }
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                PixelLabDialogBox(modifier = Modifier.clickable(enabled = false) {}) {
                    Text(
                        text = "Sort Projects",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(14.dp)
                    )
                    FlatHDivider()
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        MyProjectsSort.entries.forEach { mode ->
                            val selected = sortMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sortMode = mode
                                        showSortDialog = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        sortMode = mode
                                        showSortDialog = false
                                    },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = Color(0xFF2680EB),
                                        unselectedColor = Color(0xFF71717A)
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = mode.label,
                                    color = if (selected) Color.White else Color(0xFFD4D4D8),
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                    PixelLabDialogActions(
                        cancelLabel = "CLOSE",
                        okLabel = "OK",
                        onCancel = { showSortDialog = false },
                        onOk = { showSortDialog = false }
                    )
                }
            }
        }
    }

    pendingShare?.let { meta ->
        RootFullScreenOverlay(onBack = { pendingShare = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { pendingShare = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .background(Color(0xFF141414))
                        .border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .navigationBarsPadding()
                        .clickable(enabled = false) {}
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Share '${meta.projectName}' As",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { pendingShare = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, "Close", tint = LumaColors.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                    FlatHDivider()
                    val projectFormats = listOf(
                        ExportFormat.PLP, ExportFormat.PSD, ExportFormat.AI,
                        ExportFormat.EPS, ExportFormat.SVG, ExportFormat.PDF, ExportFormat.ZIP
                    )
                    val imageFormats = listOf(
                        ExportFormat.PNG, ExportFormat.JPEG, ExportFormat.WEBP,
                        ExportFormat.TIFF, ExportFormat.BMP, ExportFormat.GIF, ExportFormat.ICO
                    )
                    Text("Project / Editable", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        projectFormats.forEach { fmt ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (fmt == ExportFormat.PLP) Color(0xFF2680EB) else Color(0xFF1E293B))
                                    .border(1.dp, if (fmt == ExportFormat.PLP) Color(0xFF38BDF8) else Color(0xFF334155), RoundedCornerShape(8.dp))
                                    .clickable {
                                        val fn = meta.fileName
                                        pendingShare = null
                                        onSharePreset(fn, fmt)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(".${fmt.label}", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text("Image", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        imageFormats.forEach { fmt ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1A1A1A))
                                    .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(8.dp))
                                    .clickable {
                                        val fn = meta.fileName
                                        pendingShare = null
                                        onSharePreset(fn, fmt)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(".${fmt.label}", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBatchDeleteConfirm) {
        val toDelete = selectedKeys.filterValues { it }.keys.toList()
        RootFullScreenOverlay(onBack = { showBatchDeleteConfirm = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                PixelLabDialogBox(modifier = Modifier.heightIn(max = 520.dp)) {
                    Text("Delete Selected Projects", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                    FlatHDivider()
                    Text(
                        text = "Delete ${toDelete.size} selected LumaLab project(s)? (Read-only PixelLab presets in /PixelLab/ will remain untouched.)",
                        color = LumaColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                    PixelLabDialogActions(
                        cancelLabel = "CANCEL",
                        okLabel = "DELETE",
                        onCancel = { showBatchDeleteConfirm = false },
                        onOk = {
                            showBatchDeleteConfirm = false
                            isMultiSelectMode = false
                            selectedKeys.clear()
                            onDeletePresets(toDelete)
                        }
                    )
                }
            }
        }
    }

    pendingDelete?.let { meta ->
        RootFullScreenOverlay(onBack = { pendingDelete = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                PixelLabDialogBox(modifier = Modifier.heightIn(max = 520.dp)) {
                    Text("Delete Preset", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                    FlatHDivider()
                    Text(
                        text = if (meta.source == ProjectSource.PIXELLAB) {
                            "PixelLab presets in /PixelLab/ are read-only and cannot be deleted from LumaLab."
                        } else {
                            "Delete \"${meta.projectName}\" permanently from /LumaLab/presets/?"
                        },
                        color = LumaColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                    if (meta.source == ProjectSource.PIXELLAB) {
                        PixelLabDialogActions(
                            cancelLabel = "CLOSE",
                            okLabel = "OK",
                            onCancel = { pendingDelete = null },
                            onOk = { pendingDelete = null }
                        )
                    } else {
                        PixelLabDialogActions(
                            cancelLabel = "CANCEL",
                            okLabel = "DELETE",
                            onCancel = { pendingDelete = null },
                            onOk = {
                                val f = meta.fileName
                                pendingDelete = null
                                onDeletePreset(f)
                            }
                        )
                    }
                }
            }
        }
    }

    pendingRename?.let { meta ->
        RootFullScreenOverlay(onBack = { pendingRename = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                PixelLabDialogBox(modifier = Modifier.heightIn(max = 520.dp)) {
                    Text(
                        text = if (meta.source == ProjectSource.PIXELLAB) "Save Copy to LumaLab" else "Rename Preset",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(14.dp)
                    )
                    FlatHDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PixelLabUnderlinedField(
                            value = renameInput,
                            onValueChange = {
                                renameInput = it
                                renameError = null
                            },
                            label = "Preset Name"
                        )
                        renameError?.let { err ->
                            Text(err, color = Color(0xFFEF4444), fontSize = 11.sp)
                        }
                    }
                    PixelLabDialogActions(
                        cancelLabel = "CANCEL",
                        okLabel = "RENAME",
                        onCancel = { pendingRename = null },
                        onOk = {
                            val next = renameInput.trim()
                            val illegal = Regex("[/\\\\:*?\"<>|]")
                            val duplicate = projects.any {
                                it.source == ProjectSource.LUMALAB &&
                                    it.fileName != meta.fileName &&
                                    it.projectName.equals(next, ignoreCase = true)
                            }
                            when {
                                next.isBlank() -> renameError = "Preset name cannot be empty"
                                illegal.containsMatchIn(next) -> renameError = "Illegal characters: / \\ : * ? \" < > |"
                                duplicate -> renameError = "A LumaLab preset with this name already exists"
                                else -> {
                                    val f = meta.fileName
                                    pendingRename = null
                                    onRenamePreset(f, next)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
