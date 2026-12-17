package com.example.legal

import com.example.model.AppLanguage

data class PrivacyPolicySection(
    val id: String,
    val title: String,
    val body: String,
    val bullets: List<String> = emptyList(),
)

object PrivacyPolicyData {
    const val APP_NAME = "GyanPath"
    const val PACKAGE_ID = "com.aistudio.gyanpath.k7m2rx"
    const val DEVELOPER_TEAM = "GyanPath Team"
    const val CONTACT_EMAIL = "bindjanvi002@gmail.com"
    const val CONTACT_PHONE = "+91 8850158350"
    const val EFFECTIVE_DATE = "December 14, 2026"

    fun sectionsFor(language: AppLanguage): List<PrivacyPolicySection> = when (language) {
        AppLanguage.HI -> hiSections()
        AppLanguage.MR -> mrSections()
        AppLanguage.EN -> enSections()
    }

    private fun enSections(): List<PrivacyPolicySection> = listOf(
        PrivacyPolicySection(
            id = "overview",
            title = "1. Overview & Who We Are",
            body = "$DEVELOPER_TEAM built $APP_NAME ($PACKAGE_ID) as an AI-powered multilingual study companion and competitive exam preparation app for students (JEE, NEET, UPSC, MHT-CET, SSC, GATE, and school boards). This Privacy Policy explains how your information is handled, stored on your device, and processed for AI study assistance.",
            bullets = listOf(
                "Controller / Developer: $DEVELOPER_TEAM",
                "Support Email: $CONTACT_EMAIL",
                "Support Phone / WhatsApp: $CONTACT_PHONE",
                "Effective Date: $EFFECTIVE_DATE"
            )
        ),
        PrivacyPolicySection(
            id = "data_collected",
            title = "2. Information You Provide (No Account Required)",
            body = "$APP_NAME does not require Google Sign-In or an account. Your profile name and study workspace stay saved locally on your device.",
            bullets = listOf(
                "Local Student Profile: Optional student display name saved only on your device.",
                "Study Content You Provide: Scanned question photos, gallery images, uploaded textbook/paper PDFs, typed doubts, chapter names, quiz answers, and AI tutor follow-up questions.",
                "App Preferences: Language preference (English/Hindi/Marathi), Light/Dark theme, selected competitive exam, and local reminder schedule settings stored on your device."
            )
        ),
        PrivacyPolicySection(
            id = "ai_and_storage",
            title = "3. On-Device Storage, AI Processing & Ads",
            body = "Your saved study history stays on your Android device while AI study prompts are processed securely over HTTPS.",
            bullets = listOf(
                "On-Device Database: Your solved doubts, short notes, mind maps, chapter tests, paper analyses, flashcards, mistake notebook, streaks, and textbook line-by-line banks are stored locally on your device in an on-device SQLite database.",
                "Google Gemini API: Images, PDF extracts, and text questions you submit are transmitted over encrypted HTTPS/TLS solely to generate solutions, diagrams, tests, and explanations.",
                "Google AdMob Ads: We display Google AdMob interstitial ads during Past Paper Analysis, Test Generation, and Mind Map creation to keep core study features free. Google Mobile Ads SDK may process device identifiers (AD_ID) and ad diagnostics per Google's Privacy Policy. We never sell your study content."
            )
        ),
        PrivacyPolicySection(
            id = "permissions",
            title = "4. Device Permissions & Privacy Controls",
            body = "$APP_NAME follows least-privilege Google Play policies and only requests permissions when you use a feature:",
            bullets = listOf(
                "Camera (CAMERA): Requested only when you scan homework, exam papers, or textbook pages. We do not access the camera in the background.",
                "Zero-Permission Media & PDF Pickers: Photos and PDFs are chosen through Android's privacy-safe Photo Picker and Storage Access Framework without requesting broad storage permissions.",
                "Notifications (POST_NOTIFICATIONS): Optional on Android 13+. Used only to send Hinglish daily study & exam motivation reminders if you opt in. You can disable reminders anytime.",
                "Microphone / Voice: Voice read-aloud uses Android Text-to-Speech; no background audio recording is performed."
            )
        ),
        PrivacyPolicySection(
            id = "retention",
            title = "5. Data Security, Retention & Deletion",
            body = "All AI network traffic from $APP_NAME uses HTTPS/TLS encryption in transit, and your saved study items remain under your direct control on your device.",
            bullets = listOf(
                "In-App Deletion: You can delete saved doubts, paper analyses, chapter tests, mind maps, notes, flashcards, and page question banks directly inside the app anytime.",
                "Complete Local Data Removal: Clearing app storage in Android Settings or uninstalling $APP_NAME permanently removes all locally stored study records from your device.",
                "Students & Younger Learners: Learners under 13 (or applicable regional age) should use the app with parent or guardian consent."
            )
        ),
        PrivacyPolicySection(
            id = "contact",
            title = "6. Policy Updates & Contact Us",
            body = "We may update this Privacy Policy as we add new educational tools or comply with legal/Google Play requirements. Continued use after updates indicates acceptance of the revised policy.",
            bullets = listOf(
                "Email: $CONTACT_EMAIL",
                "Phone / WhatsApp Support: $CONTACT_PHONE",
                "Developer Team: $DEVELOPER_TEAM"
            )
        )
    )

