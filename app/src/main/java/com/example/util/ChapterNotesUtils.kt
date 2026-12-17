package com.example.util

import com.example.model.AppLanguage
import com.example.model.ChapterNoteSection
import com.example.model.ChapterNotesAiResult
import com.example.model.DiagramEdge
import com.example.model.DiagramNode
import com.example.model.DiagramTier
import com.example.model.PreparedChapterNotes
import com.example.model.QuizSource

/**
 * Pure Kotlin normalization & resilient fallback builder for Prepare Notes.
 * Kept free of org.json / Android framework dependencies so JVM unit tests run reliably.
 */
object ChapterNotesUtils {

    fun normalizeDiagram(
        chapterName: String,
        rawNodes: List<DiagramNode>,
        rawEdges: List<DiagramEdge>,
        sections: List<ChapterNoteSection>,
    ): Pair<List<DiagramNode>, List<DiagramEdge>> {
        val cleanedNodes = rawNodes
            .filter { it.label.isNotBlank() }
            .take(10)
            .mapIndexed { idx, node ->
                val tier = when {
                    idx == 0 -> DiagramTier.CORE.code
                    node.tier.trim().uppercase() in setOf(
                        DiagramTier.CORE.code,
                        DiagramTier.MECHANISM.code,
                        DiagramTier.APPLICATION.code,
                        DiagramTier.TRAP.code
                    ) -> node.tier.trim().uppercase()
                    idx <= 2 -> DiagramTier.MECHANISM.code
                    idx <= 4 -> DiagramTier.APPLICATION.code
                    else -> DiagramTier.TRAP.code
                }
                node.copy(
                    id = node.id.trim().ifBlank { "node_${idx + 1}" }.take(36),
                    label = node.label.trim().take(72),
                    subtitle = node.subtitle.trim().take(120),
                    detail = node.detail.trim().ifBlank { node.subtitle.trim().ifBlank { node.label.trim() } }.take(450),
                    formulaOrFact = node.formulaOrFact.trim().take(200),
                    tier = tier
                )
            }

        val finalNodes = if (cleanedNodes.size >= 4) {
            cleanedNodes
        } else {
            buildDefaultDiagramNodes(chapterName, sections, cleanedNodes)
        }

        val validIds = finalNodes.map { it.id }.toSet()
        val filteredEdges = rawEdges
            .filter { it.fromId in validIds && it.toId in validIds && it.fromId != it.toId }
            .distinctBy { it.fromId to it.toId }
            .take(14)
            .map {
                it.copy(
                    fromId = it.fromId.trim(),
                    toId = it.toId.trim(),
                    relationLabel = it.relationLabel.trim().take(36)
                )
            }

        val finalEdges = if (filteredEdges.size >= 3) {
            filteredEdges
        } else {
            buildConnectedEdges(finalNodes)
        }

        return finalNodes to finalEdges
    }

    private fun buildDefaultDiagramNodes(
        chapterName: String,
        sections: List<ChapterNoteSection>,
        existing: List<DiagramNode>,
    ): List<DiagramNode> {
        val safeTitle = chapterName.trim().ifBlank { "Core Chapter" }.take(56)
        val defaults = mutableListOf<DiagramNode>()
        defaults.add(
            existing.firstOrNull() ?: DiagramNode(
                id = "node_1",
                label = safeTitle,
                subtitle = "Core Foundation",
                detail = sections.firstOrNull()?.summary?.ifBlank { "Central concept hub connecting principles, laws, and applications." }
                    ?: "Central concept hub connecting principles, laws, and applications.",
                formulaOrFact = sections.firstOrNull()?.formulasOrFacts?.firstOrNull().orEmpty(),
                tier = DiagramTier.CORE.code
            )
        )
        val s1 = sections.getOrNull(0)
        val s2 = sections.getOrNull(1)
        val s3 = sections.getOrNull(2)
        defaults.add(
            DiagramNode(
                id = "node_2",
                label = s1?.heading?.ifBlank { "Key Principle" }?.take(60) ?: "Key Principle",
                subtitle = "Mechanism & Law",
                detail = s1?.keyPoints?.firstOrNull() ?: "Fundamental law governing how this topic works.",
                formulaOrFact = s1?.formulasOrFacts?.firstOrNull().orEmpty(),
                tier = DiagramTier.MECHANISM.code
            )
        )
        defaults.add(
            DiagramNode(
                id = "node_3",
                label = s2?.heading?.ifBlank { "Formula & Derivation" }?.take(60) ?: "Formula & Derivation",
                subtitle = "Core Relations",
                detail = s2?.keyPoints?.firstOrNull() ?: "Quantitative relations and boundary conditions.",
                formulaOrFact = s2?.formulasOrFacts?.firstOrNull().orEmpty(),
                tier = DiagramTier.MECHANISM.code
            )
        )
        defaults.add(
            DiagramNode(
                id = "node_4",
                label = s3?.heading?.ifBlank { "Exam Application" }?.take(60) ?: "Exam Application",
                subtitle = "Problem Solving",
                detail = s3?.keyPoints?.firstOrNull() ?: "Step-by-step application in board and entrance questions.",
                formulaOrFact = s3?.memoryHook.orEmpty(),
                tier = DiagramTier.APPLICATION.code
            )
        )
        defaults.add(
            DiagramNode(
                id = "node_5",
                label = "Common Traps & Checks",
                subtitle = "High-Yield Caution",
                detail = "Verify units, sign conventions, and exceptions before locking the final answer.",
                formulaOrFact = "Check edge cases & units",
                tier = DiagramTier.TRAP.code
            )
        )
        return defaults
    }

