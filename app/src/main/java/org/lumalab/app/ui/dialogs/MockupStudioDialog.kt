package org.lumalab.app.ui.dialogs

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import org.lumalab.app.engine.MockupCategory
import org.lumalab.app.engine.MockupConfig
import org.lumalab.app.engine.MockupSceneType
import org.lumalab.app.engine.MockupStudioEngine
import org.lumalab.app.model.ProjectState
import org.lumalab.app.ui.components.PixelLabSlider
import org.lumalab.app.ui.components.RootFullScreenOverlay
import org.lumalab.app.ui.theme.FlatHDivider
import org.lumalab.app.ui.theme.PixelLabDialogBox
import org.lumalab.app.ui.theme.PixelLabFlatButton
import org.lumalab.app.ui.theme.LumaColors
import java.io.File
import java.io.FileOutputStream

private val StudioActiveFill = Color(0xFF262626)
private val StudioActiveStroke = Color(0xFF737373)
private val StudioSurfaceDark = Color(0xFF141414)
private val StudioBorderSubtle = Color(0xFF333333)

@Composable
fun MockupStudioDialog(
    project: ProjectState,
    onApplyToCanvas: (Bitmap) -> Unit,
    onAddAsLayer: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedCategory by remember { mutableStateOf(MockupCategory.LOGO) }
    var config by remember {
        mutableStateOf(
            MockupConfig(
                scene = MockupSceneType.GOLD_FOIL_BLACK,
                useSelectedLayerOnly = project.selectedLayer != null
            )
        )
    }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var isExporting by remember { mutableStateOf(false) }

    val scenesInCat = remember(selectedCategory) {
        MockupSceneType.entries.filter { it.category == selectedCategory }
    }

    LaunchedEffect(config, project) {
        previewBmp = MockupStudioEngine.renderMockup(project, config, 960)
    }

    RootFullScreenOverlay(onBack = onDismiss, confirmOnBack = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB8000000))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            PixelLabDialogBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Mockup Studio",
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${config.scene.category.label} • ${config.scene.label}",
                            color = Color(0xFFA3A3A3),
                            fontSize = 10.sp
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (project.selectedLayer != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioSurfaceDark)
                                    .border(1.dp, StudioBorderSubtle, RoundedCornerShape(8.dp))
                                    .padding(2.dp)
                            ) {
                                listOf(true to "Layer", false to "Canvas").forEach { (onlySel, lbl) ->
                                    val act = config.useSelectedLayerOnly == onlySel
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (act) StudioActiveFill else Color.Transparent)
                                            .then(
                                                if (act) Modifier.border(1.dp, StudioActiveStroke, RoundedCornerShape(6.dp))
                                                else Modifier
                                            )
                                            .clickable { config = config.copy(useSelectedLayerOnly = onlySel) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = lbl,
                                            color = if (act) Color.White else Color(0xFF9CA3AF),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = "✕",
                            color = Color(0xFFD4D4D4),
                            fontSize = 16.sp,
                            modifier = Modifier
                                .clickable(onClick = onDismiss)
                                .padding(4.dp)
                        )
                    }
                }
                FlatHDivider()

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Category Tabs: Logo | Product | Print | Device
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MockupCategory.entries.forEach { cat ->
                            val act = selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (act) StudioActiveFill else StudioSurfaceDark)
                                    .border(
                                        1.dp,
                                        if (act) StudioActiveStroke else StudioBorderSubtle,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        selectedCategory = cat
                                        val firstScene = MockupSceneType.entries.first { it.category == cat }
                                        config = config.copy(scene = firstScene)
                                    }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = cat.label,
                                    color = if (act) Color.White else Color(0xFFA3A3A3),
                                    fontSize = 10.5.sp,
                                    fontWeight = if (act) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Scene selector pills within category
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        scenesInCat.forEach { sc ->
                            val act = config.scene == sc
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (act) StudioActiveFill else StudioSurfaceDark)
                                    .border(
                                        1.dp,
                                        if (act) Color.White else StudioBorderSubtle,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { config = config.copy(scene = sc) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = sc.label,
                                    color = if (act) Color.White else Color(0xFFCCCCCC),
                                    fontSize = 10.sp,
                                    fontWeight = if (act) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Preview surface
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0A0A0A))
                            .border(1.dp, StudioBorderSubtle, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        val b = previewBmp
                        if (b != null && !b.isRecycled) {
                            Image(
                                bitmap = b.asImageBitmap(),
                                contentDescription = config.scene.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    // Interactive Scale / Pos X / Pos Y / Lighting sliders
                    PixelLabSlider(
                        label = "Artwork Scale",
                        value = config.scale,
                        valueRange = 0.35f..1.8f,
                        displayValue = "${(config.scale * 100).toInt()}%",
                        onValueChange = { config = config.copy(scale = it) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.weight(1f)) {
                            PixelLabSlider(
                                label = "Offset X",
                                value = config.offsetX,
                                valueRange = -0.35f..0.35f,
                                displayValue = "${(config.offsetX * 100).toInt()}%",
                                onValueChange = { config = config.copy(offsetX = it) }
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            PixelLabSlider(
                                label = "Offset Y",
                                value = config.offsetY,
                                valueRange = -0.35f..0.35f,
                                displayValue = "${(config.offsetY * 100).toInt()}%",
                                onValueChange = { config = config.copy(offsetY = it) }
                            )
                        }
                    }
                    PixelLabSlider(
                        label = "Surface Lighting",
                        value = config.lightingStrength,
                        valueRange = 0f..1f,
                        displayValue = "${(config.lightingStrength * 100).toInt()}%",
                        onValueChange = { config = config.copy(lightingStrength = it) }
                    )

                    // Studio Backdrop override swatches
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Studio BG:",
                            color = Color(0xFFB3B3B3),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                        val autoSelected = config.bgColor == null
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (autoSelected) StudioActiveFill else StudioSurfaceDark)
                                .border(
                                    1.dp,
                                    if (autoSelected) Color.White else StudioBorderSubtle,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { config = config.copy(bgColor = null) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Auto", color = Color.White, fontSize = 9.5.sp)
                        }
                        val bgSwatches = listOf(
                            Color(0xFF141414),
                            Color(0xFF262626),
                            Color(0xFF3F3F46),
                            Color(0xFFE7E2DA),
                            Color(0xFFF5F2EC),
                            Color(0xFF1E2924),
                            Color(0xFF2B2118)
                        )
                        bgSwatches.forEach { sw ->
                            val argb = sw.toArgb()
                            val active = config.bgColor == argb
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(sw)
                                    .border(
                                        width = if (active) 2.dp else 1.dp,
                                        color = if (active) Color.White else Color(0xFF525252),
                                        shape = CircleShape
                                    )
                                    .clickable { config = config.copy(bgColor = argb) }
                            )
                        }
                    }

                    // Primary Canvas & Export Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PixelLabFlatButton(
                            text = "Apply to Canvas",
                            active = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (!isExporting) {
                                    isExporting = true
                                    scope.launch {
                                        val hd = MockupStudioEngine.renderMockup(project, config, 1600)
                                        isExporting = false
                                        onApplyToCanvas(hd)
                                        onDismiss()
                                    }
                                }
                            }
                        )
                        PixelLabFlatButton(
                            text = "Add Layer",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (!isExporting) {
                                    isExporting = true
                                    scope.launch {
                                        val hd = MockupStudioEngine.renderMockup(project, config, 1600)
                                        isExporting = false
                                        onAddAsLayer(hd)
                                        onDismiss()
                                    }
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PixelLabFlatButton(
                            text = if (isExporting) "Rendering HD..." else "Download HD",
                            active = previewBmp != null && !isExporting,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (!isExporting) {
                                    isExporting = true
                                    scope.launch {
                                        val hd = MockupStudioEngine.renderMockup(project, config, 2048)
                                        val res = MockupStudioEngine.saveMockupToPictures(ctx, hd, config.scene.label)
                                        if (!hd.isRecycled) hd.recycle()
                                        isExporting = false
                                        Toast.makeText(
                                            ctx,
                                            res.getOrNull()?.let { "Saved HD: $it" } ?: "Save failed",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        )
                        PixelLabFlatButton(
                            text = "Share",
                            active = false,
                            modifier = Modifier.weight(0.65f),
                            onClick = {
                                if (!isExporting) {
                                    isExporting = true
                                    scope.launch {
                                        val hd = MockupStudioEngine.renderMockup(project, config, 1600)
                                        val f = File(ctx.cacheDir, "mockup_${System.currentTimeMillis()}.png")
                                        FileOutputStream(f).use { hd.compress(Bitmap.CompressFormat.PNG, 95, it) }
                                        if (!hd.isRecycled) hd.recycle()
                                        isExporting = false
                                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/png"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        ctx.startActivity(Intent.createChooser(intent, "Share Mockup"))
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
