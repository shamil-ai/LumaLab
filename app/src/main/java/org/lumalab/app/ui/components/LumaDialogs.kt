package org.lumalab.app.ui.components
import android.net.Uri
import android.content.Intent
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.lazy.grid.GridItemSpan
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.CircleShape
import org.lumalab.app.engine.CustomAssetLibrary

import android.graphics.Bitmap
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.R
import org.lumalab.app.engine.AssetCacheManager
import org.lumalab.app.engine.AssetMediaItem
import org.lumalab.app.engine.BitmapUtils
import org.lumalab.app.engine.BundledAssetManager
import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.engine.CloudStickerCategory
import org.lumalab.app.engine.CloudStickerItem
import org.lumalab.app.engine.FolderNode
import org.lumalab.app.engine.FontManager
import org.lumalab.app.engine.PixelLabStorage
import org.lumalab.app.engine.PlabTextStyle
import org.lumalab.app.engine.ProjectSerializer
import org.lumalab.app.model.*
import org.lumalab.app.ui.icons.LumaLabIcons
import org.lumalab.app.ui.icons.PixelLabIcon
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.FlatVDivider
import org.lumalab.app.ui.theme.LumaColors
import org.lumalab.app.ui.theme.PixelLabDialogBox
import kotlin.math.hypot
import org.lumalab.app.ui.theme.PixelLabFlatButton
import org.lumalab.app.ui.theme.PixelLabRedCapHeader
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PixelLabUnderlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, color = LumaColors.TextMuted, fontSize = 11.sp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
            cursorBrush = SolidColor(LumaColors.AccentBlue),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp)
        )
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LumaColors.AccentBlue))
    }
}

@Composable
internal fun PixelLabDialogActions(
    cancelLabel: String = "CANCEL",
    okLabel: String = "OK",
    onCancel: () -> Unit,
    onOk: () -> Unit
) {
    FlatHDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onCancel)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PixelLabIcon(R.drawable.pl_cancel, null, LumaColors.TextSecondary, Modifier.size(13.dp))
            Text(
                text = cancelLabel,
                color = LumaColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier
                .clickable(onClick = onOk)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PixelLabIcon(R.drawable.pl_done, null, LumaColors.AccentBlue, Modifier.size(14.dp))
            Text(
                text = okLabel,
                color = LumaColors.AccentBlue,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun TextEditDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initialText) { mutableStateOf(initialText) }
    var isUpper by remember { mutableStateOf(false) }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 560.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Edit Text",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(if (isUpper) LumaColors.StudioActive else LumaColors.SubtleBox)
                                .border(1.dp, if (isUpper) LumaColors.StudioActiveBorder else LumaColors.Divider)
                                .clickable {
                                    isUpper = !isUpper
                                    value = if (isUpper) value.uppercase(Locale.getDefault())
                                    else value.lowercase(Locale.getDefault())
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LumaLabIcons.UpperCaseTT, "Toggle Case", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(LumaColors.SubtleBox)
                                .border(1.dp, LumaColors.Divider)
                                .clickable { value = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            PixelLabIcon(R.drawable.pl_controls_delete, "Clear Text", LumaColors.Danger, Modifier.size(16.dp))
                        }
                    }
                }
                FlatHDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 180.dp)
                            .background(LumaColors.RowBg)
                            .border(1.dp, LumaColors.Divider)
                            .padding(10.dp)
                    )
                }
                PixelLabDialogActions(onCancel = onDismiss, onOk = { onConfirm(value) })
            }
        }
    }
}

private sealed interface FontListItem {
    val itemKey: String
    data class Header(val title: String, val occurrence: Int = 0) : FontListItem {
        override val itemKey: String = "hdr:$title:$occurrence"
    }
    data class Row(val entry: FontEntry) : FontListItem {
        override val itemKey: String = "fnt:${entry.key}"
    }
}

/**
 * Full-Screen PixelLab Font Dialog (#000000):
 * - Header: `─── Font Dialog ───` with red end caps
 * - Live preview of selected text in highlighted font + two blue teardrop selection handles underneath
 * - 3 full-width tabs with white active bottom underline: FONTS | MY FONTS | RECENT
 * - Full-width search... box on left + [Add Font File (+T)] & [Add Font Folder (+📁)] on right
 * - Full-width stacked thin-bordered rows (#262626) rendering each font's name in its own Typeface with category headers
 * - Fixed bottom bar: CANCEL (left half) | OK (right half)
 */
@Stable
private class FontPreviewSelectionState(
    initialBaseKey: String,
    initialSpans: List<TextFontSpan>,
    initialHighlightedKey: String,
    val textLength: Int
) {
    var selStart by mutableIntStateOf(0)
    var selEnd by mutableIntStateOf(textLength)
    var workingBaseFontKey by mutableStateOf(initialBaseKey)
    var workingSpans by mutableStateOf(initialSpans)
    var highlightedKey by mutableStateOf(initialHighlightedKey)
}

