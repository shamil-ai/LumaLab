package org.lumalab.app.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import org.lumalab.app.assets.*
import org.lumalab.app.ui.theme.LumaColors

@Composable
fun TypographyStickerGrid(
    searchQuery: String,
    compactMode: Boolean,
    onSelectPreset: (TypographyStickerPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedLang by remember { mutableStateOf(TypographyLanguageFilter.ALL) }
    val filtered = remember(selectedLang, searchQuery) {
        TypographyStickerCatalog.filter(selectedLang, searchQuery)
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Compact horizontal language filter pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TypographyLanguageFilter.entries.forEach { lang ->
                val active = selectedLang == lang
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) LumaColors.AccentBlue else Color(0xFF181C26))
                        .border(1.dp, if (active) Color(0xFF60A5FA) else Color(0xFF282E3E), RoundedCornerShape(14.dp))
                        .clickable { selectedLang = lang }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = lang.label,
                        color = if (active) Color.White else Color(0xFFCBD5E1),
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        val cols = if (compactMode) 2 else 3
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("No typography matches \"$searchQuery\"", color = LumaColors.TextMuted, fontSize = 11.sp)
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    val cardBg = item.bgColor?.let { Color(it).copy(alpha = 0.28f) } ?: Color(0xFF131620)
                    val titleBrush = item.gradient?.let {
                        Brush.linearGradient(listOf(Color(it.startColor), Color(it.endColor)))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (compactMode) 76.dp else 88.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(cardBg)
                            .border(1.dp, Color(0xFF262C3C), RoundedCornerShape(8.dp))
                            .clickable { onSelectPreset(item) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (item.svgPaths.isNotEmpty()) {
                            Canvas(modifier = Modifier.size(34.dp)) {
                                val sx = size.width / 24f
                                val sy = size.height / 24f
                                withTransform({ scale(sx, sy) }) {
                                    item.svgPaths.forEach { vp ->
                                        val p = runCatching { PathParser.createPathFromPathData(vp.svgPathData).asComposePath() }.getOrNull()
                                        if (p != null) {
                                            drawPath(p, color = Color(vp.fillColor))
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .then(
                                        if (item.bgColor != null) {
                                            Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(item.bgColor))
                                                .padding(horizontal = 4.dp)
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item.displayText,
                                    color = if (titleBrush == null) Color(item.primaryColor) else Color.White,
                                    style = androidx.compose.ui.text.TextStyle(
                                        brush = titleBrush,
                                        fontSize = if (item.displayText.length > 16) 11.sp else 13.sp,
                                        fontWeight = if (item.isBold) FontWeight.Bold else FontWeight.Medium,
                                        fontStyle = if (item.isItalic) FontStyle.Italic else FontStyle.Normal
                                    ),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.title,
                                color = Color(0xFF94A3B8),
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = item.styleTag,
                                color = Color(0xFF60A5FA),
                                fontSize = 8.5.sp,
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

@Composable
fun DesignerIconsGrid(
    searchQuery: String,
    compactMode: Boolean,
    onSelectIcon: (DesignerVectorIcon) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCat by remember { mutableStateOf(DesignerIconCategory.ALL) }
    val filtered = remember(selectedCat, searchQuery) {
        DesignerIconCatalog.search(searchQuery, selectedCat)
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DesignerIconCategory.entries.forEach { cat ->
                val active = selectedCat == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) LumaColors.AccentBlue else Color(0xFF181C26))
                        .border(1.dp, if (active) Color(0xFF60A5FA) else Color(0xFF282E3E), RoundedCornerShape(14.dp))
                        .clickable { selectedCat = cat }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = cat.label,
                        color = if (active) Color.White else Color(0xFFCBD5E1),
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        val cols = if (compactMode) 4 else 5
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.id }) { iconItem ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF131620))
                        .border(1.dp, Color(0xFF252B3B), RoundedCornerShape(8.dp))
                        .clickable { onSelectIcon(iconItem) }
                        .padding(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    Canvas(modifier = Modifier.size(26.dp)) {
                        val sx = size.width / 24f
                        val sy = size.height / 24f
                        withTransform({ scale(sx, sy) }) {
                            iconItem.paths.forEach { vp ->
                                val p = runCatching { PathParser.createPathFromPathData(vp.svgPathData).asComposePath() }.getOrNull()
                                if (p != null) {
                                    drawPath(p, color = Color(vp.fillColor))
                                }
                            }
                        }
                    }
                    Text(
                        text = iconItem.title,
                        color = Color(0xFFCBD5E1),
                        fontSize = 8.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