    private fun hiSections(): List<PrivacyPolicySection> = listOf(
        PrivacyPolicySection(
            id = "overview",
            title = "1. परिचय और डेवलपर जानकारी",
            body = "$DEVELOPER_TEAM ने विद्यार्थियों (JEE, NEET, UPSC, MHT-CET, SSC, GATE और स्कूल परीक्षाओं) की पढ़ाई के लिए $APP_NAME ($PACKAGE_ID) बनाया है। यह नीति बताती है कि आपका डेटा कैसे उपयोग और सुरक्षित रखा जाता है।",
            bullets = listOf(
                "डेवलपर: $DEVELOPER_TEAM",
                "सहायता ईमेल: $CONTACT_EMAIL",
                "फ़ोन / व्हाट्सऐप: $CONTACT_PHONE",
                "प्रभावी तिथि: $EFFECTIVE_DATE"
            )
        ),
        PrivacyPolicySection(
            id = "data_collected",
            title = "2. जानकारी और लोकल स्टोरेज (साइन-इन की आवश्यकता नहीं)",
            body = "$APP_NAME का उपयोग करने के लिए किसी खाते या साइन-इन की आवश्यकता नहीं है। आपकी अध्ययन सामग्री आपके डिवाइस पर सहेजी जाती है।",
            bullets = listOf(
                "लोकल प्रोफ़ाइल: आपका वैकल्पिक छात्र नाम केवल आपके डिवाइस पर सहेजा जाता है।",
                "आपकी अध्ययन सामग्री: स्कैन किए गए प्रश्न फोटो, PDF पेज, टाइप किए गए डाउट्स, नोट्स और क्विज़ स्कोर।",
                "ऐप प्राथमिकताएँ: भाषा (EN/HI/MR), थीम (लाइट/डार्क), लक्ष्य परीक्षा और आपके डिवाइस पर सहेजा गया रिमाइंडर समय।"
            )
        ),
        PrivacyPolicySection(
            id = "ai_and_storage",
            title = "3. डिवाइस स्टोरेज, AI प्रोसेसिंग और विज्ञापन",
            body = "आपके सहेजे गए नोट्स और टेस्ट आपके फोन पर रहते हैं, और AI अनुरोध HTTPS/TLS एन्क्रिप्शन से भेजे जाते हैं।",
            bullets = listOf(
                "ऑन-डिवाइस डेटाबेस: आपके नोट्स, माइंड मैप, चैप्टर टेस्ट, फ़्लैशकार्ड और पेपर विश्लेषण आपके डिवाइस में ही सुरक्षित रहते हैं।",
                "Google Gemini API: आपके अपलोड किए गए प्रश्न और पेज केवल समाधान, नोट्स और प्रश्न बनाने के लिए एन्क्रिप्टेड HTTPS के ज़रिए भेजे जाते हैं।",
                "Google AdMob विज्ञापन: मुफ्त अध्ययन सुविधाएँ उपलब्ध रखने के लिए पेपर विश्लेषण, टेस्ट और माइंड मैप जनरेशन के दौरान Google AdMob इंटरस्टिशियल विज्ञापन दिखाए जाते हैं। हम आपका व्यक्तिगत अध्ययन डेटा कभी नहीं बेचते।"
            )
        ),
        PrivacyPolicySection(
            id = "permissions",
            title = "4. डिवाइस अनुमतियाँ (Permissions)",
            body = "$APP_NAME केवल आवश्यक और न्यूनतम अनुमतियाँ ही माँगता है:",
            bullets = listOf(
                "कैमरा (CAMERA): केवल तब जब आप कॉपी या किताब का पेज स्कैन करते हैं।",
                "फोटो व PDF पिकर: बिना ब्रॉड स्टोरेज परमिशन के Android Photo Picker और Document Picker का उपयोग होता है।",
                "नोटिफिकेशन (POST_NOTIFICATIONS): Android 13+ पर वैकल्पिक। केवल आपकी अनुमति पर ही दैनिक Hinglish अध्ययन रिमाइंडर भेजे जाते हैं।"
            )
        ),
        PrivacyPolicySection(
            id = "retention",
            title = "5. डेटा सुरक्षा और हटाने का अधिकार",
            body = "आप ऐप के भीतर से किसी भी समय अपने सहेजे गए प्रश्न, टेस्ट या नोट्स हटा सकते हैं, या ऐप का स्टोरेज क्लियर/अनइंस्टॉल करके पूरा लोकल डेटा मिटा सकते हैं।",
            bullets = listOf(
                "किसी भी प्रश्न या सहायता के लिए $CONTACT_EMAIL पर मेल करें या $CONTACT_PHONE पर संपर्क करें।",
                "कम उम्र के विद्यार्थी माता-पिता या अभिभावक की सहमति से ऐप का उपयोग करें।"
            )
        )
    )

