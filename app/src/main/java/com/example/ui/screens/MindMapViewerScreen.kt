package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.MindMapStrings
import com.example.model.AppLanguage
import com.example.model.DoubtQuestionContext
import com.example.model.MindMapBranch
import com.example.model.MindMapDocument
import com.example.model.MindMapLeafNode
import com.example.ui.components.QuestionDoubtActionRow
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart
import com.example.viewmodel.VoiceAssistantUiState
import kotlin.math.max
import kotlin.math.roundToInt

private sealed interface SelectedNode {
    data object Central : SelectedNode
    data class Branch(val branch: MindMapBranch) : SelectedNode
    data class Leaf(val branch: MindMapBranch, val leaf: MindMapLeafNode) : SelectedNode
}

private data class BranchLayoutCoords(
    val branch: MindMapBranch,
    val centerX: Dp,
    val centerY: Dp,
    val isRight: Boolean,
    val leaves: List<Triple<MindMapLeafNode, Dp, Dp>>,
)

private val BRANCH_ACCENTS = listOf(
    Color(0xFF1D4ED8), // Cobalt
    Color(0xFF047857), // Emerald
    Color(0xFFD97706), // Saffron
    Color(0xFF7C3AED), // Violet
    Color(0xFF0E7490), // Teal
    Color(0xFFBE123C), // Crimson
    Color(0xFF4338CA), // Indigo
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindMapViewerScreen(
    map: MindMapDocument?,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    mindMapStrings: MindMapStrings,
    onBack: () -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    if (map == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(mindMapStrings.screenTitle, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mindMapStrings.mapNotFound,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    var isOutlineMode by remember { mutableStateOf(false) }
    var selectedNode by remember(map.id) { mutableStateOf<SelectedNode>(SelectedNode.Central) }
    val expandedBranchIds = remember(map.id) {
        mutableStateMapOf<String, Boolean>().apply {
            map.branches.forEach { put(it.id, true) }
        }
    }

    var zoomScale by remember(map.id) { mutableFloatStateOf(0.85f) }
    var panOffset by remember(map.id) { mutableStateOf(Offset.Zero) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = map.title,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${map.subject} • ${map.branches.size} ${mindMapStrings.branchesSuffix}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("mind_map_viewer_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Row(
                        modifier = Modifier.padding(end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !isOutlineMode,
                            onClick = { isOutlineMode = false },
                            label = { Text(mindMapStrings.graphView) },
                            leadingIcon = {
                                Icon(Icons.Filled.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("mind_map_mode_graph")
                        )
                        FilterChip(
                            selected = isOutlineMode,
                            onClick = { isOutlineMode = true },
                            label = { Text(mindMapStrings.outlineView) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("mind_map_mode_outline")
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isOutlineMode) {
                MindMapOutlineView(
                    map = map,
                    mindMapStrings = mindMapStrings,
                    expandedBranchIds = expandedBranchIds,
                    selectedNode = selectedNode,
                    onSelectNode = { selectedNode = it },
                    modifier = Modifier.weight(1f)
                )
            } else {
                InteractiveMindMapCanvas(
                    map = map,
                    mindMapStrings = mindMapStrings,
                    expandedBranchIds = expandedBranchIds,
                    selectedNode = selectedNode,
                    zoomScale = zoomScale,
                    panOffset = panOffset,
                    onTransform = { panDelta, zoomDelta ->
                        val newZoom = (zoomScale * zoomDelta).coerceIn(0.42f, 2.35f)
                        zoomScale = newZoom
                        panOffset = Offset(
                            x = (panOffset.x + panDelta.x).coerceIn(-1200f, 1200f),
                            y = (panOffset.y + panDelta.y).coerceIn(-1200f, 1200f)
                        )
                    },
                    onZoomStep = { factor ->
                        zoomScale = (zoomScale * factor).coerceIn(0.42f, 2.35f)
                    },
                    onResetFit = { fitZoom ->
                        zoomScale = fitZoom
                        panOffset = Offset.Zero
                    },
                    onToggleExpandAll = { expand ->
                        map.branches.forEach { expandedBranchIds[it.id] = expand }
                    },
                    onSelectCentral = { selectedNode = SelectedNode.Central },
                    onSelectAndToggleBranch = { branch ->
                        val wasSelected = (selectedNode as? SelectedNode.Branch)?.branch?.id == branch.id
                        selectedNode = SelectedNode.Branch(branch)
                        val curExpanded = expandedBranchIds[branch.id] != false
                        if (wasSelected || !curExpanded) {
                            expandedBranchIds[branch.id] = !curExpanded
                        }
                    },
                    onSelectLeaf = { branch, leaf ->
                        selectedNode = SelectedNode.Leaf(branch, leaf)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Docked Interactive Node Detail Card
            MindMapDetailPanel(
                map = map,
                selectedNode = selectedNode,
                voiceState = voiceState,
                strings = strings,
                mindMapStrings = mindMapStrings,
                onSpeakOrToggle = onSpeakOrToggle,
                onOpenDoubtAssistant = onOpenDoubtAssistant
            )
        }
    }
}

@Composable
private fun InteractiveMindMapCanvas(
    map: MindMapDocument,
    mindMapStrings: MindMapStrings,
    expandedBranchIds: Map<String, Boolean>,
    selectedNode: SelectedNode,
    zoomScale: Float,
    panOffset: Offset,
    onTransform: (panDelta: Offset, zoomDelta: Float) -> Unit,
    onZoomStep: (Float) -> Unit,
    onResetFit: (Float) -> Unit,
    onToggleExpandAll: (Boolean) -> Unit,
    onSelectCentral: () -> Unit,
    onSelectAndToggleBranch: (MindMapBranch) -> Unit,
    onSelectLeaf: (MindMapBranch, MindMapLeafNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val allExpanded = map.branches.all { expandedBranchIds[it.id] != false }

    // Deterministic balanced two-sided radial layout in DP coordinates
    val worldWidth = 1220.dp
    val centralW = 166.dp
    val centralH = 82.dp
    val branchW = 164.dp
    val branchH = 68.dp
    val leafW = 176.dp
    val leafH = 56.dp

    val rightCount = (map.branches.size + 1) / 2
    val rightBranches = map.branches.take(rightCount)
    val leftBranches = map.branches.drop(rightCount)

    fun sideSlotsHeight(side: List<MindMapBranch>): Float {
        if (side.isEmpty()) return 220f
        return side.sumOf { b ->
            val exp = expandedBranchIds[b.id] != false
            val count = if (exp) b.nodes.size.coerceAtLeast(1) else 1
            max(115, count * 74)
        }.toFloat() + 120f
    }

    val worldHeightDpVal = max(680f, max(sideSlotsHeight(rightBranches), sideSlotsHeight(leftBranches)))
    val worldHeight = worldHeightDpVal.dp
    val centerX = worldWidth / 2f
    val centerY = worldHeight / 2f

    fun computeSideCoords(side: List<MindMapBranch>, isRight: Boolean): List<BranchLayoutCoords> {
        if (side.isEmpty()) return emptyList()
        val slotHeights = side.map { b ->
            val exp = expandedBranchIds[b.id] != false
            val count = if (exp) b.nodes.size.coerceAtLeast(1) else 1
            max(115f, count * 74f)
        }
        val totalSideH = slotHeights.sum()
        var cursorY = (worldHeightDpVal - totalSideH) / 2f
        val dir = if (isRight) 1f else -1f
        val branchCx = centerX + (255.dp * dir)
        val leafCx = centerX + (495.dp * dir)

        return side.mapIndexed { idx, branch ->
            val slotH = slotHeights[idx]
            val branchCy = (cursorY + slotH / 2f).dp
            val exp = expandedBranchIds[branch.id] != false
            val leafCoords = if (exp && branch.nodes.isNotEmpty()) {
                val leavesTotalH = branch.nodes.size * 70f
                val leafStartY = cursorY + (slotH - leavesTotalH) / 2f + 35f
                branch.nodes.mapIndexed { nIdx, leaf ->
                    Triple(leaf, leafCx, (leafStartY + nIdx * 70f).dp)
                }
            } else {
                emptyList()
            }
            cursorY += slotH
            BranchLayoutCoords(
                branch = branch,
                centerX = branchCx,
                centerY = branchCy,
                isRight = isRight,
                leaves = leafCoords
            )
        }
    }

    val layoutCoords = remember(map.id, map.branches, expandedBranchIds.toMap()) {
        computeSideCoords(rightBranches, true) + computeSideCoords(leftBranches, false)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clipToBounds()
            .pointerInput(map.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onTransform(pan, zoom)
                }
            }
            .testTag("mind_map_canvas")
    ) {
        val density = LocalDensity.current
        val fitScale = remember(maxWidth) { (maxWidth.value / 1060f).coerceIn(0.45f, 1.0f) }

        // Interactive World Container centered inside viewport and scaled via graphicsLayer
        Box(
            modifier = Modifier
                .size(worldWidth, worldHeight)
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                    translationX = panOffset.x
                    translationY = panOffset.y
                    transformOrigin = TransformOrigin.Center
                }
        ) {
            // Smooth Curved Bézier Connectors
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cxPx = with(density) { centerX.toPx() }
                val cyPx = with(density) { centerY.toPx() }

                layoutCoords.forEach { bLayout ->
                    val accent = BRANCH_ACCENTS[bLayout.branch.colorIndex % BRANCH_ACCENTS.size]
                    val bxPx = with(density) { bLayout.centerX.toPx() }
                    val byPx = with(density) { bLayout.centerY.toPx() }

                    val hubEdgeOffset = with(density) { (centralW / 2f).toPx() } * if (bLayout.isRight) 1f else -1f
                    val branchInOffset = with(density) { (branchW / 2f).toPx() } * if (bLayout.isRight) -1f else 1f
                    val startX = cxPx + hubEdgeOffset * 0.85f
                    val endX = bxPx + branchInOffset * 0.92f
                    val midX = (startX + endX) / 2f

                    val branchPath = Path().apply {
                        moveTo(startX, cyPx)
                        cubicTo(midX, cyPx, midX, byPx, endX, byPx)
                    }
                    drawPath(
                        path = branchPath,
                        color = accent.copy(alpha = 0.72f),
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                    )

                    bLayout.leaves.forEach { (_, lxDp, lyDp) ->
                        val lxPx = with(density) { lxDp.toPx() }
                        val lyPx = with(density) { lyDp.toPx() }
                        val bOutOffset = with(density) { (branchW / 2f).toPx() } * if (bLayout.isRight) 1f else -1f
                        val lInOffset = with(density) { (leafW / 2f).toPx() } * if (bLayout.isRight) -1f else 1f
                        val lsX = bxPx + bOutOffset * 0.92f
                        val leX = lxPx + lInOffset * 0.92f
                        val lMidX = (lsX + leX) / 2f

                        val leafPath = Path().apply {
                            moveTo(lsX, byPx)
                            cubicTo(lMidX, byPx, lMidX, lyPx, leX, lyPx)
                        }
                        drawPath(
                            path = leafPath,
                            color = accent.copy(alpha = 0.45f),
                            style = Stroke(width = 3f, cap = StrokeCap.Round)
                        )
                    }
                }
            }

            // Central Topic Hub
            val centralSelected = selectedNode is SelectedNode.Central
            Surface(
                onClick = onSelectCentral,
                shape = RoundedCornerShape(22.dp),
                shadowElevation = if (centralSelected) 8.dp else 4.dp,
                border = if (centralSelected) BorderStroke(2.5.dp, Color.White) else null,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = with(density) { (centerX - centralW / 2f).roundToPx() },
                            y = with(density) { (centerY - centralH / 2f).roundToPx() }
                        )
                    }
                    .size(centralW, centralH)
                    .testTag("mind_map_central_node")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Hub, contentDescription = null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = map.centralTopic,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Branch & Leaf Nodes
            layoutCoords.forEachIndexed { bIdx, bLayout ->
                val branch = bLayout.branch
                val accent = BRANCH_ACCENTS[branch.colorIndex % BRANCH_ACCENTS.size]
                val isBranchSelected = (selectedNode as? SelectedNode.Branch)?.branch?.id == branch.id
                val isExpanded = expandedBranchIds[branch.id] != false

                Surface(
                    onClick = { onSelectAndToggleBranch(branch) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isBranchSelected) accent else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(if (isBranchSelected) 2.5.dp else 1.5.dp, accent),
                    shadowElevation = if (isBranchSelected) 6.dp else 2.dp,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = with(density) { (bLayout.centerX - branchW / 2f).roundToPx() },
                                y = with(density) { (bLayout.centerY - branchH / 2f).roundToPx() }
                            )
                        }
                        .size(branchW, branchH)
                        .testTag("mind_map_branch_$bIdx")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isBranchSelected) Color.White else accent)
                        )
                        Text(
                            text = branch.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isBranchSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (branch.nodes.isNotEmpty()) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse branch" else "Expand branch",
                                tint = if (isBranchSelected) Color.White else accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                bLayout.leaves.forEachIndexed { nIdx, (leaf, lxDp, lyDp) ->
                    val isLeafSelected = (selectedNode as? SelectedNode.Leaf)?.leaf?.id == leaf.id
                    Surface(
                        onClick = { onSelectLeaf(branch, leaf) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isLeafSelected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isLeafSelected) 2.dp else 1.dp,
                            color = if (isLeafSelected) accent else accent.copy(alpha = 0.45f)
                        ),
                        shadowElevation = if (isLeafSelected) 4.dp else 1.dp,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = with(density) { (lxDp - leafW / 2f).roundToPx() },
                                    y = with(density) { (lyDp - leafH / 2f).roundToPx() }
                                )
                            }
                            .size(leafW, leafH)
                            .testTag("mind_map_leaf_${bIdx}_$nIdx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = leaf.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isLeafSelected) FontWeight.Bold else FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (leaf.formulaOrFact.isNotBlank()) {
                                Icon(
                                    Icons.Filled.Functions,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top-left gentle helper chip
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = mindMapStrings.tapNodeHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Bottom-right Zoom & Expand Controls
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallFloatingActionButton(
                onClick = { onToggleExpandAll(!allExpanded) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("mind_map_expand_toggle")
            ) {
                Icon(
                    imageVector = if (allExpanded) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore,
                    contentDescription = if (allExpanded) mindMapStrings.collapseAll else mindMapStrings.expandAll
                )
            }
            SmallFloatingActionButton(
                onClick = { onZoomStep(0.84f) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("mind_map_zoom_out")
            ) {
                Icon(Icons.Filled.Remove, contentDescription = mindMapStrings.zoomOut)
            }
            SmallFloatingActionButton(
                onClick = { onResetFit(fitScale) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("mind_map_zoom_fit")
            ) {
                Icon(Icons.Filled.CenterFocusStrong, contentDescription = mindMapStrings.fitReset)
            }
            SmallFloatingActionButton(
                onClick = { onZoomStep(1.20f) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("mind_map_zoom_in")
            ) {
                Icon(Icons.Filled.Add, contentDescription = mindMapStrings.zoomIn)
            }
        }
    }
}

@Composable
private fun MindMapOutlineView(
    map: MindMapDocument,
    mindMapStrings: MindMapStrings,
    expandedBranchIds: MutableMap<String, Boolean>,
    selectedNode: SelectedNode,
    onSelectNode: (SelectedNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .testTag("mind_map_outline_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                onClick = { onSelectNode(SelectedNode.Central) },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                border = BorderStroke(
                    if (selectedNode is SelectedNode.Central) 2.dp else 1.dp,
                    MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = mindMapStrings.centralConceptLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = map.centralTopic,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (map.centralSummary.isNotBlank()) {
                        Text(
                            text = map.centralSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        itemsIndexed(map.branches, key = { _, b -> b.id }) { bIdx, branch ->
            val accent = BRANCH_ACCENTS[branch.colorIndex % BRANCH_ACCENTS.size]
            val expanded = expandedBranchIds[branch.id] != false
            val isSelected = (selectedNode as? SelectedNode.Branch)?.branch?.id == branch.id

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                text = "${bIdx + 1}. ${branch.title}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        Row {
                            TextButton(onClick = { onSelectNode(SelectedNode.Branch(branch)) }) {
                                Text(mindMapStrings.subtopicsLabel)
                            }
                            IconButton(onClick = { expandedBranchIds[branch.id] = !expanded }) {
                                Icon(
                                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = "Toggle branch"
                                )
                            }
                        }
                    }

                    if (branch.summary.isNotBlank()) {
                        Text(
                            text = branch.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = expanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            branch.nodes.forEach { leaf ->
                                val leafSelected = (selectedNode as? SelectedNode.Leaf)?.leaf?.id == leaf.id
                                Surface(
                                    onClick = { onSelectNode(SelectedNode.Leaf(branch, leaf)) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (leafSelected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        if (leafSelected) 1.5.dp else 1.dp,
                                        if (leafSelected) accent else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = leaf.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (leaf.detail.isNotBlank()) {
                                            Text(
                                                text = leaf.detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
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
}

private data class MindMapNodeDetailUi(
    val badge: String,
    val title: String,
    val body: String,
    val formula: String,
    val tip: String,
    val accent: Color,
    val speechKey: String,
)

@Composable
private fun MindMapDetailPanel(
    map: MindMapDocument,
    selectedNode: SelectedNode,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    mindMapStrings: MindMapStrings,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    val detailUi = when (selectedNode) {
        is SelectedNode.Central -> MindMapNodeDetailUi(
            badge = mindMapStrings.centralConceptLabel,
            title = map.centralTopic,
            body = map.centralSummary.ifBlank { "${map.branches.size} key branches covering ${map.title}." },
            formula = "",
            tip = "",
            accent = MaterialTheme.colorScheme.primary,
            speechKey = "central_${map.id}"
        )
        is SelectedNode.Branch -> {
            val b = selectedNode.branch
            val childList = b.nodes.joinToString(" • ") { it.title }
            val fullBody = buildString {
                if (b.summary.isNotBlank()) appendLine(b.summary)
                if (childList.isNotBlank()) append("${mindMapStrings.subtopicsLabel}: $childList")
            }.trim()
            MindMapNodeDetailUi(
                badge = b.title,
                title = b.title,
                body = fullBody,
                formula = "",
                tip = "",
                accent = BRANCH_ACCENTS[b.colorIndex % BRANCH_ACCENTS.size],
                speechKey = "branch_${map.id}_${b.id}"
            )
        }
        is SelectedNode.Leaf -> {
            val b = selectedNode.branch
            val l = selectedNode.leaf
            MindMapNodeDetailUi(
                badge = b.title,
                title = l.title,
                body = l.detail,
                formula = l.formulaOrFact,
                tip = l.examTip,
                accent = BRANCH_ACCENTS[b.colorIndex % BRANCH_ACCENTS.size],
                speechKey = "leaf_${map.id}_${l.id}"
            )
        }
    }

    val badge = detailUi.badge
    val nodeTitle = detailUi.title
    val nodeBody = detailUi.body
    val nodeFormula = detailUi.formula
    val nodeTip = detailUi.tip
    val accent = detailUi.accent
    val speechKey = detailUi.speechKey

    Surface(
        tonalElevation = 4.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mind_map_detail_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 270.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = nodeTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (nodeBody.isNotBlank()) {
                Text(
                    text = nodeBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (nodeFormula.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Functions, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(17.dp))
                        Column {
                            Text(mindMapStrings.formulaOrFactLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                            Text(nodeFormula, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
            }

            if (nodeTip.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(17.dp))
                        Column {
                            Text(mindMapStrings.examTipLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                            Text(nodeTip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
            }

            val fullSpoken = buildString {
                append(nodeTitle)
                if (nodeBody.isNotBlank()) append(". $nodeBody")
                if (nodeFormula.isNotBlank()) append(". $nodeFormula")
                if (nodeTip.isNotBlank()) append(". $nodeTip")
            }

            QuestionDoubtActionRow(
                speechId = speechKey,
                voiceState = voiceState,
                strings = strings,
                onListenOrStop = {
                    onSpeakOrToggle(speechKey, fullSpoken, map.appLanguage())
                },
                onAskAiTutor = {
                    onOpenDoubtAssistant(
                        DoubtQuestionContext(
                            id = speechKey,
                            question = "Mind Map Topic: ${map.title} -> $nodeTitle",
                            options = emptyList(),
                            correctIndex = 0,
                            selectedIndex = null,
                            explanation = buildString {
                                appendLine(nodeBody)
                                if (nodeFormula.isNotBlank()) appendLine("Key Formula/Fact: $nodeFormula")
                                if (nodeTip.isNotBlank()) appendLine("Exam Tip: $nodeTip")
                            }.trim(),
                            sourceLanguage = map.appLanguage(),
                            examTrack = map.subject
                        )
                    )
                },
                testTagPrefix = "mind_map_detail"
            )
        }
    }
}
