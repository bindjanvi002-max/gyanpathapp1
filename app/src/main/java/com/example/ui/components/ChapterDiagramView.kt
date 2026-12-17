package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.localization.PrepareNotesStrings
import com.example.model.DiagramEdge
import com.example.model.DiagramNode
import com.example.model.DiagramTier

private data class TierStyle(
    val accent: Color,
    val container: Color,
    val icon: ImageVector,
)

private data class NodeBounds(
    val topLeft: Offset,
    val size: IntSize,
) {
    val centerBottom: Offset get() = Offset(topLeft.x + size.width / 2f, topLeft.y + size.height.toFloat())
    val centerTop: Offset get() = Offset(topLeft.x + size.width / 2f, topLeft.y)
}

private fun styleForTier(tier: DiagramTier): TierStyle = when (tier) {
    DiagramTier.CORE -> TierStyle(
        accent = Color(0xFF1D4ED8),
        container = Color(0xFFDBEAFE),
        icon = Icons.Filled.Hub
    )
    DiagramTier.MECHANISM -> TierStyle(
        accent = Color(0xFF0D9488),
        container = Color(0xFFCCFBF1),
        icon = Icons.Filled.Bolt
    )
    DiagramTier.APPLICATION -> TierStyle(
        accent = Color(0xFFD97706),
        container = Color(0xFFFEF3C7),
        icon = Icons.Filled.Lightbulb
    )
    DiagramTier.TRAP -> TierStyle(
        accent = Color(0xFF7C3AED),
        container = Color(0xFFEDE9FE),
        icon = Icons.Filled.WarningAmber
    )
}