    private fun mrSections(): List<PrivacyPolicySection> = listOf(
        PrivacyPolicySection(
            id = "overview",
            title = "1. परिचय आणि विकासक माहिती",
            body = "$DEVELOPER_TEAM ने विद्यार्थ्यांच्या (JEE, NEET, UPSC, MHT-CET, SSC, GATE आणि शालेय परीक्षा) अभ्यासासाठी $APP_NAME ($PACKAGE_ID) तयार केले आहे. ही गोपनीयता नीति तुमचा डेटा कसा वापरला आणि सुरक्षित ठेवला जातो हे स्पष्ट करते.",
            bullets = listOf(
                "विकासक: $DEVELOPER_TEAM",
                "मदत ईमेल: $CONTACT_EMAIL",
                "फोन / व्हॉट्सअॅप: $CONTACT_PHONE",
                "लागू तारीख: $EFFECTIVE_DATE"
            )
        ),
        PrivacyPolicySection(
            id = "data_collected",
            title = "2. माहिती व लोकल स्टोरेज (साइन-इन आवश्यक नाही)",
            body = "$APP_NAME वापरण्यासाठी कोणत्याही खात्याची किंवा साइन-इनची गरज नाही. तुमचा अभ्यास डेटा तुमच्या डिव्हाइसवरच जतन केला जातो.",
            bullets = listOf(
                "लोकल प्रोफाइल: तुमचे ऐच्छिक विद्यार्थ्याचे नाव फक्त तुमच्या डिव्हाइसवर जतन होते.",
                "तुमची अभ्यास सामग्री: स्कॅन केलेले प्रश्न फोटो, PDF पाने, टाइप केलेले प्रश्न, नोट्स आणि चाचणी गुण.",
                "अॅप प्राधान्ये: भाषा (EN/HI/MR), थीम, निवडलेली परीक्षा आणि डिव्हाइसवरील रिमाइंडर वेळ."
            )
        ),
        PrivacyPolicySection(
            id = "ai_and_storage",
            title = "3. डिव्हाइस स्टोरेज, AI प्रक्रिया आणि जाहिराती",
            body = "तुमच्या जतन केलेल्या नोट्स व चाचण्या तुमच्या फोनवरच राहतात आणि AI विनंत्या एन्क्रिप्टेड HTTPS द्वारे पाठवल्या जातात.",
            bullets = listOf(
                "ऑन-डिव्हाइस डेटाबेस: तुमचे नोट्स, माइंड मॅप, चाचण्या, फ्लॅशकार्ड्स आणि पान विश्लेषण तुमच्या डिव्हाइसवर सुरक्षित राहते.",
                "Google Gemini API: तुम्ही अपलोड केलेले प्रश्न किंवा पाने केवळ स्पष्टीकरण, नोट्स आणि प्रश्न तयार करण्यासाठी HTTPS द्वारे वापरली जातात.",
                "Google AdMob जाहिराती: मोफत अभ्यास साधने देण्यासाठी पेपर विश्लेषण, चाचणी आणि माइंड मॅप निर्मितीदरम्यान Google AdMob इंटरस्टिशियल जाहिराती दाखवल्या जातात. आम्ही तुमचा वैयक्तिक अभ्यास डेटा कधीही विकत नाही."
            )
        ),
        PrivacyPolicySection(
            id = "permissions",
            title = "4. डिव्हाइस परवानग्या",
            body = "$APP_NAME Google Play धोरणांनुसार फक्त आवश्यक परवानग्याच मागते:",
            bullets = listOf(
                "कॅमेरा (CAMERA): फक्त प्रश्न किंवा पुस्तकाचे पान स्कॅन करताना.",
                "फोटो व PDF पिकर: ब्रॉड स्टोरेज परवानगीशिवाय Android Photo Picker आणि Document Picker वापरले जाते.",
                "नोटिफिकेशन (POST_NOTIFICATIONS): Android 13+ वर ऐच्छिक. तुमच्या परवानगीनंतरच दररोज Hinglish अभ्यास रिमाइंडर पाठवले जातात."
            )
        ),
        PrivacyPolicySection(
            id = "retention",
            title = "5. डेटा सुरक्षा आणि हटवण्याचा हक्क",
            body = "तुम्ही अॅपमधून कधीही जतन केलेले प्रश्न, चाचण्या किंवा नोट्स काढून टाकू शकता किंवा अॅप अनइंस्टॉल करून सर्व लोकल डेटा हटवू शकता.",
            bullets = listOf(
                "कोणत्याही मदतीसाठी $CONTACT_EMAIL वर ईमेल करा किंवा $CONTACT_PHONE वर संपर्क साधा.",
                "१३ वर्षांखालील विद्यार्थ्यांनी पालकांच्या संमतीने अॅप वापरावे."
            )
        )
    )