@Composable
private fun FontDialogPreviewSection(
    previewStr: String,
    previewTextAlign: TextAlign,
    previewTextDirection: TextDirection,
    previewSoftWrapBreaks: List<Int>,
    state: FontPreviewSelectionState
) {
    val textLen = previewStr.length.coerceAtLeast(1)
    val safeS = state.selStart.coerceIn(0, (textLen - 1).coerceAtLeast(0))
    val safeE = state.selEnd.coerceIn(safeS, textLen).coerceAtLeast((safeS + 1).coerceAtMost(textLen))
    val isPartial = safeS > 0 || safeE < textLen

    val activePreviewKeys = remember(state.workingBaseFontKey, state.workingSpans, state.highlightedKey) {
        buildList {
            add(state.workingBaseFontKey)
            add(state.highlightedKey)
            state.workingSpans.forEach { add(it.fontKey) }
        }.distinct()
    }
    val loadedTypefaces by produceState<Map<String, Typeface>>(
        initialValue = buildMap {
            for (k in activePreviewKeys) {
                FontManager.getCachedBaseTypefaceOrNull(k)?.let { put(k, it) }
            }
        },
        key1 = activePreviewKeys
    ) {
        val next = HashMap<String, Typeface>(activePreviewKeys.size)
        for (k in activePreviewKeys) {
            next[k] = FontManager.getCachedBaseTypefaceOrNull(k) ?: FontManager.loadTypefaceAsync(k)
        }
        value = next
    }
    val loadedFontFamilies = remember(loadedTypefaces) {
        loadedTypefaces.mapValues { (_, tf) -> FontFamily(tf) }
    }
    val basePreviewFamily = loadedFontFamilies[state.workingBaseFontKey] ?: FontFamily.Default
    val spanPreviewFamilies = remember(state.workingSpans, loadedFontFamilies) {
        state.workingSpans.mapNotNull { sp ->
            loadedFontFamilies[sp.fontKey]?.let { ff -> Triple(sp.start, sp.end, ff) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumaColors.PureBlack)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val selectionLabel = if (isPartial) {
                val snippet = previewStr.substring(safeS, safeE).replace('\n', ' ')
                "Selection (${safeS + 1}..$safeE / $textLen): \"$snippet\""
            } else {
                "Selection: All ($textLen)"
            }
            Text(
                text = selectionLabel,
                color = if (isPartial) Color.White else LumaColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.workingSpans.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF1A1A1A))
                            .border(1.dp, Color(0xFF333333), RoundedCornerShape(4.dp))
                            .clickable {
                                state.workingSpans = emptyList()
                                state.selStart = 0
                                state.selEnd = textLen
                                state.highlightedKey = state.workingBaseFontKey
                            }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text("Reset", color = LumaColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isPartial) Color(0xFF262626) else Color(0xFF141414))
                        .border(1.dp, if (isPartial) Color.White else Color(0xFF333333), RoundedCornerShape(4.dp))
                        .clickable {
                            state.selStart = 0
                            state.selEnd = textLen
                            state.highlightedKey = state.workingBaseFontKey
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("All", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        MultiLineTextRangeSelector(
            text = previewStr,
            startIndex = safeS,
            endIndex = safeE,
            fontSize = 15.sp,
            fontFamily = basePreviewFamily,
            spanFontFamilies = spanPreviewFamilies,
            textAlign = previewTextAlign,
            textDirection = previewTextDirection,
            canvasSoftWrapBreaks = previewSoftWrapBreaks,
            maxPreviewHeight = 96.dp,
            onRangeChange = { s, e ->
                state.selStart = s
                state.selEnd = e
                val spanKey = TextFontSpanUtils.fontKeyAtIndex(state.workingBaseFontKey, state.workingSpans, s)
                if (state.highlightedKey != spanKey) {
                    state.highlightedKey = spanKey
                }
            }
        )
    }
}

@Composable
fun FontPickerDialog(
    bundledFonts: List<FontEntry>,
    userCustomFonts: List<FontEntry>,
    recentKeys: List<String>,
    selectedFontKey: String,
    initialFontSpans: List<TextFontSpan> = emptyList(),
    sampleText: String,
    previewTextAlign: TextAlign = TextAlign.Start,
    previewTextDirection: TextDirection = TextDirection.Content,
    previewSoftWrapBreaks: List<Int> = emptyList(),
    isScanningFonts: Boolean = false,
    scannedFontCount: Int = 0,
    hasAllFilesAccess: Boolean = true,
    onRescanFonts: (silent: Boolean) -> Unit = {},
    onSelectFont: (fontKey: String, selStart: Int, selEnd: Int) -> Unit,
    onConfirmFonts: ((baseFontKey: String, fontSpans: List<TextFontSpan>) -> Unit)? = null,
    onFontUsed: ((fontKey: String) -> Unit)? = null,
    onAddFontFile: () -> Unit,
    onAddFontFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var tabIndex by remember { mutableIntStateOf(1) } // 1=MY FONTS, 2=RECENT, 3=STARRED
    val fontFavPrefs = remember(context) {
        context.getSharedPreferences("lumalab_font_favorites", android.content.Context.MODE_PRIVATE)
    }
    var favoriteFontKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    val favoriteFontSet = remember(favoriteFontKeys) { favoriteFontKeys.toHashSet() }
    fun toggleFontFavorite(key: String) {
        val next = if (key in favoriteFontSet) favoriteFontKeys.filterNot { it == key } else listOf(key) + favoriteFontKeys
        favoriteFontKeys = next
        fontFavPrefs.edit().putString("fav_font_keys", next.joinToString("|")).apply()
    }
    var query by remember { mutableStateOf("") }
    var localRecentKeys by remember(recentKeys) { mutableStateOf(recentKeys.distinct()) }

    LaunchedEffect(Unit) {
        val (loadedFavs, loadedRecs) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val raw = fontFavPrefs.getString("fav_font_keys", "") ?: ""
            val favs = raw.split("|").filter { it.isNotBlank() }
            val recs = FontManager.getRecentFontKeys(context)
            favs to recs
        }
        favoriteFontKeys = loadedFavs
        if (loadedRecs.isNotEmpty()) {
            localRecentKeys = (loadedRecs + recentKeys).distinct()
        }
    }

    // Separate two-level category selections for FONTS (tab 0) and MY FONTS (tab 1)
    var fontsLang by remember { mutableStateOf("All") }
    var fontsStyle by remember { mutableStateOf("All") }
    var myFontsLang by remember { mutableStateOf("All") }
    var myFontsStyle by remember { mutableStateOf("All") }

    val activeLang = if (tabIndex == 0) fontsLang else myFontsLang
    val activeStyle = if (tabIndex == 0) fontsStyle else myFontsStyle

    LaunchedEffect(Unit) {
        if (userCustomFonts.isEmpty() && !isScanningFonts) {
            onRescanFonts(true)
        }
    }

    val previewStr = remember(sampleText) { sampleText.ifBlank { "New Text" } }
    val textLen = previewStr.length.coerceAtLeast(1)
    val previewState = remember(selectedFontKey, initialFontSpans, previewStr) {
        FontPreviewSelectionState(
            initialBaseKey = selectedFontKey,
            initialSpans = initialFontSpans,
            initialHighlightedKey = selectedFontKey,
            textLength = textLen
        )
    }

    val allLookup = remember(bundledFonts, userCustomFonts) {
        (bundledFonts + userCustomFonts).associateBy { it.key }
    }

    val resolvedInitialKey = remember(selectedFontKey, bundledFonts, userCustomFonts, allLookup) {
        if (selectedFontKey in allLookup) {
            selectedFontKey
        } else {
            fun normFont(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")
            val targetName = normFont(FontManager.resolveFontDisplayName(selectedFontKey))
            val pool = userCustomFonts + bundledFonts
            val exact = if (targetName.isNotBlank()) {
                pool.firstOrNull { normFont(it.displayName) == targetName }
            } else null
            val partial = if (exact == null && targetName.length >= 4) {
                pool.firstOrNull {
                    val dn = normFont(it.displayName)
                    dn.isNotBlank() && (dn.contains(targetName) || targetName.contains(dn))
                }
            } else null
            (exact ?: partial)?.key ?: selectedFontKey
        }
    }

    LaunchedEffect(resolvedInitialKey) {
        if (previewState.highlightedKey == selectedFontKey && resolvedInitialKey != selectedFontKey) {
            previewState.highlightedKey = resolvedInitialKey
        }
    }

    val activeTabBase = remember(bundledFonts, userCustomFonts, localRecentKeys, favoriteFontKeys, tabIndex, allLookup) {
        val raw = when (tabIndex) {
            0 -> bundledFonts
            1 -> userCustomFonts
            3 -> favoriteFontKeys.mapNotNull { allLookup[it] ?: FontManager.buildFallbackEntryForKey(it) }
            else -> localRecentKeys.mapNotNull { allLookup[it] ?: FontManager.buildFallbackEntryForKey(it) }
        }
        raw.distinctBy { it.key }
    }

    val queryMatchedBase = remember(activeTabBase, query) {
        if (query.isBlank()) activeTabBase else activeTabBase.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                it.folderGroup.contains(query, ignoreCase = true) ||
                it.folderSubtitle.contains(query, ignoreCase = true) ||
                it.languageCategory.contains(query, ignoreCase = true) ||
                it.styleCategory.contains(query, ignoreCase = true)
        }
    }

    val languageCounts = remember(queryMatchedBase, tabIndex) {
        if (tabIndex == 2) emptyMap()
        else {
            val map = HashMap<String, Int>(12)
            for (f in queryMatchedBase) {
                map[f.languageCategory] = (map[f.languageCategory] ?: 0) + 1
            }
            map
        }
    }

    val langFiltered = remember(queryMatchedBase, activeLang, tabIndex) {
        if (tabIndex == 2 || activeLang == "All") queryMatchedBase
        else queryMatchedBase.filter { it.languageCategory == activeLang }
    }

    val styleCounts = remember(langFiltered, tabIndex) {
        if (tabIndex == 2) emptyMap()
        else {
            val map = HashMap<String, Int>(16)
            for (f in langFiltered) {
                map[f.styleCategory] = (map[f.styleCategory] ?: 0) + 1
            }
            map
        }
    }

    val listItems = remember(langFiltered, activeStyle, tabIndex, query, activeLang) {
        val filtered = if (tabIndex == 2 || activeStyle == "All") langFiltered
        else langFiltered.filter { it.styleCategory == activeStyle }

        if (tabIndex == 0 && query.isBlank() && activeLang == "All" && activeStyle == "All") {
            val out = ArrayList<FontListItem>(filtered.size + 16)
            val headerCounts = HashMap<String, Int>(16)
            var lastGroup: String? = null
            for (f in filtered) {
                if (f.folderGroup != lastGroup) {
                    lastGroup = f.folderGroup
                    val occ = headerCounts[f.folderGroup] ?: 0
                    headerCounts[f.folderGroup] = occ + 1
                    out.add(FontListItem.Header(f.folderGroup, occ))
                }
                out.add(FontListItem.Row(f))
            }
            out
        } else {
            filtered.map { FontListItem.Row(it) }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(tabIndex, activeLang, activeStyle, query, resolvedInitialKey, listItems.size) {
        if (listItems.isNotEmpty()) {
            val selIdx = if (query.isBlank() && activeLang == "All" && activeStyle == "All") {
                listItems.indexOfFirst { it is FontListItem.Row && it.entry.key == previewState.highlightedKey }
            } else -1
            if (selIdx >= 0) {
                listState.scrollToItem((selIdx - 2).coerceAtLeast(0))
            } else {
                listState.scrollToItem(0)
            }
        }
    }

    LumaFullScreenScaffoldOverlay(
        onBack = onDismiss,
        confirmOnBack = true,
        containerColor = LumaColors.PureBlack,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.PureBlack)
            ) {
                Spacer(modifier = Modifier.height(4.dp))
                PixelLabRedCapHeader("Font Dialog")

                FontDialogPreviewSection(
                    previewStr = previewStr,
                    previewTextAlign = previewTextAlign,
                    previewTextDirection = previewTextDirection,
                    previewSoftWrapBreaks = previewSoftWrapBreaks,
                    state = previewState
                )

                FlatHDivider()

                val myFontsLabel = if (userCustomFonts.isNotEmpty()) "MY FONTS (${userCustomFonts.size})" else "MY FONTS"
                val starLabel = if (favoriteFontKeys.isNotEmpty()) "★ ${favoriteFontKeys.size}" else "★"
                val fontTabDefs = listOf(
                    Triple(3, starLabel, 0.65f),
                    Triple(1, myFontsLabel, 1.55f),
                    Triple(2, "RECENT", 0.90f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(LumaColors.PureBlack)
                ) {
                    fontTabDefs.forEach { (tIdx, label, wt) ->
                        val active = tabIndex == tIdx
                        val isStarTab = tIdx == 3
                        Box(
                            modifier = Modifier
                                .weight(wt)
                                .fillMaxHeight()
                                .clickable { tabIndex = tIdx }
                        ) {
                            Text(
                                text = label,
                                color = when {
                                    isStarTab && (active || favoriteFontKeys.isNotEmpty()) -> Color(0xFFFACC15)
                                    active -> Color.White
                                    else -> LumaColors.TextMuted
                                },
                                fontSize = if (isStarTab) 13.5.sp else 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.Center).padding(horizontal = 3.dp)
                            )
                            if (active) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(if (isStarTab) Color(0xFFFACC15) else Color.White)
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LumaColors.PureBlack)
                    .imePadding()
            ) {
                FlatHDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(LumaColors.PureBlack)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("CANCEL", color = LumaColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    FlatVDivider()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable {
                                val keysToRecord = (listOf(previewState.workingBaseFontKey) + previewState.workingSpans.map { it.fontKey }).distinct()
                                keysToRecord.forEach { k ->
                                    FontManager.recordRecentFont(context, k)
                                    onFontUsed?.invoke(k)
                                }
                                val curS = previewState.selStart.coerceIn(0, (textLen - 1).coerceAtLeast(0))
                                val curE = previewState.selEnd.coerceIn(curS, textLen).coerceAtLeast((curS + 1).coerceAtMost(textLen))
                                if (onConfirmFonts != null) {
                                    onConfirmFonts(previewState.workingBaseFontKey, previewState.workingSpans)
                                } else {
                                    onSelectFont(previewState.highlightedKey, curS, curE)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("OK", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize().background(LumaColors.PureBlack)) {
            FlatHDivider()

            // Full-width search... box on left + [Add Font File (+T)] & [Add Font Folder (+📁)] on right
            GetFontsGuideBanner()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .background(LumaColors.RowBg)
                        .border(1.dp, LumaColors.Divider)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PixelLabIcon(R.drawable.pl_search_24, "Search", LumaColors.TextMuted, Modifier.size(16.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("search...", color = LumaColors.TextMuted, fontSize = 13.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                            cursorBrush = SolidColor(LumaColors.AccentBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            LumaLabIcons.Close,
                            "Clear",
                            tint = LumaColors.TextMuted,
                            modifier = Modifier.size(16.dp).clickable { query = "" }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(LumaColors.SubtleBox)
                        .border(1.dp, LumaColors.Divider)
                        .clickable { onRescanFonts(false) },
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_reset_24, "Rescan Fonts", Color.White, Modifier.size(18.dp))
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(LumaColors.SubtleBox)
                        .border(1.dp, LumaColors.Divider)
                        .clickable(onClick = onAddFontFile),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_add_file, "Add Font File", Color.White, Modifier.size(20.dp))
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(LumaColors.SubtleBox)
                        .border(1.dp, LumaColors.Divider)
                        .clickable(onClick = onAddFontFolder),
                    contentAlignment = Alignment.Center
                ) {
                    PixelLabIcon(R.drawable.pl_add_folder, "Add Font Folder", Color.White, Modifier.size(20.dp))
                }
            }

            if (tabIndex == 0 || tabIndex == 1) {
                // Row 1: Top Horizontal Chip Bar — Languages (with live counts)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val totalLangCount = queryMatchedBase.size
                    FontCategories.LANGUAGES.forEach { lang ->
                        val count = if (lang == "All") totalLangCount else (languageCounts[lang] ?: 0)
                        val selected = activeLang == lang
                        if (lang != "All" && count == 0 && !selected) return@forEach
                        FontCategoryChip(
                            label = "$lang ($count)",
                            selected = selected,
                            dimmed = count == 0 && !selected,
                            isPrimaryRow = true,
                            onClick = {
                                if (tabIndex == 0) {
                                    if (fontsLang != lang) {
                                        fontsLang = lang
                                        fontsStyle = "All"
                                    }
                                } else {
                                    if (myFontsLang != lang) {
                                        myFontsLang = lang
                                        myFontsStyle = "All"
                                    }
                                }
                            }
                        )
                    }
                }

                // Row 2: Sub-Category Horizontal Chip Bar — shown ONLY when a specific language is selected
                if (activeLang != "All") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val totalStyleCount = langFiltered.size
                        FontCategories.STYLES.forEach { style ->
                            val count = if (style == "All") totalStyleCount else (styleCounts[style] ?: 0)
                            val selected = activeStyle == style
                            if (style != "All" && count == 0 && !selected) return@forEach
                            FontCategoryChip(
                                label = "$style ($count)",
                                selected = selected,
                                dimmed = count == 0 && !selected,
                                isPrimaryRow = false,
                                onClick = {
                                    if (tabIndex == 0) fontsStyle = style else myFontsStyle = style
                                }
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                }

                FlatHDivider()
            }

            if (tabIndex == 1 && !hasAllFilesAccess) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .background(Color(0xFF1A1A1A))
                        .border(1.dp, Color(0xFF737373))
                        .clickable {
                            runCatching { context.startActivity(PixelLabStorage.buildManageStorageIntent(context)) }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Grant All Files Access to load all phone fonts",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text("ALLOW", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (tabIndex == 1 && isScanningFonts) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = Color(0xFFE5E5E5),
                        trackColor = Color(0xFF262626)
                    )
                    Text(
                        text = "Scanning phone fonts... ($scannedFontCount found)",
                        color = Color(0xFFE5E5E5),
                        fontSize = 11.sp
                    )
                }
            }

            // Full-width stacked thin-bordered rows (#262626) with category headers
            if (listItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            tabIndex == 3 -> "Tap ☆ on any font to save it to Favorites."
                            tabIndex == 2 -> "No recently used fonts yet."
                            tabIndex == 1 && userCustomFonts.isEmpty() ->
                                if (isScanningFonts) "Scanning phone storage for fonts..." else "No fonts found yet. Tap ↻ or +T to import .ttf/.otf/.woff"
                            query.isNotBlank() -> "No fonts match \"$query\""
                            activeLang != "All" || activeStyle != "All" ->
                                "No $activeLang${if (activeStyle != "All") " • $activeStyle" else ""} fonts found"
                            else -> "No fonts available"
                        },
                        color = LumaColors.TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(
                        items = listItems,
                        key = { it.itemKey },
                        contentType = { if (it is FontListItem.Header) 0 else 1 }
                    ) { item ->
                        when (item) {
                            is FontListItem.Header -> {
                                Text(
                                    text = item.title,
                                    color = LumaColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 2.dp, start = 2.dp)
                                )
                            }
                            is FontListItem.Row -> {
                                val isRowSelected by remember(item.entry.key, previewState) {
                                    derivedStateOf { item.entry.key == previewState.highlightedKey }
                                }
                                Box(modifier = Modifier.fillMaxWidth()) {

                                FontPickerRow(
                                    entry = item.entry,
                                    isSelected = isRowSelected,
                                    onHighlight = {
                                        val tappedKey = item.entry.key
                                        previewState.highlightedKey = tappedKey
                                        val curS = previewState.selStart.coerceIn(0, (textLen - 1).coerceAtLeast(0))
                                        val curE = previewState.selEnd.coerceIn(curS, textLen).coerceAtLeast((curS + 1).coerceAtMost(textLen))
                                        val (nextBase, nextSpans) = TextFontSpanUtils.applyFontToRange(
                                            baseFontKey = previewState.workingBaseFontKey,
                                            existingSpans = previewState.workingSpans,
                                            newFontKey = tappedKey,
                                            selStart = curS,
                                            selEnd = curE,
                                            textLength = previewStr.length
                                        )
                                        previewState.workingBaseFontKey = nextBase
                                        previewState.workingSpans = nextSpans
                                        FontManager.recordRecentFont(context, tappedKey)
                                        localRecentKeys = FontManager.getRecentFontKeys(context)
                                        onFontUsed?.invoke(tappedKey)
                                    }
                                )
                            
                                    val isFontStarred = item.entry.key in favoriteFontSet
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(end = 34.dp)
                                            .size(38.dp)
                                            .clickable { toggleFontFavorite(item.entry.key) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (isFontStarred) "★" else "☆",
                                            color = if (isFontStarred) Color(0xFFFACC15) else Color(0xFF64748B),
                                            fontSize = 20.sp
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

@Composable
private fun FontPickerRow(
    entry: FontEntry,
    isSelected: Boolean,
    onHighlight: () -> Unit
) {
    val tf by produceState<Typeface?>(
        initialValue = FontManager.getCachedBaseTypefaceOrNull(entry.key),
        key1 = entry.key
    ) {
        value = FontManager.loadTypefaceAsync(entry.key)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) Color(0xFF142236) else LumaColors.PureBlack)
            .border(1.dp, if (isSelected) LumaColors.AccentBlue else LumaColors.Divider)
            .clickable(onClick = onHighlight)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.displayName,
                color = Color.White,
                fontSize = 18.sp,
                fontFamily = tf?.let { FontFamily(it) } ?: FontFamily.Default,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subParts = if (entry.isCustom) {
                listOf(entry.languageCategory, entry.styleCategory, entry.formatLabel, entry.folderSubtitle)
            } else {
                listOf(entry.languageCategory, entry.styleCategory)
            }
            val sub = subParts.filter { it.isNotBlank() }.joinToString(" • ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = LumaColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isSelected) {
            Icon(LumaLabIcons.Check, "Selected", tint = LumaColors.AccentBlue, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun FontCategoryChip(
    label: String,
    selected: Boolean,
    dimmed: Boolean,
    isPrimaryRow: Boolean,
    onClick: () -> Unit
) {
    val bgColor = if (selected) Color(0xFFFFFFFF) else Color(0xFF262626)
    val borderColor = if (selected) Color(0xFFFFFFFF) else Color(0xFF3A3A3A)
    val textColor = when {
        selected -> Color(0xFF121212)
        dimmed -> Color(0xFF777777)
        else -> Color(0xFFD4D4D4)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (isPrimaryRow) 11.dp else 10.dp, vertical = if (isPrimaryRow) 6.dp else 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = if (isPrimaryRow) 11.5.sp else 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun CloudStickerThumbCard(
    thumbRelPath: String,
    relPath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bgColor: Color = Color(0xFF737B8C),
    innerPadding: Dp = 6.dp,
    cornerRadius: Dp = 8.dp,
    isDownloadingItem: Boolean = false,
    isDownloaded: Boolean = false
) {
    val ctx = LocalContext.current
    val dlState by AssetCacheManager.downloadState.collectAsState()
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = thumbRelPath, key2 = dlState.thumbsReady) {
        value = AssetCacheManager.getOrLoadStickerThumbBitmap(ctx, thumbRelPath, relPath)
    }
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, LumaColors.Divider, shape)
            .clickable(onClick = onClick)
            .padding(innerPadding),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bmp
        if (loaded != null && !loaded.isRecycled) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF5D6473).copy(alpha = 0.35f), RoundedCornerShape(4.dp))
            )
        }
        if (isDownloadingItem) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000), shape),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            }
        } else if (isDownloaded) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC16A34A)),
                contentAlignment = Alignment.Center
            ) {
                Text("✓", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CloudFolderCard(
    node: FolderNode,
    isDownloaded: Boolean,
    progress: Float?,
    onOpenFolder: () -> Unit,
    onDownloadFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previews = node.previewThumbs
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1A1A))
            .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(10.dp))
            .clickable(onClick = onOpenFolder)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.22f)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF6E7687))
                .padding(3.dp)
        ) {
            if (previews.size <= 1) {
                val first = previews.firstOrNull()
                if (first != null) {
                    CloudStickerThumbCard(
                        thumbRelPath = first.first,
                        relPath = first.second,
                        onClick = onOpenFolder,
                        modifier = Modifier.fillMaxSize(),
                        bgColor = Color(0xFF7B8394),
                        innerPadding = 3.dp,
                        cornerRadius = 5.dp
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (row in 0..1) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (col in 0..1) {
                                val p = previews.getOrNull(row * 2 + col)
                                if (p != null) {
                                    CloudStickerThumbCard(
                                        thumbRelPath = p.first,
                                        relPath = p.second,
                                        onClick = onOpenFolder,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        bgColor = Color(0xFF7B8394),
                                        innerPadding = 2.dp,
                                        cornerRadius = 4.dp
                                    )
                                } else {
                                    Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFF5D6473), RoundedCornerShape(4.dp)))
                                }
                            }
                        }
                    }
                }
            }

            // Per-folder download badge on cover corner
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isDownloaded -> Color(0xDD16A34A)
                            progress != null -> Color(0xDD262626)
                            else -> Color(0xCC000000)
                        }
                    )
                    .border(1.dp, Color(0x55FFFFFF), CircleShape)
                    .clickable(enabled = !isDownloaded && progress == null) { onDownloadFolder() },
                contentAlignment = Alignment.Center
            ) {
                when {
                    progress != null -> CircularProgressIndicator(
                        progress = { progress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    isDownloaded -> Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    else -> Text("↓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = node.name,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${node.totalStickerCount} • ${AssetCacheManager.formatBytes(node.totalBytes)}",
                color = Color(0xFF94A3B8),
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class AssetFolderGroup(
    val name: String,
    val items: List<AssetMediaItem>
)

@Composable
private fun AssetFolderCard(
    folder: AssetFolderGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previews = remember(folder.items) { folder.items.take(4) }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1A1A))
            .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.22f)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF6E7687))
                .padding(3.dp)
        ) {
            if (previews.size == 1) {
                AsyncAssetThumbCard(
                    thumbAssetPath = previews[0].thumbAssetPath,
                    onClick = onClick,
                    modifier = Modifier.fillMaxSize(),
                    bgColor = Color(0xFF7B8394),
                    contentScale = ContentScale.Fit,
                    innerPadding = 4.dp,
                    cornerRadius = 5.dp
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        for (c in 0..1) {
                            val p = previews.getOrNull(c)
                            if (p != null) {
                                AsyncAssetThumbCard(
                                    thumbAssetPath = p.thumbAssetPath,
                                    onClick = onClick,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    bgColor = Color(0xFF7B8394),
                                    contentScale = ContentScale.Fit,
                                    innerPadding = 2.dp,
                                    cornerRadius = 4.dp
                                )
                            } else {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFF5D6473), RoundedCornerShape(4.dp)))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        for (c in 2..3) {
                            val p = previews.getOrNull(c)
                            if (p != null) {
                                AsyncAssetThumbCard(
                                    thumbAssetPath = p.thumbAssetPath,
                                    onClick = onClick,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    bgColor = Color(0xFF7B8394),
                                    contentScale = ContentScale.Fit,
                                    innerPadding = 2.dp,
                                    cornerRadius = 4.dp
                                )
                            } else {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFF5D6473), RoundedCornerShape(4.dp)))
                            }
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = folder.name,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${folder.items.size} ${if (folder.items.size == 1) "item" else "items"}",
                color = Color(0xFF94A3B8),
                fontSize = 9.sp,
                maxLines = 1
            )
        }
    }
}

@Immutable
data class AssetNavigateRequest(
    val categoryId: String,
    val folderSegments: List<String> = emptyList(),
    val nonce: Long = System.currentTimeMillis()
)

