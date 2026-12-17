package com.example

import com.example.ads.AdDisplayPolicy
import com.example.ads.AdMobConfig
import com.example.data.evaluateMcqPaperLocally
import com.example.data.normalizeAlternatingRoles
import com.example.data.repairJsonObject
import com.example.legal.PrivacyPolicyData
import com.example.localization.pageExtractorStringsFor
import com.example.localization.paperAnalysisStringsFor
import com.example.localization.privacyAndNotificationStringsFor
import com.example.model.AppLanguage
import com.example.notifications.HinglishNotificationCatalog
import com.example.notifications.HinglishReminderCopy
import java.util.Calendar
import java.util.TimeZone
import com.example.model.MindMapBranch
import com.example.model.MindMapDocument
import com.example.model.MindMapLeafNode
import com.example.model.ChapterQuestionType
import com.example.model.ChapterTestPaper
import com.example.model.ChapterTestQuestion
import com.example.model.ChapterTestScoringMode
import com.example.model.DifficultyLevel
import com.example.model.ExtractedLineQuestion
import com.example.model.PageQuestionCategory
import com.example.model.PageQuestionFilter
import com.example.model.PageSourceType
import com.example.model.PaperAnalysisExamTrack
import com.example.model.PaperAnalysisReport
import com.example.model.QuizSource
import com.example.model.SolvedQuestionResult
import com.example.model.DiagramTier
import com.example.model.StudyItem
import com.example.model.StudyStep
import com.example.model.TextbookPageAnalysis
import com.example.util.ChapterNotesUtils
import com.example.util.ChapterTestGenerationUtils
import com.example.util.MindMapRecoveryUtils
import com.example.util.PageQuestionUtils
import com.example.util.PaperAnalysisUtils
import com.example.util.SearchVerdictStatus
import com.example.util.ShortNotesUtils
import com.example.util.SolverVerificationUtils
import com.example.viewmodel.ChapterNotesDraftState
import com.example.viewmodel.ChapterTestDraftState
import com.example.viewmodel.DetailUiState
import com.example.viewmodel.MindMapDraftState
import com.example.viewmodel.PageExtractorDraftState
import com.example.viewmodel.PaperAnalysisDraftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GyanPathCoreLogicTest {

    @Test
    fun `chapter test +4 minus 1 competitive scoring calculates positive negative and zero marks accurately`() {
        val questions = (1..10).map { i ->
            ChapterTestQuestion(
                id = "q_$i",
                questionType = ChapterQuestionType.MCQ.code,
                marks = 4,
                prompt = "Physics question $i",
                options = listOf("A", "B", "C", "D"),
                correctOptionIndex = 0,
                modelAnswer = "Option A is correct."
            )
        }
        val paper = ChapterTestPaper(
            id = "test_comp",
            title = "Electrostatics +4/-1",
            scoringMode = ChapterTestScoringMode.COMPETITIVE.code,
            totalMarks = 40,
            questions = questions
        )

        // 3 correct (+12), 5 wrong (-5), 2 skipped (0) => net 7.0
        val answers = mapOf(
            "q_1" to 0,
            "q_2" to 0,
            "q_3" to 0,
            "q_4" to 1,
            "q_5" to 2,
            "q_6" to 3,
            "q_7" to 1,
            "q_8" to 2
        )

        val eval = evaluateMcqPaperLocally(paper, answers, "Not attempted")
        assertEquals(3, eval.correctCount)
        assertEquals(5, eval.wrongCount)
        assertEquals(2, eval.skippedCount)
        assertEquals(7.0, eval.netMcqMarks, 0.001)

        // Negative net score check: 1 correct (+4), 9 wrong (-9) => net -5.0
        val mostlyWrong = (1..10).associate { i -> "q_$i" to if (i == 1) 0 else 2 }
        val negEval = evaluateMcqPaperLocally(paper, mostlyWrong, "Not attempted")
        assertEquals(-5.0, negEval.netMcqMarks, 0.001)
    }

    @Test
    fun `chapter test standard 40 MCQ mode awards 1 mark per correct and 0 penalty for wrong`() {
        val questions = (1..40).map { i ->
            ChapterTestQuestion(
                id = "q_$i",
                questionType = ChapterQuestionType.MCQ.code,
                marks = 1,
                prompt = "Bio question $i",
                options = listOf("A", "B", "C", "D"),
                correctOptionIndex = 1,
                modelAnswer = "Option B is correct."
            )
        }
        val paper = ChapterTestPaper(
            id = "test_std",
            title = "Cell Biology 40 MCQs",
            scoringMode = ChapterTestScoringMode.STANDARD.code,
            totalMarks = 40,
            questions = questions
        )

        val answers = (1..40).associate { i -> "q_$i" to if (i <= 25) 1 else 0 }
        val eval = evaluateMcqPaperLocally(paper, answers, "Not attempted")

        assertEquals(25, eval.correctCount)
        assertEquals(15, eval.wrongCount)
        assertEquals(0, eval.skippedCount)
        assertEquals(25.0, eval.netMcqMarks, 0.001)
    }

    @Test
    fun `chat history sanitizer drops leading model turns merges consecutive roles and bridges trailing user turn`() {
        val raw = listOf(
            "model" to "Initial greeting",
            "user" to "First doubt",
            "user" to "Wait also explain step 2",
            "model" to "Here is the explanation.",
            "user" to "Still confused about sign"
        )

        val normalized = normalizeAlternatingRoles(raw)
        assertEquals(4, normalized.size)
        assertEquals("user", normalized[0].first)
        assertTrue(normalized[0].second.contains("First doubt") && normalized[0].second.contains("step 2"))
        assertEquals("model", normalized[1].first)
        assertEquals("user", normalized[2].first)
        assertEquals("model", normalized[3].first)
    }

    @Test
    fun `mind map stream json repair closes truncated structures and MindMapDocument counts leaves accurately`() {
        val truncatedJson = """
            ```json
            {
              "title": "Organic Reactions",
              "subject": "Chemistry",
              "branches": [
                {
                  "id": "b1",
                  "title": "Nucleophilic Substitution",
                  "nodes": [
                    {
                      "id": "n1",
                      "title": "SN2 Mechanism",
                      "examTip": "Polar aprotic solvents
        """.trimIndent()

        val repaired = repairJsonObject(truncatedJson)
        assertTrue(repaired.startsWith("{"))
        assertTrue(repaired.endsWith("}]}"))
        assertEquals(repaired.count { it == '{' }, repaired.count { it == '}' })
        assertEquals(repaired.count { it == '[' }, repaired.count { it == ']' })

        val doc = MindMapDocument(
            id = "map_1",
            title = "Thermodynamics Mind Map",
            subject = "Physics",
            language = "HI",
            centralTopic = "Laws of Thermodynamics",
            branches = listOf(
                MindMapBranch(
                    id = "b1",
                    title = "First Law",
                    nodes = listOf(
                        MindMapLeafNode(id = "n1", title = "Isothermal"),
                        MindMapLeafNode(id = "n2", title = "Adiabatic")
                    )
                ),
                MindMapBranch(
                    id = "b2",
                    title = "Second Law",
                    nodes = listOf(MindMapLeafNode(id = "n3", title = "Carnot Cycle"))
                )
            )
        )

        assertEquals(AppLanguage.HI, doc.appLanguage())
        assertEquals(3, doc.totalLeafCount())
    }

    @Test
    fun `solver verification detects MCQ options and triggers recheck only when uncertain or missing option anchor`() {
        val mcqPrompt = "Find work done in isothermal expansion.\n(A) nRT ln(V2/V1)\n(B) 0\n(C) nCv dT\n(D) P dV"
        assertTrue(SolverVerificationUtils.containsMultipleChoiceOptions(mcqPrompt))
        assertFalse(SolverVerificationUtils.containsMultipleChoiceOptions("Solve x^2 - 5x + 6 = 0"))

        val base = SolvedQuestionResult(
            questionText = mcqPrompt,
            subject = "Physics",
            difficulty = DifficultyLevel.MEDIUM,
            finalAnswer = "Option (A) nRT ln(V2/V1)",
            steps = listOf(StudyStep(1, "Integrate P dV", "W = integral of (nRT/V) dV = nRT ln(V2/V1)")),
            keyConcept = "Isothermal work",
            verificationNote = "Units match Joules and matches option (A)."
        )
        assertFalse(SolverVerificationUtils.needsFastMathOrOptionRecheck(base))

        // Blank verification note => trigger fast recheck
        assertTrue(SolverVerificationUtils.needsFastMathOrOptionRecheck(base.copy(verificationNote = "")))

        // Uncertainty language => trigger fast recheck
        assertTrue(
            SolverVerificationUtils.needsFastMathOrOptionRecheck(
                base.copy(verificationNote = "Sign is approximate and not sure if V2/V1 or V1/V2.")
            )
        )

        // MCQ without option anchor in finalAnswer or verificationNote => trigger fast recheck
        assertTrue(
            SolverVerificationUtils.needsFastMathOrOptionRecheck(
                base.copy(
                    finalAnswer = "nRT ln(V2/V1)",
                    verificationNote = "Integral evaluated cleanly."
                )
            )
        )
    }

    @Test
    fun `search verification parser extracts verdict status answer summary and merges notes cleanly`() {
        val sources = listOf(
            QuizSource(title = "NCERT Physics", url = "https://ncert.nic.in/ch12", domain = "ncert.nic.in")
        )
        val rawCorrected = """
            **VERDICT:** CORRECTED
            **VERIFIED_ANSWER:** Option (B) 4.5 m/s^2
            **SUMMARY:** Using a = F/m = 9/2 = 4.5 m/s^2.
            Matches option (B) in standard JEE solution key.
        """.trimIndent()

        val parsed = SolverVerificationUtils.parseSearchVerificationText(rawCorrected, sources)
        assertEquals(SearchVerdictStatus.CORRECTED, parsed.status)
        assertEquals("Option (B) 4.5 m/s^2", parsed.verifiedAnswer)
        assertTrue(parsed.summary.contains("4.5 m/s^2"))
        assertTrue(parsed.summary.contains("JEE solution key"))
        assertEquals(1, parsed.sources.size)

        val mergedConfirmed = SolverVerificationUtils.mergeVerificationNote(
            existingNote = "Checked dimensionally.",
            searchSummary = "Matches standard formula.",
            wasCorrected = false
        )
        assertTrue(mergedConfirmed.startsWith("Google Search Confirmed: Matches standard formula."))
        assertTrue(mergedConfirmed.contains("Auto-check: Checked dimensionally."))

        val mergedCorrected = SolverVerificationUtils.mergeVerificationNote(
            existingNote = "Uncertain sign.",
            searchSummary = "Fixed sign to -4.5.",
            wasCorrected = true
        )
        assertEquals("Google Search Correction: Fixed sign to -4.5.", mergedCorrected)
    }

    @Test
    fun `chapter test allows topic-only input without uploads and enforces full MCQ top-up counts`() {
        val emptyDraft = ChapterTestDraftState()
        assertFalse(emptyDraft.hasAnyInput)
        assertTrue(emptyDraft.isTopicOnlyMode)

        // Typing only chapter name + subject + class enables generation without PDFs/notes
        val topicOnlyDraft = ChapterTestDraftState(
            chapterTitleHint = "Electrostatics",
            subjectHint = "Physics",
            classOrExamHint = "Class 12"
        )
        assertTrue(topicOnlyDraft.hasAnyInput)
        assertTrue(topicOnlyDraft.isTopicOnlyMode)

        // Entering only exam or subject also enables Chapter Test & Mind Map generation without file uploads
        assertTrue(ChapterTestDraftState(classOrExamHint = "JEE Advanced 2026").hasAnyInput)
        assertTrue(MindMapDraftState(topicTitleHint = "Rotational Motion", subjectHint = "Physics").hasAnyInput)
        assertFalse(MindMapDraftState().hasAnyInput)

        // Short prompt pasted in notes box (like "Electrostatics Physics Class 12") stays in topic-only syllabus mode
        assertTrue(
            ChapterTestGenerationUtils.isTopicOnlyInput(
                hasMediaUploads = false,
                pastedText = "Chapter Electrostatics Physics Class 12"
            )
        )
        // Substantial pasted notes (>= 180 chars) use strict notes grounding
        assertFalse(
            ChapterTestGenerationUtils.isTopicOnlyInput(
                hasMediaUploads = false,
                pastedText = "Gauss law states that total electric flux through any closed surface is equal to q enclosed divided by epsilon naught. ".repeat(3)
            )
        )

        // Deficit calculation & minimum count guard reject partial 12-question anomalies for 50-MCQ modes
        assertEquals(15, ChapterTestGenerationUtils.nextTopUpRequestCount(1, 50, maxPerCall = 15))
        assertEquals(10, ChapterTestGenerationUtils.nextTopUpRequestCount(40, 50, maxPerCall = 15))
        assertEquals(0, ChapterTestGenerationUtils.nextTopUpRequestCount(50, 50))
        assertEquals(40, ChapterTestGenerationUtils.minimumAcceptableQuestions(ChapterTestScoringMode.COMPETITIVE))
        assertEquals(40, ChapterTestGenerationUtils.minimumAcceptableQuestions(ChapterTestScoringMode.STANDARD))
        assertEquals(50, ChapterTestScoringMode.COMPETITIVE.questionCount)
        assertEquals(200, ChapterTestScoringMode.COMPETITIVE.totalMarks)
        assertEquals(50, ChapterTestScoringMode.STANDARD.questionCount)
        assertEquals(50, ChapterTestScoringMode.STANDARD.totalMarks)

        // Syllabus brief parsing extracts concepts, formulas, and problem patterns cleanly
        val brief = """
            CONCEPTS:
            - Coulomb's Law and superposition
            - Electric field and Gauss's Law
            FORMULAS:
            - F = k*q1*q2/r^2
            - Phi = q_enc / eps0
            PROBLEMS:
            - Flux through cube with charge at corner
        """.trimIndent()
        val (concepts, formulas, problems) = ChapterTestGenerationUtils.parseSyllabusResearchText(
            rawText = brief,
            fallbackChapter = "Electrostatics",
            fallbackSubject = "Physics"
        )
        assertEquals(2, concepts.size)
        assertEquals(2, formulas.size)
        assertEquals(1, problems.size)
        assertTrue(concepts.first().contains("Coulomb"))
    }

    @Test
    fun `short notes normalization rejects empty payloads cleans bullets and falls back cleanly from solved steps`() {
        val item = StudyItem(
            id = "study_123",
            subject = "Physics",
            language = "EN",
            questionText = "Find the kinetic energy of a 2 kg block moving at 5 m/s.",
            finalAnswer = "25 J",
            keyConcept = "Kinetic energy equals half the product of mass and velocity squared. Work-energy theorem connects net work to change in kinetic energy.",
            steps = listOf(
                StudyStep(1, "Identify given values", "Mass m = 2 kg and velocity v = 5 m/s."),
                StudyStep(2, "Apply KE formula", "Use KE = 1/2 × m × v² = 0.5 × 2 × 25 = 25 J.")
            ),
            shortcutMethod = "KE = 0.5 × m × v²",
            commonTraps = listOf("Do not forget to square the velocity v before multiplying.")
        )

        // Completely empty AI JSON must return null so backup model failover triggers
        assertNull(
            ShortNotesUtils.normalizeShortNotes(
                topicTitle = "",
                summaryPoints = emptyList(),
                formulas = emptyList(),
                examTip = "",
                item = item,
                language = AppLanguage.EN
            )
        )

        // Partial AI response cleans markdown bullets, pads to 4-5 points, extracts formula & trap tip
        val normalized = ShortNotesUtils.normalizeShortNotes(
            topicTitle = "**Kinetic Energy Calculation**",
            summaryPoints = listOf("• **Energy of motion depends on mass and speed squared.**", "1. SI unit of energy is Joule (J)."),
            formulas = emptyList(),
            examTip = "",
            item = item,
            language = AppLanguage.EN
        )!!
        assertEquals("Kinetic Energy Calculation", normalized.topicTitle)
        assertTrue(normalized.summaryPoints.size in 4..5)
        assertFalse(normalized.summaryPoints.first().startsWith("•"))
        assertTrue(normalized.formulas.isNotEmpty())
        assertTrue(normalized.examTip.contains("square the velocity"))

        // Full fallback builder (EN & HI) produces crisp usable notes without throwing
        val fallbackEn = ShortNotesUtils.buildFallbackFromStudyItem(item, AppLanguage.EN)
        assertTrue(fallbackEn.topicTitle.contains("Physics"))
        assertTrue(fallbackEn.summaryPoints.size in 4..5)
        assertTrue(fallbackEn.formulas.any { it.contains("=") })
        assertTrue(fallbackEn.examTip.isNotBlank())

        val fallbackHi = ShortNotesUtils.buildFallbackFromStudyItem(
            item.copy(language = "HI", commonTraps = null, shortcutMethod = null),
            AppLanguage.HI
        )
        assertTrue(fallbackHi.summaryPoints.any { it.contains("अंतिम उत्तर") })
        assertTrue(fallbackHi.examTip.isNotBlank())

        // Per-item scoping ensures errors on one item never bleed onto another item
        val detailState = DetailUiState(
            notesErrorByItemId = mapOf("item_a" to "Timed out"),
            localShortNotesByItemId = mapOf("item_b" to fallbackEn)
        )
        assertEquals("Timed out", detailState.notesErrorFor("item_a"))
        assertNull(detailState.notesErrorFor("item_b"))
        assertNull(detailState.localNotesFor("item_a"))
        assertEquals(fallbackEn, detailState.localNotesFor("item_b"))
    }

    @Test
    fun `50-MCQ competitive 200M and standard 50M local evaluations calculate net scores accurately`() {
        val compQuestions = (1..50).map { i ->
            ChapterTestQuestion(
                id = "q_$i",
                questionType = ChapterQuestionType.MCQ.code,
                marks = 4,
                prompt = "Competitive Q$i",
                options = listOf("A", "B", "C", "D"),
                correctOptionIndex = 0,
                modelAnswer = "A"
            )
        }
        val compPaper = ChapterTestPaper(
            id = "comp_50",
            title = "50-MCQ Competitive",
            scoringMode = ChapterTestScoringMode.COMPETITIVE.code,
            totalMarks = 200,
            questions = compQuestions
        )
        // 30 correct (+120), 10 wrong (-10), 10 skipped => net 110.0 / 200
        val compAns = (1..40).associate { i -> "q_$i" to if (i <= 30) 0 else 2 }
        val compEval = evaluateMcqPaperLocally(compPaper, compAns, "Skipped")
        assertEquals(30, compEval.correctCount)
        assertEquals(10, compEval.wrongCount)
        assertEquals(10, compEval.skippedCount)
        assertEquals(110.0, compEval.netMcqMarks, 0.001)

        val stdQuestions = (1..50).map { i ->
            ChapterTestQuestion(
                id = "q_$i",
                questionType = ChapterQuestionType.MCQ.code,
                marks = 1,
                prompt = "Standard Q$i",
                options = listOf("A", "B", "C", "D"),
                correctOptionIndex = 1,
                modelAnswer = "B"
            )
        }
        val stdPaper = ChapterTestPaper(
            id = "std_50",
            title = "50-MCQ Standard",
            scoringMode = ChapterTestScoringMode.STANDARD.code,
            totalMarks = 50,
            questions = stdQuestions
        )
        val stdAns = (1..50).associate { i -> "q_$i" to if (i <= 42) 1 else 0 }
        val stdEval = evaluateMcqPaperLocally(stdPaper, stdAns, "Skipped")
        assertEquals(42, stdEval.correctCount)
        assertEquals(8, stdEval.wrongCount)
        assertEquals(42.0, stdEval.netMcqMarks, 0.001)
    }

    @Test
    fun `mind map and chapter notes fallback builders produce rich structured nodes edges and EN HI MR tutor scripts`() {
        val mmFallback = MindMapRecoveryUtils.buildFallbackMindMap(
            topicTitleHint = "Chemical Bonding",
            subjectHint = "Chemistry",
            subtopics = listOf("Ionic Bonding", "Covalent Overlap"),
            formulasAndFacts = listOf("Bond Order = (Nb - Na) / 2"),
            pastedText = "Ionic bond involves electron transfer. Covalent bond shares electrons. VSEPR predicts geometry.",
            attachmentLabels = listOf("bonding_notes.pdf"),
            language = AppLanguage.EN
        )
        assertTrue(mmFallback.branches.size >= 2)
        assertTrue(mmFallback.branches.all { it.nodes.isNotEmpty() })

        val draftEmpty = ChapterNotesDraftState(chapterName = "Thermodynamics", classOrExam = "")
        assertFalse(draftEmpty.hasValidInput)
        val draftReady = ChapterNotesDraftState(chapterName = "Thermodynamics", classOrExam = "JEE Main")
        assertTrue(draftReady.hasValidInput)

        val notesFallback = ChapterNotesUtils.buildFallbackChapterNotes(
            chapterName = "Thermodynamics",
            subject = "Physics",
            classOrExam = "JEE Main",
            focusHint = "Carnot cycle & sign conventions",
            syllabusBrief = "First law relates heat, work and internal energy.\nSecond law governs entropy and efficiency."
        )
        assertTrue(notesFallback.sections.size >= 3)
        assertTrue(notesFallback.diagramNodes.size >= 4)
        assertTrue(notesFallback.diagramEdges.size >= 3)
        assertTrue(notesFallback.diagramNodes.any { it.tierEnum() == DiagramTier.CORE })
        assertTrue(notesFallback.diagramNodes.any { it.tierEnum() == DiagramTier.TRAP })
        assertTrue(notesFallback.tutorEn.contains("Thermodynamics"))
        assertTrue(notesFallback.tutorHi.contains("Thermodynamics"))
        assertTrue(notesFallback.tutorMr.contains("Thermodynamics"))
    }

    @Test
    fun `page question utils normalize options filter categories calculate stats and enrich doubt context`() {
        val emptyDraft = PageExtractorDraftState()
        assertFalse(emptyDraft.hasPageReady)

        // Assertion-reason padding restores all 4 standard NEET/JEE A&R choices and clamps out-of-range index
        val (paddedAr, safeArIdx) = PageQuestionUtils.normalizeOptionsAndIndex(
            rawOptions = listOf("Both A and R are true, and R is the correct explanation of A"),
            rawCorrectIndex = 9,
            category = PageQuestionCategory.ASSERTION_REASON
        )
        assertEquals(4, paddedAr.size)
        assertEquals(3, safeArIdx)
        assertTrue(paddedAr.last().contains("false"))

        val qMcq = ExtractedLineQuestion(
            id = "lq_1",
            lineNumber = 1,
            pageSection = "Paragraph 1",
            quotedLine = "DNA polymerase catalyzes polymerization only in 5' to 3' direction.",
            category = PageQuestionCategory.MCQ.code,
            questionText = "In which direction does DNA polymerase extend a new strand?",
            options = listOf("5' -> 3'", "3' -> 5'", "Both directions", "Randomly"),
            correctIndex = 0,
            hint = "Check template vs new strand polarity.",
            trapNote = "Template is read 3' -> 5', but synthesis is always 5' -> 3'.",
            explanation = "Phosphodiester bond formation occurs at the free 3'-OH group.",
            highYield = true
        )
        val qTrap = ExtractedLineQuestion(
            id = "lq_2",
            lineNumber = 2,
            pageSection = "Table 6.1",
            quotedLine = "AUG acts as both initiator codon and codes for methionine.",
            category = PageQuestionCategory.TRAP_ALERT.code,
            questionText = "Which codon has dual role as start codon and amino acid codon?",
            options = listOf("UAA", "AUG", "GUG", "UGA"),
            correctIndex = 1,
            trapNote = "Do not confuse stop codons UAA/UAG/UGA with AUG.",
            explanation = "AUG codes for Met in eukaryotes."
        )
        val qAr = ExtractedLineQuestion(
            id = "lq_3",
            lineNumber = 3,
            pageSection = "Exception Box",
            quotedLine = "Stop codons do not code for any amino acid.",
            category = PageQuestionCategory.ASSERTION_REASON.code,
            questionText = "Assertion: UAA terminates translation. Reason: No tRNA recognizes UAA.",
            options = paddedAr,
            correctIndex = 0,
            explanation = "Release factors bind stop codons instead of aminoacyl-tRNA."
        )

        val allQs = listOf(qMcq, qTrap, qAr)
        assertEquals(3, PageQuestionUtils.filterQuestions(allQs, PageQuestionFilter.ALL).size)
        assertEquals(listOf(qMcq), PageQuestionUtils.filterQuestions(allQs, PageQuestionFilter.MCQ))
        assertEquals(listOf(qTrap), PageQuestionUtils.filterQuestions(allQs, PageQuestionFilter.TRAP_ALERT))
        assertEquals(listOf(qAr), PageQuestionUtils.filterQuestions(allQs, PageQuestionFilter.ASSERTION_REASON))

        // 2 answered: 1 right (lq_1 -> 0), 1 wrong (lq_2 -> 3), 1 unanswered (lq_3) => 50% accuracy
        val stats = PageQuestionUtils.calculateQuizStats(
            questions = allQs,
            attemptedAnswers = mapOf("lq_1" to 0, "lq_2" to 3, "lq_ghost" to 1)
        )
        assertEquals(3, stats.total)
        assertEquals(2, stats.answered)
        assertEquals(1, stats.correct)
        assertEquals(1, stats.wrong)
        assertEquals(50, stats.accuracyPercent)

        val analysis = TextbookPageAnalysis(
            id = "page_42",
            examTrack = "NEET",
            title = "Molecular Basis of Inheritance p.112",
            subject = "Biology",
            sourceType = PageSourceType.PDF_PAGE.code,
            sourceLabel = "ncert_bio.pdf • Page 112",
            language = AppLanguage.EN.code,
            questions = allQs
        )

        val doubtCtx = PageQuestionUtils.buildDoubtContext(qMcq, analysis, selectedIndex = 1)
        assertTrue(doubtCtx.question.contains("[Textbook Line #1]"))
        assertTrue(doubtCtx.question.contains("5' to 3'"))
        assertTrue(doubtCtx.explanation.contains("Examiner Trap:"))
        assertEquals("NEET", doubtCtx.examTrack)

        val speech = PageQuestionUtils.buildSpeechScript(qMcq, pageExtractorStringsFor(AppLanguage.EN))
        assertTrue(speech.contains("DNA polymerase"))
        assertTrue(speech.contains("A: 5' -> 3'"))
        assertTrue(speech.contains("Examiner trap"))

        val fallbackMr = PageQuestionUtils.buildFallbackExtraction(
            titleHint = "Genetics",
            subjectHint = "Biology",
            examLabel = "NEET",
            language = AppLanguage.MR
        )
        assertTrue(fallbackMr.questions.isNotEmpty())
        assertTrue(fallbackMr.pageSummary.contains("Genetics"))
    }

    @Test
    fun `privacy policy generates trilingual sections and complete Play-ready HTML document`() {
        AppLanguage.entries.forEach { lang ->
            val sections = PrivacyPolicyData.sectionsFor(lang)
            assertTrue("Expected at least 5 privacy sections for $lang", sections.size >= 5)
            assertTrue(sections.any { it.bullets.any { b -> b.contains(PrivacyPolicyData.CONTACT_EMAIL) } })
            val strings = privacyAndNotificationStringsFor(lang)
            assertTrue(strings.viewPrivacyBtn.isNotBlank())
            assertTrue(strings.copyHtmlBtn.isNotBlank())
            assertTrue(strings.shareHtmlBtn.isNotBlank())
        }

        val html = PrivacyPolicyData.buildPrivacyPolicyHtml()
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue(html.contains("</html>"))
        assertTrue(html.contains("GyanPath Team"))
        assertTrue(html.contains("bindjanvi002@gmail.com"))
        assertTrue(html.contains("+91 8850158350"))
        assertTrue(html.contains("com.aistudio.gyanpath.k7m2rx"))
        assertTrue(html.contains("POST_NOTIFICATIONS"))
        assertTrue(html.contains("Google AdMob"))
        assertTrue(html.contains("AD_ID"))
    }

    @Test
    fun `hinglish notification catalog delivers dream college copy and computes next daily trigger cleanly`() {
        val jeeFirst = HinglishNotificationCatalog.pickMessage("JEE", 0)
        assertTrue(jeeFirst.message.contains("Bhul gye kyaa engineer banna hai"))
        assertTrue(jeeFirst.message.contains("paper analysis"))
        assertEquals(HinglishReminderCopy.TARGET_PAPER_ANALYSIS, jeeFirst.targetTab)

        val neetFirst = HinglishNotificationCatalog.pickMessage("NEET", 0)
        assertTrue(neetFirst.message.contains("doctor banna hai"))

        val wrapped = HinglishNotificationCatalog.pickMessage("JEE", -1)
        assertTrue(wrapped.message.isNotBlank())

        assertEquals("8:00 PM", HinglishNotificationCatalog.formatTime12Hour(20, 0))
        assertEquals("12:05 AM", HinglishNotificationCatalog.formatTime12Hour(0, 5))
        assertEquals("12:30 PM", HinglishNotificationCatalog.formatTime12Hour(12, 30))

        val tz = TimeZone.getTimeZone("UTC")
        val baseCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 12, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = baseCal.timeInMillis

        // 20:00 UTC on same day is still ahead -> schedules today
        val sameDayTrigger = HinglishNotificationCatalog.computeNextTriggerMillis(20, 0, nowMillis, tz)
        val sameDayCal = Calendar.getInstance(tz).apply { timeInMillis = sameDayTrigger }
        assertEquals(12, sameDayCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, sameDayCal.get(Calendar.HOUR_OF_DAY))

        // 09:00 UTC has already passed at 14:00 -> rolls to next day
        val nextDayTrigger = HinglishNotificationCatalog.computeNextTriggerMillis(9, 0, nowMillis, tz)
        val nextDayCal = Calendar.getInstance(tz).apply { timeInMillis = nextDayTrigger }
        assertEquals(13, nextDayCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, nextDayCal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun `production AdMob config and interstitial display policy enforce IDs and cooldown`() {
        assertEquals("ca-app-pub-2965022894794311~6383124565", AdMobConfig.APP_ID)
        assertEquals("ca-app-pub-2965022894794311/1298318844", AdMobConfig.INTERSTITIAL_AD_UNIT_ID)

        // First impression allowed when not currently showing
        assertTrue(AdDisplayPolicy.shouldShowInterstitial(lastShownAtMs = 0L, nowMs = 10_000L, isShowing = false))
        // Blocked while an ad is already displayed
        assertFalse(AdDisplayPolicy.shouldShowInterstitial(lastShownAtMs = 0L, nowMs = 10_000L, isShowing = true))
        // Blocked within 5s duplicate-tap cooldown window
        assertFalse(AdDisplayPolicy.shouldShowInterstitial(lastShownAtMs = 10_000L, nowMs = 13_000L, isShowing = false))
        // Allowed once cooldown elapses
        assertTrue(AdDisplayPolicy.shouldShowInterstitial(lastShownAtMs = 10_000L, nowMs = 15_000L, isShowing = false))
    }

    @Test
    fun `paper analysis detects multi-page JEE Advanced PDFs batches safely repairs JSON and supports exam topic search`() {
        // Dense multi-page PDF under 10 MB (e.g. 2.2 MB, 45 pages) MUST render to JPEG pages instead of raw overflow
        assertTrue(PaperAnalysisUtils.shouldRenderPdfAsPageImages(sizeBytes = 2_200_000L, pageCount = 45))
        // Oversized short PDF (> 3.5 MB) MUST also render to JPEG pages
        assertTrue(PaperAnalysisUtils.shouldRenderPdfAsPageImages(sizeBytes = 4_800_000L, pageCount = 8))
        // Compact 1-paper PDF stays direct with raw fallback available
        assertFalse(PaperAnalysisUtils.shouldRenderPdfAsPageImages(sizeBytes = 1_500_000L, pageCount = 8))

        // Representative page sampler covers first, middle, and final pages cleanly up to 36 pages
        val sampled = PaperAnalysisUtils.selectRepresentativePages(totalPages = 96, maxCount = 36)
        assertEquals(36, sampled.size)
        assertEquals(0, sampled.first())
        assertEquals(95, sampled.last())

        // Safe batching keeps images <= 8 per batch and PDFs <= 1 per batch
        val dummyPages = (1..18).map { "page_$it" }
        val batches = PaperAnalysisUtils.partitionItemsIntoSafeBatches(
            items = dummyPages,
            descriptorOf = { PaperAnalysisUtils.BatchItemDescriptor(approxBytes = 400_000L, isPdf = false) },
            maxBytes = 4_200_000L,
            maxImagesPerBatch = 8,
            maxPdfsPerBatch = 1
        )
        assertEquals(3, batches.size)
        assertEquals(8, batches[0].size)
        assertEquals(8, batches[1].size)
        assertEquals(2, batches[2].size)

        // Draft state allows Exam + Topic Search without uploads, and guards empty Custom exam
        val topicSearchDraft = PaperAnalysisDraftState(
            selectedExamTrack = PaperAnalysisExamTrack.JEE_ADV,
            subjectFocus = "Rotational Motion & Electrostatics"
        )
        assertTrue(topicSearchDraft.canRunAnalysis)
        assertFalse(topicSearchDraft.hasMediaOrText)

        val invalidCustom = PaperAnalysisDraftState(
            selectedExamTrack = PaperAnalysisExamTrack.CUSTOM,
            customExamName = "   "
        )
        assertFalse(invalidCustom.canRunAnalysis)

        // Parsing handles truncated JSON, normalizes difficulty sum=100, and supplies JEE Adv question-type & trap insights
        val truncatedResponse = """
            ```json
            {
              "executiveSummary": "JEE Advanced demands multi-concept fluency and negative-marking control.",
              "difficultyEasyPct": 1,
              "difficultyMediumPct": 4,
              "difficultyHardPct": 5,
              "topics": [
                {
                  "name": "Rotational Dynamics",
                  "subject": "Physics",
                  "weightagePercent": 14,
                  "priority": "MUST_DO",
                  "trend": "RISING",
                  "expectedReason": "Frequently paired with angular momentum and rolling constraints."
                }
              ],
              "studyPlanTasks": [
                {
                  "id": "t1",
                  "phaseTitle": "Week 1",
                  "dayLabel": "Days 1-3",
                  "topic": "Rotational Dynamics",
                  "focusSummary": "Solve Paper 1 & 2 Multiple-Correct problems.",
                  "estimatedHours": 6
        """.trimIndent()

        val parsed = PaperAnalysisUtils.parseAnalysisResult(
            rawJson = truncatedResponse,
            examTrack = PaperAnalysisExamTrack.JEE_ADV,
            examDisplayName = "JEE Advanced (IIT)",
            subjectFocus = "Physics"
        )
        assertEquals(100, parsed.difficultyEasyPct + parsed.difficultyMediumPct + parsed.difficultyHardPct)
        assertEquals("Rotational Dynamics", parsed.topics.first().name)
        assertTrue(parsed.questionTypes.any { it.questionType.contains("Multiple Correct") })
        assertTrue(parsed.commonTraps.isNotEmpty())
        assertEquals("Rotational Dynamics", parsed.studyPlanTasks.first().topic)

        // Trilingual strings stay complete across all 3 languages
        AppLanguage.entries.forEach { lang ->
            val s = paperAnalysisStringsFor(lang)
            assertTrue(s.selectExamLabel.isNotBlank())
            assertTrue(s.questionTypesTitle.isNotBlank())
            assertTrue(s.commonTrapsTitle.isNotBlank())
            assertTrue(s.stageSearchingTrends.isNotBlank())
            assertTrue(s.tabPredicted.isNotBlank())
            assertTrue(s.retryCloudSync.isNotBlank())
            assertTrue(s.generateMorePredicted.isNotBlank())
        }
    }

    @Test
    fun `paper analysis parses predicted questions repairs truncated batch and detects pending local sync`() {
        val predictedJson = """
            ```json
            {
              "predictedQuestions": [
                {
                  "id": "pq_1",
                  "topic": "Rotational Dynamics",
                  "questionType": "Multiple Correct",
                  "difficulty": "Advanced",
                  "questionText": "A uniform solid sphere rolls without slipping down a rough incline of angle theta.",
                  "options": ["a = 5g sin(theta)/7", "Friction is static", "Angular speed rises linearly", "Mechanical energy is not conserved"],
                  "correctAnswer": "A, B, C",
                  "stepByStepSolution": "1. Apply torque about instantaneous axis of rotation.\n2. Resolve translational and rotational equations.",
                  "trapWarning": "Static friction does zero net work in pure rolling."
                },
                {
                  "topic": "Electrostatics",
                  "questionType": "Numerical Value",
                  "difficulty": "MEDIUM",
                  "questionText": "Find net flux through the hemispherical Gaussian surface (in N m^2 / C).",
                  "options": [],
                  "correctAnswer": "12.5",
                  "stepByStepSolution": "1. Close the hemisphere with a flat disc.\n2. Apply Gauss law q/epsilon0."
        """.trimIndent()

        val parsed = PaperAnalysisUtils.parsePredictedQuestions(predictedJson, idPrefix = "pq_more")
        assertEquals(2, parsed.size)
        assertEquals("pq_1", parsed[0].id)
        assertEquals("HARD", parsed[0].difficulty)
        assertEquals(4, parsed[0].options.size)
        assertEquals("A, B, C", parsed[0].correctAnswer)
        assertTrue(parsed[0].trapWarning.contains("pure rolling"))

        assertEquals("pq_more_2", parsed[1].id)
        assertEquals("MEDIUM", parsed[1].difficulty)
        assertTrue(parsed[1].options.isEmpty())
        assertEquals("12.5", parsed[1].correctAnswer)
        assertTrue(parsed[1].stepByStepSolution.contains("Gauss law"))

        // Pending local sync detection
        assertTrue(PaperAnalysisReport(id = "local_12345").isPendingLocalSync())
        assertFalse(PaperAnalysisReport(id = "cloud_doc_abc").isPendingLocalSync())
        assertFalse(PaperAnalysisReport(id = "").isPendingLocalSync())

        // Mid-key truncation, incomplete number/boolean tail, and raw newlines inside strings repair cleanly
        val midKeyTruncated = "{\n" +
            "  \"executiveSummary\": \"Line 1\nLine 2 summary.\",\n" +
            "  \"difficultyEasyPct\": 20,\n" +
            "  \"difficultyMediumPct\": 50,\n" +
            "  \"difficultyHardPct\": 30,\n" +
            "  \"topics\": [{\"name\": \"Electrostatics\", \"subject\": \"Physics\", \"weightagePercent\": 15, \"priority\": \"MUST_DO\"}],\n" +
            "  \"expectedHot"
        val repairedMidKey = PaperAnalysisUtils.parseAnalysisResult(
            rawJson = midKeyTruncated,
            examTrack = PaperAnalysisExamTrack.JEE_ADV,
            examDisplayName = "JEE Advanced"
        )
        assertEquals("Electrostatics", repairedMidKey.topics.first().name)
        assertTrue(repairedMidKey.executiveSummary.contains("Line 2 summary."))
    }
}