    fun buildPrivacyPolicyHtml(): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$APP_NAME — Privacy Policy</title>
  <style>
    :root {
      --bg: #f8fafc;
      --card: #ffffff;
      --text: #0f172a;
      --muted: #475569;
      --primary: #1d4ed8;
      --accent: #0f766e;
      --border: #e2e8f0;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, Arial, sans-serif;
      background: var(--bg);
      color: var(--text);
      line-height: 1.65;
      padding: 24px 16px 48px;
    }
    .container {
      max-width: 860px;
      margin: 0 auto;
    }
    .hero {
      background: linear-gradient(135deg, #1e3a8a, #1d4ed8 55%, #0f766e);
      color: #ffffff;
      border-radius: 20px;
      padding: 28px 24px;
      margin-bottom: 20px;
      box-shadow: 0 10px 28px rgba(29, 78, 216, 0.18);
    }
    .hero h1 {
      margin: 0 0 8px;
      font-size: 1.85rem;
      letter-spacing: -0.02em;
    }
    .hero p {
      margin: 0;
      opacity: 0.92;
      font-size: 0.98rem;
    }
    .meta-row {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      margin-top: 14px;
    }
    .pill {
      display: inline-block;
      background: rgba(255, 255, 255, 0.18);
      padding: 4px 12px;
      border-radius: 999px;
      font-size: 0.82rem;
      font-weight: 600;
    }
    .card {
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 16px;
      padding: 20px 22px;
      margin-bottom: 16px;
    }
    h2 {
      margin: 0 0 10px;
      font-size: 1.18rem;
      color: var(--primary);
    }
    p { margin: 0 0 10px; color: var(--muted); }
    ul {
      margin: 8px 0 0 18px;
      padding: 0;
      color: var(--text);
    }
    li { margin-bottom: 8px; }
    table {
      width: 100%;
      border-collapse: collapse;
      margin-top: 10px;
      font-size: 0.92rem;
    }
    th, td {
      text-align: left;
      padding: 10px 12px;
      border-bottom: 1px solid var(--border);
      vertical-align: top;
    }
    th {
      color: var(--text);
      background: #f1f5f9;
      font-weight: 600;
    }
    a { color: var(--primary); font-weight: 600; text-decoration: none; }
    a:hover { text-decoration: underline; }
    .footer {
      text-align: center;
      margin-top: 24px;
      font-size: 0.85rem;
      color: var(--muted);
    }
  </style>
</head>
<body>
  <main class="container">
    <header class="hero">
      <h1>$APP_NAME Privacy Policy</h1>
      <p>AI Study Companion &amp; Competitive Exam Prep built by $DEVELOPER_TEAM</p>
      <div class="meta-row">
        <span class="pill">Effective Date: $EFFECTIVE_DATE</span>
        <span class="pill">Package: $PACKAGE_ID</span>
        <span class="pill">On-Device Storage &bull; No Account Required &bull; No Data Selling</span>
      </div>
    </header>

    <section class="card">
      <h2>1. Introduction &amp; Data Controller</h2>
      <p>
        <strong>$DEVELOPER_TEAM</strong> (&ldquo;we&rdquo;, &ldquo;our&rdquo;, &ldquo;us&rdquo;) operates the
        <strong>$APP_NAME</strong> Android application (package ID: <code>$PACKAGE_ID</code>).
        This Privacy Policy explains how we handle, store locally on your device, and process educational inputs
        when students use $APP_NAME for homework help, NCERT/textbook analysis, mock tests, mind maps, and study reminders.
      </p>
    </section>

    <section class="card">
      <h2>2. Information You Provide (No Account Required)</h2>
      <table>
        <thead>
          <tr>
            <th>Category</th>
            <th>Details &amp; Purpose</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td><strong>Local Student Profile</strong></td>
            <td>Optional student display name saved locally on your Android device (no sign-in or email registration is required).</td>
          </tr>
          <tr>
            <td><strong>Student Study Inputs</strong></td>
            <td>Scanned question images, gallery photos, textbook/exam paper PDFs, typed questions, chapter names, quiz responses, and AI tutor follow-up messages submitted by you to generate study solutions and tests.</td>
          </tr>
          <tr>
            <td><strong>App Preferences &amp; Reminders</strong></td>
            <td>Preferred UI language (English, Hindi, Marathi), theme mode, target competitive exam, and local Hinglish reminder schedule settings stored on your device.</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section class="card">
      <h2>3. On-Device Storage &amp; Third-Party Services</h2>
      <ul>
        <li><strong>On-Device Room SQLite Database:</strong> Stores your study history, notes, mind maps, chapter tests, paper analyses, flashcards, mistake notebook, streaks, and extracted page questions locally on your device.</li>
        <li><strong>Google Gemini API:</strong> Processes your submitted text, photos, and PDF content over encrypted HTTPS/TLS connections strictly to return educational explanations, diagrams, quizzes, and analysis.</li>
        <li><strong>Google AdMob Advertising (<code>play-services-ads</code>):</strong> Displays interstitial ads during Past Paper Analysis, Test Generation, and Mind Map creation so students can use these AI tools for free. Google AdMob may collect Android Advertising ID (<code>AD_ID</code>), coarse location, and ad performance diagnostics under <a href="https://policies.google.com/privacy" target="_blank" rel="noopener noreferrer">Google&rsquo;s Privacy Policy</a>. You can opt out of personalized ads in Android Settings &rarr; Google &rarr; Ads.</li>
        <li><strong>No Sale of Student Study Data:</strong> $DEVELOPER_TEAM never sells or rents your personal notes, uploaded papers, or study history to data brokers.</li>
      </ul>
    </section>

    <section class="card">
      <h2>4. Android Device Permissions</h2>
      <ul>
        <li><strong>Camera (<code>android.permission.CAMERA</code>):</strong> Requested only when scanning homework doubts, exam papers, or textbook pages.</li>
        <li><strong>Zero-Permission Photo &amp; PDF Pickers:</strong> Uses Android&rsquo;s system Photo Picker (<code>PickVisualMedia</code>) and Storage Access Framework (<code>OpenDocument</code>) so broad external storage access is never requested.</li>
        <li><strong>Notifications (<code>android.permission.POST_NOTIFICATIONS</code>):</strong> Requested explicitly on Android 13+ only if you choose to enable Hinglish daily study reminder notifications.</li>
        <li><strong>Boot Rescheduling (<code>RECEIVE_BOOT_COMPLETED</code>):</strong> Re-schedules your chosen local daily study reminder if the device restarts while reminders are enabled.</li>
      </ul>
    </section>

    <section class="card">
      <h2>5. Data Security, Retention &amp; Deletion Rights</h2>
      <p>
        All AI requests from $APP_NAME are encrypted in transit using HTTPS/TLS, and saved study records stay locally on your device under your full control:
      </p>
      <ul>
        <li><strong>Delete Individual Items:</strong> Remove solved doubts, paper analyses, chapter tests, mind maps, chapter notes, flashcards, or page banks directly inside the app at any time.</li>
        <li><strong>Complete Data Deletion:</strong> Clear app storage in Android Settings or uninstall $APP_NAME to permanently remove all locally stored records. For any support questions, contact <a href="mailto:$CONTACT_EMAIL">$CONTACT_EMAIL</a> or <a href="tel:+918850158350">$CONTACT_PHONE</a>.</li>
        <li><strong>Younger Learners:</strong> Users under 13 (or the minimum digital consent age in their jurisdiction) should use $APP_NAME with parent or guardian permission.</li>
      </ul>
    </section>

    <section class="card">
      <h2>6. Changes &amp; Contact Information</h2>
      <p>
        We may revise this Privacy Policy periodically to reflect app improvements or legal requirements.
        For any privacy questions or support requests, please reach out to:
      </p>
      <ul>
        <li><strong>Developer Team:</strong> $DEVELOPER_TEAM</li>
        <li><strong>Email:</strong> <a href="mailto:$CONTACT_EMAIL">$CONTACT_EMAIL</a></li>
        <li><strong>Support Phone / WhatsApp:</strong> <a href="tel:+918850158350">$CONTACT_PHONE</a></li>
      </ul>
    </section>

    <footer class="footer">
      &copy; 2026 $DEVELOPER_TEAM &bull; $APP_NAME ($PACKAGE_ID)
    </footer>
  </main>
</body>
</html>
    """.trimIndent()
}