    private fun buildConnectedEdges(nodes: List<DiagramNode>): List<DiagramEdge> {
        if (nodes.size < 2) return emptyList()
        val root = nodes.first()
        val edges = mutableListOf<DiagramEdge>()
        val mechanisms = nodes.drop(1).filter { it.tierEnum() == DiagramTier.MECHANISM }
        val applications = nodes.drop(1).filter { it.tierEnum() == DiagramTier.APPLICATION }
        val traps = nodes.drop(1).filter { it.tierEnum() == DiagramTier.TRAP }

        val firstLayer = mechanisms.ifEmpty { nodes.drop(1).take(2) }
        firstLayer.forEach { target ->
            edges += DiagramEdge(fromId = root.id, toId = target.id, relationLabel = "builds on")
        }
        val secondLayer = applications.ifEmpty { nodes.drop(1).filterNot { it in firstLayer }.take(2) }
        secondLayer.forEachIndexed { idx, appNode ->
            val src = firstLayer.getOrNull(idx % firstLayer.size) ?: root
            edges += DiagramEdge(fromId = src.id, toId = appNode.id, relationLabel = "applies to")
        }
        traps.forEach { trapNode ->
            val src = secondLayer.lastOrNull() ?: firstLayer.lastOrNull() ?: root
            edges += DiagramEdge(fromId = src.id, toId = trapNode.id, relationLabel = "watch out")
        }
        return edges.distinctBy { it.fromId to it.toId }
    }