@Composable
fun AssetLibraryBrowserBody(
    typography: List<AssetMediaItem>,
    stickers: List<AssetMediaItem>,
    proStickers: List<AssetMediaItem>,
    onPickItem: (AssetMediaItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedImagePath: String? = null,
    selectedImageName: String? = null,
    onPickCustomSticker: (String, String) -> Unit = { _, _ -> },
    onPickDesignerIcon: (org.lumalab.app.assets.DesignerVectorIcon) -> Unit = {},
    compactMode: Boolean = false,
    onRequestExpandFull: (() -> Unit)? = null,
    externalNavigateRequest: AssetNavigateRequest? = null,
    onOpenDownloadsManager: (() -> Unit)? = null,
    onOpenAssetSettings: (() -> Unit)? = null
) {
    val dlgCtx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudCatalog by AssetCacheManager.catalog.collectAsState()
    val dlState by AssetCacheManager.downloadState.collectAsState()
    val autoDownloadOn by AssetCacheManager.autoDownloadEnabled.collectAsState()

    var showInternalDownloadsDialog by remember { mutableStateOf(false) }
    var showInternalSettingsDialog by remember { mutableStateOf(false) }
    var internalNavReq by remember { mutableStateOf<AssetNavigateRequest?>(null) }

    var myStickers by remember { mutableStateOf<List<org.lumalab.app.engine.CustomStickerPreset>>(emptyList()) }
    var favoriteIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var recentIds by remember { mutableStateOf<List<String>>(emptyList()) }

    val prefs = remember(dlgCtx) {
        dlgCtx.getSharedPreferences("lumalab_sticker_ui_prefs", android.content.Context.MODE_PRIVATE)
    }

    LaunchedEffect(Unit) {
        AssetCacheManager.initPreferencesAsync(dlgCtx)
        AssetCacheManager.ensureCatalogLoadedAsync(dlgCtx)
        val (loadedMy, loadedFavs, loadedRecents) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val my = CustomAssetLibrary.listStickers(dlgCtx)
            val favs = prefs.getStringSet("fav_stickers", emptySet())?.toSet() ?: emptySet()
            val recRaw = prefs.getString("recent_stickers", "") ?: ""
            Triple(my, favs, recRaw.split("|").filter { it.isNotBlank() })
        }
        myStickers = loadedMy
        favoriteIds = loadedFavs
        recentIds = loadedRecents
    }

    val galleryMultiStickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val (addedCount, updatedList) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    var cnt = 0
                    uris.forEach { uri ->
                        if (CustomAssetLibrary.importStickerFromUri(dlgCtx, uri, "Icon") != null) {
                            cnt++
                        }
                    }
                    cnt to CustomAssetLibrary.listStickers(dlgCtx)
                }
                if (addedCount > 0) {
                    myStickers = updatedList
                    Toast.makeText(dlgCtx, "Added $addedCount item(s) to My Library!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Tabs: 0=Malayalam, 1=English, 2=Arabic, 3=Icons, 4=3D, 5=Pro, 6=My
    var tab by remember { mutableIntStateOf(0) }
    var stickerSearchQuery by remember { mutableStateOf("") }
    var currentFolderPath by remember(tab) { mutableStateOf<List<String>>(emptyList()) }
    var openBundledFolder by remember(tab) { mutableStateOf<String?>(null) }
    var quickMode by remember(tab) { mutableStateOf("Folders") }

    val activeNavReq = externalNavigateRequest ?: internalNavReq
    LaunchedEffect(activeNavReq?.nonce) {
        val req = activeNavReq ?: return@LaunchedEffect
        val targetTab = when (req.categoryId.lowercase()) {
            "malayalam" -> 0
            "english" -> 1
            "arabic" -> 2
            "icons" -> 3
            "my" -> 6
            else -> tab
        }
        tab = targetTab
        quickMode = "Folders"
        stickerSearchQuery = ""
        openBundledFolder = null
        currentFolderPath = req.folderSegments
    }

    fun toggleFavorite(id: String) {
        val next = if (id in favoriteIds) favoriteIds - id else favoriteIds + id
        favoriteIds = next
        prefs.edit().putStringSet("fav_stickers", next).apply()
    }

    fun recordRecent(id: String) {
        val next = (listOf(id) + recentIds.filterNot { it == id }).take(30)
        recentIds = next
        prefs.edit().putString("recent_stickers", next.joinToString("|")).apply()
    }

    val isCloudTab = tab in 0..3
    val cloudCatIds = listOf("malayalam", "english", "arabic", "icons")
    val activeCloudCat: CloudStickerCategory? = if (isCloudTab) {
        val targetId = cloudCatIds[tab]
        cloudCatalog?.categories?.firstOrNull { it.id.equals(targetId, ignoreCase = true) }
    } else null

    val cloudRootNode = remember(activeCloudCat) {
        activeCloudCat?.let { AssetCacheManager.buildCategoryFolderTree(it) }
    }
    val currentCloudNode = remember(cloudRootNode, currentFolderPath) {
        cloudRootNode?.let { AssetCacheManager.resolveNodeAtPath(it, currentFolderPath) }
    }
    val effectiveFolderPath = currentCloudNode?.pathSegments ?: emptyList()

    val allCloudItemsInCat = remember(cloudRootNode) {
        cloudRootNode?.let { AssetCacheManager.collectAllItems(it) } ?: emptyList()
    }

    val searchQuery = stickerSearchQuery.trim().lowercase()
    val isBrowsingCloudTree = isCloudTab && quickMode == "Folders" && searchQuery.isEmpty()

    val displayedCloudItems = remember(activeCloudCat, allCloudItemsInCat, searchQuery, quickMode, currentCloudNode, favoriteIds, recentIds) {
        if (!isCloudTab) emptyList()
        else if (searchQuery.isNotEmpty()) {
            allCloudItemsInCat
                .filter { (it, folderPath) ->
                    it.fileName.lowercase().contains(searchQuery) ||
                        folderPath.lowercase().contains(searchQuery) ||
                        it.relPath.lowercase().contains(searchQuery)
                }
                .map { it.first }
        } else {
            when (quickMode) {
                "★" -> allCloudItemsInCat.map { it.first }.filter { it.relPath in favoriteIds }
                "🕒" -> recentIds.mapNotNull { rid -> allCloudItemsInCat.firstOrNull { it.first.relPath == rid }?.first }
                else -> currentCloudNode?.directItems ?: emptyList()
            }
        }
    }

    val rawBundledItems = when (tab) {
        4 -> stickers
        5 -> proStickers
        else -> emptyList()
    }
    val bundledFolders = remember(rawBundledItems) {
        rawBundledItems
            .groupBy { it.category.ifBlank { "General" } }
            .entries
            .sortedBy { it.key }
            .map { AssetFolderGroup(it.key, it.value) }
    }
    val isShowingBundledFolderGrid = (tab == 4 || tab == 5) && quickMode == "Folders" && openBundledFolder == null && searchQuery.isEmpty()
    val displayedBundledItems = remember(rawBundledItems, searchQuery, quickMode, openBundledFolder, favoriteIds, recentIds) {
        if (searchQuery.isNotEmpty()) {
            rawBundledItems.filter {
                it.title.lowercase().contains(searchQuery) ||
                    it.category.lowercase().contains(searchQuery) ||
                    it.id.lowercase().contains(searchQuery)
            }
        } else {
            when (quickMode) {
                "★" -> rawBundledItems.filter { it.id in favoriteIds }
                "🕒" -> recentIds.mapNotNull { rid -> rawBundledItems.firstOrNull { it.id == rid } }
                else -> {
                    val fName = openBundledFolder
                    if (fName != null) rawBundledItems.filter { it.category.ifBlank { "General" } == fName }
                    else emptyList()
                }
            }
        }
    }

    val tabLabels = remember {
        listOf("Malayalam", "English", "Arabic", "Icons", "3D", "Pro", "My")
    }
    val folderSpan = if (compactMode) 6 else 4
    val itemSpan = 3
    val hasCloudSubfoldersAtCurrentLevel = isBrowsingCloudTree && (currentCloudNode?.subFolders?.isNotEmpty() == true)
    val gridState = rememberLazyGridState()
    var headerCollapsed by remember(tab, openBundledFolder, currentFolderPath, stickerSearchQuery, quickMode) {
        mutableStateOf(false)
    }
    var scrollAccum by remember { mutableFloatStateOf(0f) }
    val scrollCollapseConnection = remember(gridState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy < -1f) {
                    scrollAccum = if (scrollAccum > 0f) dy else scrollAccum + dy
                    if (scrollAccum < -24f && (gridState.canScrollForward || gridState.firstVisibleItemIndex > 0)) {
                        headerCollapsed = true
                    }
                } else if (dy > 1f) {
                    scrollAccum = if (scrollAccum < 0f) dy else scrollAccum + dy
                    if (scrollAccum > 18f || (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset <= 4)) {
                        headerCollapsed = false
                    }
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, gridState.canScrollForward) {
        if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset <= 4) {
            if (!gridState.canScrollForward) headerCollapsed = false
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (compactMode && onRequestExpandFull != null) {
            var dragSum by remember { mutableFloatStateOf(0f) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragSum = 0f },
                            onDragEnd = {
                                if (dragSum < -18f) onRequestExpandFull()
                                dragSum = 0f
                            },
                            onVerticalDrag = { change, dragAmount ->
                                dragSum += dragAmount
                                if (dragAmount < -4f) change.consume()
                            }
                        )
                    }
                    .padding(top = 1.dp, bottom = 2.dp)
            ) {
                if (isBrowsingCloudTree && effectiveFolderPath.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .clickable { currentFolderPath = effectiveFolderPath.dropLast(1) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(11.dp))
                            Text("Back", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if ((tab == 4 || tab == 5) && openBundledFolder != null && searchQuery.isEmpty() && quickMode == "Folders") {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .clickable { openBundledFolder = null }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(11.dp))
                            Text("Back", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(38.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF64748B))
                        .clickable { onRequestExpandFull() }
                )
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF404040), RoundedCornerShape(6.dp))
                            .clickable {
                                if (onOpenAssetSettings != null) onOpenAssetSettings()
                                else showInternalSettingsDialog = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.SettingsGear, "Asset Settings", tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                    Text(
                        text = "⤢ Full",
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF404040), RoundedCornerShape(6.dp))
                            .clickable { onRequestExpandFull() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Scroll-Collapse Header: collapses BOTH Category Tabs & Secondary Control Row smoothly on upward scroll
        AnimatedVisibility(
            visible = !headerCollapsed,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(120))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Row 1: Category Tabs: Malayalam | English | Arabic | Icons | 3D | Pro | My
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabLabels.forEachIndexed { idx, label ->
                        val active = tab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color.White else Color(0xFF1E1E1E))
                                .border(1.dp, if (active) Color.White else Color(0xFF333333), RoundedCornerShape(8.dp))
                                .clickable { tab = idx }
                                .padding(horizontal = 10.dp, vertical = if (compactMode) 4.dp else 5.5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color(0xFF121212) else Color(0xFFD4D4D4),
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Row 2 (Single Compact Secondary Bar):
                // Subfolder breadcrumb OR Search + Folders/★/🕒 + integrated ✓ Cat / ✓ All Saved / Auto: ON/OFF chips
                val curNode = currentCloudNode
                if (isCloudTab && curNode != null && effectiveFolderPath.isNotEmpty() && searchQuery.isEmpty() && quickMode == "Folders") {
                    val nodeDownloaded = remember(curNode.fullPath, dlState.downloadedRevision) {
                        AssetCacheManager.isFolderNodeDownloaded(dlgCtx, curNode)
                    }
                    val nodeProg = AssetCacheManager.resolveNodeProgress(curNode, dlState.folderProgress)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF404040), RoundedCornerShape(7.dp))
                                .clickable { currentFolderPath = effectiveFolderPath.dropLast(1) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            val rootLabel = activeCloudCat?.name ?: tabLabels[tab]
                            Text(
                                text = rootLabel,
                                color = Color(0xFF94A3B8),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .clickable { currentFolderPath = emptyList() }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                            effectiveFolderPath.forEachIndexed { segIdx, segName ->
                                val isLast = segIdx == effectiveFolderPath.lastIndex
                                Text("›", color = Color(0xFF64748B), fontSize = 11.sp)
                                Text(
                                    text = segName,
                                    color = if (isLast) Color.White else Color(0xFFCBD5E1),
                                    fontSize = 10.8.sp,
                                    fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .then(
                                            if (isLast) Modifier.background(Color(0xFF262626))
                                            else Modifier
                                        )
                                        .clickable(enabled = !isLast) {
                                            currentFolderPath = effectiveFolderPath.take(segIdx + 1)
                                        }
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (nodeDownloaded) Color(0xFF166534) else Color(0xFF262626))
                                .border(1.dp, if (nodeDownloaded) Color(0xFF22C55E) else Color(0xFF737373), RoundedCornerShape(8.dp))
                                .clickable(enabled = !nodeDownloaded && nodeProg == null) {
                                    AssetCacheManager.downloadFolderNode(dlgCtx, curNode)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when {
                                    nodeProg != null -> "${(nodeProg * 100).roundToInt()}%"
                                    nodeDownloaded -> "✓ Saved"
                                    else -> "↓ ${AssetCacheManager.formatBytes(curNode.totalBytes)}"
                                },
                                color = Color.White,
                                fontSize = 9.8.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                } else if ((tab == 4 || tab == 5) && openBundledFolder != null && searchQuery.isEmpty() && quickMode == "Folders") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF404040), RoundedCornerShape(8.dp))
                                .clickable { openBundledFolder = null }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Text("Back", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = "$openBundledFolder (${displayedBundledItems.size})",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else if (tab != 6) {
                    val cat = activeCloudCat
                    val catDone = remember(cat, dlState.downloadedRevision) {
                        cat != null && AssetCacheManager.isCategoryDownloaded(dlgCtx, cat)
                    }
                    val allDone = remember(cloudCatalog, dlState.downloadedRevision) {
                        AssetCacheManager.areAllCategoriesDownloaded(dlgCtx)
                    }
                    val catProg = if (cat != null) dlState.categoryProgress[cat.id] else null

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(0.42f)
                                .widthIn(min = 90.dp)
                                .height(29.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF191919))
                                .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(8.dp))
                                .padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Search, "Search", tint = LumaColors.TextSecondary, modifier = Modifier.size(12.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (stickerSearchQuery.isEmpty()) {
                                    Text(
                                        "Search...",
                                        color = LumaColors.TextMuted,
                                        fontSize = 10.5.sp,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = stickerSearchQuery,
                                    onValueChange = { stickerSearchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 11.sp),
                                    cursorBrush = SolidColor(LumaColors.AccentBlue),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (stickerSearchQuery.isNotEmpty()) {
                                Text(
                                    "✕",
                                    color = LumaColors.TextSecondary,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.clickable { stickerSearchQuery = "" }.padding(horizontal = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .weight(0.58f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("Folders", "★", "🕒").forEach { mode ->
                                val active = quickMode == mode && searchQuery.isEmpty()
                                Box(
                                    modifier = Modifier
                                        .height(29.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (active) Color(0xFF262626) else Color(0xFF141414))
                                        .border(
                                            1.dp,
                                            if (active) Color(0xFF737373) else Color(0xFF2A2A2A),
                                            RoundedCornerShape(7.dp)
                                        )
                                        .clickable {
                                            if (mode == "Folders" && quickMode == "Folders") {
                                                currentFolderPath = emptyList()
                                                openBundledFolder = null
                                            }
                                            quickMode = mode
                                        }
                                        .padding(horizontal = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode,
                                        color = if (active) Color.White else Color(0xFFCCCCCC),
                                        fontSize = 9.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (isCloudTab) {
                                if (cat != null) {
                                    Box(
                                        modifier = Modifier
                                            .height(29.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (catDone) Color(0xFF166534) else Color(0xFF262626))
                                            .border(1.dp, if (catDone) Color(0xFF22C55E) else Color(0xFF525252), RoundedCornerShape(7.dp))
                                            .clickable(enabled = !catDone && catProg == null) {
                                                AssetCacheManager.downloadCategoryPack(dlgCtx, cat)
                                            }
                                            .padding(horizontal = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = when {
                                                catProg != null -> "${cat.name} ${(catProg * 100).roundToInt()}%"
                                                catDone -> "✓ ${cat.name}"
                                                else -> "↓ ${cat.name} (${AssetCacheManager.formatBytes(cat.categoryZipBytes)})"
                                            },
                                            color = Color.White,
                                            fontSize = 9.2.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .height(29.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (allDone) Color(0xFF166534) else Color(0xFF1A1A1A))
                                        .border(1.dp, if (allDone) Color(0xFF22C55E) else Color(0xFF404040), RoundedCornerShape(7.dp))
                                        .clickable(enabled = !allDone && !dlState.isDownloadingAll && cloudCatalog != null) {
                                            AssetCacheManager.downloadAllCategories(dlgCtx)
                                        }
                                        .padding(horizontal = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = when {
                                            dlState.isDownloadingAll -> "All ${(dlState.downloadAllProgress * 100).roundToInt()}%"
                                            allDone -> "✓ All Saved"
                                            else -> "↓ All"
                                        },
                                        color = Color.White,
                                        fontSize = 9.2.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(29.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (autoDownloadOn) Color(0xFF262626) else Color(0xFF141414))
                                        .border(1.dp, if (autoDownloadOn) Color.White else Color(0xFF333333), RoundedCornerShape(7.dp))
                                        .clickable {
                                            AssetCacheManager.setAutoDownloadEnabled(dlgCtx, !autoDownloadOn)
                                        }
                                        .padding(horizontal = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (autoDownloadOn) "Auto: ON" else "Auto: OFF",
                                        color = if (autoDownloadOn) Color.White else Color(0xFF94A3B8),
                                        fontSize = 9.2.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Main Scrollable Grid (12-track grid allows 2/3-col folders + 4-col stickers seamlessly)
        LazyVerticalGrid(
            columns = GridCells.Fixed(12),
            state = gridState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(scrollCollapseConnection),
            verticalArrangement = Arrangement.spacedBy(if (hasCloudSubfoldersAtCurrentLevel || isShowingBundledFolderGrid) 7.dp else 5.dp),
            horizontalArrangement = Arrangement.spacedBy(if (hasCloudSubfoldersAtCurrentLevel || isShowingBundledFolderGrid) 7.dp else 5.dp)
        ) {
            if (tab == 6) {
                item(key = "hdr_actions", span = { GridItemSpan(maxLineSpan) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!selectedImagePath.isNullOrBlank()) {
                            PixelLabFlatButton("+ Add Selected PNG", true, icon = LumaLabIcons.Add) {
                                val saved = CustomAssetLibrary.saveStickerFromFilePath(
                                    dlgCtx, selectedImagePath, selectedImageName ?: "Sticker", "canvas"
                                )
                                if (saved != null) {
                                    myStickers = CustomAssetLibrary.listStickers(dlgCtx)
                                    Toast.makeText(dlgCtx, "Added selected PNG to My Stickers!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        PixelLabFlatButton("+ Gallery PNG/SVG", false, icon = LumaLabIcons.Add) {
                            galleryMultiStickerPicker.launch("image/*")
                        }
                    }
                }
                if (myStickers.isEmpty()) {
                    item(key = "empty_my", span = { GridItemSpan(maxLineSpan) }) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "Tap + Gallery PNG/SVG to import multiple icons/stickers from Gallery, or select a PNG on canvas.",
                                color = LumaColors.TextMuted,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(myStickers, key = { it.id }, span = { GridItemSpan(itemSpan) }, contentType = { "my_sticker" }) { st ->
                        val bmp by produceState<Bitmap?>(initialValue = null, key1 = st.path) {
                            value = BundledAssetManager.getThumbnailBitmap(st.path, 220)
                        }
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF171922))
                                .border(1.dp, Color(0xFF282D3D), RoundedCornerShape(10.dp))
                                .clickable { onPickCustomSticker(st.path, st.name) }
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val curBmp = bmp
                            if (curBmp != null && !curBmp.isRecycled) {
                                Image(
                                    bitmap = curBmp.asImageBitmap(),
                                    contentDescription = st.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xBB000000))
                                    .clickable {
                                        CustomAssetLibrary.deleteSticker(dlgCtx, st.id)
                                        myStickers = CustomAssetLibrary.listStickers(dlgCtx)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("✕", color = Color(0xFFF87171), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else if (isCloudTab) {
                val cat = activeCloudCat
                if (cat == null) {
                    item(key = "cloud_loading", span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (dlState.isLoadingCatalog) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                                Text("Loading ${tabLabels[tab]} catalog...", color = LumaColors.TextSecondary, fontSize = 11.5.sp)
                            } else {
                                Text(
                                    dlState.catalogError ?: "Catalog unavailable offline.",
                                    color = LumaColors.TextMuted,
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                PixelLabFlatButton("Retry", true) {
                                    AssetCacheManager.ensureCatalogLoadedAsync(dlgCtx, forceRefresh = true)
                                }
                            }
                        }
                    }
                } else {
                    val subFolders = if (isBrowsingCloudTree) (currentCloudNode?.subFolders ?: emptyList()) else emptyList()
                    val showEmptyMessage = subFolders.isEmpty() && displayedCloudItems.isEmpty()
                    if (showEmptyMessage) {
                        item(key = "empty_cloud_items", span = { GridItemSpan(maxLineSpan) }) {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = when (quickMode) {
                                        "★" -> "Tap ★ on any sticker to save it to Favorites."
                                        "🕒" -> "Recently used stickers will appear here."
                                        else -> "No matching stickers found."
                                    },
                                    color = LumaColors.TextMuted,
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        if (subFolders.isNotEmpty()) {
                            items(
                                subFolders,
                                key = { "node_${it.fullPath}" },
                                span = { GridItemSpan(folderSpan) },
                                contentType = { "cloud_folder" }
                            ) { node ->
                                val nodeDone = remember(node.fullPath, dlState.downloadedRevision) {
                                    AssetCacheManager.isFolderNodeDownloaded(dlgCtx, node)
                                }
                                val nodeProg = AssetCacheManager.resolveNodeProgress(node, dlState.folderProgress)
                                CloudFolderCard(
                                    node = node,
                                    isDownloaded = nodeDone,
                                    progress = nodeProg,
                                    onOpenFolder = { currentFolderPath = node.pathSegments },
                                    onDownloadFolder = { AssetCacheManager.downloadFolderNode(dlgCtx, node) }
                                )
                            }
                        }
                        if (displayedCloudItems.isNotEmpty()) {
                            items(
                                displayedCloudItems,
                                key = { it.relPath },
                                span = { GridItemSpan(itemSpan) },
                                contentType = { "cloud_item" }
                            ) { item ->
                                val itemDownloaded = remember(item.relPath, dlState.downloadedRevision) {
                                    AssetCacheManager.isStickerDownloaded(dlgCtx, item.relPath)
                                }
                                val isActiveFetch = dlState.activeItemRelPath == item.relPath
                                Box(modifier = Modifier.aspectRatio(1f)) {
                                    CloudStickerThumbCard(
                                        thumbRelPath = item.thumbRelPath,
                                        relPath = item.relPath,
                                        isDownloadingItem = isActiveFetch,
                                        isDownloaded = itemDownloaded,
                                        onClick = {
                                            if (dlState.activeItemRelPath != null) return@CloudStickerThumbCard
                                            scope.launch {
                                                val localPath = AssetCacheManager.ensureStickerFile(dlgCtx, item)
                                                if (localPath != null) {
                                                    recordRecent(item.relPath)
                                                    val title = item.fileName.substringBeforeLast('.')
                                                    onPickItem(
                                                        AssetMediaItem(
                                                            id = item.relPath,
                                                            title = title,
                                                            thumbAssetPath = localPath,
                                                            fullAssetPath = localPath,
                                                            category = item.relPath.substringBeforeLast('/')
                                                        )
                                                    )
                                                } else {
                                                    Toast.makeText(dlgCtx, "Failed to download sticker", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    val isFav = item.relPath in favoriteIds
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(19.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x99000000))
                                            .clickable { toggleFavorite(item.relPath) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            if (isFav) "★" else "☆",
                                            color = if (isFav) Color(0xFFFACC15) else Color(0xFFCBD5E1),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (isShowingBundledFolderGrid) {
                if (bundledFolders.isEmpty()) {
                    item(key = "empty_folders", span = { GridItemSpan(maxLineSpan) }) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            Text("No folders available.", color = LumaColors.TextMuted, fontSize = 12.sp)
                        }
                    }
                } else {
                    items(bundledFolders, key = { "folder_${it.name}" }, span = { GridItemSpan(folderSpan) }, contentType = { "asset_folder" }) { folder ->
                        AssetFolderCard(
                            folder = folder,
                            onClick = { openBundledFolder = folder.name }
                        )
                    }
                }
            } else if (displayedBundledItems.isEmpty()) {
                item(key = "empty_items", span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (quickMode == "★") "Tap ★ on any asset to save it to Favorites."
                            else if (quickMode == "🕒") "Recently used assets will appear here."
                            else "No matching assets found.",
                            color = LumaColors.TextMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(displayedBundledItems, key = { it.id }, span = { GridItemSpan(itemSpan) }, contentType = { "asset_item" }) { item ->
                    Box(modifier = Modifier.aspectRatio(1f)) {
                        AsyncAssetThumbCard(
                            thumbAssetPath = item.thumbAssetPath,
                            onClick = {
                                recordRecent(item.id)
                                onPickItem(item)
                            },
                            modifier = Modifier.fillMaxSize(),
                            bgColor = Color(0xFF737B8C),
                            contentScale = ContentScale.Fit,
                            innerPadding = 8.dp,
                            cornerRadius = 10.dp
                        )
                        val isFav = item.id in favoriteIds
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(0x99000000))
                                .clickable { toggleFavorite(item.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (isFav) "★" else "☆",
                                color = if (isFav) Color(0xFFFACC15) else Color(0xFFCBD5E1),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showInternalDownloadsDialog) {
        DownloadedAssetsManagerDialog(
            onNavigateToFolder = { catId, segs ->
                internalNavReq = AssetNavigateRequest(catId, segs)
                showInternalDownloadsDialog = false
            },
            onOpenSettings = {
                showInternalDownloadsDialog = false
                showInternalSettingsDialog = true
            },
            onDismiss = { showInternalDownloadsDialog = false }
        )
    }

    if (showInternalSettingsDialog) {
        AssetCacheSettingsDialog(
            onOpenDownloadsManager = {
                showInternalSettingsDialog = false
                showInternalDownloadsDialog = true
            },
            onDismiss = { showInternalSettingsDialog = false }
        )
    }
}

@Composable
fun StickerEmojiBrowserDialog(
    typography: List<AssetMediaItem>,
    stickers: List<AssetMediaItem>,
    proStickers: List<AssetMediaItem>,
    onPickItem: (AssetMediaItem) -> Unit,
    onDismiss: () -> Unit,
    selectedImagePath: String? = null,
    selectedImageName: String? = null,
    onPickCustomSticker: (String, String) -> Unit = { _, _ -> },
    onPickDesignerIcon: (org.lumalab.app.assets.DesignerVectorIcon) -> Unit = {},
    initialFraction: Float = 0.62f,
    externalNavigateRequest: AssetNavigateRequest? = null,
    onOpenDownloadsManager: (() -> Unit)? = null,
    onOpenAssetSettings: (() -> Unit)? = null
) {
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat().coerceAtLeast(600f)
    var targetFraction by remember(initialFraction) { mutableFloatStateOf(initialFraction) }
    val sheetFraction by animateFloatAsState(
        targetValue = targetFraction.coerceIn(0.45f, 1.0f),
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "sticker_sheet_fraction"
    )
    val isFullScreen = sheetFraction >= 0.92f
    var showBackConfirm by remember { mutableStateOf(false) }
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var localNavReq by remember { mutableStateOf<AssetNavigateRequest?>(null) }

    RootFullScreenOverlay(
        onBack = {
            when {
                showSettingsSheet -> showSettingsSheet = false
                showDownloadsSheet -> showDownloadsSheet = false
                isFullScreen -> targetFraction = 0.62f
                else -> showBackConfirm = true
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(onClick = { showBackConfirm = true })
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(sheetFraction)
                    .clip(RoundedCornerShape(topStart = if (isFullScreen) 0.dp else 20.dp, topEnd = if (isFullScreen) 0.dp else 20.dp))
                    .background(Color(0xFF141824))
                    .border(1.dp, LumaColors.Divider, RoundedCornerShape(topStart = if (isFullScreen) 0.dp else 20.dp, topEnd = if (isFullScreen) 0.dp else 20.dp))
                    .clickable(enabled = false) {}
            ) {
                // Draggable Top Handle (Drag UP for Full Screen, DOWN for Half Screen / Close)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    when {
                                        targetFraction < 0.36f -> onDismiss()
                                        targetFraction > 0.78f -> targetFraction = 1.0f
                                        else -> targetFraction = 0.62f
                                    }
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    val delta = -dragAmount / (screenH * 2.2f)
                                    targetFraction = (targetFraction + delta).coerceIn(0.25f, 1.0f)
                                }
                            )
                        }
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF4B5563))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Asset Library", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF404040), RoundedCornerShape(7.dp))
                                .clickable {
                                    if (onOpenDownloadsManager != null) onOpenDownloadsManager()
                                    else showDownloadsSheet = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LumaLabIcons.Download, "Downloads Manager", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF404040), RoundedCornerShape(7.dp))
                                .clickable {
                                    if (onOpenAssetSettings != null) onOpenAssetSettings()
                                    else showSettingsSheet = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LumaLabIcons.SettingsGear, "Asset Settings", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        Text(
                            text = if (isFullScreen) "Half" else "Full",
                            color = LumaColors.AccentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1A2234))
                                .clickable { targetFraction = if (isFullScreen) 0.62f else 1.0f }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Box(modifier = Modifier.size(26.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                            PixelLabIcon(R.drawable.pl_cancel, "Close", LumaColors.TextSecondary, Modifier.size(14.dp))
                        }
                    }
                }
                FlatHDivider()
                AssetLibraryBrowserBody(
                    typography = typography,
                    stickers = stickers,
                    proStickers = proStickers,
                    onPickItem = onPickItem,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    selectedImagePath = selectedImagePath,
                    selectedImageName = selectedImageName,
                    onPickCustomSticker = onPickCustomSticker,
                    onPickDesignerIcon = onPickDesignerIcon,
                    externalNavigateRequest = localNavReq ?: externalNavigateRequest,
                    onOpenDownloadsManager = onOpenDownloadsManager ?: { showDownloadsSheet = true },
                    onOpenAssetSettings = onOpenAssetSettings ?: { showSettingsSheet = true }
                )
            }
        }
    }
    if (showDownloadsSheet) {
        DownloadedAssetsManagerDialog(
            onNavigateToFolder = { catId, segs ->
                localNavReq = AssetNavigateRequest(catId, segs)
                showDownloadsSheet = false
            },
            onOpenSettings = {
                showDownloadsSheet = false
                showSettingsSheet = true
            },
            onDismiss = { showDownloadsSheet = false }
        )
    }
    if (showSettingsSheet) {
        AssetCacheSettingsDialog(
            onOpenDownloadsManager = {
                showSettingsSheet = false
                showDownloadsSheet = true
            },
            onDismiss = { showSettingsSheet = false }
        )
    }
    if (showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showBackConfirm = false },
            onConfirmBack = {
                showBackConfirm = false
                onDismiss()
            }
        )
    }
}

@Composable
fun DownloadedAssetsManagerDialog(
    onNavigateToFolder: (categoryId: String, folderSegs: List<String>) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudCatalog by AssetCacheManager.catalog.collectAsState()
    val dlState by AssetCacheManager.downloadState.collectAsState()
    var snapshot by remember { mutableStateOf<org.lumalab.app.engine.DownloadedAssetsSnapshot?>(null) }
    var isScanning by remember { mutableStateOf(true) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var confirmClearAll by remember { mutableStateOf(false) }

    LaunchedEffect(dlState.downloadedRevision, cloudCatalog, refreshNonce) {
        isScanning = true
        AssetCacheManager.ensureCatalogLoadedAsync(ctx)
        snapshot = AssetCacheManager.loadDownloadedAssetsSnapshot(ctx)
        isScanning = false
    }

    RootFullScreenOverlay(onBack = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(LumaLabIcons.Download, "Downloads", tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Downloaded Assets", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onOpenSettings != null) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF404040), RoundedCornerShape(7.dp))
                                    .clickable { onOpenSettings() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LumaLabIcons.SettingsGear, "Settings", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF262626))
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            PixelLabIcon(R.drawable.pl_cancel, "Close", Color.White, Modifier.size(13.dp))
                        }
                    }
                }
                FlatHDivider()

                val snap = snapshot
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Storage Overview Header Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF171717))
                            .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = if (snap == null || isScanning) "Scanning local storage..." else "${snap.totalDownloadedStickers} Stickers Saved • ${AssetCacheManager.formatBytes(snap.totalStickersBytes)}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (snap != null) {
                                Text(
                                    text = "Thumb cache: ${AssetCacheManager.formatBytes(snap.tempThumbsCacheBytes)} • Custom: ${snap.customStickersCount} (${AssetCacheManager.formatBytes(snap.customStickersBytes)})",
                                    color = LumaColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF404040), RoundedCornerShape(6.dp))
                                    .clickable {
                                        AssetCacheManager.refreshCatalogForce(ctx)
                                        refreshNonce++
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LumaLabIcons.Refresh, "Refresh", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                            if ((snap?.totalStickersBytes ?: 0L) > 0L) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF3F1515))
                                        .border(1.dp, Color(0xFF991B1B), RoundedCornerShape(6.dp))
                                        .clickable { confirmClearAll = true }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Clear All", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    if (dlState.isDownloadingAll) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1A1A1A))
                                .border(1.dp, Color(0xFF333333), RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Downloading All Asset Packs... ${(dlState.downloadAllProgress * 100).roundToInt()}%",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            LinearProgressIndicator(
                                progress = { dlState.downloadAllProgress.coerceIn(0f, 1f) },
                                color = Color.White,
                                trackColor = Color(0xFF333333),
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }

                    val dlCats = snap?.categories.orEmpty()
                    if (!isScanning && dlCats.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF141414))
                                .border(1.dp, Color(0xFF282828), RoundedCornerShape(8.dp))
                                .padding(18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No cloud sticker packs downloaded yet.\nTap a category below or Download All to save offline packs.",
                                color = LumaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        dlCats.forEach { catSum ->
                            val cat = catSum.category
                            val catProg = dlState.categoryProgress[cat.id]
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF161616))
                                    .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${cat.name} (${catSum.downloadedCount}/${catSum.totalCount} stickers)",
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${catSum.downloadedFolders.size} folder(s) • ${AssetCacheManager.formatBytes(catSum.storageBytes)}",
                                            color = LumaColors.TextMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF262626))
                                                .clickable { onNavigateToFolder(cat.id, emptyList()) }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text("Open", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF262626))
                                                .clickable(enabled = catProg == null) {
                                                    AssetCacheManager.redownloadCategory(ctx, cat)
                                                }
                                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = if (catProg != null) "${(catProg * 100).roundToInt()}%" else "↻ Re-dl",
                                                color = Color(0xFFD4D4D4),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF3F1515))
                                                .clickable {
                                                    scope.launch {
                                                        AssetCacheManager.deleteDownloadedCategory(ctx, cat)
                                                        refreshNonce++
                                                    }
                                                }
                                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                        ) {
                                            Text("Delete", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                                FlatHDivider()
                                catSum.downloadedFolders.forEach { folderSum ->
                                    val fProg = dlState.folderProgress[folderSum.folder.id]
                                    val pathLabel = folderSum.folderSegs.joinToString(" › ").ifBlank { folderSum.folder.displayName }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF1F1F1F))
                                            .clickable { onNavigateToFolder(folderSum.categoryId, folderSum.folderSegs) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = pathLabel,
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${folderSum.downloadedCount}/${folderSum.totalCount} items • ${AssetCacheManager.formatBytes(folderSum.storageBytes)}",
                                                color = LumaColors.TextMuted,
                                                fontSize = 9.5.sp
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(Color(0xFF2B2B2B))
                                                    .clickable { onNavigateToFolder(folderSum.categoryId, folderSum.folderSegs) }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            ) {
                                                Text("Open", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(Color(0xFF2B2B2B))
                                                    .clickable(enabled = fProg == null) {
                                                        AssetCacheManager.redownloadFolder(ctx, folderSum.folder)
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            ) {
                                                Text(
                                                    text = if (fProg != null) "${(fProg * 100).roundToInt()}%" else "↻",
                                                    color = Color(0xFFD4D4D4),
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(Color(0xFF451A1A))
                                                    .clickable {
                                                        scope.launch {
                                                            AssetCacheManager.deleteDownloadedFolder(ctx, folderSum.folder)
                                                            refreshNonce++
                                                        }
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            ) {
                                                Text("✕", color = Color(0xFFFCA5A5), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Cloud categories not yet fully downloaded
                    val availableCats = cloudCatalog?.categories.orEmpty().filter { c ->
                        !AssetCacheManager.isCategoryDownloaded(ctx, c)
                    }
                    if (availableCats.isNotEmpty()) {
                        Text(
                            "Available Cloud Packs",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        availableCats.forEach { cat ->
                            val prog = dlState.categoryProgress[cat.id]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF141414))
                                    .border(1.dp, Color(0xFF262626), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cat.name, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${cat.totalCount} stickers • ${AssetCacheManager.formatBytes(cat.categoryZipBytes)}",
                                        color = LumaColors.TextMuted,
                                        fontSize = 9.8.sp
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF262626))
                                            .clickable { onNavigateToFolder(cat.id, emptyList()) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Browse", color = Color(0xFFD4D4D4), fontSize = 10.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF262626))
                                            .border(1.dp, Color(0xFF525252), RoundedCornerShape(6.dp))
                                            .clickable(enabled = prog == null) {
                                                AssetCacheManager.downloadCategoryPack(ctx, cat)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (prog != null) "${(prog * 100).roundToInt()}%" else "↓ Save",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FlatHDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (cloudCatalog != null && !dlState.isDownloadingAll && !AssetCacheManager.areAllCategoriesDownloaded(ctx)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF525252), RoundedCornerShape(6.dp))
                                .clickable { AssetCacheManager.downloadAllCategories(ctx) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("↓ Download All Packs", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Text(
                        text = "DONE",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    if (confirmClearAll) {
        BackConfirmAlertDialog(
            title = "Confirmation :",
            message = "Delete all downloaded sticker packs from device storage?",
            confirmLabel = "DELETE ALL",
            cancelLabel = "CANCEL",
            onDismissCancel = { confirmClearAll = false },
            onConfirmBack = {
                confirmClearAll = false
                scope.launch {
                    AssetCacheManager.clearAllDownloadedAssets(ctx)
                    refreshNonce++
                }
            }
        )
    }
}

@Composable
fun AssetCacheSettingsDialog(
    onOpenDownloadsManager: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val autoDownloadOn by AssetCacheManager.autoDownloadEnabled.collectAsState()
    val wifiOnlyOn by AssetCacheManager.wifiOnlyAutoDownload.collectAsState()
    val dlState by AssetCacheManager.downloadState.collectAsState()
    var snapshot by remember { mutableStateOf<org.lumalab.app.engine.DownloadedAssetsSnapshot?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(dlState.downloadedRevision, refreshNonce) {
        AssetCacheManager.initPreferencesAsync(ctx)
        snapshot = AssetCacheManager.loadDownloadedAssetsSnapshot(ctx)
    }

    RootFullScreenOverlay(onBack = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LumaLabIcons.SettingsGear, "Settings", tint = Color.White, modifier = Modifier.size(17.dp))
                        Text("Asset & Cache Settings", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier.size(26.dp).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelLabIcon(R.drawable.pl_cancel, "Close", Color.White, Modifier.size(13.dp))
                    }
                }
                FlatHDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Auto-Download Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF171717))
                            .border(1.dp, Color(0xFF2D2D2D), RoundedCornerShape(8.dp))
                            .clickable { AssetCacheManager.setAutoDownloadEnabled(ctx, !autoDownloadOn) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Background Auto-Download", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("Save sticker packs automatically when idle", color = LumaColors.TextMuted, fontSize = 10.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (autoDownloadOn) Color.White else Color(0xFF262626))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (autoDownloadOn) "ON" else "OFF",
                                color = if (autoDownloadOn) Color(0xFF121212) else Color(0xFF94A3B8),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Wi-Fi Only Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF171717))
                            .border(1.dp, Color(0xFF2D2D2D), RoundedCornerShape(8.dp))
                            .clickable { AssetCacheManager.setWifiOnlyAutoDownload(ctx, !wifiOnlyOn) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wi-Fi / Unmetered Only", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("Pause background pack downloads on cellular data", color = LumaColors.TextMuted, fontSize = 10.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (wifiOnlyOn) Color.White else Color(0xFF262626))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (wifiOnlyOn) "ON" else "OFF",
                                color = if (wifiOnlyOn) Color(0xFF121212) else Color(0xFF94A3B8),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Storage Info & Cache Clear
                    val snap = snapshot
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF171717))
                            .border(1.dp, Color(0xFF2D2D2D), RoundedCornerShape(8.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Local Cache & Storage", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (snap == null) "Calculating sizes..." else "Downloaded Stickers: ${AssetCacheManager.formatBytes(snap.totalStickersBytes)} (${snap.totalDownloadedStickers} items)",
                            color = Color(0xFFD4D4D4),
                            fontSize = 11.sp
                        )
                        Text(
                            text = if (snap == null) "Temp Thumbs Cache: ..." else "Temp Thumbs Cache: ${AssetCacheManager.formatBytes(snap.tempThumbsCacheBytes)}",
                            color = LumaColors.TextMuted,
                            fontSize = 11.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF404040), RoundedCornerShape(6.dp))
                                    .clickable {
                                        scope.launch {
                                            AssetCacheManager.clearTempThumbsCache(ctx)
                                            refreshNonce++
                                            Toast.makeText(ctx, "Cleared thumbnail cache", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Clear Thumb Cache", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF404040), RoundedCornerShape(6.dp))
                                    .clickable {
                                        AssetCacheManager.refreshCatalogForce(ctx)
                                        Toast.makeText(ctx, "Refreshing catalog...", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Refresh Catalog", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (onOpenDownloadsManager != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF262626))
                                    .border(1.dp, Color(0xFF525252), RoundedCornerShape(6.dp))
                                    .clickable { onOpenDownloadsManager() }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Open Downloaded Assets Manager", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                FlatHDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "DONE",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BackgroundGalleryDialog(
    backgrounds: List<AssetMediaItem>,
    onPickBackground: (AssetMediaItem) -> Unit,
    onPickCustomImage: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val dlgCtx = LocalContext.current
    val autoDownloadOn by AssetCacheManager.autoDownloadEnabled.collectAsState()
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = remember(backgrounds) {
        val cats = backgrounds.map { it.category }.distinct().filter { it != "General" && it.isNotBlank() }.sorted()
        listOf("All") + cats
    }
    val filtered = remember(backgrounds, selectedCategory) {
        if (selectedCategory == "All") backgrounds
        else backgrounds.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 580.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Studio Backgrounds (${filtered.size})", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (autoDownloadOn) Color(0xFF262626) else Color(0xFF141414))
                                .border(1.dp, if (autoDownloadOn) Color.White else Color(0xFF333333), RoundedCornerShape(8.dp))
                                .clickable { AssetCacheManager.setAutoDownloadEnabled(dlgCtx, !autoDownloadOn) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (autoDownloadOn) "Auto: ON" else "Auto: OFF",
                                color = if (autoDownloadOn) Color.White else Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (onPickCustomImage != null) {
                            PixelLabFlatButton("Gallery", false, icon = LumaLabIcons.Image, onClick = onPickCustomImage)
                        }
                        Box(modifier = Modifier.size(26.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                            PixelLabIcon(R.drawable.pl_cancel, "Close", LumaColors.TextSecondary, Modifier.size(14.dp))
                        }
                    }
                }
                FlatHDivider()
                if (categories.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            val active = selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (active) LumaColors.StudioActive else Color(0xFF181818))
                                    .border(1.dp, if (active) LumaColors.StudioActiveBorder else Color(0xFF2E2E2E), RoundedCornerShape(16.dp))
                                    .clickable { selectedCategory = cat }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = cat,
                                    color = if (active) Color.White else Color(0xFFCBD5E1),
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }, contentType = { "bg_item" }) { item ->
                        AsyncAssetThumbCard(
                            thumbAssetPath = item.thumbAssetPath,
                            onClick = { onPickBackground(item) },
                            modifier = Modifier.aspectRatio(0.85f),
                            bgColor = Color(0xFF1B202E),
                            contentScale = ContentScale.Crop,
                            cornerRadius = 10.dp
                        )
                    }
                }
                PixelLabDialogActions(cancelLabel = "CLOSE", okLabel = "DONE", onCancel = onDismiss, onOk = onDismiss)
            }
        }
    }
}

@Composable
fun TextStylesBrowserDialog(
    styles: List<PlabTextStyle>,
    userStyles: List<PlabTextStyle> = emptyList(),
    onPickStyle: (PlabTextStyle) -> Unit,
    onDeleteUserStyle: (PlabTextStyle) -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(if (userStyles.isNotEmpty()) 0 else 1) }
    val shownList = if (activeTab == 0) userStyles else styles

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 580.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Styles", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Box(modifier = Modifier.size(26.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                        PixelLabIcon(R.drawable.pl_cancel, "Close", LumaColors.TextSecondary, Modifier.size(14.dp))
                    }
                }
                FlatHDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PixelLabFlatButton("My Styles (${userStyles.size})", activeTab == 0, Modifier.weight(1f), icon = LumaLabIcons.Save) {
                        activeTab = 0
                    }
                    PixelLabFlatButton("Sample (${styles.size})", activeTab == 1, Modifier.weight(1f), iconRes = R.drawable.pl_controls_text_styles) {
                        activeTab = 1
                    }
                }
                if (shownList.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No saved styles yet.\nUse Tab 2 -> styles -> Save to save your custom text style to My Styles.",
                            color = LumaColors.TextMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(shownList, key = { "${activeTab}_${it.id}" }, contentType = { "text_style" }) { st ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1.25f)
                                    .background(LumaColors.RowBg)
                                    .border(1.dp, LumaColors.Divider)
                                    .clickable { onPickStyle(st) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (st.thumbAssetPath != null) {
                                    AsyncAssetThumbCard(
                                        thumbAssetPath = st.thumbAssetPath,
                                        onClick = { onPickStyle(st) },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(st.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                if (st.isUserStyle) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(22.dp)
                                            .background(Color(0xAA000000))
                                            .clickable { onDeleteUserStyle(st) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PixelLabIcon(R.drawable.pl_controls_delete, "Delete Style", LumaColors.Danger, Modifier.size(12.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                PixelLabDialogActions(cancelLabel = "CLOSE", okLabel = "DONE", onCancel = onDismiss, onOk = onDismiss)
            }
        }
    }
}

@Composable
fun AsyncAssetThumbCard(
    thumbAssetPath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bgColor: Color = Color(0xFF8A8A8A),
    contentScale: ContentScale = ContentScale.Crop,
    innerPadding: Dp = 0.dp,
    cornerRadius: Dp = 0.dp
) {
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = thumbAssetPath) {
        value = BundledAssetManager.getThumbnailBitmap(thumbAssetPath, 180)
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, LumaColors.Divider, shape)
            .clickable(onClick = onClick)
            .padding(innerPadding),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bmp
        if (loaded != null && !loaded.isRecycled) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun StorageFilePickerDialog(
    onPickFile: (java.io.File) -> Unit,
    onLaunchSystemPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val rootDir = remember { android.os.Environment.getExternalStorageDirectory() }
    val defaultStart = remember {
        val llDir = PixelLabStorage.LUMALAB_ROOT_DIR
        val plDir = PixelLabStorage.PIXELLAB_ROOT_DIR
        when {
            llDir.exists() && llDir.isDirectory -> llDir
            plDir.exists() && plDir.isDirectory -> plDir
            else -> rootDir
        }
    }
    var currentDir by remember { mutableStateOf(defaultStart) }
    var searchQuery by remember { mutableStateOf("") }

    val entries by produceState<List<java.io.File>>(
        initialValue = emptyList(),
        key1 = currentDir,
        key2 = searchQuery
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val list = currentDir.listFiles()?.toList().orEmpty()
                val filtered = list.filter { f ->
                    val low = f.name.lowercase()
                    if (low.startsWith(".") || low.startsWith("staged_") || low.endsWith(".apk") || low.endsWith(".tmp")) return@filter false
                    val matchesName = searchQuery.isBlank() || f.name.contains(searchQuery, ignoreCase = true)
                    if (f.isDirectory) matchesName
                    else {
                        matchesName && (
                            low.endsWith(".llp") || low.endsWith(".luma") || low.endsWith(".lb") || low.endsWith(".lumalab") ||
                            low.endsWith(".plp") || low.endsWith(".plab") || low.endsWith(".pst") ||
                            low.endsWith(".pptx") || low.endsWith(".ppsx") || low.endsWith(".potx") || low.endsWith(".odp") ||
                            low.endsWith(".docx") || low.endsWith(".rtf") || low.endsWith(".txt") ||
                            low.endsWith(".pdf") || low.endsWith(".psd") || low.endsWith(".psb") ||
                            low.endsWith(".ai") || low.endsWith(".svg") || low.endsWith(".eps") || low.endsWith(".cdr") ||
                            low.endsWith(".heic") || low.endsWith(".heif") || low.endsWith(".tiff") || low.endsWith(".tif") ||
                            low.endsWith(".webp") || low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") ||
                            low == "lumalab_ext.json" || low == "project.json"
                        )
                    }
                }
                filtered.sortedWith(compareBy<java.io.File>({ !it.isDirectory }, { it.name.lowercase() }))
            }.getOrDefault(emptyList())
        }
    }

    LumaFullScreenScaffoldOverlay(
        onBack = onDismiss,
        confirmOnBack = true,
        containerColor = LumaColors.PureBlack,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(LumaColors.PureBlack)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1A1A1A))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LumaLabIcons.FolderIcon, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Import File (.llp / .plp / .pptx / .docx / .pdf / .psd / .svg...)", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PixelLabFlatButton("System Picker", false, icon = LumaLabIcons.FolderIcon) {
                            onLaunchSystemPicker()
                        }
                        Box(modifier = Modifier.size(28.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                            PixelLabIcon(R.drawable.pl_cancel, "Close", Color.White, Modifier.size(15.dp))
                        }
                    }
                }
                FlatHDivider()
                // Quick folder breadcrumbs: /pixellab, Internal, Download
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF111111))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val llDir = PixelLabStorage.LUMALAB_ROOT_DIR
                    val plDir = PixelLabStorage.PIXELLAB_ROOT_DIR
                    val dlDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                        ?.takeIf { it.exists() } ?: java.io.File(rootDir, "Download")
                    PixelLabFlatButton("LumaLab", currentDir.absolutePath == llDir.absolutePath) {
                        if (llDir.exists()) currentDir = llDir
                    }
                    PixelLabFlatButton("pixellab", currentDir.absolutePath == plDir.absolutePath) {
                        if (plDir.exists()) currentDir = plDir
                    }
                    PixelLabFlatButton("Download", currentDir.absolutePath == dlDir.absolutePath) {
                        if (dlDir.exists()) currentDir = dlDir
                    }
                    PixelLabFlatButton("Internal", currentDir.absolutePath == rootDir.absolutePath) {
                        currentDir = rootDir
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LumaColors.PureBlack)
                .imePadding()
        ) {

            // Path bar + Up button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141414))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val canGoUp = currentDir.absolutePath != rootDir.absolutePath && currentDir.parentFile != null
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(LumaColors.SubtleBox)
                        .border(1.dp, LumaColors.Divider)
                        .clickable(enabled = canGoUp) { currentDir.parentFile?.let { currentDir = it } },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LumaLabIcons.ArrowLeft, "Up", tint = if (canGoUp) Color.White else LumaColors.TextMuted, modifier = Modifier.size(15.dp))
                }
                Text(
                    text = currentDir.absolutePath,
                    color = Color(0xFFCCCCCC),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Search files...
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .height(38.dp)
                    .background(LumaColors.RowBg)
                    .border(1.dp, LumaColors.Divider)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PixelLabIcon(R.drawable.pl_search_24, "Search", LumaColors.TextMuted, Modifier.size(15.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) Text("Search files...", color = LumaColors.TextMuted, fontSize = 12.sp)
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(LumaColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(LumaLabIcons.Close, "Clear", tint = Color.White, modifier = Modifier.size(15.dp).clickable { searchQuery = "" })
                }
            }

            if (entries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("No supported design or document files visible here.", color = LumaColors.TextMuted, fontSize = 12.sp)
                        PixelLabFlatButton("Browse with System Picker", true, icon = LumaLabIcons.FolderIcon) {
                            onLaunchSystemPicker()
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(entries, key = { it.absolutePath }, contentType = { if (it.isDirectory) "dir" else "file" }) { f ->
                        val isProjectFolder = f.isDirectory && (java.io.File(f, "data.plab").exists() || java.io.File(f, "lumalab_ext.json").exists())
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LumaColors.RowBg)
                                .border(1.dp, if (isProjectFolder) Color(0xFF737373) else LumaColors.Divider)
                                .clickable {
                                    if (isProjectFolder) {
                                        onPickFile(f)
                                    } else if (f.isDirectory) {
                                        currentDir = f
                                    } else {
                                        onPickFile(f)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (f.isDirectory) LumaLabIcons.FolderIcon else LumaLabIcons.FileDoc,
                                contentDescription = null,
                                tint = if (isProjectFolder) Color.White else if (f.isDirectory) Color(0xFFFBBF24) else Color(0xFFE5E5E5),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = f.name,
                                color = Color.White,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isProjectFolder) {
                                Text(
                                    text = "OPEN",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .background(Color(0xFF262626))
                                        .border(1.dp, Color(0xFF737373))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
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
fun GridSettingsDialog(
    initialH: Int,
    initialV: Int,
    initialHapticSnap: Boolean = true,
    onToggleHapticSnap: () -> Unit = {},
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    var hText by remember(initialH) { mutableStateOf(initialH.toString()) }
    var vText by remember(initialV) { mutableStateOf(initialV.toString()) }
    var hapticSnap by remember(initialHapticSnap) { mutableStateOf(initialHapticSnap) }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF181818))
                    .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = "Grid Settings",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(14.dp)
                )
                FlatHDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CrispDarkNumericField(
                        value = hText,
                        onValueChange = { hText = it.filter { c -> c.isDigit() } },
                        label = "Number of horizontal guides"
                    )
                    CrispDarkNumericField(
                        value = vText,
                        onValueChange = { vText = it.filter { c -> c.isDigit() } },
                        label = "Number of vertical guides"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF202020))
                            .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(8.dp))
                            .clickable {
                                hapticSnap = !hapticSnap
                                onToggleHapticSnap()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Haptic tick on magnet / angle snap", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (hapticSnap) "ON" else "OFF",
                            color = if (hapticSnap) Color.White else Color(0xFF9E9E9E),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                PixelLabDialogActions(
                    onCancel = onDismiss,
                    onOk = { onConfirm(hText.toIntOrNull() ?: initialH, vText.toIntOrNull() ?: initialV) }
                )
            }
        }
    }
}

@Composable
private fun CrispDarkNumericField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1E222B))
                .border(1.dp, Color.White.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun GuidePositionDialog(
    initialFraction: Float,
    isHorizontal: Boolean,
    onLiveMove: (Float) -> Unit,
    onDismissCancel: () -> Unit,
    onConfirmOk: () -> Unit
) {
    var curFraction by remember(initialFraction) { mutableFloatStateOf(initialFraction.coerceIn(0f, 1f)) }
    var editingText by remember { mutableStateOf(false) }
    var inputStr by remember(initialFraction) {
        mutableStateOf((initialFraction.coerceIn(0f, 1f) * 100f).roundToInt().toString())
    }

    fun applyPercent(pct: Float) {
        val clamped = pct.coerceIn(0f, 100f)
        val frac = clamped / 100f
        curFraction = frac
        inputStr = clamped.roundToInt().toString()
        onLiveMove(frac)
    }

    fun cancelAndRestore() {
        onLiveMove(initialFraction.coerceIn(0f, 1f))
        onDismissCancel()
    }

    // Transparent non-dimming backdrop (dimAmount = 0f equivalent) so the canvas stays 100% bright!
    RootFullScreenOverlay(onBack = ::cancelAndRestore, confirmOnBack = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 92.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xF212151C))
                    .border(1.dp, Color(0xFF333A4A), RoundedCornerShape(12.dp))
                    .clickable(enabled = false, onClick = {})
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isHorizontal) "Horizontal Guide" else "Vertical Guide",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "position :",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (editingText) {
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1E222B))
                                    .border(1.dp, Color.White, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                BasicTextField(
                                    value = inputStr,
                                    onValueChange = { s ->
                                        val clean = s.filter { it.isDigit() }.take(3)
                                        inputStr = clean
                                        clean.toFloatOrNull()?.let { v ->
                                            val clamped = v.coerceIn(0f, 100f)
                                            curFraction = clamped / 100f
                                            onLiveMove(curFraction)
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    cursorBrush = SolidColor(Color.White),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1E222B))
                                    .border(1.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                    .clickable {
                                        inputStr = (curFraction * 100f).roundToInt().toString()
                                        editingText = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${(curFraction * 100f).roundToInt()}%",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // - / Slider (0%..100%) / +
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1E222B))
                            .border(1.dp, Color(0xFF333A4A), RoundedCornerShape(6.dp))
                            .clickable {
                                editingText = false
                                applyPercent((curFraction * 100f).roundToInt() - 1f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.Minus, "Decrease", tint = Color.White, modifier = Modifier.size(16.dp))
                    }

                    androidx.compose.material3.Slider(
                        value = curFraction * 100f,
                        onValueChange = { pct ->
                            editingText = false
                            applyPercent(pct)
                        },
                        valueRange = 0f..100f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = Color(0xFFFACC15),
                            activeTrackColor = Color(0xFFFACC15),
                            inactiveTrackColor = Color(0xFF333A4A)
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1E222B))
                            .border(1.dp, Color(0xFF333A4A), RoundedCornerShape(6.dp))
                            .clickable {
                                editingText = false
                                applyPercent((curFraction * 100f).roundToInt() + 1f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LumaLabIcons.Add, "Increase", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }

                FlatHDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CANCEL",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { cancelAndRestore() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "OK",
                        color = LumaColors.AccentBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable(onClick = onConfirmOk)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

private data class QuoteEntry(
    val text: String,
    val author: String,
    val language: String,
    val category: String
)

private val BuiltInQuotesLibrary = listOf(
    QuoteEntry("Design is intelligence made visible.", "Alina Wheeler", "English", "Motivation"),
    QuoteEntry("Create with clarity, craft with precision.", "LumaLab", "English", "Inspiration"),
    QuoteEntry("Simplicity is the ultimate sophistication.", "Leonardo da Vinci", "English", "Inspiration"),
    QuoteEntry("Success is the sum of small efforts repeated day in and day out.", "Robert Collier", "English", "Success"),
    QuoteEntry("A true friend is someone who is there for you when they would rather be anywhere else.", "Len Wein", "English", "Friendship"),
    QuoteEntry("Happiness is not something ready made. It comes from your own actions.", "Dalai Lama", "English", "Happiness"),
    QuoteEntry("Positive anything is better than negative nothing.", "Elbert Hubbard", "English", "Positivity"),
    QuoteEntry("Make it simple, but significant.", "Don Draper", "English", "Success"),
    QuoteEntry("Every pixel tells a story.", "LumaLab", "English", "Motivation"),
    QuoteEntry("Dream big, start small, act now.", "Robin Sharma", "English", "Motivation"),
    QuoteEntry("സ്വപ്നങ്ങൾ യാഥാർത്ഥ്യമാക്കാൻ കഠിനാധ്വാനം ചെയ്യുക.", "Malayalam", "Malayalam", "Motivation"),
    QuoteEntry("വിജയം എന്നത് നിരന്തരമായ പരിശ്രമത്തിന്റെ ഫലമാണ്.", "Malayalam", "Malayalam", "Success"),
    QuoteEntry("സന്തോഷം നമ്മുടെ ഉള്ളിൽ തന്നെയാണ്.", "Malayalam", "Malayalam", "Happiness"),
    QuoteEntry("നല്ല സൗഹൃദം ജീവിതത്തിലെ ഏറ്റവും വലിയ സമ്പത്താണ്.", "Malayalam", "Malayalam", "Friendship"),
    QuoteEntry("നല്ല ചിന്തകൾ നല്ല നാളേയ്ക്ക് വഴികാട്ടിയാകും.", "Malayalam", "Malayalam", "Positivity"),
    QuoteEntry("الإبداع هو الذكاء وهو يستمتع.", "أينشتاين", "Arabic", "Inspiration"),
    QuoteEntry("النجاح لا يأتي صدفة بل بالعمل المستمر.", "حكمة عربية", "Arabic", "Success"),
    QuoteEntry("السعادة قرار ينبع من الداخل.", "حكمة عربية", "Arabic", "Happiness"),
    QuoteEntry("الصداقة الحقيقية كنز لا يفنى.", "حكمة عربية", "Arabic", "Friendship"),
    QuoteEntry("تفاءلوا بالخير تجدوه.", "حكمة عربية", "Arabic", "Positivity"),
    QuoteEntry("सफलता हमेशा छोटे प्रयासों से शुरू होती है।", "Hindi", "Hindi", "Success"),
    QuoteEntry("मुस्कुराहट सबसे खूबसूरत आभूषण है।", "Hindi", "Hindi", "Happiness"),
    QuoteEntry("सकारात्मक सोच जीवन को बदल देती है।", "Hindi", "Hindi", "Positivity")
)

@Composable
fun QuotesPickerDialog(
    onPickQuote: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val languages = listOf("English", "Malayalam", "Arabic", "Hindi")
    val categories = listOf("All", "Motivation", "Success", "Friendship", "Happiness", "Inspiration", "Positivity")
    var selectedLang by remember { mutableStateOf("English") }
    var selectedCat by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }

    val filtered = remember(selectedLang, selectedCat, query) {
        BuiltInQuotesLibrary.filter { q ->
            q.language == selectedLang &&
                (selectedCat == "All" || q.category == selectedCat) &&
                (query.isBlank() || q.text.contains(query, ignoreCase = true) || q.author.contains(query, ignoreCase = true))
        }
    }

    LumaFullScreenScaffoldOverlay(
        onBack = onDismiss,
        confirmOnBack = true,
        containerColor = LumaColors.PureBlack,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(LumaColors.PureBlack)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1A1A1A))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LumaLabIcons.QuoteMark, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text("Quotes", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(modifier = Modifier.size(30.dp).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                        PixelLabIcon(R.drawable.pl_cancel, "Close", Color.White, Modifier.size(16.dp))
                    }
                }
                FlatHDivider()
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LumaColors.PureBlack)
                .imePadding()
        ) {

            // Search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .height(40.dp)
                    .background(Color(0xFF1E1E1E))
                    .border(1.dp, Color(0xFF3A3A3A))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PixelLabIcon(R.drawable.pl_search_24, "Search", Color(0xFFCCCCCC), Modifier.size(16.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search quotes...", color = Color(0xFF999999), fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        LumaLabIcons.Close,
                        "Clear",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp).clickable { query = "" }
                    )
                }
            }

            // Style Language filter chips (high contrast #262626 active fill, #FFFFFF text & border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.forEach { lang ->
                    val active = selectedLang == lang
                    Row(
                        modifier = Modifier
                            .background(if (active) Color(0xFF262626) else Color(0xFF1A1A1A))
                            .border(1.2.dp, if (active) Color.White else Color(0xFF444444))
                            .clickable { selectedLang = lang }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            LumaLabIcons.Font,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(lang, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }

            // Category filter chips (high contrast)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    val active = selectedCat == cat
                    Row(
                        modifier = Modifier
                            .background(if (active) Color(0xFF143D28) else Color(0xFF2C2C2C))
                            .border(1.2.dp, if (active) Color(0xFF4CAF50) else Color(0xFF444444))
                            .clickable { selectedCat = cat }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            LumaLabIcons.QuoteMark,
                            null,
                            tint = if (active) Color(0xFF4CAF50) else Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(cat, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }

            FlatHDivider()

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { "${it.language}_${it.category}_${it.text.hashCode()}" }, contentType = { "quote_item" }) { q ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1C1C1C))
                            .border(1.dp, Color(0xFF383838))
                            .clickable { onPickQuote(q.text) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(q.text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("— ${q.author}", color = Color(0xFFBBBBBB), fontSize = 11.sp)
                            Text(q.category, color = Color(0xFFD4D4D4), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutLumaLabDialog(
    onCheckForUpdates: (() -> Unit)? = null,
    autoCheckUpdatesEnabled: Boolean = true,
    isCheckingUpdates: Boolean = false,
    updateCheckStatusText: String = "",
    onToggleAutoCheckUpdates: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 580.dp)) {
                Text(
                    "About LumaLab",
                    color = Color.White,
                    fontSize = 16.sp,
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
                    Text(
                        "LumaLab v${org.lumalab.app.BuildConfig.VERSION_NAME} • By shamil-ai",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Mobile-First, Offline-Capable Graphic Design, Typography & Vector Studio for Android.",
                        color = LumaColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    Text(
                        "MIT Open Source • Zero Watermarks • 100% Local Processing",
                        color = LumaColors.AccentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "OpenCV 4.10.0 Engine: ${if (LumaLabApplication.isOpenCvReady) "Active (ARM64)" else "Fallback"}",
                        color = LumaColors.TextMuted,
                        fontSize = 11.sp
                    )

                    FlatHDivider()
                    Text(
                        "Why LumaLab — Our Promise",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "• 100% Offline-First Studio: Multi-layer canvas rendering, OpenCV adjustments, ML Kit segmentation, SVG vectorization, and Tesseract OCR run locally on your device.\n" +
                            "• Zero Watermarks & Zero Paywalls: Export clean high-resolution PNG, JPG, WEBP, PDF (DeviceCMYK), SVG, EPS, AI, PSD, PSB, and .plp / .lb projects.\n" +
                            "• Script-Respectful Typography: Purpose-built shaping and line breaking for Malayalam, Arabic (RTL), Indic, and Latin scripts.",
                        color = LumaColors.TextSecondary,
                        fontSize = 11.sp
                    )

                    FlatHDivider()
                    Text(
                        "Key Features",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "• Multi-Format Project Browser (.lb, .plp, .psd, .psb, .ai, .eps, .svg) with fast RGB_565 thumbnail caching.\n" +
                            "• Shape & 3-State Bezier Pen Tool (Sharp Corner → Smooth Curve → Independent Corner).\n" +
                            "• Magazine Text Wrap & Custom Font Library (★ Favorites, MY FONTS, RECENT).\n" +
                            "• Hybrid Alpha PNG Hit-Testing & 60 FPS Zero-Blink Rendering.",
                        color = LumaColors.TextSecondary,
                        fontSize = 11.sp
                    )

                    FlatHDivider()
                    Text(
                        "Creator & Studio — Grafyxora",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Muhammed Shamil VT — Freelance Graphic Designer based in Thathoor, Mavoor, Kozhikode. Founder of Grafyxora & Criovibe.",
                        color = LumaColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        "3+ Years Exp. • 60+ Projects • Malayalam, English & Arabic\n" +
                            "Specializing in brand identity, logos, posters, campaigns, banners, menus, and YouTube thumbnails.",
                        color = LumaColors.TextMuted,
                        fontSize = 11.sp
                    )

                    FlatHDivider()
                    Text(
                        "Portfolio: grafyxora-shamil.vercel.app",
                        color = LumaColors.AccentBlue,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            runCatching { uriHandler.openUri("https://grafyxora-shamil.vercel.app/") }
                        }
                    )
                    Text(
                        "GitHub: github.com/shamil-ai/LumaLab",
                        color = LumaColors.AccentBlue,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            runCatching { uriHandler.openUri("https://github.com/shamil-ai/LumaLab") }
                        }
                    )

                    FlatHDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF141821))
                            .border(1.dp, Color(0xFF263042), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Installed: v${org.lumalab.app.BuildConfig.VERSION_NAME} (Build ${org.lumalab.app.BuildConfig.VERSION_CODE})",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isCheckingUpdates) {
                                    "Status: Checking for updates..."
                                } else {
                                    "Status: ${updateCheckStatusText.ifBlank { "Ready" }}"
                                },
                                color = if (isCheckingUpdates) Color.White else LumaColors.TextMuted,
                                fontSize = 10.5.sp
                            )
                        }
                        if (onToggleAutoCheckUpdates != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (autoCheckUpdatesEnabled) Color(0xFF262626)
                                        else Color(0xFF1A1A1A)
                                    )
                                    .border(
                                        1.dp,
                                        if (autoCheckUpdatesEnabled) Color(0xFF737373) else Color(0xFF333333),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onToggleAutoCheckUpdates() }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (autoCheckUpdatesEnabled) "Auto-Check: ON" else "Auto-Check: OFF",
                                    color = if (autoCheckUpdatesEnabled) Color.White else Color(0xFF94A3B8),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    FlatHDivider()
                    DeveloperUpdateContactCard()
                }
                FlatHDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onCheckForUpdates != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                                .clickable(enabled = !isCheckingUpdates) {
                                    onCheckForUpdates()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isCheckingUpdates) "Checking…" else "Check for Updates",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row(
                        modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        PixelLabIcon(R.drawable.pl_done, null, LumaColors.AccentBlue, Modifier.size(14.dp))
                        Text(
                            "OK",
                            color = LumaColors.AccentBlue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SaveProjectDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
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
                Text("Save Project (.lb)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                FlatHDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    PixelLabUnderlinedField(value = name, onValueChange = { name = it }, label = "Project Name")
                }
                PixelLabDialogActions(cancelLabel = "CANCEL", okLabel = "SAVE", onCancel = onDismiss, onOk = { onConfirm(name) })
            }
        }
    }
}

@Composable
fun SaveLlpDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSaveToDownloads: (String) -> Unit,
    onSaveViaSaf: (String) -> Unit,
    onShareLlp: (String) -> Unit
) {
    var name by remember(initialName) {
        mutableStateOf(initialName.trim().ifBlank { "LumaLab_Project" }.removeSuffix(".llp"))
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(modifier = Modifier.heightIn(max = 560.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Save as .llp", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Portable LumaLab bundle with all images, backgrounds & fonts",
                        color = LumaColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
                FlatHDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PixelLabUnderlinedField(
                        value = name,
                        onValueChange = { name = it },
                        label = "File Name (.llp)"
                    )
                    Text(
                        text = "Saves as ${name.trim().ifBlank { "LumaLab_Project" }.removeSuffix(".llp")}.llp into Downloads/LumaLab/ or any folder via SAF.",
                        color = LumaColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF262626))
                                .border(1.dp, Color(0xFF737373), RoundedCornerShape(6.dp))
                                .clickable { onSaveToDownloads(name) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("SAVE TO DOWNLOADS", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF1A1A1A))
                                .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(6.dp))
                                .clickable { onSaveViaSaf(name) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("SAF...", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color.White, RoundedCornerShape(6.dp))
                            .clickable { onShareLlp(name) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Share, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("SHARE .LLP (WhatsApp / Drive / Telegram)", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                FlatHDivider()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(LumaColors.PureBlack)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text("CANCEL", color = LumaColors.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private enum class ImageSizeUnit(val label: String) {
    PIXEL("Pixel (px)"),
    INCH("Inch"),
    CM("CM"),
    MM("MM")
}

private data class ImageSizePresetOption(val title: String, val w: Int?, val h: Int?)

private val ImageSizePresets = listOf(
    ImageSizePresetOption("Custom", null, null),
    ImageSizePresetOption("Square (1:1)", 1080, 1080),
    ImageSizePresetOption("Profile Picture", 1080, 1080),
    ImageSizePresetOption("YouTube Channel Banner", 2560, 1440),
    ImageSizePresetOption("YouTube Thumbnail", 1280, 720),
    ImageSizePresetOption("Facebook Cover Art", 851, 315),
    ImageSizePresetOption("Instagram Post (4:5)", 1080, 1350),
    ImageSizePresetOption("Poster (1080x1450)", 1080, 1450)
)

/**
 * Exact PixelLab Image Size Dialog:
 * - Pure #000000 dialog with crisp 1dp dividers, title `Image Size Dialog`
 * - Live centered readout: Aspect Ratio : W:H, Pixel, Inch, CM, MM (300 DPI)
 * - Pixel List unit dropdown
 * - Preset dropdown
 * - `Don't re-crop` toggle switch
 * - Side-by-side underlined Width and Height inputs + bottom-right flat CANCEL and OK
 */
@Composable
fun ImageSizeDialog(
    currentWidth: Int,
    currentHeight: Int,
    pageCount: Int = 1,
    onDismiss: () -> Unit,
    onConfirm: (widthPx: Int, heightPx: Int, dontRecrop: Boolean, pageScope: ExportPageScope, customRange: String) -> Unit
) {
    var selectedUnit by remember { mutableStateOf(ImageSizeUnit.PIXEL) }
    var showUnitMenu by remember { mutableStateOf(false) }
    var pageScope by remember { mutableStateOf(ExportPageScope.CURRENT_PAGE) }
    var customRange by remember(pageCount) { mutableStateOf("1-${pageCount.coerceAtLeast(1)}") }

    var selectedPreset by remember {
        mutableStateOf(
            ImageSizePresets.firstOrNull { it.w == currentWidth && it.h == currentHeight }
                ?: ImageSizePresets.first()
        )
    }
    var showPresetMenu by remember { mutableStateOf(false) }
    var dontRecrop by remember { mutableStateOf(false) }

    var wPx by remember { mutableIntStateOf(currentWidth) }
    var hPx by remember { mutableIntStateOf(currentHeight) }
    var wText by remember { mutableStateOf(currentWidth.toString()) }
    var hText by remember { mutableStateOf(currentHeight.toString()) }

    fun pxToUnitStr(px: Int, unit: ImageSizeUnit): String = when (unit) {
        ImageSizeUnit.PIXEL -> px.toString()
        ImageSizeUnit.INCH -> String.format(Locale.US, "%.2f", px / 300f)
        ImageSizeUnit.CM -> String.format(Locale.US, "%.2f", (px / 300f) * 2.54f)
        ImageSizeUnit.MM -> String.format(Locale.US, "%.1f", (px / 300f) * 25.4f)
    }

    fun unitValToPx(raw: String, unit: ImageSizeUnit, fallback: Int): Int {
        val v = raw.toFloatOrNull() ?: return fallback
        val px = when (unit) {
            ImageSizeUnit.PIXEL -> v.roundToInt()
            ImageSizeUnit.INCH -> (v * 300f).roundToInt()
            ImageSizeUnit.CM -> ((v / 2.54f) * 300f).roundToInt()
            ImageSizeUnit.MM -> ((v / 25.4f) * 300f).roundToInt()
        }
        return px.coerceIn(64, 4096)
    }

    val safeW = wPx.coerceIn(64, 4096)
    val safeH = hPx.coerceIn(64, 4096)
    val g = gcd(safeW, safeH).coerceAtLeast(1)
    val inchW = String.format(Locale.US, "%.2f", safeW / 300f)
    val inchH = String.format(Locale.US, "%.2f", safeH / 300f)
    val cmW = String.format(Locale.US, "%.2f", (safeW / 300f) * 2.54f)
    val cmH = String.format(Locale.US, "%.2f", (safeH / 300f) * 2.54f)
    val mmW = String.format(Locale.US, "%.1f", (safeW / 300f) * 25.4f)
    val mmH = String.format(Locale.US, "%.1f", (safeH / 300f) * 25.4f)

    val quickChips = remember {
        listOf(
            Triple("1:1", 1080, 1080),
            Triple("4:5", 1080, 1350),
            Triple("16:9", 1920, 1080),
            Triple("9:16", 1080, 1920),
            Triple("A4", 2480, 3508),
            Triple("Custom", null, null)
        )
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xAA000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .heightIn(max = 560.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .background(LumaColors.PureBlack)
                ) {
                    PixelLabRedCapHeader("Image Size")

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Compact Aspect / Size Preset Chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickChips.forEach { (label, cw, ch) ->
                                val isSelected = if (cw != null && ch != null) {
                                    safeW == cw && safeH == ch
                                } else {
                                    quickChips.none { (_, pw, ph) -> pw != null && ph != null && safeW == pw && safeH == ph }
                                }
                                PixelLabFlatButton(label, isSelected) {
                                    if (cw != null && ch != null) {
                                        wPx = cw
                                        hPx = ch
                                        wText = pxToUnitStr(cw, selectedUnit)
                                        hText = pxToUnitStr(ch, selectedUnit)
                                        selectedPreset = ImageSizePresets.firstOrNull { it.w == cw && it.h == ch } ?: ImageSizePresets.first()
                                    }
                                }
                            }
                        }

                        // Compact live readout
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LumaColors.RowBg)
                                .border(1.dp, LumaColors.Divider)
                                .padding(vertical = 6.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Ratio ${safeW / g}:${safeH / g}  •  $safeW × $safeH px",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "$inchW×$inchH in  |  $cmW×$cmH cm  |  $mmW×$mmH mm",
                                color = LumaColors.TextSecondary,
                                fontSize = 10.5.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        // Unit + Preset compact row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.weight(0.9f)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(LumaColors.SubtleBox)
                                        .border(1.dp, LumaColors.Divider)
                                        .clickable { showUnitMenu = true }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(selectedUnit.label, color = Color.White, fontSize = 11.5.sp, maxLines = 1)
                                    Icon(LumaLabIcons.ArrowDown, null, tint = LumaColors.TextSecondary, modifier = Modifier.size(13.dp))
                                }
                                DropdownMenu(
                                    expanded = showUnitMenu,
                                    onDismissRequest = { showUnitMenu = false },
                                    containerColor = LumaColors.PureBlack
                                ) {
                                    ImageSizeUnit.entries.forEach { u ->
                                        DropdownMenuItem(
                                            text = { Text(u.label, color = Color.White, fontSize = 12.sp) },
                                            leadingIcon = { Icon(LumaLabIcons.Ruler, null, tint = Color.White, modifier = Modifier.size(15.dp)) },
                                            onClick = {
                                                selectedUnit = u
                                                wText = pxToUnitStr(safeW, u)
                                                hText = pxToUnitStr(safeH, u)
                                                showUnitMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            Box(modifier = Modifier.weight(1.3f)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(LumaColors.SubtleBox)
                                        .border(1.dp, LumaColors.Divider)
                                        .clickable { showPresetMenu = true }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        selectedPreset.title,
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(LumaLabIcons.ArrowDown, null, tint = LumaColors.TextSecondary, modifier = Modifier.size(13.dp))
                                }
                                DropdownMenu(
                                    expanded = showPresetMenu,
                                    onDismissRequest = { showPresetMenu = false },
                                    containerColor = LumaColors.PureBlack
                                ) {
                                    ImageSizePresets.forEach { p ->
                                        DropdownMenuItem(
                                            text = { Text(p.title, color = Color.White, fontSize = 12.sp) },
                                            leadingIcon = { PixelLabIcon(R.drawable.pl_resize_image, null, Color.White, Modifier.size(15.dp)) },
                                            onClick = {
                                                selectedPreset = p
                                                if (p.w != null && p.h != null) {
                                                    wPx = p.w
                                                    hPx = p.h
                                                    wText = pxToUnitStr(p.w, selectedUnit)
                                                    hText = pxToUnitStr(p.h, selectedUnit)
                                                }
                                                showPresetMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Side-by-side underlined Width & Height numeric inputs
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PixelLabUnderlinedField(
                                value = wText,
                                onValueChange = { raw ->
                                    val clean = raw.filter { it.isDigit() || it == '.' }
                                    wText = clean
                                    wPx = unitValToPx(clean, selectedUnit, wPx)
                                    selectedPreset = ImageSizePresets.first()
                                },
                                label = "Width",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(1f)
                            )
                            PixelLabUnderlinedField(
                                value = hText,
                                onValueChange = { raw ->
                                    val clean = raw.filter { it.isDigit() || it == '.' }
                                    hText = clean
                                    hPx = unitValToPx(clean, selectedUnit, hPx)
                                    selectedPreset = ImageSizePresets.first()
                                },
                                label = "Height",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (pageCount > 1) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Page Scope ($pageCount pages)", color = LumaColors.TextSecondary, fontSize = 11.5.sp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        ExportPageScope.CURRENT_PAGE to "Current",
                                        ExportPageScope.ALL_PAGES to "All",
                                        ExportPageScope.CUSTOM_RANGE to "Range"
                                    ).forEach { (sc, lbl) ->
                                        PixelLabFlatButton(
                                            text = lbl,
                                            active = pageScope == sc,
                                            modifier = Modifier.weight(1f),
                                            icon = LumaLabIcons.PagesIcon
                                        ) { pageScope = sc }
                                    }
                                }
                                if (pageScope == ExportPageScope.CUSTOM_RANGE) {
                                    PixelLabUnderlinedField(
                                        value = customRange,
                                        onValueChange = { customRange = it },
                                        label = "Page Range (e.g. 1-2 or 1,3)",
                                        keyboardType = KeyboardType.Text,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        PixelLabToggleRow("Don't re-crop", dontRecrop) { dontRecrop = it }
                    }

                    PixelLabDialogActions(
                        onCancel = onDismiss,
                        onOk = { onConfirm(safeW, safeH, dontRecrop, pageScope, customRange) }
                    )
                }
            }
        }
    }
}

private fun gcd(a: Int, b: Int): Int {
    var x = kotlin.math.abs(a)
    var y = kotlin.math.abs(b)
    while (y != 0) {
        val t = x % y
        x = y
        y = t
    }
    return x
}

private enum class CropAspectPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    RATIO_1_1("1:1", 1f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_3_2("3:2", 3f / 2f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_3_4("3:4", 3f / 4f),
    RATIO_2_3("2:3", 2f / 3f),
    RATIO_4_5("4:5", 4f / 5f),
    RATIO_6_9("6:9", 6f / 9f)
}

@Composable
fun ImageCropDialog(
    sourceBitmap: Bitmap,
    initialCrop: NormalizedRect = NormalizedRect(),
    alwaysReturnCroppedBitmap: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmResult: (cropRect: NormalizedRect, transformedBitmap: Bitmap?) -> Unit
) {
    var rotSteps by remember { mutableIntStateOf(0) } // 0, 90, 180, 270
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }
    var circleCrop by remember { mutableStateOf(false) }
    var showGrid by remember { mutableStateOf(false) }
    var lockAspect by remember { mutableStateOf(false) }
    var selectedPreset by remember { mutableStateOf(CropAspectPreset.FREE) }
    var isZoomed by remember { mutableStateOf(false) }

    val orientedBmp = remember(sourceBitmap, rotSteps, flipH, flipV) {
        if (rotSteps == 0 && !flipH && !flipV) {
            sourceBitmap
        } else {
            val m = android.graphics.Matrix().apply {
                if (flipH || flipV) postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
                if (rotSteps != 0) postRotate(rotSteps.toFloat())
            }
            Bitmap.createBitmap(sourceBitmap, 0, 0, sourceBitmap.width, sourceBitmap.height, m, true)
        }
    }

    val safeInit = remember(initialCrop) { initialCrop.clamped() }
    var left by remember(sourceBitmap) { mutableFloatStateOf(safeInit.left) }
    var top by remember(sourceBitmap) { mutableFloatStateOf(safeInit.top) }
    var right by remember(sourceBitmap) { mutableFloatStateOf(safeInit.right) }
    var bottom by remember(sourceBitmap) { mutableFloatStateOf(safeInit.bottom) }

    val bw = orientedBmp.width.coerceAtLeast(1)
    val bh = orientedBmp.height.coerceAtLeast(1)

    val density = androidx.compose.ui.platform.LocalDensity.current
    val checkerCellPx = with(density) { 6.dp.toPx().roundToInt().coerceAtLeast(4) }
    val checkerPaint = remember(checkerCellPx) {
        val tileSize = checkerCellPx * 2
        val tile = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(tile)
        val pLight = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }
        val pDark = android.graphics.Paint().apply { color = android.graphics.Color.rgb(203, 203, 203) }
        c.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), pLight)
        c.drawRect(checkerCellPx.toFloat(), 0f, tileSize.toFloat(), checkerCellPx.toFloat(), pDark)
        c.drawRect(0f, checkerCellPx.toFloat(), checkerCellPx.toFloat(), tileSize.toFloat(), pDark)
        android.graphics.Paint().apply {
            shader = android.graphics.BitmapShader(
                tile,
                android.graphics.Shader.TileMode.REPEAT,
                android.graphics.Shader.TileMode.REPEAT
            )
        }
    }

    val aspectPresets = remember { CropAspectPreset.entries.filter { it.ratio != null } }

    fun applyAspect(ratio: Float?) {
        if (ratio == null) return
        val curCx = (left + right) / 2f
        val curCy = (top + bottom) / 2f
        val imgAspect = (bw.toFloat() / bh.toFloat()).coerceAtLeast(0.05f)
        val normRatio = (ratio / imgAspect).coerceAtLeast(0.05f)
        var nh = (bottom - top).coerceIn(0.15f, 1f)
        var nw = nh * normRatio
        if (nw > 1f) {
            nw = 1f
            nh = (nw / normRatio).coerceIn(0.15f, 1f)
        }
        val nl = (curCx - nw / 2f).coerceIn(0f, (1f - nw).coerceAtLeast(0f))
        val nt = (curCy - nh / 2f).coerceIn(0f, (1f - nh).coerceAtLeast(0f))
        left = nl; top = nt; right = (nl + nw).coerceAtMost(1f); bottom = (nt + nh).coerceAtMost(1f)
    }

    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var showBackConfirm by remember { mutableStateOf(false) }

    LumaFullScreenScaffoldOverlay(
        onBack = { showBackConfirm = true },
        containerColor = Color.Black,
        topBar = {
            // Pure black PixelLab-style top bar with centered minimalist Zoom button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .background(if (isZoomed) Color(0xFF262626) else Color(0xFF141414))
                        .border(
                            1.dp,
                            if (isZoomed) Color.White else Color(0xFF8E8E8E),
                            androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
                        )
                        .clickable { isZoomed = !isZoomed },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        LumaLabIcons.Zoom,
                        "Zoom",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        bottomBar = {
            // Seamless pure #000000 3-row PixelLab-style dock (no dividers, no boxed ratio cards)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(top = 4.dp, bottom = 2.dp)
            ) {
                // Row 1: All 9 ratio presets visible edge-to-edge without scrolling
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    aspectPresets.forEach { preset ->
                        val active = selectedPreset == preset
                        val tintColor = if (active) Color.White else Color(0xFFAAAAAA)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clickable {
                                    if (active) {
                                        selectedPreset = CropAspectPreset.FREE
                                        lockAspect = false
                                    } else {
                                        selectedPreset = preset
                                        lockAspect = true
                                        applyAspect(preset.ratio)
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Canvas(modifier = Modifier.size(width = 22.dp, height = 18.dp)) {
                                val r = preset.ratio ?: 1f
                                val maxW = size.width * 0.90f
                                val maxH = size.height * 0.90f
                                val boxW: Float
                                val boxH: Float
                                if (r >= maxW / maxH) {
                                    boxW = maxW
                                    boxH = (maxW / r).coerceAtLeast(5f)
                                } else {
                                    boxH = maxH
                                    boxW = (maxH * r).coerceAtLeast(5f)
                                }
                                drawRect(
                                    color = tintColor,
                                    topLeft = Offset((size.width - boxW) / 2f, (size.height - boxH) / 2f),
                                    size = Size(boxW, boxH),
                                    style = Stroke(width = if (active) 1.6.dp.toPx() else 1.2.dp.toPx())
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = preset.label,
                                color = tintColor,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Row 2: Rotate CCW | Rotate CW | Full Size | Lock | Circle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CropBottomBtn(LumaLabIcons.RotateLeft, "Rotate 90° CCW", iconSize = 24.dp) { rotSteps = (rotSteps + 270) % 360 }
                    CropBottomBtn(LumaLabIcons.Rotate, "Rotate 90° CW", iconSize = 24.dp) { rotSteps = (rotSteps + 90) % 360 }
                    CropBottomBtn(LumaLabIcons.FullSizeArrows, "Full Size / Reset Fit", iconSize = 24.dp) {
                        left = 0f; top = 0f; right = 1f; bottom = 1f
                        selectedPreset = CropAspectPreset.FREE; lockAspect = false
                    }
                    CropBottomBtn(if (lockAspect) LumaLabIcons.Lock else LumaLabIcons.Unlock, "Lock Aspect Ratio", lockAspect, iconSize = 24.dp) {
                        lockAspect = !lockAspect
                    }
                    CropBottomBtn(LumaLabIcons.ShapeCircle, "Circle Crop", circleCrop, iconSize = 24.dp) {
                        circleCrop = !circleCrop
                    }
                }

                // Row 3: Flip V | Flip H | Cancel | Confirm
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(Color.Black)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CropBottomBtn(LumaLabIcons.FlipV, "Flip Vertical", flipV, iconSize = 26.dp) { flipV = !flipV }
                    CropBottomBtn(LumaLabIcons.FlipH, "Flip Horizontal", flipH, iconSize = 26.dp) { flipH = !flipH }
                    CropBottomBtn(LumaLabIcons.Close, "Cancel", iconSize = 26.dp) { onDismiss() }
                    CropBottomBtn(LumaLabIcons.Check, "Confirm", active = false, iconSize = 26.dp) {
                        try {
                            val norm = NormalizedRect(left, top, right, bottom).clamped()
                            val needsCropBitmap = alwaysReturnCroppedBitmap || rotSteps != 0 || flipH || flipV || circleCrop
                            if (!needsCropBitmap) {
                                onConfirmResult(norm, null)
                            } else {
                                val safeBmp = BitmapUtils.ensureSoftwareArgb8888(orientedBmp)
                                val sbw = safeBmp.width.coerceAtLeast(1)
                                val sbh = safeBmp.height.coerceAtLeast(1)
                                val sx = (norm.left * sbw).roundToInt().coerceIn(0, (sbw - 1).coerceAtLeast(0))
                                val sy = (norm.top * sbh).roundToInt().coerceIn(0, (sbh - 1).coerceAtLeast(0))
                                val sw = ((norm.right - norm.left) * sbw).roundToInt().coerceIn(1, (sbw - sx).coerceAtLeast(1))
                                val sh = ((norm.bottom - norm.top) * sbh).roundToInt().coerceIn(1, (sbh - sy).coerceAtLeast(1))
                                val rawCrop = Bitmap.createBitmap(safeBmp, sx, sy, sw, sh)
                                val cropped = if (rawCrop === sourceBitmap) {
                                    rawCrop.copy(Bitmap.Config.ARGB_8888, true)
                                } else {
                                    BitmapUtils.ensureSoftwareArgb8888(rawCrop)
                                }
                                val finalBmp = if (circleCrop) {
                                    val out = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
                                    val c = android.graphics.Canvas(out)
                                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                                    c.drawOval(android.graphics.RectF(0f, 0f, sw.toFloat(), sh.toFloat()), p)
                                    p.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
                                    c.drawBitmap(cropped, 0f, 0f, p)
                                    if (cropped !== orientedBmp && !cropped.isRecycled) cropped.recycle()
                                    out
                                } else cropped
                                onConfirmResult(NormalizedRect(), finalBmp)
                            }
                        } catch (_: Throwable) {
                            onDismiss()
                        }
                    }
                }
            }
        }
    ) {
        // Center Crop Viewport strictly bounded between topBar and 3-row bottomBar
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .onSizeChanged { boxSize = it },
            contentAlignment = Alignment.Center
        ) {
            val aspectScale = if (boxSize.width > 0 && boxSize.height > 0) {
                val base = minOf(boxSize.width.toFloat() / bw, boxSize.height.toFloat() / bh)
                if (isZoomed) base * 1.45f else base
            } else 1f
            val drawW = (bw * aspectScale).coerceAtLeast(1f)
            val drawH = (bh * aspectScale).coerceAtLeast(1f)
            val origX = (boxSize.width - drawW) / 2f
            val origY = (boxSize.height - drawH) / 2f

            val curL by rememberUpdatedState(left)
            val curT by rememberUpdatedState(top)
            val curR by rememberUpdatedState(right)
            val curB by rememberUpdatedState(bottom)
            val curOrigX by rememberUpdatedState(origX)
            val curOrigY by rememberUpdatedState(origY)
            val curDrawW by rememberUpdatedState(drawW)
            val curDrawH by rememberUpdatedState(drawH)
            val curLock by rememberUpdatedState(lockAspect)
            val curPreset by rememberUpdatedState(selectedPreset)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(orientedBmp) {
                        val hitR = 28.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val lPx = curOrigX + curL * curDrawW
                            val tPx = curOrigY + curT * curDrawH
                            val rPx = curOrigX + curR * curDrawW
                            val bPx = curOrigY + curB * curDrawH
                            val cxPx = (lPx + rPx) / 2f
                            val cyPx = (tPx + bPx) / 2f
                            val pos = down.position

                            val handle = when {
                                hypot(pos.x - lPx, pos.y - tPx) <= hitR -> 1 // TL
                                hypot(pos.x - rPx, pos.y - tPx) <= hitR -> 2 // TR
                                hypot(pos.x - lPx, pos.y - bPx) <= hitR -> 3 // BL
                                hypot(pos.x - rPx, pos.y - bPx) <= hitR -> 4 // BR
                                hypot(pos.x - cxPx, pos.y - tPx) <= hitR -> 5 // T
                                hypot(pos.x - cxPx, pos.y - bPx) <= hitR -> 6 // B
                                hypot(pos.x - lPx, pos.y - cyPx) <= hitR -> 7 // L
                                hypot(pos.x - rPx, pos.y - cyPx) <= hitR -> 8 // R
                                pos.x in lPx..rPx && pos.y in tPx..bPx -> 9 // Move box
                                else -> 0
                            }
                            if (handle == 0) return@awaitEachGesture

                            val startL = curL; val startT = curT; val startR = curR; val startB = curB
                            val maxL = (startR - 0.08f).coerceAtLeast(0f)
                            val minR = (startL + 0.08f).coerceAtMost(1f)
                            val maxT = (startB - 0.08f).coerceAtLeast(0f)
                            val minB = (startT + 0.08f).coerceAtMost(1f)
                            val lockedNormRatio = if (curLock || curPreset.ratio != null) {
                                ((startR - startL) / (startB - startT).coerceAtLeast(0.05f)).coerceAtLeast(0.05f)
                            } else null

                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) { ch.consume(); break }
                                val dx = (ch.position.x - pos.x) / curDrawW.coerceAtLeast(1f)
                                val dy = (ch.position.y - pos.y) / curDrawH.coerceAtLeast(1f)
                                ch.consume()

                                when (handle) {
                                    9 -> {
                                        val nw = startR - startL; val nh = startB - startT
                                        val nl = (startL + dx).coerceIn(0f, (1f - nw).coerceAtLeast(0f))
                                        val nt = (startT + dy).coerceIn(0f, (1f - nh).coerceAtLeast(0f))
                                        left = nl; top = nt; right = (nl + nw).coerceAtMost(1f); bottom = (nt + nh).coerceAtMost(1f)
                                    }
                                    1 -> {
                                        var nl = (startL + dx).coerceIn(0f, maxL)
                                        var nt = (startT + dy).coerceIn(0f, maxT)
                                        if (lockedNormRatio != null) {
                                            val nw = startR - nl
                                            val maxH = startB.coerceAtLeast(0.08f)
                                            val nh = (nw / lockedNormRatio).coerceIn(minOf(0.08f, maxH), maxH)
                                            nt = (startB - nh).coerceIn(0f, maxT)
                                            nl = startR - (startB - nt) * lockedNormRatio
                                        }
                                        left = nl.coerceIn(0f, maxL); top = nt.coerceIn(0f, maxT)
                                    }
                                    2 -> {
                                        var nr = (startR + dx).coerceIn(minR, 1f)
                                        var nt = (startT + dy).coerceIn(0f, maxT)
                                        if (lockedNormRatio != null) {
                                            val nw = nr - startL
                                            val maxH = startB.coerceAtLeast(0.08f)
                                            val nh = (nw / lockedNormRatio).coerceIn(minOf(0.08f, maxH), maxH)
                                            nt = (startB - nh).coerceIn(0f, maxT)
                                            nr = startL + (startB - nt) * lockedNormRatio
                                        }
                                        right = nr.coerceIn(minR, 1f); top = nt.coerceIn(0f, maxT)
                                    }
                                    3 -> {
                                        var nl = (startL + dx).coerceIn(0f, maxL)
                                        var nb = (startB + dy).coerceIn(minB, 1f)
                                        if (lockedNormRatio != null) {
                                            val nw = startR - nl
                                            val maxH = (1f - startT).coerceAtLeast(0.08f)
                                            val nh = (nw / lockedNormRatio).coerceIn(minOf(0.08f, maxH), maxH)
                                            nb = (startT + nh).coerceIn(minB, 1f)
                                            nl = startR - (nb - startT) * lockedNormRatio
                                        }
                                        left = nl.coerceIn(0f, maxL); bottom = nb.coerceIn(minB, 1f)
                                    }
                                    4 -> {
                                        var nr = (startR + dx).coerceIn(minR, 1f)
                                        var nb = (startB + dy).coerceIn(minB, 1f)
                                        if (lockedNormRatio != null) {
                                            val nw = nr - startL
                                            val maxH = (1f - startT).coerceAtLeast(0.08f)
                                            val nh = (nw / lockedNormRatio).coerceIn(minOf(0.08f, maxH), maxH)
                                            nb = (startT + nh).coerceIn(minB, 1f)
                                            nr = startL + (nb - startT) * lockedNormRatio
                                        }
                                        right = nr.coerceIn(minR, 1f); bottom = nb.coerceIn(minB, 1f)
                                    }
                                    5 -> {
                                        val nt = (startT + dy).coerceIn(0f, maxT)
                                        if (lockedNormRatio != null) {
                                            val nh = startB - nt
                                            val nw = nh * lockedNormRatio
                                            val midX = (startL + startR) / 2f
                                            if (nw <= 1f) {
                                                left = (midX - nw / 2f).coerceIn(0f, (1f - nw).coerceAtLeast(0f))
                                                right = (left + nw).coerceAtMost(1f)
                                                top = nt
                                            }
                                        } else top = nt
                                    }
                                    6 -> {
                                        val nb = (startB + dy).coerceIn(minB, 1f)
                                        if (lockedNormRatio != null) {
                                            val nh = nb - startT
                                            val nw = nh * lockedNormRatio
                                            val midX = (startL + startR) / 2f
                                            if (nw <= 1f) {
                                                left = (midX - nw / 2f).coerceIn(0f, (1f - nw).coerceAtLeast(0f))
                                                right = (left + nw).coerceAtMost(1f)
                                                bottom = nb
                                            }
                                        } else bottom = nb
                                    }
                                    7 -> {
                                        val nl = (startL + dx).coerceIn(0f, maxL)
                                        if (lockedNormRatio != null) {
                                            val nw = startR - nl
                                            val nh = nw / lockedNormRatio
                                            val midY = (startT + startB) / 2f
                                            if (nh <= 1f) {
                                                top = (midY - nh / 2f).coerceIn(0f, (1f - nh).coerceAtLeast(0f))
                                                bottom = (top + nh).coerceAtMost(1f)
                                                left = nl
                                            }
                                        } else left = nl
                                    }
                                    8 -> {
                                        val nr = (startR + dx).coerceIn(minR, 1f)
                                        if (lockedNormRatio != null) {
                                            val nw = nr - startL
                                            val nh = nw / lockedNormRatio
                                            val midY = (startT + startB) / 2f
                                            if (nh <= 1f) {
                                                top = (midY - nh / 2f).coerceIn(0f, (1f - nh).coerceAtLeast(0f))
                                                bottom = (top + nh).coerceAtMost(1f)
                                                right = nr
                                            }
                                        } else right = nr
                                    }
                                }
                            }
                        }
                    }
            ) {
                // 1. PixelLab transparency checkerboard inside exact image bounds
                drawContext.canvas.nativeCanvas.drawRect(
                    origX,
                    origY,
                    origX + drawW,
                    origY + drawH,
                    checkerPaint
                )

                // 2. Oriented image bitmap
                drawImage(
                    image = orientedBmp.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bw, bh),
                    dstOffset = IntOffset(origX.roundToInt(), origY.roundToInt()),
                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1))
                )

                val l = origX + left * drawW
                val t = origY + top * drawH
                val r = origX + right * drawW
                val b = origY + bottom * drawH

                // 3. Muted dark mask over cropped-out areas (matches PixelLab gray dim over checkerboard)
                drawRect(Color(0x99000000), Offset(origX, origY), Size(drawW, (t - origY).coerceAtLeast(0f)))
                drawRect(Color(0x99000000), Offset(origX, b), Size(drawW, (origY + drawH - b).coerceAtLeast(0f)))
                drawRect(Color(0x99000000), Offset(origX, t), Size((l - origX).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
                drawRect(Color(0x99000000), Offset(r, t), Size((origX + drawW - r).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))

                if (circleCrop) {
                    drawOval(
                        Color.White,
                        Offset(l, t),
                        Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f)),
                        style = Stroke(2.dp.toPx())
                    )
                }

                if (showGrid) {
                    val cw = r - l; val ch = b - t
                    drawLine(Color(0x55FFFFFF), Offset(l + cw / 3f, t), Offset(l + cw / 3f, b), 1f)
                    drawLine(Color(0x55FFFFFF), Offset(l + cw * 2f / 3f, t), Offset(l + cw * 2f / 3f, b), 1f)
                    drawLine(Color(0x55FFFFFF), Offset(l, t + ch / 3f), Offset(r, t + ch / 3f), 1f)
                    drawLine(Color(0x55FFFFFF), Offset(l, t + ch * 2f / 3f), Offset(r, t + ch * 2f / 3f), 1f)
                }

                // 4. Crisp solid white PixelLab border + 8 clean circular white handles
                drawRect(
                    Color.White,
                    Offset(l, t),
                    Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f)),
                    style = Stroke(2.dp.toPx())
                )
                val hR = 7.5.dp.toPx()
                val outlineR = hR + 1.dp.toPx()
                listOf(
                    Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b),
                    Offset((l + r) / 2f, t), Offset((l + r) / 2f, b),
                    Offset(l, (t + b) / 2f), Offset(r, (t + b) / 2f)
                ).forEach { pt ->
                    drawCircle(Color(0x55000000), radius = outlineR, center = pt)
                    drawCircle(Color.White, radius = hR, center = pt)
                }
            }
        }
    }

    if (showBackConfirm) {
        BackConfirmAlertDialog(
            onDismissCancel = { showBackConfirm = false },
            onConfirmBack = {
                showBackConfirm = false
                onDismiss()
            }
        )
    }
}

@Composable
fun PixelLabStoragePermissionDialog(
    onGrantFolderAccess: () -> Unit,
    onUseSystemPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox {
                Text(
                    "LumaLab Storage Access",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(14.dp)
                )
                FlatHDivider()
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Grant folder access so LumaLab can save your presets, styles, and exports inside /storage/emulated/0/LumaLab/ and read your PixelLab presets from /storage/emulated/0/pixellab/.",
                        color = LumaColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PixelLabFlatButton(
                            text = "System Picker",
                            active = false,
                            modifier = Modifier.weight(1f),
                            icon = LumaLabIcons.FolderIcon,
                            onClick = onUseSystemPicker
                        )
                        PixelLabFlatButton(
                            text = "Grant Folder Access",
                            active = true,
                            modifier = Modifier.weight(1f),
                            icon = LumaLabIcons.Lock,
                            onClick = onGrantFolderAccess
                        )
                    }
                }
                PixelLabDialogActions(
                    cancelLabel = "LATER",
                    okLabel = "ALLOW",
                    onCancel = onDismiss,
                    onOk = onGrantFolderAccess
                )
            }
        }
    }
}