@Composable
private fun tierLabel(tier: DiagramTier, strings: PrepareNotesStrings): String = when (tier) {
    DiagramTier.CORE -> strings.tierCoreLabel
    DiagramTier.MECHANISM -> strings.tierMechanismLabel
    DiagramTier.APPLICATION -> strings.tierApplicationLabel
    DiagramTier.TRAP -> strings.tierTrapLabel
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChapterDiagramView(
    diagramTitle: String,
    nodes: List<DiagramNode>,
    edges: List<DiagramEdge>,
    selectedNodeId: String?,
    strings: PrepareNotesStrings,
    onSelectNode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val nodeById = remember(nodes) { nodes.associateBy { it.id } }
    val activeNode = nodeById[selectedNodeId] ?: nodes.firstOrNull()
    val boundsMap = remember(nodes) { mutableStateMapOf<String, NodeBounds>() }

    val coreNodes = remember(nodes) { nodes.filter { it.tierEnum() == DiagramTier.CORE }.ifEmpty { nodes.take(1) } }
    val mechNodes = remember(nodes) { nodes.filter { it.tierEnum() == DiagramTier.MECHANISM } }
    val appNodes = remember(nodes) { nodes.filter { it.tierEnum() == DiagramTier.APPLICATION } }
    val trapNodes = remember(nodes) { nodes.filter { it.tierEnum() == DiagramTier.TRAP } }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header & tier legend
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = diagramTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = strings.diagramHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DiagramTier.entries.forEach { tier ->
                        val st = styleForTier(tier)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = st.container
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(st.accent)
                                )
                                Text(
                                    text = tierLabel(tier, strings),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = st.accent
                                )
                            }
                        }
                    }
                }
            }
        }

        // Interactive Canvas-connected tier flowchart
        var canvasCoords by remember {
            mutableStateOf<LayoutCoordinates?>(null)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                )
                .onGloballyPositioned { canvasCoords = it }
                .padding(12.dp)
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                edges.forEach { edge ->
                    val from = boundsMap[edge.fromId] ?: return@forEach
                    val to = boundsMap[edge.toId] ?: return@forEach
                    val isHighlighted = activeNode?.id == edge.fromId || activeNode?.id == edge.toId
                    val fromTier = nodeById[edge.fromId]?.tierEnum() ?: DiagramTier.CORE
                    val lineColor = styleForTier(fromTier).accent.copy(alpha = if (isHighlighted) 0.92f else 0.36f)
                    val start = from.centerBottom
                    val end = to.centerTop
                    val midY = (start.y + end.y) / 2f

                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        cubicTo(
                            start.x, midY,
                            end.x, midY,
                            end.x, end.y
                        )
                    }
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(
                            width = if (isHighlighted) 5f else 3f,
                            cap = StrokeCap.Round
                        )
                    )
                    // Small target anchor dot
                    drawCircle(
                        color = lineColor,
                        radius = if (isHighlighted) 7f else 4.5f,
                        center = end
                    )
                }
            }

            val reportBounds: (String, LayoutCoordinates) -> Unit = { id, coords ->
                val container = canvasCoords
                if (container != null && container.isAttached && coords.isAttached) {
                    boundsMap[id] = NodeBounds(
                        topLeft = container.localPositionOf(coords, Offset.Zero),
                        size = coords.size
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                TierRow(
                    nodes = coreNodes,
                    activeNodeId = activeNode?.id,
                    strings = strings,
                    onPositioned = reportBounds,
                    onSelectNode = onSelectNode
                )
                if (mechNodes.isNotEmpty()) {
                    TierRow(
                        nodes = mechNodes,
                        activeNodeId = activeNode?.id,
                        strings = strings,
                        onPositioned = reportBounds,
                        onSelectNode = onSelectNode
                    )
                }
                if (appNodes.isNotEmpty()) {
                    TierRow(
                        nodes = appNodes,
                        activeNodeId = activeNode?.id,
                        strings = strings,
                        onPositioned = reportBounds,
                        onSelectNode = onSelectNode
                    )
                }
                if (trapNodes.isNotEmpty()) {
                    TierRow(
                        nodes = trapNodes,
                        activeNodeId = activeNode?.id,
                        strings = strings,
                        onPositioned = reportBounds,
                        onSelectNode = onSelectNode
                    )
                }
            }
        }

        // Selected Node Detail Card
        if (activeNode != null) {
            val st = styleForTier(activeNode.tierEnum())
            val outgoing = edges.filter { it.fromId == activeNode.id }
                .mapNotNull { edge ->
                    nodeById[edge.toId]?.let { target ->
                        val rel = edge.relationLabel.ifBlank { "->" }
                        "$rel ${target.label}"
                    }
                }
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, st.accent.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("diagram_selected_node_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(st.container),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(st.icon, contentDescription = null, tint = st.accent, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.selectedNodeTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = st.accent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeNode.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (activeNode.subtitle.isNotBlank()) {
                        Text(
                            text = activeNode.subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = activeNode.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (activeNode.formulaOrFact.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = st.container.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Functions, contentDescription = null, tint = st.accent, modifier = Modifier.size(16.dp))
                                Text(
                                    text = activeNode.formulaOrFact,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = st.accent
                                )
                            }
                        }
                    }
                    if (outgoing.isNotEmpty()) {
                        Text(
                            text = "${strings.connectedToPrefix}: ${outgoing.joinToString(" • ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TierRow(
    nodes: List<DiagramNode>,
    activeNodeId: String?,
    strings: PrepareNotesStrings,
    onPositioned: (String, LayoutCoordinates) -> Unit,
    onSelectNode: (String) -> Unit,
) {
    // Pair into rows of 2 so cards remain roomy and readable even on compact phones
    val chunks = nodes.chunked(2)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        chunks.forEach { rowNodes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowNodes.forEach { node ->
                    val st = styleForTier(node.tierEnum())
                    val isSelected = node.id == activeNodeId
                    Card(
                        onClick = { onSelectNode(node.id) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) st.container else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) st.accent else st.accent.copy(alpha = 0.45f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp),
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { coords -> onPositioned(node.id, coords) }
                            .testTag("diagram_node_${node.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(st.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(st.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                }
                                Text(
                                    text = tierLabel(node.tierEnum(), strings),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = st.accent,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = node.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (node.subtitle.isNotBlank()) {
                                Text(
                                    text = node.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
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
