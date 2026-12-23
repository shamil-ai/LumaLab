package org.lumalab.app.ui.components

import android.graphics.RectF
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import org.lumalab.app.assets.DesignerIconCatalog
import org.lumalab.app.assets.DesignerIconCategory
import org.lumalab.app.assets.DesignerVectorIcon
import org.lumalab.app.ui.theme.LumaColors

private data class ParsedIconPaths(
    val paths: List<Pair<Path, Color>>,
    val bounds: RectF
)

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
            if (filtered.isEmpty()) {
                item(key = "empty_icons", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("No matching icons.", color = LumaColors.TextMuted, fontSize = 11.5.sp)
                    }
                }
            } else {
                items(filtered, key = { it.id }, contentType = { "designer_icon" }) { iconItem ->
                    val parsed = remember(iconItem.id) {
                        val union = RectF()
                        val tmp = RectF()
                        val out = ArrayList<Pair<Path, Color>>(iconItem.paths.size)
                        var hasBounds = false
                        iconItem.paths.forEach { vp ->
                            val ap = runCatching { PathParser.createPathFromPathData(vp.svgPathData) }.getOrNull()
                            if (ap != null) {
                                @Suppress("DEPRECATION")
                                ap.computeBounds(tmp, true)
                                if (!tmp.isEmpty) {
                                    if (!hasBounds) {
                                        union.set(tmp)
                                        hasBounds = true
                                    } else {
                                        union.union(tmp)
                                    }
                                }
                                out.add(ap.asComposePath() to Color(vp.fillColor))
                            }
                        }
                        if (!hasBounds || union.width() <= 0.1f || union.height() <= 0.1f) {
                            union.set(0f, 0f, 24f, 24f)
                        }
                        ParsedIconPaths(out, union)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF131620))
                            .border(1.dp, Color(0xFF252B3B), RoundedCornerShape(8.dp))
                            .clickable { onSelectIcon(iconItem) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val bw = parsed.bounds.width().coerceAtLeast(1f)
                                val bh = parsed.bounds.height().coerceAtLeast(1f)
                                val fitScale = minOf(size.width / bw, size.height / bh)
                                val tx = (size.width - bw * fitScale) * 0.5f - parsed.bounds.left * fitScale
                                val ty = (size.height - bh * fitScale) * 0.5f - parsed.bounds.top * fitScale
                                withTransform({
                                    translate(tx, ty)
                                    scale(fitScale, fitScale, pivot = Offset.Zero)
                                }) {
                                    parsed.paths.forEach { (p, col) ->
                                        drawPath(p, color = col)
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
}