@Composable
fun ProjectImportTwoStepDialog(
    fileName: String,
    step: Int,
    onSelectMode: (addToProjects: Boolean) -> Unit,
    onConfirmOpen: () -> Unit,
    onCancel: () -> Unit
) {
    if (step != 1 && step != 2) return
    RootFullScreenOverlay(onBack = onCancel, confirmOnBack = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox {
                if (step == 1) {
                    Text(
                        text = "Open Project",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(14.dp)
                    )
                    FlatHDivider()
                    Text(
                        text = "Opening project: $fileName — Do you want to add it to your projects as well?",
                        color = LumaColors.TextSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                    FlatHDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(LumaColors.PureBlack)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onSelectMode(false) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "OPEN ONLY",
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(LumaColors.Divider)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onSelectMode(true) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "OPEN AND ADD",
                                color = LumaColors.AccentBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Confirmation",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(14.dp)
                    )
                    FlatHDivider()
                    Text(
                        text = "Are you sure you want to open the project? Any unsaved progress will be lost.",
                        color = LumaColors.TextSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                    PixelLabDialogActions(
                        cancelLabel = "CANCEL",
                        okLabel = "OK",
                        onCancel = onCancel,
                        onOk = onConfirmOpen
                    )
                }
            }
        }
    }
}

@Composable
private fun CropBottomBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(if (active) Color(0xFF262626) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun GetFontsGuideBanner() {
    val ctx = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    val linkLabels = listOf("Malayalam Font Finder", "Kalkandam", "Pencemode Design", "Fonts Store")
    val linkUrls = listOf(
        "https://malayalamfontfinder.in/",
        "https://kalkandam.in/",
        "https://t.me/pencemodesign",
        "https://t.me/fontsstore"
    )

    fun openExternalLink(rawUrl: String) {
        val normalized = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        }.onFailure {
            Toast.makeText(ctx, "Could not open link: $normalized", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF141414))
            .border(1.dp, Color(0xFF262626), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LumaLab Fonts • Import .ttf / .otf / .woff via +T or +📁",
                color = Color(0xFFE5E5E5),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) "Hide ▴" else "Get Fonts ▾",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF262626))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }

        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                linkUrls.forEachIndexed { lIdx, url ->
                    val lbl = linkLabels.getOrElse(lIdx) { url }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xFF262626))
                            .border(1.dp, Color(0xFF404040), RoundedCornerShape(7.dp))
                            .clickable { openExternalLink(url) }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "⬇ $lbl",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
