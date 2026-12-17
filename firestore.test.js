const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validStudyItemPayload(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    questionText: "Solve x^2 - 5x + 6 = 0",
    inputSource: "CAMERA",
    subject: "Mathematics",
    language: "EN",
    difficulty: "EASY",
    finalAnswer: "x = 2 or x = 3",
    steps: [
      { stepNumber: 1, title: "Factor the quadratic", explanation: "(x - 2)(x - 3) = 0" },
      { stepNumber: 2, title: "Solve each factor", explanation: "x = 2 or x = 3" },
    ],
    keyConcept: "Quadratic factoring: find two numbers multiplying to c and adding to b.",
    bookmarked: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("studyItems").get());
  await assertFails(
    unauth
      .collection("users")
      .doc(ALICE_UID)
      .collection("studyItems")
      .doc("item_1")
      .set(validStudyItemPayload(ALICE_UID))
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("preferences").doc("main").get()
  );
});

test("Owner: create, list (including empty), get, partial updates, and delete studyItems succeed", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("studyItems");

  // Empty collection list matches Kotlin repository observeStudyItems()
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Create without @DocumentId `id`
  await assertSucceeds(col.doc("item_1").set(validStudyItemPayload(ALICE_UID)));

  // Get single item
  await assertSucceeds(col.doc("item_1").get());

  // Action: toggle bookmark
  await assertSucceeds(
    col.doc("item_1").update({
      bookmarked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action: cache short notes
  await assertSucceeds(
    col.doc("item_1").update({
      shortNotes: {
        topicTitle: "Quadratic Equations",
        summaryPoints: ["Standard form ax^2 + bx + c = 0"],
        formulas: ["x = (-b ± sqrt(b^2 - 4ac)) / 2a"],
        examTip: "Always substitute roots back to verify.",
      },
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action: cache MCQs
  await assertSucceeds(
    col.doc("item_1").update({
      mcqs: [
        {
          question: "What are the roots of x^2 - 5x + 6 = 0?",
          options: ["1 and 6", "2 and 3", "-2 and -3", "0 and 5"],
          correctIndex: 1,
          explanation: "(x-2)(x-3)=0 gives 2 and 3.",
        },
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action: record quiz score
  await assertSucceeds(
    col.doc("item_1").update({
      lastQuizScore: 4,
      lastQuizTotal: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action: re-explain in Hindi or Marathi
  await assertSucceeds(
    col.doc("item_1").update({
      language: "HI",
      questionText: "x^2 - 5x + 6 = 0 को हल करें",
      subject: "गणित",
      difficulty: "EASY",
      finalAnswer: "x = 2 या x = 3",
      steps: [{ stepNumber: 1, title: "गुणनखंड करें", explanation: "(x - 2)(x - 3) = 0" }],
      keyConcept: "द्विघात समीकरण के गुणनखंड।",
      shortNotes: null,
      mcqs: null,
      lastQuizScore: null,
      lastQuizTotal: null,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Delete
  await assertSucceeds(col.doc("item_1").delete());
});

test("Security bounds: reject ghost fields, extra @DocumentId id, future timestamps, immutable edits, invalid enums", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("studyItems");

  // Extra `id` field must be rejected
  await assertFails(
    col.doc("bad_id").set(validStudyItemPayload(ALICE_UID, { id: "bad_id" }))
  );

  // Ghost field shadow write must be rejected
  await assertFails(
    col.doc("ghost_1").set(validStudyItemPayload(ALICE_UID, { isVerified: true }))
  );

  // Future timestamp must be rejected
  await assertFails(
    col.doc("future_1").set(
      validStudyItemPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );

  // Invalid language enum must be rejected
  await assertFails(
    col.doc("lang_1").set(validStudyItemPayload(ALICE_UID, { language: "FR" }))
  );

  // Spoofed userId must be rejected
  await assertFails(
    col.doc("spoof_1").set(validStudyItemPayload(BOB_UID))
  );

  // Seed valid item and test immutable field mutation
  await assertSucceeds(col.doc("item_imm").set(validStudyItemPayload(ALICE_UID)));
  await assertFails(
    col.doc("item_imm").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    col.doc("item_imm").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    col.doc("item_imm").update({
      bookmarked: "yes", // invalid type
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user isolation: Bob cannot read, update, or delete Alice's studyItems or preferences", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("studyItems")
      .doc("alice_1")
      .set(validStudyItemPayload(ALICE_UID));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("main")
      .set({
        userId: ALICE_UID,
        language: "MR",
        themeMode: "SYSTEM",
        updatedAt: new Date(Date.now() - 2000),
      });
  });

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceItems = bob.collection("users").doc(ALICE_UID).collection("studyItems");
  await assertFails(aliceItems.get());
  await assertFails(aliceItems.doc("alice_1").get());
  await assertFails(
    aliceItems.doc("alice_1").update({ bookmarked: true, updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(aliceItems.doc("alice_1").delete());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("preferences").doc("main").get()
  );
});

test("Owner preferences: create and update valid language and themeMode", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const prefRef = alice.collection("users").doc(ALICE_UID).collection("preferences").doc("main");

  await assertSucceeds(
    prefRef.set({
      userId: ALICE_UID,
      language: "MR",
      themeMode: "LIGHT",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    prefRef.update({
      language: "HI",
      themeMode: "DARK",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    prefRef.update({
      themeMode: "NEON",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    prefRef.update({
      targetExam: "CUSTOM",
      customExamName: "MPSC Rajyaseva",
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(
    prefRef.update({
      targetExam: "UNKNOWN_EXAM",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Competitive study item: create and re-explain with shortcuts, traps, and elimination tips", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("studyItems");

  await assertSucceeds(
    col.doc("jee_1").set(
      validStudyItemPayload(ALICE_UID, {
        examTrack: "JEE",
        shortcutMethod: "Use Vieta's sum & product of roots directly.",
        commonTraps: ["Sign error on -b/a", "Forgetting to check extraneous roots"],
        eliminationStrategy: "Plug x=2 into options to eliminate two choices quickly.",
        verificationNote: "Verified: 2 + 3 = 5 and 2 * 3 = 6 match original quadratic coefficients.",
      })
    )
  );

  // Oversized commonTraps (> 8) must be rejected
  await assertFails(
    col.doc("jee_bad_traps").set(
      validStudyItemPayload(ALICE_UID, {
        examTrack: "JEE",
        commonTraps: ["1", "2", "3", "4", "5", "6", "7", "8", "9"],
      })
    )
  );

  // Re-explain updates translated shortcut/traps/elimination/verification
  await assertSucceeds(
    col.doc("jee_1").update({
      language: "MR",
      questionText: "x^2 - 5x + 6 = 0 सोडवा",
      subject: "गणित",
      difficulty: "MEDIUM",
      finalAnswer: "x = 2 किंवा x = 3",
      steps: [{ stepNumber: 1, title: "अवयव पाडा", explanation: "(x-2)(x-3)=0" }],
      keyConcept: "वर्गसमीकरण मुळे",
      shortcutMethod: "मुळांची बेरीज 5 आणि गुणाकार 6 थेट तपासा.",
      commonTraps: ["चिन्हांची चूक टाळा"],
      eliminationStrategy: "पर्यायातील मूल्ये थेट समीकरणात टाका.",
      verificationNote: "पडताळणी: x=2 आणि x=3 ठेवल्यास समीकरण शून्य होते.",
      shortNotes: null,
      mcqs: null,
      lastQuizScore: null,
      lastQuizTotal: null,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Paper analysis reports: owner CRUD, task progress update, bounds, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validReport = (uid, overrides = {}) => ({
    userId: uid,
    examTrack: "JEE",
    yearSpanLabel: "Last 5 Years",
    sourceSummary: "3 PDFs · 2 photos",
    language: "EN",
    planDays: 30,
    dailyHours: 4,
    executiveSummary: "Focus heavily on Calculus, Electrostatics, and Organic mechanisms.",
    topics: [
      {
        name: "Electrostatics & Gauss Law",
        subject: "Physics",
        weightagePercent: 14,
        priority: "MUST_DO",
        trend: "RISING",
        expectedReason: "Appeared in every paper over the last 5 years.",
      },
    ],
    examKey: "JEE_ADV",
    subjectFocus: "Physics Electrostatics & Gauss Law",
    difficultyEasyPct: 30,
    difficultyMediumPct: 50,
    difficultyHardPct: 20,
    questionTypes: [
      {
        questionType: "Multiple Correct (One or More)",
        sharePercent: 40,
        markingNote: "+4/-2 partial marking — avoid blind guessing.",
      },
    ],
    commonTraps: ["Missing spherical symmetry flux bounds at shell boundary."],
    predictedQuestions: [
      {
        id: "pq_1",
        topic: "Electrostatics & Gauss Law",
        questionType: "Single Choice MCQ",
        difficulty: "HARD",
        questionText: "A non-conducting sphere of radius R carries volume charge density ρ = kr. Find electric field at r = R/2.",
        options: ["kR²/(16ε₀)", "kR²/(8ε₀)", "kR²/(4ε₀)", "kR²/(32ε₀)"],
        correctAnswer: "kR²/(16ε₀)",
        stepByStepSolution: "Step 1: Integrate dq = 4πr'²(kr')dr' from 0 to r to get q_enc = πkr⁴.\nStep 2: Apply Gauss's Law E(4πr²) = q_enc/ε₀ → E = kr²/(4ε₀).\nStep 3: Substitute r = R/2 → E = kR²/(16ε₀).",
        trapWarning: "Do not treat variable ρ as uniform ρ₀.",
      },
    ],
    expectedHotTopics: ["Gauss Law", "Definite Integration"],
    strategyTips: ["Attempt easy Chemistry MCQs in the first 35 minutes."],
    studyPlanTasks: [
      {
        id: "t1",
        phaseTitle: "Week 1: High-Yield Core",
        dayLabel: "Days 1–3",
        topic: "Electrostatics & Gauss Law",
        focusSummary: "Revise formulas and solve 30 PYQs.",
        estimatedHours: 6,
      },
    ],
    completedTaskIds: [],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("paperAnalyses").get()
  );

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("paperAnalyses");

  // Empty list allowed
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Reject ghost field
  await assertFails(col.doc("bad_1").set(validReport(ALICE_UID, { extraFlag: true })));

  // Reject invalid planDays (> 365)
  await assertFails(col.doc("bad_2").set(validReport(ALICE_UID, { planDays: 500 })));

  // Reject oversized predictedQuestions (> 12)
  const tooManyPredicted = Array.from({ length: 13 }, (_, idx) => ({
    id: `pq_${idx}`,
    topic: "Topic",
    questionText: "Q",
    correctAnswer: "A",
    stepByStepSolution: "Sol",
  }));
  await assertFails(col.doc("bad_3").set(validReport(ALICE_UID, { predictedQuestions: tooManyPredicted })));

  // Valid create with all enhanced fields
  await assertSucceeds(col.doc("rep_1").set(validReport(ALICE_UID)));

  // Valid partial progress update
  await assertSucceeds(
    col.doc("rep_1").update({
      completedTaskIds: ["t1"],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Valid partial predictedQuestions update
  await assertSucceeds(
    col.doc("rep_1").update({
      predictedQuestions: [
        ...validReport(ALICE_UID).predictedQuestions,
        {
          id: "pq_2",
          topic: "Definite Integration",
          questionType: "Numerical Value",
          difficulty: "MEDIUM",
          questionText: "Evaluate ∫₀^π x sin x / (1 + cos²x) dx.",
          options: [],
          correctAnswer: "π²/4",
          stepByStepSolution: "Use King's property f(a+b-x) to simplify numerator to π sin x.",
          trapWarning: "Remember 2I = π²/2 so divide by 2.",
        },
      ],
      updatedAt: new Date(Date.now() - 450),
    })
  );

  // Reject mutating examTrack on update
  await assertFails(
    col.doc("rep_1").update({
      examTrack: "NEET",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Cross-user isolation: Bob denied
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceReportsAsBob = bob.collection("users").doc(ALICE_UID).collection("paperAnalyses");
  await assertFails(aliceReportsAsBob.get());
  await assertFails(aliceReportsAsBob.doc("rep_1").get());
  await assertFails(
    aliceReportsAsBob.doc("rep_1").update({
      completedTaskIds: [],
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(aliceReportsAsBob.doc("rep_1").delete());

  // Owner delete succeeds
  await assertSucceeds(col.doc("rep_1").delete());
});

test("Custom MCQ bounds: up to 50 MCQs and quiz score up to 50 allowed, 51 rejected", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("studyItems");
  await assertSucceeds(col.doc("mcq_50").set(validStudyItemPayload(ALICE_UID)));

  const makeMcqs = (count) =>
    Array.from({ length: count }, (_, idx) => ({
      question: `Practice question #${idx + 1}`,
      options: ["Option A", "Option B", "Option C", "Option D"],
      correctIndex: idx % 4,
      explanation: `Explanation for question #${idx + 1}.`,
    }));

  // 50 MCQs must succeed
  await assertSucceeds(
    col.doc("mcq_50").update({
      mcqs: makeMcqs(50),
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Score 48 / 50 must succeed
  await assertSucceeds(
    col.doc("mcq_50").update({
      lastQuizScore: 48,
      lastQuizTotal: 50,
      updatedAt: new Date(Date.now() - 600),
    })
  );

  // 51 MCQs must fail
  await assertFails(
    col.doc("mcq_50").update({
      mcqs: makeMcqs(51),
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Quiz total 51 must fail
  await assertFails(
    col.doc("mcq_50").update({
      lastQuizScore: 50,
      lastQuizTotal: 51,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Chapter 40-mark tests: owner CRUD, attempt grading, retake reset, bounds, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 4000);
  const validChapterTest = (uid, overrides = {}) => ({
    userId: uid,
    title: "Electrostatics Full Chapter Test",
    subject: "Physics",
    sourceSummary: "1 PDF · 2 photos",
    language: "EN",
    difficulty: "MIXED",
    totalMarks: 40,
    questions: [
      {
        id: "q_1",
        section: "A",
        questionType: "MCQ",
        marks: 1,
        prompt: "What is the SI unit of electric flux?",
        options: ["N·m²/C", "N/C", "V/m", "C/m²"],
        correctOptionIndex: 0,
        hint: "Flux = E · A",
        modelAnswer: "Electric flux = E·A, unit is N·m²/C.",
        markingPoints: ["Correct formula identification"],
      },
      {
        id: "q_2",
        section: "D",
        questionType: "LONG",
        marks: 5,
        prompt: "State and derive Gauss's Law for a spherical shell.",
        options: [],
        correctOptionIndex: 0,
        hint: "Use radial symmetry.",
        modelAnswer: "Closed surface integral of E·dA equals q_enclosed / ε₀.",
        markingPoints: ["Statement", "Gaussian surface", "Derivation"],
      },
    ],
    submittedMcqAnswers: {},
    submittedTextAnswers: {},
    grades: [],
    totalAwardedMarks: 0,
    overallFeedback: "",
    graded: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("chapterTests").get()
  );

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("chapterTests");

  // Empty list allowed (matches observeTests)
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Reject out-of-range totalMarks (> 200 or 0)
  await assertFails(col.doc("bad_marks").set(validChapterTest(ALICE_UID, { totalMarks: 201 })));
  await assertFails(col.doc("zero_marks").set(validChapterTest(ALICE_UID, { totalMarks: 0 })));

  // Reject ghost field
  await assertFails(col.doc("bad_ghost").set(validChapterTest(ALICE_UID, { extraFlag: true })));

  // Valid create
  await assertSucceeds(col.doc("test_1").set(validChapterTest(ALICE_UID)));

  // Valid attempt & AI grading update
  await assertSucceeds(
    col.doc("test_1").update({
      submittedMcqAnswers: { q_1: 0 },
      submittedTextAnswers: { q_2: "Flux equals enclosed charge over epsilon zero." },
      grades: [
        {
          questionId: "q_1",
          awardedMarks: 1.0,
          maxMarks: 1,
          feedback: "Correct option.",
          missingPoints: [],
        },
        {
          questionId: "q_2",
          awardedMarks: 3.5,
          maxMarks: 5,
          feedback: "Good statement; add full spherical derivation steps.",
          missingPoints: ["Gaussian spherical surface integral"],
        },
      ],
      totalAwardedMarks: 4.5,
      overallFeedback: "Strong conceptual start; write full derivation steps for 5-mark questions.",
      graded: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject out-of-bounds awarded marks (> 40)
  await assertFails(
    col.doc("test_1").update({
      totalAwardedMarks: 42.0,
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Reject mutating immutable paper title/totalMarks
  await assertFails(
    col.doc("test_1").update({
      title: "Hacked Title",
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Valid retake reset
  await assertSucceeds(
    col.doc("test_1").update({
      submittedMcqAnswers: {},
      submittedTextAnswers: {},
      grades: [],
      totalAwardedMarks: 0.0,
      overallFeedback: "",
      graded: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user isolation: Bob denied
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceTestsAsBob = bob.collection("users").doc(ALICE_UID).collection("chapterTests");
  await assertFails(aliceTestsAsBob.get());
  await assertFails(aliceTestsAsBob.doc("test_1").get());
  await assertFails(aliceTestsAsBob.doc("test_1").delete());

  // Owner delete succeeds
  await assertSucceeds(col.doc("test_1").delete());
});

test("Chapter 50-MCQ modes: COMPETITIVE (50 x +4/-1 = 200M) & STANDARD (50 x +1 = 50M)", async () => {
  const ts = new Date(Date.now() - 4000);
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("chapterTests");

  const makeMcqs = (count, marks) =>
    Array.from({ length: count }, (_, idx) => ({
      id: `q_${idx + 1}`,
      section: "A",
      questionType: "MCQ",
      marks,
      prompt: `Question ${idx + 1}`,
      options: ["A", "B", "C", "D"],
      correctOptionIndex: idx % 4,
      hint: "Hint",
      modelAnswer: "Explanation",
      markingPoints: [],
    }));

  // Competitive +4 / -1 mode (50 MCQs = 200M, negative total marks down to -50)
  await assertSucceeds(
    col.doc("comp_50").set({
      userId: ALICE_UID,
      title: "Thermodynamics 50-MCQ +4/-1 Test",
      subject: "Physics",
      sourceSummary: "Thermodynamics · Class 12",
      language: "EN",
      difficulty: "HARD",
      scoringMode: "COMPETITIVE",
      totalMarks: 200,
      questions: makeMcqs(50, 4),
      submittedMcqAnswers: {},
      submittedTextAnswers: {},
      grades: [],
      totalAwardedMarks: 0,
      overallFeedback: "",
      graded: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // All 50 wrong => -50.0 marks succeeds
  await assertSucceeds(
    col.doc("comp_50").update({
      submittedMcqAnswers: { q_1: 1, q_2: 2 },
      submittedTextAnswers: {},
      grades: Array.from({ length: 50 }, (_, i) => ({
        questionId: `q_${i + 1}`,
        awardedMarks: -1.0,
        maxMarks: 4,
        feedback: "Incorrect (-1 negative mark).",
        missingPoints: [],
      })),
      totalAwardedMarks: -50.0,
      overallFeedback: "Revise First Law sign conventions.",
      graded: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Below -50 or above paper totalMarks fails
  await assertFails(
    col.doc("comp_50").update({
      totalAwardedMarks: -51.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    col.doc("comp_50").update({
      totalAwardedMarks: 205.0,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Invalid scoringMode fails
  await assertFails(
    col.doc("bad_mode").set({
      userId: ALICE_UID,
      title: "Invalid Mode",
      subject: "Math",
      sourceSummary: "Notes",
      language: "EN",
      difficulty: "MEDIUM",
      scoringMode: "TRIPLE",
      totalMarks: 200,
      questions: makeMcqs(50, 4),
      submittedMcqAnswers: {},
      submittedTextAnswers: {},
      grades: [],
      totalAwardedMarks: 0,
      overallFeedback: "",
      graded: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Standard 50 x 1M MCQ mode (50 questions + 50 grades = 50M) succeeds
  await assertSucceeds(
    col.doc("std_50").set({
      userId: ALICE_UID,
      title: "Full 50 MCQ Test",
      subject: "Biology",
      sourceSummary: "Cell Biology · NEET",
      language: "EN",
      difficulty: "MEDIUM",
      scoringMode: "STANDARD",
      totalMarks: 50,
      questions: makeMcqs(50, 1),
      submittedMcqAnswers: {},
      submittedTextAnswers: {},
      grades: Array.from({ length: 50 }, (_, i) => ({
        questionId: `q_${i + 1}`,
        awardedMarks: 1.0,
        maxMarks: 1,
        feedback: "Correct",
        missingPoints: [],
      })),
      totalAwardedMarks: 50.0,
      overallFeedback: "Perfect 50/50!",
      graded: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 51 questions must fail
  await assertFails(
    col.doc("too_many_51").set({
      userId: ALICE_UID,
      title: "51 MCQs",
      subject: "Biology",
      sourceSummary: "Notes",
      language: "EN",
      difficulty: "MEDIUM",
      scoringMode: "STANDARD",
      totalMarks: 50,
      questions: makeMcqs(51, 1),
      submittedMcqAnswers: {},
      submittedTextAnswers: {},
      grades: [],
      totalAwardedMarks: 0,
      overallFeedback: "",
      graded: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("AI Mind Maps: owner create/list/get/delete, schema bounds, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validMindMap = (uid, overrides = {}) => ({
    userId: uid,
    title: "Chemical Bonding Mind Map",
    subject: "Chemistry",
    sourceSummary: "1 PDF(s) + Notes",
    language: "EN",
    centralTopic: "Chemical Bonding & VSEPR",
    centralSummary: "Visual map of ionic, covalent, and hybridization models.",
    branches: [
      {
        id: "b_1",
        title: "Covalent & Hybridization",
        summary: "Sigma/pi overlap and sp/sp2/sp3 geometry.",
        colorIndex: 0,
        nodes: [
          {
            id: "n_1_1",
            title: "sp3 Tetrahedral",
            detail: "Bond angle 109.5 deg when 0 lone pairs exist (e.g., CH4).",
            formulaOrFact: "Steric number = 4 => sp3",
            examTip: "Lone pair repulsion shrinks bond angle (~2.5 deg per lone pair).",
          },
        ],
      },
    ],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("mindMaps").get());

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("mindMaps");

  // Empty list query matching observeMindMaps
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Reject ghost field
  await assertFails(col.doc("bad_ghost").set(validMindMap(ALICE_UID, { extra: true })));

  // Reject empty branches
  await assertFails(col.doc("bad_branches").set(validMindMap(ALICE_UID, { branches: [] })));

  // Reject > 8 branches
  const nineBranches = Array.from({ length: 9 }, (_, i) => ({
    id: `b_${i}`,
    title: `Branch ${i}`,
    summary: "Summary",
    colorIndex: i % 7,
    nodes: [],
  }));
  await assertFails(col.doc("too_many_branches").set(validMindMap(ALICE_UID, { branches: nineBranches })));

  // Valid create + get
  await assertSucceeds(col.doc("map_1").set(validMindMap(ALICE_UID)));
  await assertSucceeds(col.doc("map_1").get());

  // Update disallowed (immutable snapshots)
  await assertFails(
    col.doc("map_1").update({
      title: "Mutated Title",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user isolation: Bob denied
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceMapsAsBob = bob.collection("users").doc(ALICE_UID).collection("mindMaps");
  await assertFails(aliceMapsAsBob.get());
  await assertFails(aliceMapsAsBob.doc("map_1").get());
  await assertFails(aliceMapsAsBob.doc("map_1").delete());

  // Owner delete succeeds
  await assertSucceeds(col.doc("map_1").delete());
});

test("StudyItems Google Search verification: create/update webSources, schema bounds, and cross-user isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("studyItems");

  // Create with searchVerified and valid webSources succeeds
  await assertSucceeds(
    col.doc("verified_1").set(
      validStudyItemPayload(ALICE_UID, {
        verificationNote: "Google Search Confirmed: Roots verified by Vieta's formulas.",
        searchVerified: true,
        webSources: [
          {
            title: "Quadratic Formula Review",
            url: "https://www.khanacademy.org/math/algebra/quadratics",
            domain: "khanacademy.org",
          },
        ],
      })
    )
  );

  // Reject non-bool searchVerified
  await assertFails(
    col.doc("bad_sv").set(validStudyItemPayload(ALICE_UID, { searchVerified: "yes" }))
  );

  // Reject malformed webSources (short url / missing domain / extra key)
  await assertFails(
    col.doc("bad_src_url").set(
      validStudyItemPayload(ALICE_UID, {
        searchVerified: true,
        webSources: [{ title: "Bad", url: "http://", domain: "bad.com" }],
      })
    )
  );
  await assertFails(
    col.doc("bad_src_key").set(
      validStudyItemPayload(ALICE_UID, {
        searchVerified: true,
        webSources: [{ title: "Bad", url: "https://example.com/a", domain: "example.com", extra: 1 }],
      })
    )
  );

  // Reject > 8 webSources
  const nineSources = Array.from({ length: 9 }, (_, i) => ({
    title: `Source ${i}`,
    url: `https://example.com/p/${i}`,
    domain: "example.com",
  }));
  await assertFails(
    col.doc("too_many_src").set(
      validStudyItemPayload(ALICE_UID, { searchVerified: true, webSources: nineSources })
    )
  );

  // Create normal unverified item and run on-demand Google Search verification update
  await assertSucceeds(col.doc("unverified_1").set(validStudyItemPayload(ALICE_UID)));
  await assertSucceeds(
    col.doc("unverified_1").update({
      questionText: "Solve x^2 - 5x + 6 = 0",
      subject: "Mathematics",
      difficulty: "EASY",
      finalAnswer: "x = 2 or x = 3",
      steps: [{ stepNumber: 1, title: "Factor", explanation: "(x - 2)(x - 3) = 0" }],
      keyConcept: "Quadratic factoring.",
      verificationNote: "Google Search Confirmed: Roots are 2 and 3.",
      searchVerified: true,
      webSources: [
        {
          title: "NCERT Class 10 Quadratics",
          url: "https://ncert.nic.in/textbook.php",
          domain: "ncert.nic.in",
        },
      ],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Re-explain in another language clearing searchVerified & webSources succeeds
  await assertSucceeds(
    col.doc("unverified_1").update({
      language: "MR",
      questionText: "x^2 - 5x + 6 = 0 सोडवा",
      subject: "गणित",
      difficulty: "EASY",
      finalAnswer: "x = 2 किंवा x = 3",
      steps: [{ stepNumber: 1, title: "अवयव पाडा", explanation: "(x - 2)(x - 3) = 0" }],
      keyConcept: "वर्गसमीकरण.",
      shortNotes: null,
      mcqs: null,
      lastQuizScore: null,
      lastQuizTotal: null,
      searchVerified: false,
      webSources: null,
      updatedAt: new Date(Date.now() - 250),
    })
  );

  // Disallowed ghost field inside search update fails
  await assertFails(
    col.doc("unverified_1").update({
      searchVerified: true,
      chatGptKey: "should-fail",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user isolation: Bob cannot run search verification update on Alice's item
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("studyItems").doc("unverified_1").update({
      searchVerified: true,
      webSources: null,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Prepared Chapter Notes: owner create/list/get/delete, EN/HI/MR tutor validation, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validNote = (uid, overrides = {}) => ({
    userId: uid,
    chapterName: "Thermodynamics",
    subject: "Physics",
    classOrExam: "JEE Main",
    overview: "Covers Zeroth, First, and Second Laws along with Carnot efficiency.",
    sections: [
      {
        id: "sec_1",
        heading: "First Law of Thermodynamics",
        summary: "Energy conservation in thermodynamic processes.",
        keyPoints: ["dQ = dU + dW"],
        formulasOrFacts: ["ΔU = nCvΔT"],
        memoryHook: "Heat supplied = internal energy rise + work done",
      },
    ],
    keyFormulas: ["η = 1 - T2/T1"],
    workedExample: "Carnot engine between 600K and 300K gives 50% efficiency.",
    examTraps: ["Always convert temperatures to Kelvin."],
    diagramTitle: "Thermodynamics Concept Flowchart",
    diagramNodes: [
      {
        id: "node_1",
        label: "Thermodynamics",
        subtitle: "Core Hub",
        detail: "Energy and entropy transfers.",
        formulaOrFact: "dQ = dU + dW",
        tier: "CORE",
      },
    ],
    diagramEdges: [],
    tutorExplanations: {
      EN: "Let's learn Thermodynamics step by step.",
      HI: "आइए ऊष्मागतिकी को आसान भाषा में समझें।",
      MR: "चला उष्मागतिकी सोप्या भाषेत समजून घेऊया.",
    },
    webSources: [
      {
        title: "NCERT Class 11 Physics",
        url: "https://ncert.nic.in/textbook.php",
        domain: "ncert.nic.in",
      },
    ],
    primaryLanguage: "EN",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("chapterNotes").get());

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("chapterNotes");

  // Empty list query matches observeChapterNotes
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Missing MR tutor key must fail
  await assertFails(
    col.doc("bad_tutor").set(
      validNote(ALICE_UID, {
        tutorExplanations: { EN: "Only EN", HI: "Only HI" },
      })
    )
  );

  // Ghost field must fail
  await assertFails(col.doc("bad_ghost").set(validNote(ALICE_UID, { extraFlag: true })));

  // Valid create + get
  await assertSucceeds(col.doc("note_1").set(validNote(ALICE_UID)));
  await assertSucceeds(col.doc("note_1").get());

  // Update disallowed
  await assertFails(
    col.doc("note_1").update({
      chapterName: "Tampered",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Cross-user isolation: Bob denied
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceNotesAsBob = bob.collection("users").doc(ALICE_UID).collection("chapterNotes");
  await assertFails(aliceNotesAsBob.get());
  await assertFails(aliceNotesAsBob.doc("note_1").get());
  await assertFails(aliceNotesAsBob.doc("note_1").delete());

  // Owner delete succeeds
  await assertSucceeds(col.doc("note_1").delete());
});

test("Textbook Page Line-by-Line Questions: owner CRUD, attempt progress update, bounds, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validPage = (uid, overrides = {}) => ({
    userId: uid,
    title: "NCERT Biology - Molecular Basis of Inheritance (Page 102)",
    subject: "Biology",
    examTrack: "NEET",
    sourceType: "PDF_PAGE",
    sourceLabel: "ncert_bio_ch6.pdf • Page 102",
    pdfPageNumber: 102,
    language: "EN",
    pageSummary: "Covers DNA double helix dimensions, pitch, and base-pair bonding.",
    questions: [
      {
        id: "lq_1",
        lineNumber: 3,
        pageSection: "Paragraph 2",
        quotedLine: "The pitch of the helix is 3.4 nm and there are roughly 10 bp in each turn.",
        category: "TRAP_ALERT",
        questionText: "What is the distance between two consecutive base pairs in B-DNA?",
        options: ["3.4 nm", "0.34 nm", "34 nm", "0.034 nm"],
        correctIndex: 1,
        hint: "Divide pitch 3.4 nm by 10 bp per turn.",
        trapNote: "Students often pick 3.4 nm (pitch) instead of 0.34 nm (rise per bp).",
        explanation: "Since 10 base pairs span 3.4 nm, each step measures 3.4 / 10 = 0.34 nm.",
        highYield: true,
      },
    ],
    attemptedAnswers: {},
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("pageQuestions").get());

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("pageQuestions");

  // Empty list query matches observePageAnalyses
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Invalid sourceType fails
  await assertFails(col.doc("bad_src").set(validPage(ALICE_UID, { sourceType: "FAX" })));

  // Ghost field fails
  await assertFails(col.doc("bad_ghost").set(validPage(ALICE_UID, { isVerified: true })));

  // > 40 questions fails
  const fortyOne = Array.from({ length: 41 }, (_, i) => ({
    id: `lq_${i + 1}`,
    lineNumber: i + 1,
    pageSection: "Para",
    quotedLine: "Line",
    category: "MCQ",
    questionText: "Q",
    options: ["A", "B", "C", "D"],
    correctIndex: 0,
    hint: "",
    trapNote: "Trap",
    explanation: "Exp",
    highYield: true,
  }));
  await assertFails(col.doc("too_many").set(validPage(ALICE_UID, { questions: fortyOne })));

  // Valid create + get
  await assertSucceeds(col.doc("page_1").set(validPage(ALICE_UID)));
  await assertSucceeds(col.doc("page_1").get());

  // Update attemptedAnswers succeeds
  await assertSucceeds(
    col.doc("page_1").update({
      attemptedAnswers: { lq_1: 1 },
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reset attemptedAnswers succeeds
  await assertSucceeds(
    col.doc("page_1").update({
      attemptedAnswers: {},
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Mutating title or examTrack disallowed
  await assertFails(
    col.doc("page_1").update({
      title: "Tampered Title",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user isolation: Bob denied
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const alicePagesAsBob = bob.collection("users").doc(ALICE_UID).collection("pageQuestions");
  await assertFails(alicePagesAsBob.get());
  await assertFails(alicePagesAsBob.doc("page_1").get());
  await assertFails(alicePagesAsBob.doc("page_1").delete());

  // Owner delete succeeds
  await assertSucceeds(col.doc("page_1").delete());
});

test("Study Plans: owner CRUD, task toggle update, bounds, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validPlan = (uid, overrides = {}) => ({
    userId: uid,
    title: "JEE Advanced 2026 30-Day Sprint",
    examTrack: "JEE Advanced",
    examDateLabel: "2026-05-24",
    daysRemaining: 30,
    dailyHours: 6,
    weakAreas: ["Rotational Motion", "Ionic Equilibrium"],
    language: "EN",
    strategyOverview: "Prioritize high-weightage Physics and Physical Chemistry daily.",
    tasks: [
      {
        id: "day1_1",
        dayLabel: "Day 1",
        timeSlot: "06:00 - 08:00 AM",
        subject: "Physics",
        topic: "Rotational Motion",
        activityType: "CONCEPT",
        durationMinutes: 120,
        priority: "HIGH",
      },
    ],
    completedTaskIds: [],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("studyPlans");

  await assertSucceeds(col.orderBy("createdAt", "desc").get());
  await assertFails(col.doc("bad_hours").set(validPlan(ALICE_UID, { dailyHours: 25 })));
  await assertFails(col.doc("bad_ghost").set(validPlan(ALICE_UID, { isDone: true })));
  await assertSucceeds(col.doc("plan_1").set(validPlan(ALICE_UID)));

  await assertSucceeds(
    col.doc("plan_1").update({
      completedTaskIds: ["day1_1"],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Mutating examTrack disallowed
  await assertFails(
    col.doc("plan_1").update({
      examTrack: "NEET",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("studyPlans").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("studyPlans").doc("plan_1").delete());
  await assertSucceeds(col.doc("plan_1").delete());
});

test("Flashcards SM-2: owner CRUD, review scheduling update, bounds, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validCard = (uid, overrides = {}) => ({
    userId: uid,
    subject: "Physics",
    topic: "Electrostatics",
    front: "State Gauss's Law in integral form.",
    back: "∮ E·dA = q_enclosed / ε₀",
    hint: "Closed surface flux depends only on enclosed charge.",
    language: "EN",
    intervalDays: 0,
    easeFactor: 2.5,
    repetitions: 0,
    nextReviewEpochMs: Date.now() - 1000,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("flashcards");

  await assertSucceeds(col.orderBy("nextReviewEpochMs", "asc").get());
  await assertFails(col.doc("bad_ease").set(validCard(ALICE_UID, { easeFactor: 0.9 })));
  await assertSucceeds(col.doc("card_1").set(validCard(ALICE_UID)));

  // SM-2 review update
  await assertSucceeds(
    col.doc("card_1").update({
      intervalDays: 1,
      easeFactor: 2.5,
      repetitions: 1,
      nextReviewEpochMs: Date.now() + 86400000,
      lastReviewedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("flashcards").get());
  await assertSucceeds(col.doc("card_1").delete());
});

test("Mistake Notebook: owner CRUD, resolve toggle, and cross-user isolation", async () => {
  const ts = new Date(Date.now() - 3000);
  const validMistake = (uid, overrides = {}) => ({
    userId: uid,
    questionText: "Find moment of inertia of a solid sphere about tangent.",
    subject: "Physics",
    topic: "Rotational Motion",
    sourceFeature: "MOCK_TEST",
    options: ["(2/5)MR²", "(7/5)MR²", "(3/5)MR²", "(5/2)MR²"],
    selectedIndex: 0,
    correctIndex: 1,
    selectedAnswer: "(2/5)MR²",
    correctAnswer: "(7/5)MR²",
    wrongReason: "You used the diameter axis formula and forgot parallel axis theorem +MR².",
    conceptFix: "Always add M·d² when shifting axis from centre of mass.",
    language: "EN",
    resolved: false,
    reviewCount: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = alice.collection("users").doc(ALICE_UID).collection("mistakes");

  await assertSucceeds(col.orderBy("createdAt", "desc").get());
  await assertFails(col.doc("bad_ghost").set(validMistake(ALICE_UID, { isResolved: false })));
  await assertSucceeds(col.doc("m_1").set(validMistake(ALICE_UID)));

  await assertSucceeds(
    col.doc("m_1").update({
      resolved: true,
      reviewCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("mistakes").get());
  await assertSucceeds(col.doc("m_1").delete());
});

test("Evaluated Answers & Performance Logs: owner create/read/delete, immutable update fail, bounds", async () => {
  const ts = new Date(Date.now() - 3000);
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();

  const evalCol = alice.collection("users").doc(ALICE_UID).collection("evaluatedAnswers");
  const validEval = {
    userId: ALICE_UID,
    examTrack: "UPSC Mains",
    subject: "GS Paper 2",
    questionPrompt: "Discuss cooperative federalism in India.",
    studentAnswerText: "Cooperative federalism promotes centre-state harmony via GST Council.",
    maxMarks: 10,
    awardedMarks: 7.5,
    overallFeedback: "Balanced constitutional framing; add NITI Aayog data points.",
    criteriaBreakdown: [{ criterion: "Constitutional Articles", score: 2.5, maxScore: 3, remark: "Good" }],
    strengths: ["Clear structure"],
    improvements: ["Cite Sarkaria Commission"],
    modelRewrite: "India's quasi-federal polity blends cooperative and competitive federalism...",
    language: "EN",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(evalCol.orderBy("createdAt", "desc").get());
  await assertFails(evalCol.doc("bad_marks").set({ ...validEval, awardedMarks: 12 }));
  await assertSucceeds(evalCol.doc("eval_1").set(validEval));
  await assertFails(evalCol.doc("eval_1").update({ awardedMarks: 9 }));

  const perfCol = alice.collection("users").doc(ALICE_UID).collection("performanceLogs");
  const validPerf = {
    userId: ALICE_UID,
    sourceFeature: "MOCK_TEST",
    examTrack: "JEE Advanced",
    subject: "Physics",
    topic: "Full Syllabus",
    totalQuestions: 20,
    correctCount: 12,
    wrongCount: 5,
    skippedCount: 3,
    scoredMarks: 43.0,
    maxMarks: 80.0,
    accuracyPercent: 71,
    avgSecondsPerQuestion: 85,
    durationSeconds: 1700,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(perfCol.orderBy("createdAt", "desc").get());
  await assertSucceeds(perfCol.doc("log_1").set(validPerf));
  await assertFails(perfCol.doc("log_1").update({ accuracyPercent: 100 }));

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("evaluatedAnswers").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("performanceLogs").get());
});

test("User Stats, Opt-in Global Leaderboard & Invite-Code Friend Circles", async () => {
  const ts = new Date(Date.now() - 3000);
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();

  // 1. User stats
  const statsRef = alice.collection("users").doc(ALICE_UID).collection("stats").doc("main");
  await assertSucceeds(
    statsRef.set({
      userId: ALICE_UID,
      displayName: "Alice",
      photoUrl: "",
      targetExam: "JEE Advanced",
      totalXp: 420,
      currentStreak: 5,
      longestStreak: 7,
      lastActiveDayKey: "2026-12-13",
      totalQuestionsSolved: 50,
      totalCorrect: 40,
      totalStudyMinutes: 180,
      optedInLeaderboard: true,
      friendCircleIds: [],
      updatedAt: ts,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("stats").doc("main").get());

  // 2. Opt-in Leaderboard
  const lb = alice.collection("leaderboard");
  await assertFails(unauth.collection("leaderboard").where("optedIn", "==", true).get());
  await assertSucceeds(
    lb.doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      photoUrl: "",
      targetExam: "JEE Advanced",
      totalXp: 420,
      currentStreak: 5,
      accuracyPercent: 80,
      totalSolved: 50,
      optedIn: true,
      updatedAt: ts,
    })
  );
  // Bob cannot spoof Alice's leaderboard doc
  await assertFails(
    bob.collection("leaderboard").doc(ALICE_UID).update({ totalXp: 99999, updatedAt: new Date(Date.now() - 500) })
  );
  // Bob can query opted-in leaderboard
  await assertSucceeds(
    bob.collection("leaderboard").where("optedIn", "==", true).orderBy("totalXp", "desc").limit(50).get()
  );
  // Private optedIn=false doc cannot be read by Bob
  await assertSucceeds(
    bob.collection("leaderboard").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      photoUrl: "",
      targetExam: "NEET",
      totalXp: 150,
      currentStreak: 2,
      accuracyPercent: 75,
      totalSolved: 20,
      optedIn: false,
      updatedAt: ts,
    })
  );
  await assertFails(alice.collection("leaderboard").doc(BOB_UID).get());
  await assertSucceeds(bob.collection("leaderboard").doc(BOB_UID).get());

  // 3. Invite-code Friend Circles (circleId == inviteCode)
  const code = "GP7K9M2X";
  await assertSucceeds(
    alice.collection("friendCircles").doc(code).set({
      name: "Kota Physics Squad",
      inviteCode: code,
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Alice" },
      memberScores: { [ALICE_UID]: 420 },
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unfiltered list on friendCircles must fail
  await assertFails(bob.collection("friendCircles").get());
  // Bob can look up exact inviteCode doc to preview/join, then add himself
  await assertSucceeds(bob.collection("friendCircles").doc(code).get());
  await assertSucceeds(
    bob.collection("friendCircles").doc(code).update({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      memberScores: { [ALICE_UID]: 420, [BOB_UID]: 150 },
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Filtered list query for joined circles succeeds
  await assertSucceeds(
    bob.collection("friendCircles").where("memberUids", "array-contains", BOB_UID).get()
  );
  // Non-owner Bob cannot delete Alice's circle
  await assertFails(bob.collection("friendCircles").doc(code).delete());
  // Owner Alice can delete circle
  await assertSucceeds(alice.collection("friendCircles").doc(code).delete());
});