    fun buildFallbackChapterNotes(
        chapterName: String,
        subject: String,
        classOrExam: String,
        focusHint: String,
        syllabusBrief: String,
        sources: List<QuizSource> = emptyList(),
    ): ChapterNotesAiResult {
        val cleanChapter = chapterName.trim().ifBlank { "Core Study Chapter" }
        val cleanSubject = subject.trim().ifBlank { "General Studies" }
        val cleanLevel = classOrExam.trim().ifBlank { "Board & Competitive Prep" }

        val briefBullets = syllabusBrief
            .split('\n', '•', ';')
            .map { it.trim().trimStart('-', '*', ' ') }
            .filter { it.length >= 18 }
            .distinct()
            .take(8)

        val focusSnippet = focusHint.trim().takeIf { it.isNotBlank() }

        val sections = listOf(
            ChapterNoteSection(
                id = "sec_1",
                heading = "1. Foundational Concepts — $cleanChapter",
                summary = "Core definitions, terminology, and scope prescribed for $cleanLevel ($cleanSubject).",
                keyPoints = listOfNotNull(
                    briefBullets.getOrNull(0) ?: "Master the fundamental definitions and physical/conceptual meaning of $cleanChapter.",
                    briefBullets.getOrNull(1) ?: "Identify the key variables, assumptions, and standard conditions used in $cleanLevel questions.",
                    focusSnippet?.let { "Special focus: $it" }
                ),
                formulasOrFacts = listOfNotNull(
                    briefBullets.getOrNull(2) ?: "Always write given quantities and units before substituting into formulas."
                ),
                memoryHook = "Connect the main definition to a real-world example first."
            ),
            ChapterNoteSection(
                id = "sec_2",
                heading = "2. Laws, Mechanisms & Relationships",
                summary = "How core quantities interact and transform across standard $cleanLevel problems.",
                keyPoints = listOf(
                    briefBullets.getOrNull(3) ?: "Break multi-step mechanisms into cause -> process -> measurable outcome.",
                    briefBullets.getOrNull(4) ?: "Compare limiting cases (zero, maximum, equilibrium) to sanity-check derived results."
                ),
                formulasOrFacts = listOf(
                    briefBullets.getOrNull(5) ?: "Track proportionality (direct vs inverse) and sign conventions carefully."
                ),
                memoryHook = "Trace direction/sign at every transition step."
            ),
            ChapterNoteSection(
                id = "sec_3",
                heading = "3. High-Yield Exam Strategy & Applications",
                summary = "Scoring patterns and common multi-concept twists in $cleanLevel.",
                keyPoints = listOf(
                    briefBullets.getOrNull(6) ?: "Practice both direct conceptual checks and multi-step numerical/application variants.",
                    briefBullets.getOrNull(7) ?: "Eliminate options using dimensional consistency and boundary checks."
                ),
                formulasOrFacts = listOf("Verify SI / standard units and exception cases before finalizing."),
                memoryHook = "Check units + boundary condition + exception in 5 seconds."
            )
        )

        val (nodes, edges) = normalizeDiagram(cleanChapter, emptyList(), emptyList(), sections)

        val tutorEn = buildString {
            appendLine("Welcome! Let's understand **$cleanChapter** ($cleanSubject) for **$cleanLevel** step by step like a personal tutor.")
            appendLine()
            appendLine("1. Big Picture: Think of $cleanChapter as three connected building blocks — core definitions, the governing laws/relations, and how $cleanLevel questions test them.")
            appendLine("2. How It Works: Whenever you solve a problem from $cleanChapter, first list what is given, check standard conditions, and track how changing one variable affects the result.")
            appendLine("3. Exam Success Tip: Watch out for unit mismatches, sign flips, and boundary exceptions. Tap the Visual Diagram tab to trace every concept link, and ask me any doubt below!")
        }.trim()

        val tutorHi = buildString {
            appendLine("नमस्ते! आइए **$cleanLevel** ($cleanSubject) के लिए **$cleanChapter** को एक शिक्षक की तरह आसान भाषा में समझते हैं:")
            appendLine()
            appendLine("1. मुख्य विचार: इस अध्याय में सबसे पहले मूल परिभाषा और शर्तों को समझें, फिर उनके बीच के नियम और सूत्र देखें।")
            appendLine("2. हल करने का तरीका: किसी भी प्रश्न में पहले दिए गए मान (given values) लिखें, इकाई (unit) जाँचें और फिर चरण-दर-चरण सूत्र लगाएँ।")
            appendLine("3. परीक्षा टिप: $cleanLevel में चिह्न (+ / -), अपवाद और सीमा शर्तों (boundary cases) पर खास ध्यान दें। नीचे कोई भी शंका पूछें!")
        }.trim()

        val tutorMr = buildString {
            appendLine("नमस्कार! चला तर मग **$cleanLevel** ($cleanSubject) साठी **$cleanChapter** हा धडा सोप्या भाषेत शिक्षकांसारखा समजून घेऊया:")
            appendLine()
            appendLine("1. मूळ संकल्पना: या धड्यात प्रथम मुख्य व्याख्या आणि अटी नीट समजून घ्या, त्यानंतर त्यामागील नियम व सूत्रे लक्षात ठेवा.")
            appendLine("2. प्रश्न सोडवण्याची पद्धत: कोणताही प्रश्न सोडवताना आधी दिलेली माहिती आणि एकके (units) तपासा आणि मग टप्प्याटप्प्याने सूत्र वापरा.")
            appendLine("3. परीक्षा टिप: $cleanLevel परीक्षेत चिन्हांचे नियम (+ / -), अपवाद आणि एककांचे रूपांतर याकडे विशेष लक्ष द्या. शंका असल्यास खाली विचारा!")
        }.trim()

        return ChapterNotesAiResult(
            chapterName = cleanChapter,
            subject = cleanSubject,
            classOrExam = cleanLevel,
            overview = "Structured revision guide for $cleanChapter tailored to $cleanLevel ($cleanSubject). Review the core sections, explore the colourful concept flowchart, and switch tutor languages (EN / HI / MR) anytime.",
            sections = sections,
            keyFormulas = sections.flatMap { it.formulasOrFacts }.distinct().take(6),
            workedExample = "Example approach for $cleanChapter: (1) Identify target concept and given data; (2) Apply the governing relation with consistent units; (3) Cross-check using limiting values.",
            examTraps = listOf(
                "Mixing up SI and CGS/non-standard units mid-calculation.",
                "Overlooking boundary conditions, sign conventions, or curriculum exceptions."
            ),
            diagramTitle = "$cleanChapter — Concept Flowchart",
            diagramNodes = nodes,
            diagramEdges = edges,
            tutorEn = tutorEn,
            tutorHi = tutorHi,
            tutorMr = tutorMr,
            webSources = sources
        )
    }

    fun buildNotesSpeechSummary(
        notes: PreparedChapterNotes,
        tutorLanguage: AppLanguage,
    ): String {
        val tutorScript = notes.tutorScriptFor(tutorLanguage)
        return cleanForSpeech(tutorScript)
    }

    fun cleanForSpeech(raw: String): String =
        raw.replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace("#", "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
