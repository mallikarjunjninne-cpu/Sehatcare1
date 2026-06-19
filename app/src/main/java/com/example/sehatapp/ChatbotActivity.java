package com.example.sehatapp;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.Manifest;
import android.content.pm.PackageManager;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Collections;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import java.io.File;
import java.io.FileOutputStream;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.google.ai.edge.litertlm.Content;

public class ChatbotActivity extends AppCompatActivity {
    private final List<ChatMessage> messages = new ArrayList<>();
    private ChatMessageAdapter adapter;
    private GemmaLocalManager gemmaLocalManager;
    private EditText messageInput;
    private RecyclerView recyclerView;
    private LinearLayoutManager chatLayoutManager;
    private String lastDoctorSearchQuery;
    private int loadingMessageIndex = -1;

    private TextView gemmaStatus;
    private EditText gemmaModelRefInput;
    private SehatCareSessionStore.LatestSymptomSession latestSession;
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<String[]> gemmaPicker;
    private ActivityResultLauncher<String[]> attachmentPicker;
    private ActivityResultLauncher<Uri> cameraLauncher;
    private Uri cameraImageUri;
    private Button stopButton;
    private Button sendButton;
    private boolean isGenerating = false;
    private int generationSeq = 0;

    // Report fields for the current generation
    private String activeReportQuestion = null;
    private String activeReportAttachment = null;
    private String activeReportClassifier = null;

    private boolean autoExplainRequested = false;
    private boolean autoExplainSent = false;
    private String lastAttachmentSummary = null;

    // ── Guided "What Next" flow (explain → optional clarifying Qs → menu) ──
    private boolean whatNextFlowActive = false;
    private int whatNextClarifyIndex = 0;
    private final List<String> whatNextClarifyAnswers = new ArrayList<>();
    private boolean whatNextMenuShown = false;
    private Integer lastWhatNextChoice = null; // null => initial explain step
    private boolean awaitingChoice5Answers = false;
    private boolean whatNextRefineMode = false; // after option 5, allow free-text answers until user returns to menu
    private boolean whatNextFinalizePending = false; // after clarifying Qs, ask Gemma for one updated most-likely condition
    private String whatNextWorkingCondition = null; // set after low-confidence refine; used in later guided prompts
    private static final float WHATNEXT_LOW_CONF_THRESHOLD = 0.60f;
    private static final int WHATNEXT_MAX_CLARIFY = 3;
    private static final String[] WHATNEXT_CLARIFY_QUESTIONS = new String[] {
            "How long have you had these symptoms, and did they start suddenly or gradually?",
            "Any fever, severe pain, breathing trouble, chest pain, fainting, blood in vomit/stool/urine, or confusion? (yes/no)",
            "What is the single most troubling symptom right now (and its severity 0–10)?"
    };

    private View gemmaConfigPanel;
    private Button toggleGemmaButton;
    private boolean gemmaPanelCollapsed = false;

    // UI-side accumulator for streaming text so we never "replace with one word" while streaming.
    private final StringBuilder streamingUiBuffer = new StringBuilder();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean stickToBottomDuringStream = false;
    private long lastUiUpdateMs = 0L;
    private String pendingStreamText = null;

    // ── Voice input fields ──
    private ImageButton voiceButton;
    private ActivityResultLauncher<Intent> voiceLauncher;
    private final Runnable streamUiFlush = new Runnable() {
        @Override
        public void run() {
            if (pendingStreamText == null) {
                return;
            }
            updateLoadingMessage(pendingStreamText);
            pendingStreamText = null;
            if (stickToBottomDuringStream) {
                scrollToBottom(false);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chatbot);

        PDFBoxResourceLoader.init(getApplicationContext());

        gemmaLocalManager = new GemmaLocalManager(this);
        recyclerView = findViewById(R.id.recyclerChat);
        messageInput = findViewById(R.id.etMessage);
        Button sendButton = findViewById(R.id.btnSend);
        this.sendButton = sendButton;
        Button doctorButton = findViewById(R.id.btnDoctor);
        gemmaStatus = findViewById(R.id.tvGemmaStatus);
        gemmaModelRefInput = findViewById(R.id.etGemmaModelRef);
        gemmaConfigPanel = findViewById(R.id.gemmaConfigPanel);
        toggleGemmaButton = findViewById(R.id.btnToggleGemma);
        Button pickGemmaButton = findViewById(R.id.btnPickGemma);
        Button saveGemmaButton = findViewById(R.id.btnSaveGemma);
        Button uploadButton = findViewById(R.id.btnUpload);
        stopButton = findViewById(R.id.btnStop);

        adapter = new ChatMessageAdapter(messages);
        chatLayoutManager = new LinearLayoutManager(this);
        chatLayoutManager.setStackFromEnd(true);
        recyclerView.setLayoutManager(chatLayoutManager);
        recyclerView.setScrollbarFadingEnabled(false);
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    // User is scrolling: stop forcing to bottom unless they are already at the bottom.
                    stickToBottomDuringStream = isAtBottom();
                }
            }
        });
        recyclerView.setAdapter(adapter);

        latestSession = SehatCareSessionStore.getLatestSymptomSession(this);
        lastDoctorSearchQuery = latestSession != null ? latestSession.doctorQuery : null;
        doctorButton.setEnabled(!TextUtils.isEmpty(lastDoctorSearchQuery));

        String savedRef = SehatCareSessionStore.getGemmaModelReference(this);
        if (savedRef != null && !savedRef.isEmpty()) {
            gemmaModelRefInput.setText(savedRef);
        }
        refreshGemmaStatus();
        // Collapse model-path UI once a model is already configured so it doesn't cover the chat.
        setGemmaPanelCollapsed(savedRef != null && !savedRef.trim().isEmpty());

        toggleGemmaButton.setOnClickListener(v -> setGemmaPanelCollapsed(!gemmaPanelCollapsed));

        addBotMessage(buildWelcomeMessage());

        sendButton.setOnClickListener(view -> sendUserMessage());
        stopButton.setOnClickListener(view -> stopGeneration());

        // Voice input — register result launcher
        voiceLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        List<String> matches = result.getData()
                                .getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        if (matches != null && !matches.isEmpty()) {
                            String recognized = matches.get(0).trim();
                            if (!recognized.isEmpty()) {
                                messageInput.setText(recognized);
                                messageInput.setSelection(recognized.length());
                                sendUserMessage();
                            }
                        }
                    }
                });

        voiceButton = findViewById(R.id.btnVoice);
        if (voiceButton != null) {
            voiceButton.setOnClickListener(v -> startVoiceInput());
        }
        doctorButton.setOnClickListener(view -> openNearbyDoctorSearch());

        autoExplainRequested = getIntent() != null
                && getIntent().getBooleanExtra(SymptomCheckerActivity.EXTRA_AUTO_EXPLAIN, false);
        // Avoid re-sending on rotation.
        autoExplainSent = savedInstanceState != null && savedInstanceState.getBoolean("sehatcare.autoExplainSent", false);

        gemmaPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null) {
                return;
            }
            try {
                final int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(uri, takeFlags);
            } catch (Exception ignored) {
            }

            String ref = uri.toString();
            gemmaModelRefInput.setText(ref);
            SehatCareSessionStore.setGemmaModelReference(this, ref);
            setGemmaPanelCollapsed(true);
            startPreparingGemmaModel(ref);
        });

        pickGemmaButton.setOnClickListener(v -> gemmaPicker.launch(new String[]{"*/*"}));
        saveGemmaButton.setOnClickListener(v -> saveGemmaReferenceFromText());

        cameraLauncher = registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
            if (success && cameraImageUri != null) {
                handleAttachment(cameraImageUri);
            }
        });

        attachmentPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null) {
                return;
            }
            try {
                final int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(uri, takeFlags);
            } catch (Exception ignored) {
            }
            handleAttachment(uri);
        });

        uploadButton.setOnClickListener(v -> showUploadOptionsDialog());

        restorePendingAttachmentFromIntent();

        maybeAutoExplain();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("sehatcare.autoExplainSent", autoExplainSent);
    }

    private void maybeAutoExplain() {
        if (!autoExplainRequested || autoExplainSent) {
            return;
        }
        if (latestSession == null) {
            addBotMessage("No symptom check result found yet. Please run Check Symptoms first.");
            return;
        }
        if (!gemmaLocalManager.isModelFilePresent()) {
            addBotMessage("I have your symptom check result, but Gemma is not configured yet. Choose the Gemma .litertlm file above, then tap Save Path.");
            return;
        }

        autoExplainSent = true;
        whatNextFlowActive = true;
        whatNextClarifyIndex = 0;
        whatNextClarifyAnswers.clear();
        whatNextMenuShown = false;
        lastWhatNextChoice = null;
        awaitingChoice5Answers = false;
        whatNextRefineMode = false;
        whatNextFinalizePending = false;
        whatNextWorkingCondition = null;

        String prompt = buildWhatNextExplainPrompt(latestSession);
        addUserMessage(prompt);

        activeReportQuestion = "Check Symptoms: What next?";
        activeReportAttachment = null;
        activeReportClassifier = latestSession != null ? latestSession.classifierSummary : "";
        if (pendingAttachmentUri != null && isMultimodalGemmaAttachment(pendingAttachmentMime)) {
            Uri uri = pendingAttachmentUri;
            String mime = pendingAttachmentMime;
            String name = pendingAttachmentName;
            pendingAttachmentUri = null;
            pendingAttachmentMime = null;
            pendingAttachmentName = null;

            String kind = mime != null && mime.startsWith("audio/") ? "audio" : "image";
            String note = "Multimodal " + kind + " attachment sent directly to Gemma: "
                    + (name == null ? uri.toString() : name);
            lastAttachmentSummary = note;
            activeReportAttachment = note;
            sendPromptWithMultimodalAttachment(
                    prompt + "\n\nA related " + kind + " attachment is included with this message. Inspect it directly and use it as clinical context if relevant.",
                    uri,
                    mime,
                    name,
                    "Sending " + kind + " to Gemma for direct understanding..."
            );
            return;
        }
        startGemmaGeneration(prompt);
    }

    private void sendUserMessage() {
        String userMessage = messageInput.getText().toString().trim();
        if (TextUtils.isEmpty(userMessage)) {
            return;
        }

        messageInput.setText("");
        addUserMessage(userMessage);

        if (!gemmaLocalManager.isModelFilePresent()) {
            addBotMessage("Gemma is not configured yet. Choose the Gemma .litertlm model using the button above, then ask again.");
            refreshGemmaStatus();
            return;
        }

        // Guided "What Next" flow intercepts very short replies like "1" / "yes" / durations.
        if (whatNextFlowActive && latestSession != null && latestSession.isValid()) {
            handleWhatNextFlowUserReply(userMessage);
            return;
        }

        activeReportQuestion = userMessage;
        activeReportAttachment = lastAttachmentSummary;
        activeReportClassifier = latestSession != null ? latestSession.classifierSummary : "";

        // If a file is waiting, extract it now and combine with the user query
        if (pendingAttachmentUri != null) {
            extractAndSend(userMessage);
            return;
        }

        String prompt = buildChatPrompt(latestSession, userMessage, lastAttachmentSummary);
        startGemmaGeneration(prompt);
    }

    private void handleWhatNextFlowUserReply(String userMessage) {
        String trimmed = userMessage == null ? "" : userMessage.trim();
        String lower = trimmed.toLowerCase(Locale.US);
        if (lower.equals("exit") || lower.equals("cancel") || lower.equals("stop") || lower.equals("normal chat")) {
            whatNextFlowActive = false;
            awaitingChoice5Answers = false;
            lastWhatNextChoice = null;
            whatNextRefineMode = false;
            whatNextWorkingCondition = null;
            addBotMessage("Guided follow-up mode stopped. You can chat normally now.");
            return;
        }
        if (lower.equals("menu") || lower.equals("back") || lower.equals("options")) {
            whatNextRefineMode = false;
            showWhatNextMenu();
            return;
        }

        // If we still need clarifying answers (confidence <60%), capture them one-by-one.
        float conf = latestSession.topConfidence;
        boolean hasConfidence = conf >= 0f;
        boolean isLowConfidence = hasConfidence && conf < WHATNEXT_LOW_CONF_THRESHOLD;

        if (isLowConfidence && whatNextClarifyIndex < WHATNEXT_MAX_CLARIFY) {
            whatNextClarifyAnswers.add(trimmed);
            whatNextClarifyIndex++;
            if (whatNextClarifyIndex < WHATNEXT_MAX_CLARIFY) {
                addBotMessage("Thanks. Quick follow-up:\n" + WHATNEXT_CLARIFY_QUESTIONS[whatNextClarifyIndex]);
                return;
            }
            // After last clarifying answer, ask Gemma to update the single most-likely condition, then show the menu.
            whatNextFinalizePending = true;
            lastWhatNextChoice = null;
            String prompt = buildWhatNextLowConfidenceFinalizePrompt(latestSession);
            activeReportQuestion = "Check Symptoms: What next? (refined condition)";
            activeReportAttachment = null;
            activeReportClassifier = latestSession != null ? latestSession.classifierSummary : "";
            startGemmaGeneration(prompt);
            return;
        }

        // Refine mode: treat any user reply as extra context (not a menu choice) and ask Gemma for an updated view.
        if (whatNextRefineMode) {
            String prompt = buildWhatNextRefinePrompt(latestSession, trimmed);
            activeReportQuestion = "Check Symptoms: What next? (refine)";
            activeReportAttachment = null;
            activeReportClassifier = latestSession != null ? latestSession.classifierSummary : "";
            startGemmaGeneration(prompt);
            return;
        }

        // If the user just chose option 5 (Gemma asked follow-up questions), treat their next reply as answers.
        if (awaitingChoice5Answers) {
            awaitingChoice5Answers = false;
            lastWhatNextChoice = null;
            whatNextRefineMode = true;
            String prompt = buildWhatNextChoice5AnswersPrompt(latestSession, trimmed);
            activeReportQuestion = "Check Symptoms: What next? (follow-up answers)";
            activeReportAttachment = null;
            activeReportClassifier = latestSession != null ? latestSession.classifierSummary : "";
            startGemmaGeneration(prompt);
            return;
        }

        // Menu selection handling: user replies "1".."5"
        int choice = parseMenuChoice(trimmed);
        if (choice < 1 || choice > 5) {
            // If menu wasn't shown yet, show it. Otherwise ask them to pick again.
            if (!whatNextMenuShown) {
                showWhatNextMenu();
            } else {
                addBotMessage("Please reply with a number 1–5 (or type 'exit' to stop guided mode).");
            }
            return;
        }

        lastWhatNextChoice = choice;
        awaitingChoice5Answers = (choice == 5);
        if (choice == 5) {
            // We'll ask Gemma for follow-up questions first, then switch to refine mode when user replies.
            whatNextRefineMode = false;
        }
        String prompt = buildWhatNextChoicePrompt(latestSession, choice);
        activeReportQuestion = "Check Symptoms: What next? (choice " + choice + ")";
        activeReportAttachment = null;
        activeReportClassifier = latestSession != null ? latestSession.classifierSummary : "";
        startGemmaGeneration(prompt);
    }

    private int parseMenuChoice(String text) {
        if (text == null) return -1;
        // Accept just the first digit so "1)" or "1." works too.
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                return (c - '0');
            }
        }
        return -1;
    }

    private String getWorkingCondition(SehatCareSessionStore.LatestSymptomSession session) {
        if (whatNextWorkingCondition != null && !whatNextWorkingCondition.trim().isEmpty()) {
            return whatNextWorkingCondition.trim();
        }
        return session != null ? session.topDisease : "";
    }

    private String extractWorkingConditionFromFinalize(String text) {
        if (text == null) return null;
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String lower = trimmed.toLowerCase(Locale.US);
            if (lower.startsWith("most likely condition now:")) {
                String value = trimmed.substring("Most likely condition now:".length()).trim();
                if (!value.isEmpty()) return value;
            }
        }
        return null;
    }

    private void showWhatNextMenu() {
        whatNextMenuShown = true;
        String working = (latestSession != null && latestSession.isValid()) ? getWorkingCondition(latestSession) : null;
        String header = (working != null && !working.trim().isEmpty())
                ? ("Current most likely condition: " + working.trim() + "\n\n")
                : "";
        addBotMessage(
                header +
                        "Choose what you want next (reply with 1–5):\n" +
                        "1) Home care steps now\n" +
                        "2) Warning signs for urgent/emergency care\n" +
                        "3) Ayurvedic supportive options (safe, non-prescription)\n" +
                        "4) Which doctor to see + what to say\n" +
                        "5) Ask more questions to refine the cause\n\n" +
                        "Tip: type 'exit' to stop guided mode."
        );
    }

    private String buildWhatNextExplainPrompt(SehatCareSessionStore.LatestSymptomSession session) {
        float confidence = session.topConfidence;
        boolean hasConfidence = confidence >= 0f;
        String confidenceText = hasConfidence
                ? String.format(Locale.US, "%.1f%%", confidence * 100f)
                : "N/A";

        StringBuilder prompt = new StringBuilder();
        prompt.append("You are SehatCare, a cautious medical assistant running offline on Android. ")
                .append("Do not confirm diagnoses. Do not prescribe medicines. Be brief and practical.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        prompt.append("Symptom-check result (context, not a confirmed diagnosis):\n")
                .append("Symptoms: ").append(session.symptomText).append("\n")
                .append("Leading predicted condition: ").append(session.topDisease)
                .append(" (confidence: ").append(confidenceText).append(")\n")
                .append("Severity: ").append(session.severity).append("\n")
                .append("Suggested specialist: ").append(session.doctor).append("\n\n");

        if (hasConfidence && confidence < WHATNEXT_LOW_CONF_THRESHOLD) {
            prompt.append("Confidence is below 60%, so this result is uncertain. ")
                    .append("Treat '").append(session.topDisease).append("' as the leading possibility, not a confirmed diagnosis. ")
                    .append("You may briefly mention 1-2 other common causes, but keep it short.\n\n");
        }

        prompt.append("Task:\n")
                .append("Briefly answer only this (2-5 short sentences):\n")
                .append("What is '").append(session.topDisease).append("' and why could it match these symptoms?\n")
                .append("Do not ask multiple questions. End your reply without a menu.\n");

        return prompt.toString();
    }

    private String buildWhatNextLowConfidenceFinalizePrompt(SehatCareSessionStore.LatestSymptomSession session) {
        float confidence = session.topConfidence;
        boolean hasConfidence = confidence >= 0f;
        String confidenceText = hasConfidence
                ? String.format(Locale.US, "%.1f%%", confidence * 100f)
                : "N/A";

        StringBuilder prompt = new StringBuilder();
        prompt.append("You are SehatCare, a cautious medical assistant running offline on Android. ")
                .append("Do not confirm diagnoses. Do not prescribe medicines. Be brief and practical.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        prompt.append("Symptom-check result (context, not a confirmed diagnosis):\n")
                .append("Symptoms: ").append(session.symptomText).append("\n")
                .append("Initial leading predicted condition: ").append(session.topDisease)
                .append(" (confidence: ").append(confidenceText).append(")\n")
                .append("Severity: ").append(session.severity).append("\n")
                .append("Suggested specialist: ").append(session.doctor).append("\n\n");

        prompt.append("Clarifying answers from the user:\n");
        for (int i = 0; i < whatNextClarifyAnswers.size() && i < WHATNEXT_CLARIFY_QUESTIONS.length; i++) {
            prompt.append("- Q: ").append(WHATNEXT_CLARIFY_QUESTIONS[i]).append("\n")
                    .append("  A: ").append(whatNextClarifyAnswers.get(i)).append("\n");
        }
        prompt.append("\n");

        prompt.append("Task:\n")
                .append("Based on the symptoms + patient details + clarifying answers, choose the single most likely condition right now. ")
                .append("It may be different from the classifier's initial suggestion. ")
                .append("Return exactly this format:\n")
                .append("Most likely condition now: <ONE condition name>\n")
                .append("Why (1-2 lines): <brief reason>\n")
                .append("Uncertainty note (1 line): <short safety disclaimer>\n")
                .append("Do NOT provide home care or warning signs yet.\n\n")
                .append("Return plain text only.");

        return prompt.toString();
    }

    private String buildWhatNextChoicePrompt(SehatCareSessionStore.LatestSymptomSession session, int choice) {
        float confidence = session.topConfidence;
        boolean hasConfidence = confidence >= 0f;
        String confidenceText = hasConfidence
                ? String.format(Locale.US, "%.1f%%", confidence * 100f)
                : "N/A";
        String workingCondition = getWorkingCondition(session);

        StringBuilder prompt = new StringBuilder();
        prompt.append("You are SehatCare, a cautious medical assistant running offline on Android. ")
                .append("Do not confirm diagnoses. Do not prescribe medicines. Be brief and practical.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        prompt.append("Symptom-check result (context, not a confirmed diagnosis):\n")
                .append("Symptoms: ").append(session.symptomText).append("\n")
                .append("Current most likely condition: ").append(workingCondition)
                .append(" (confidence: ").append(confidenceText).append(")\n")
                .append("Severity: ").append(session.severity).append("\n")
                .append("Suggested specialist: ").append(session.doctor).append("\n\n");

        if (!whatNextClarifyAnswers.isEmpty()) {
            prompt.append("Follow-up answers provided by the user:\n");
            for (int i = 0; i < whatNextClarifyAnswers.size() && i < WHATNEXT_CLARIFY_QUESTIONS.length; i++) {
                prompt.append("- Q: ").append(WHATNEXT_CLARIFY_QUESTIONS[i]).append("\n")
                        .append("  A: ").append(whatNextClarifyAnswers.get(i)).append("\n");
            }
            prompt.append("\n");
        }

        switch (choice) {
            case 1:
                prompt.append("Now answer: What should I do right now at home to feel better? ")
                        .append("Give 5-8 bullet points, include hydration/rest/diet and when to avoid self-care.\n");
                break;
            case 2:
                prompt.append("Now answer: What warning signs mean I should seek urgent or emergency care? ")
                        .append("Give a short list, prioritize safety, and include 'call emergency services' when appropriate.\n");
                break;
            case 3:
                prompt.append("Now answer: Any Ayurvedic supportive approach for these symptoms? ")
                        .append("Only suggest low-risk, non-prescription supportive steps; include safety cautions and interactions.\n");
                break;
            case 4:
                prompt.append("Now answer: What doctor/specialist should I see and what should I say during the visit? ")
                        .append("Give a short script + 5 questions to ask the doctor.\n");
                break;
            case 5:
            default:
                prompt.append("Now answer: Ask me up to 5 short follow-up questions (one per line) that would most improve accuracy. ")
                        .append("Do not answer anything else. End with: 'Reply with your answers in one message.'\n");
                break;
        }

        prompt.append("\nReturn plain text only.");
        return prompt.toString();
    }

    private String buildWhatNextChoice5AnswersPrompt(SehatCareSessionStore.LatestSymptomSession session, String combinedAnswers) {
        float confidence = session.topConfidence;
        boolean hasConfidence = confidence >= 0f;
        String confidenceText = hasConfidence
                ? String.format(Locale.US, "%.1f%%", confidence * 100f)
                : "N/A";
        String workingCondition = getWorkingCondition(session);

        StringBuilder prompt = new StringBuilder();
        prompt.append("You are SehatCare, a cautious medical assistant running offline on Android. ")
                .append("Do not confirm diagnoses. Do not prescribe medicines. Be brief and practical.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        prompt.append("Symptom-check result (context, not a confirmed diagnosis):\n")
                .append("Symptoms: ").append(session.symptomText).append("\n")
                .append("Current most likely condition: ").append(workingCondition)
                .append(" (confidence: ").append(confidenceText).append(")\n")
                .append("Severity: ").append(session.severity).append("\n")
                .append("Suggested specialist: ").append(session.doctor).append("\n\n");

        if (!whatNextClarifyAnswers.isEmpty()) {
            prompt.append("Earlier clarifying answers:\n");
            for (int i = 0; i < whatNextClarifyAnswers.size() && i < WHATNEXT_CLARIFY_QUESTIONS.length; i++) {
                prompt.append("- Q: ").append(WHATNEXT_CLARIFY_QUESTIONS[i]).append("\n")
                        .append("  A: ").append(whatNextClarifyAnswers.get(i)).append("\n");
            }
            prompt.append("\n");
        }

        prompt.append("User's answers to your follow-up questions:\n")
                .append(combinedAnswers == null ? "" : combinedAnswers.trim())
                .append("\n\n");

        prompt.append("Now do two things, briefly:\n")
                .append("1) Update your most likely explanations (2-4 items max) with one-line reasons.\n")
                .append("2) Ask ONE best next question (only one) that would improve accuracy further.\n")
                .append("Do not provide home-care or warning-sign lists yet.\n\n")
                .append("Return plain text only.");

        return prompt.toString();
    }

    private String buildWhatNextRefinePrompt(SehatCareSessionStore.LatestSymptomSession session, String extraUserInfo) {
        float confidence = session.topConfidence;
        boolean hasConfidence = confidence >= 0f;
        String confidenceText = hasConfidence
                ? String.format(Locale.US, "%.1f%%", confidence * 100f)
                : "N/A";
        String workingCondition = getWorkingCondition(session);

        StringBuilder prompt = new StringBuilder();
        prompt.append("You are SehatCare, a cautious medical assistant running offline on Android. ")
                .append("Do not confirm diagnoses. Do not prescribe medicines. Be brief and practical.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        prompt.append("Symptom-check result (context, not a confirmed diagnosis):\n")
                .append("Symptoms: ").append(session.symptomText).append("\n")
                .append("Current most likely condition: ").append(workingCondition)
                .append(" (confidence: ").append(confidenceText).append(")\n")
                .append("Severity: ").append(session.severity).append("\n")
                .append("Suggested specialist: ").append(session.doctor).append("\n\n");

        if (!whatNextClarifyAnswers.isEmpty()) {
            prompt.append("Earlier clarifying answers:\n");
            for (int i = 0; i < whatNextClarifyAnswers.size() && i < WHATNEXT_CLARIFY_QUESTIONS.length; i++) {
                prompt.append("- Q: ").append(WHATNEXT_CLARIFY_QUESTIONS[i]).append("\n")
                        .append("  A: ").append(whatNextClarifyAnswers.get(i)).append("\n");
            }
            prompt.append("\n");
        }

        prompt.append("New info from user:\n")
                .append(extraUserInfo == null ? "" : extraUserInfo.trim())
                .append("\n\n");

        prompt.append("Now do two things, briefly:\n")
                .append("1) Update your most likely explanations (2-4 items max) with one-line reasons.\n")
                .append("2) Ask ONE best next question (only one) OR say 'Type menu to choose next steps' if no more questions are needed.\n\n")
                .append("Return plain text only.");

        return prompt.toString();
    }

    private void startGemmaGeneration(String prompt) {
        startGemmaGeneration(Collections.singletonList(new Content.Text(prompt)));
    }

    private void startGemmaGeneration(List<Content> userContents) {
        generationSeq += 1;
        final int generationId = generationSeq;
        isGenerating = true;
        if (sendButton != null) {
            sendButton.setEnabled(false);
        }
        if (stopButton != null) {
            stopButton.setVisibility(View.VISIBLE);
            stopButton.setEnabled(true);
        }

        showLoadingMessage();
        streamingUiBuffer.setLength(0);
        stickToBottomDuringStream = isAtBottom();
        gemmaLocalManager.generateReplyStreaming(userContents, new GemmaLocalManager.StreamingCallback() {
            @Override
            public void onUpdate(String partialText) {
                runOnUiThread(() -> {
                    if (generationId != generationSeq) {
                        return;
                    }
                    appendStreamingText(partialText);
                });
            }

            @Override
            public void onDone(String finalText) {
                runOnUiThread(() -> {
                    if (generationId != generationSeq) {
                        return;
                    }
                    appendStreamingText(finalText);
                    persistReport(streamingUiBuffer.toString());
                    finishGenerationUi();

                    // Guided "What Next" flow:
                    // After the initial explanation, either ask the first clarifying question (if confidence <60%)
                    // or show the menu. After choices 1-4, re-show the menu.
                    if (whatNextFlowActive && latestSession != null && latestSession.isValid()) {
                        float conf = latestSession.topConfidence;
                        boolean hasConf = conf >= 0f;
                        boolean lowConf = hasConf && conf < WHATNEXT_LOW_CONF_THRESHOLD;

                        // If we just ran the low-confidence "refined condition" step, show the menu now.
                        if (whatNextFinalizePending) {
                            // Capture the refined working condition from Gemma's finalize output.
                            String refined = extractWorkingConditionFromFinalize(streamingUiBuffer.toString());
                            if (refined != null && !refined.trim().isEmpty()) {
                                whatNextWorkingCondition = refined.trim();
                            }
                            whatNextFinalizePending = false;
                            showWhatNextMenu();
                            return;
                        }

                        // After the initial explanation, either start clarifying (low confidence) or show menu.
                        // Only do this once, before any clarifying answers have been collected.
                        if (lastWhatNextChoice == null
                                && !whatNextMenuShown
                                && whatNextClarifyIndex == 0
                                && whatNextClarifyAnswers.isEmpty()) {
                            if (lowConf) {
                                String confText = hasConf
                                        ? String.format(Locale.US, "%.1f%%", conf * 100f)
                                        : "N/A";
                                addBotMessage(
                                        "Leading predicted condition so far: " + latestSession.topDisease + " (confidence: " + confText + ").\n\n" +
                                                "Confidence is below 60%, so this result is uncertain. " +
                                                "I’ll treat '" + latestSession.topDisease + "' as the leading possibility, not a confirmed diagnosis. " +
                                                "To improve accuracy before giving next-step advice, please answer a quick question:\n" +
                                                WHATNEXT_CLARIFY_QUESTIONS[0]
                                );
                            } else {
                                showWhatNextMenu();
                            }
                            return;
                        }

                        // After answering a selected menu choice (1-4), show the menu again.
                        if (lastWhatNextChoice != null) {
                            int choice = lastWhatNextChoice;
                            if (choice >= 1 && choice <= 4) {
                                showWhatNextMenu();
                            }
                        }
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (generationId != generationSeq) {
                        return;
                    }
                    removeLoadingMessage();
                    addBotMessage("Gemma could not answer.\n\nDetails:\n" + message);
                    finishGenerationUi();
                });
            }
        });
    }

    private void stopGeneration() {
        if (!isGenerating) {
            return;
        }

        // Invalidate callbacks for the active generation and stop future UI flushes.
        generationSeq += 1;
        isGenerating = false;
        uiHandler.removeCallbacks(streamUiFlush);
        pendingStreamText = null;

        if (stopButton != null) {
            stopButton.setEnabled(false);
            stopButton.setVisibility(View.GONE);
        }
        if (sendButton != null) {
            sendButton.setEnabled(true);
        }

        gemmaLocalManager.cancelGeneration();

        // Flush any buffered text that hasn't been rendered yet
        if (pendingStreamText != null) {
            updateLoadingMessage(pendingStreamText);
            pendingStreamText = null;
        }

        // Freeze the streaming bubble exactly as-is — no extra text, no removal
        if (loadingMessageIndex >= 0 && loadingMessageIndex < messages.size()) {
            if (streamingUiBuffer.length() > 0) {
                updateLoadingMessage(streamingUiBuffer.toString());
                persistReport(streamingUiBuffer.toString());
            }
            // Mark the bubble as a normal bot message by leaving it in place
            // loadingMessageIndex = -1 prevents further updates without removing it
        }
        loadingMessageIndex = -1;
        streamingUiBuffer.setLength(0);
    }

    private void persistReport(String gemmaReply) {
        if (gemmaReply == null || gemmaReply.trim().isEmpty()) {
            return;
        }
        SehatCareReportStore.add(
                this,
                new SehatCareReportStore.ReportItem(
                        System.currentTimeMillis(),
                        activeReportQuestion,
                        activeReportAttachment,
                        activeReportClassifier,
                        gemmaReply
                )
        );
    }

    private void finishGenerationUi() {
        isGenerating = false;
        loadingMessageIndex = -1;
        refreshGemmaStatus();
        if (stopButton != null) {
            stopButton.setEnabled(false);
            stopButton.setVisibility(View.GONE);
        }
        if (sendButton != null) {
            sendButton.setEnabled(true);
        }
    }

    private void showLoadingMessage() {
        loadingMessageIndex = messages.size();
        messages.add(new ChatMessage("Sehat is responding...", false));
        adapter.notifyItemInserted(loadingMessageIndex);
        scrollToBottom(true);
    }

    private void updateLoadingMessage(String text) {
        if (loadingMessageIndex < 0 || loadingMessageIndex >= messages.size()) {
            return;
        }
        String value = (text == null || text.trim().isEmpty()) ? "..." : text;
        messages.set(loadingMessageIndex, new ChatMessage(value, false));
        adapter.notifyItemChanged(loadingMessageIndex);
    }

    private void appendStreamingText(String incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }

        // If the callback provides a full transcript, use it as-is.
        // Otherwise, treat it as a delta and append it.
        String current = streamingUiBuffer.toString();
        if (!current.isEmpty() && incoming.startsWith(current)) {
            streamingUiBuffer.setLength(0);
            streamingUiBuffer.append(incoming);
        } else if (current.isEmpty()) {
            streamingUiBuffer.append(incoming);
        } else if (current.endsWith(incoming)) {
            // Duplicate delta, ignore.
        } else {
            streamingUiBuffer.append(incoming);
        }

        scheduleStreamUiUpdate(streamingUiBuffer.toString());
    }

    private void scheduleStreamUiUpdate(String text) {
        pendingStreamText = text;
        long now = SystemClock.uptimeMillis();
        long minIntervalMs = 90L; // reduces shaking significantly while still feeling live
        long elapsed = now - lastUiUpdateMs;
        uiHandler.removeCallbacks(streamUiFlush);
        if (elapsed >= minIntervalMs) {
            lastUiUpdateMs = now;
            uiHandler.post(streamUiFlush);
        } else {
            uiHandler.postDelayed(streamUiFlush, minIntervalMs - elapsed);
        }
    }

    private void removeLoadingMessage() {
        if (loadingMessageIndex >= 0 && loadingMessageIndex < messages.size()) {
            messages.remove(loadingMessageIndex);
            adapter.notifyItemRemoved(loadingMessageIndex);
        }
        loadingMessageIndex = -1;
    }

    private void addUserMessage(String text) {
        messages.add(new ChatMessage(text, true));
        adapter.notifyItemInserted(messages.size() - 1);
        scrollToBottom(true);
    }

    private void addBotMessage(String text) {
        messages.add(new ChatMessage(text, false));
        adapter.notifyItemInserted(messages.size() - 1);
        scrollToBottom(true);
    }

    private boolean isAtBottom() {
        return recyclerView == null || !recyclerView.canScrollVertically(1);
    }

    private void scrollToBottom(boolean force) {
        if (recyclerView == null || adapter == null) {
            return;
        }
        if (!force && !isAtBottom()) {
            return;
        }
        int last = Math.max(0, adapter.getItemCount() - 1);
        recyclerView.scrollToPosition(last);
    }

    private void openNearbyDoctorSearch() {
        if (TextUtils.isEmpty(lastDoctorSearchQuery)) {
            return;
        }

        Uri mapsUri = Uri.parse("geo:0,0?q=" + Uri.encode(lastDoctorSearchQuery));
        Intent intent = new Intent(Intent.ACTION_VIEW, mapsUri);
        intent.setPackage("com.google.android.apps.maps");

        if (intent.resolveActivity(getPackageManager()) != null) {
            startActivity(intent);
            return;
        }

        startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/search/?api=1&query="
                        + Uri.encode(lastDoctorSearchQuery))));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executorService.shutdownNow();
        if (gemmaLocalManager != null) {
            gemmaLocalManager.close();
        }

    }

    private void refreshGemmaStatus() {
        if (gemmaStatus != null) {
            gemmaStatus.setText(gemmaLocalManager.getStartupStatus());
        }
    }

    private void setGemmaPanelCollapsed(boolean collapsed) {
        gemmaPanelCollapsed = collapsed;
        if (gemmaConfigPanel != null) {
            gemmaConfigPanel.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        }
        if (toggleGemmaButton != null) {
            toggleGemmaButton.setText(collapsed ? "Change" : "Hide");
        }
    }

    private void saveGemmaReferenceFromText() {
        String ref = gemmaModelRefInput.getText().toString().trim();
        if (ref.isEmpty()) {
            addBotMessage("Please paste the model path or choose the file first.");
            return;
        }
        SehatCareSessionStore.setGemmaModelReference(this, ref);
        setGemmaPanelCollapsed(true);
        if (ref.startsWith("content://")) {
            startPreparingGemmaModel(ref);
            return;
        }

        // For filesystem paths, we don't need to copy anything.
        gemmaLocalManager.reset();
        refreshGemmaStatus();
        addBotMessage("Gemma model location saved. " + gemmaLocalManager.getStartupStatus());
    }

    private void startPreparingGemmaModel(String modelRef) {
        addBotMessage("Copying Gemma model into app storage. This can take several minutes for a 2.5GB file.");
        refreshGemmaStatus();

        gemmaLocalManager.prepareModelAsync(modelRef, new GemmaLocalManager.PrepareCallback() {
            @Override
            public void onSuccess(String resolvedPath) {
                runOnUiThread(() -> {
                    gemmaLocalManager.reset();
                    refreshGemmaStatus();
                    addBotMessage("Gemma model is ready at:\n" + resolvedPath);
                    setGemmaPanelCollapsed(true);
                    maybeAutoExplain();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    refreshGemmaStatus();
                    addBotMessage("Could not prepare Gemma model.\n\nDetails:\n" + message);
                });
            }
        });
    }

    private String buildWelcomeMessage() {
        StringBuilder builder = new StringBuilder();
        builder.append("SehatCare Chatbot (Gemma)\n\n");
        if (latestSession != null) {
            builder.append("Latest symptom check loaded:\n")
                    .append("Symptoms: ").append(latestSession.symptomText).append("\n")
                    .append("Top prediction: ").append(latestSession.topDisease).append("\n")
                    .append("Severity: ").append(latestSession.severity).append("\n")
                    .append("Suggested doctor: ").append(latestSession.doctor).append("\n\n");
        } else {
            builder.append("No symptom check result found yet. Run Check Symptoms first for the best advice.\n\n");
        }
        builder.append(gemmaLocalManager.getStartupStatus());
        return builder.toString();
    }

    private String buildWhatNextPrompt(SehatCareSessionStore.LatestSymptomSession session) {
        float confidence = session.topConfidence;
        boolean hasConfidence = confidence >= 0f;
        String confidenceText = hasConfidence
                ? String.format(Locale.US, "%.1f%%", confidence * 100f)
                : "N/A";
        boolean isLowConfidence = hasConfidence && confidence < 0.40f;
        boolean isMediumConfidence = hasConfidence && confidence >= 0.40f && confidence < 0.70f;
        boolean isHighConfidence = hasConfidence && confidence >= 0.70f;

        StringBuilder prompt = new StringBuilder();

        // ── System role: keep it short so it doesn't bloat context ──
        prompt.append("You are SehatCare, a cautious medical assistant. ")
                .append("Do not confirm diagnoses. Do not prescribe. Be brief and practical.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        // ── Classifier output only — no large context blocks ──
        prompt.append("Symptom-check result:\n")
                .append("Symptoms: ").append(session.symptomText).append("\n")
                .append("Predicted condition: ").append(session.topDisease)
                .append(" (confidence: ").append(confidenceText).append(")\n")
                .append("Severity: ").append(session.severity).append("\n")
                .append("Suggested specialist: ").append(session.doctor).append("\n\n");

        // ── Confidence-aware framing so the model responds appropriately ──
        if (isHighConfidence) {
            prompt.append("The classifier is fairly confident about '").append(session.topDisease)
                    .append("'. Focus your answers on this condition.\n\n");
        } else if (isMediumConfidence) {
            prompt.append("The classifier has moderate confidence in '").append(session.topDisease)
                    .append("'. Treat it as the most likely possibility but acknowledge uncertainty.\n\n");
        } else if (isLowConfidence) {
            prompt.append("Confidence is low (").append(confidenceText).append("). ")
                    .append("'").append(session.topDisease).append("' may not be the correct condition. ")
                    .append("Keep answers open to other possibilities.\n\n");
        }

        // ── Core questions — always asked, focused on classifier prediction ──
        prompt.append("Answer each point briefly:\n")
                .append("1) What is '").append(session.topDisease)
                .append("' and why might these symptoms indicate it?\n")
                .append("2) What can I do at home right now to feel better?\n")
                .append("3) What warning signs mean I need urgent or emergency care?\n")
                .append("4) Any Ayurvedic approach for these symptoms?\n")
                .append("5) Which doctor should I see and what should I tell them?\n");

        // ── Low confidence extras — appended at end to avoid inflating main context ──
        if (isLowConfidence) {
            prompt.append("\nSince confidence is below 40%, also answer:\n")
                    .append("6) List 3-5 other conditions that commonly cause: ")
                    .append(session.symptomText)
                    .append(". For each: name and one-line reason it fits.\n")
                    .append("7) What additional symptoms or a simple test would help confirm the actual condition?\n");
        }

        return prompt.toString();
    }

    // Keywords that signal the user wants their symptom-check session data included
    private static final String[] SESSION_TRIGGER_KEYWORDS = {
            "analyse my", "analyze my", "check my", "review my", "look at my",
            "based on my", "my medical", "my report", "my result", "my record",
            "my symptoms", "my condition", "my diagnosis", "my health",
            "predicted disease", "predicted condition", "what i have",
            "am i sick", "what disease", "what illness", "is it serious",
            "should i worry", "my check", "symptom check", "my scan",
            "tell me about my", "explain my", "interpret my"
    };

    private boolean isSessionRequest(String message) {
        if (message == null) return false;
        String lower = message.toLowerCase(Locale.US);
        for (String kw : SESSION_TRIGGER_KEYWORDS) {
            if (lower.contains(kw)) return true;
        }
        return false;
    }

    private String buildChatPrompt(SehatCareSessionStore.LatestSymptomSession session, String userMessage, String attachmentSummary) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("You are SehatCare, a cautious medical assistant running offline on Android. ")
                .append("Do not claim certainty. Do not prescribe medicines. Give practical advice and safety guidance. ")
                .append("Return plain text only.\n\n");

        String profileSentence = SehatCareUserProfileStore.toPromptSentence(SehatCareUserProfileStore.load(this));
        if (!profileSentence.isEmpty()) {
            prompt.append(profileSentence).append("\n\n");
        }

        // Include session data only when user explicitly asks about their results
        // or when an attachment is also present (for cross-referencing)
        boolean hasAttachment = attachmentSummary != null && !attachmentSummary.trim().isEmpty();
        boolean userWantsSession = isSessionRequest(userMessage);

        if (session != null && session.isValid() && (userWantsSession || hasAttachment)) {
            prompt.append("Patient symptom-check record:\n")
                    .append("Symptoms reported: ").append(session.symptomText).append("\n")
                    .append("Predicted condition: ").append(session.topDisease).append("\n")
                    .append("Confidence: ").append(session.topConfidence >= 0f
                            ? String.format(Locale.US, "%.1f%%", session.topConfidence * 100f) : "N/A").append("\n")
                    .append("Severity: ").append(session.severity).append("\n")
                    .append("Suggested specialist: ").append(session.doctor).append("\n\n");
        }

        if (hasAttachment) {
            prompt.append("Attachment content:\n")
                    .append(attachmentSummary.trim())
                    .append("\n\n");
        }

        prompt.append("User: ").append(userMessage);
        return prompt.toString();
    }

    // Pending attachment — stored until user sends a query
    private Uri pendingAttachmentUri = null;
    private String pendingAttachmentName = null;
    private String pendingAttachmentMime = null;

    private void handleAttachment(Uri uri) {
        String mime = getContentResolver().getType(uri);
        String name = getDisplayName(uri);

        // ── Validate: only accept types we can actually process ──
        if (!isSupportedAttachment(mime)) {
            String ext = name != null && name.contains(".") ? name.substring(name.lastIndexOf('.')) : "unknown";
            addBotMessage("⚠️ Cannot read this file type (" + ext + ").\n\nSupported types:\n• Images: JPG, PNG, WEBP, BMP\n• Audio: MP3, WAV, M4A, AAC, OGG\n• Documents: PDF, TXT");
            return;
        }

        // Store — do NOT extract yet, wait for user query
        pendingAttachmentUri = uri;
        pendingAttachmentName = name;
        pendingAttachmentMime = mime;
        lastAttachmentSummary = null;

        String label = name != null ? name : "file";
        String typeHint;
        if (isMultimodalGemmaAttachment(mime)) {
            typeHint = (mime != null && mime.startsWith("audio/"))
                    ? "Gemma will listen to it directly."
                    : "Gemma will inspect it directly.";
        } else {
            typeHint = "I will extract the content.";
        }
        addBotMessage("📎 Attached: " + label + "\n" + typeHint + "\nType your question and tap Send.");
    }

    /**
     * Returns true only for file types we can extract text or detect objects from.
     * Images: extractable via OCR + ML Kit labeling.
     * PDF: extractable via PDFBox or PdfRenderer OCR fallback.
     * Text: directly readable.
     */
    private boolean isSupportedAttachment(String mime) {
        if (mime == null) return false;
        if (mime.startsWith("image/jpeg")) return true;
        if (mime.startsWith("image/png"))  return true;
        if (mime.startsWith("image/webp")) return true;
        if (mime.startsWith("image/bmp"))  return true;
        if (mime.startsWith("image/gif"))  return true;
        if (mime.startsWith("audio/"))     return true;
        if (mime.equals("application/pdf")) return true;
        if (mime.startsWith("text/"))       return true;
        return false;
    }

    /**
     * Called from sendUserMessage when a pending attachment exists.
     * Extracts the file content in background, then combines with user query and sends to Gemma.
     */
    private void extractAndSend(String userQuery) {
        final Uri uri = pendingAttachmentUri;
        final String mime = pendingAttachmentMime;
        final String name = pendingAttachmentName;

        // Clear pending immediately so a second tap doesn't re-trigger
        pendingAttachmentUri = null;
        pendingAttachmentMime = null;
        pendingAttachmentName = null;

        if (isMultimodalGemmaAttachment(mime)) {
            sendMultimodalAttachment(userQuery, uri, mime, name);
            return;
        }

        if (mime != null && mime.startsWith("image/")) {
            // Image: run OCR + object detection, combine results, then send to Gemma
            addBotMessage("Reading image...");
            try {
                InputImage image = InputImage.fromFilePath(this, uri);
                final String[] ocrText = {""};
                final StringBuilder detectedLabels = new StringBuilder();

                // Step 1 — OCR: extract any printed text from the image
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        .process(image)
                        .addOnCompleteListener(ocrTask -> {
                            if (ocrTask.isSuccessful() && ocrTask.getResult() != null) {
                                ocrText[0] = ocrTask.getResult().getText().trim();
                            }

                            // Step 2 — Object/scene detection: runs after OCR completes
                            ImageLabelerOptions labelerOptions = new ImageLabelerOptions.Builder()
                                    .setConfidenceThreshold(0.60f)
                                    .build();
                            ImageLabeling.getClient(labelerOptions)
                                    .process(image)
                                    .addOnCompleteListener(labelTask -> {
                                        if (labelTask.isSuccessful() && labelTask.getResult() != null) {
                                            for (ImageLabel label : labelTask.getResult()) {
                                                detectedLabels.append("- ")
                                                        .append(label.getText())
                                                        .append(" (")
                                                        .append(Math.round(label.getConfidence() * 100))
                                                        .append("%)\n");
                                            }
                                        }

                                        // Step 3 — Build combined summary for Gemma
                                        StringBuilder summary = new StringBuilder();
                                        summary.append("Image: ")
                                                .append(name == null ? "uploaded image" : name)
                                                .append("\n");

                                        if (!ocrText[0].isEmpty()) {
                                            summary.append("\nText found in image:\n")
                                                    .append(truncate(ocrText[0], 5000))
                                                    .append("\n");
                                        }

                                        if (detectedLabels.length() > 0) {
                                            summary.append("\nDetected objects / scene:\n")
                                                    .append(detectedLabels);
                                        }

                                        if (ocrText[0].isEmpty() && detectedLabels.length() == 0) {
                                            summary.append("\n[No text or recognizable objects detected in image]");
                                        }

                                        lastAttachmentSummary = summary.toString().trim();
                                        String prompt = buildChatPrompt(latestSession, userQuery, lastAttachmentSummary);
                                        startGemmaGeneration(prompt);
                                    });
                        });
            } catch (Exception e) {
                lastAttachmentSummary = "Could not open image: "
                        + (e.getMessage() == null ? e.toString() : e.getMessage());
                String prompt = buildChatPrompt(latestSession, userQuery, lastAttachmentSummary);
                startGemmaGeneration(prompt);
            }
            return;
        }

        // PDF or text: extract in background then send
        addBotMessage("Reading file...");
        executorService.execute(() -> {
            String summary;
            try {
                if (mime != null && mime.startsWith("text/")) {
                    summary = readTextAttachment(uri, name);
                } else if ("application/pdf".equals(mime)) {
                    summary = readPdfAttachment(uri, name);
                } else {
                    summary = "Attachment: " + (name == null ? uri.toString() : name)
                            + "\n[Unsupported file type]";
                }
            } catch (Exception e) {
                summary = "Could not read file: " + (e.getMessage() == null ? e.toString() : e.getMessage());
            }
            lastAttachmentSummary = summary;
            String prompt = buildChatPrompt(latestSession, userQuery, lastAttachmentSummary);
            runOnUiThread(() -> startGemmaGeneration(prompt));
        });
    }

    private void restorePendingAttachmentFromIntent() {
        Intent intent = getIntent();
        if (intent == null) {
            return;
        }

        String uriText = intent.getStringExtra(SymptomCheckerActivity.EXTRA_GEMMA_ATTACHMENT_URI);
        String mime = intent.getStringExtra(SymptomCheckerActivity.EXTRA_GEMMA_ATTACHMENT_MIME);
        if (TextUtils.isEmpty(uriText) || !isMultimodalGemmaAttachment(mime)) {
            return;
        }

        Uri uri = Uri.parse(uriText);
        pendingAttachmentUri = uri;
        pendingAttachmentMime = mime;
        pendingAttachmentName = intent.getStringExtra(SymptomCheckerActivity.EXTRA_GEMMA_ATTACHMENT_NAME);
        lastAttachmentSummary = null;

        String kind = mime.startsWith("audio/") ? "audio" : "image";
        String label = pendingAttachmentName == null ? "attachment" : pendingAttachmentName;
        addBotMessage("📎 Attached from symptom check: " + label + "\nGemma will "
                + (kind.equals("audio") ? "listen to it" : "inspect it") + " directly.");
    }

    private boolean isMultimodalGemmaAttachment(String mime) {
        return mime != null && (mime.startsWith("image/") || mime.startsWith("audio/"));
    }

    private void sendMultimodalAttachment(String userQuery, Uri uri, String mime, String name) {
        String kind = mime != null && mime.startsWith("audio/") ? "audio" : "image";
        String note = "Multimodal " + kind + " attachment sent directly to Gemma: "
                + (name == null ? uri.toString() : name);
        lastAttachmentSummary = note;
        activeReportAttachment = note;

        String prompt = buildChatPrompt(latestSession, userQuery,
                note + "\nPlease inspect/listen to the attached " + kind + " directly. Do not rely on OCR or extracted text only.");
        sendPromptWithMultimodalAttachment(
                prompt,
                uri,
                mime,
                name,
                "Sending " + kind + " to Gemma for direct understanding..."
        );
    }

    private void sendPromptWithMultimodalAttachment(String prompt, Uri uri, String mime, String name, String loadingText) {
        addBotMessage(loadingText);
        executorService.execute(() -> {
            try {
                File mediaFile = copyAttachmentToGemmaCache(uri, mime, name);
                List<Content> contents = new ArrayList<>();
                contents.add(new Content.Text(prompt));
                if (mime != null && mime.startsWith("audio/")) {
                    contents.add(new Content.AudioFile(mediaFile.getAbsolutePath()));
                } else {
                    contents.add(new Content.ImageFile(mediaFile.getAbsolutePath()));
                }
                runOnUiThread(() -> startGemmaGeneration(contents));
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                String fallbackPrompt = prompt + "\n\nAttachment note: the app could not attach the media directly. Details: " + message;
                runOnUiThread(() -> startGemmaGeneration(fallbackPrompt));
            }
        });
    }

    private File copyAttachmentToGemmaCache(Uri uri, String mime, String name) throws Exception {
        File target = File.createTempFile("gemma_multimodal_", extensionForAttachment(mime, name), getCacheDir());
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("Could not open the selected attachment.");
            }
            try (FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            }
        }
        return target;
    }

    private String extensionForAttachment(String mime, String name) {
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot >= 0 && dot < name.length() - 1) {
                String ext = name.substring(dot).toLowerCase(Locale.US);
                if (ext.length() <= 8) {
                    return ext;
                }
            }
        }
        if (mime == null) {
            return ".bin";
        }
        if (mime.contains("png")) return ".png";
        if (mime.contains("webp")) return ".webp";
        if (mime.contains("bmp")) return ".bmp";
        if (mime.contains("gif")) return ".gif";
        if (mime.contains("wav")) return ".wav";
        if (mime.contains("mpeg") || mime.contains("mp3")) return ".mp3";
        if (mime.contains("mp4") || mime.contains("m4a")) return ".m4a";
        if (mime.contains("aac")) return ".aac";
        if (mime.contains("ogg")) return ".ogg";
        if (mime.startsWith("image/")) return ".jpg";
        return ".bin";
    }



    private String getDisplayName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    return cursor.getString(idx);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String readTextAttachment(Uri uri, String name) throws Exception {
        StringBuilder builder = new StringBuilder();
        builder.append("Text attachment: ").append(name == null ? "document" : name).append("\n");
        builder.append("Extracted content (truncated):\n");

        int maxChars = 6000;
        int current = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("Could not open the selected text file.");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (current + line.length() + 1 > maxChars) {
                        builder.append("\n...[truncated]");
                        break;
                    }
                    builder.append(line).append("\n");
                    current += line.length() + 1;
                }
            }
        }
        return builder.toString().trim();
    }

    private String readPdfAttachment(Uri uri, String name) throws Exception {
        StringBuilder builder = new StringBuilder();
        builder.append("PDF attachment: ").append(name == null ? "document" : name).append("\n");
        builder.append("Extracted text (truncated):\n");

        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("Could not open the selected PDF.");
            }
            try (PDDocument document = PDDocument.load(in)) {
                PDFTextStripper stripper = new PDFTextStripper();
                String text = stripper.getText(document);
                if (text == null || text.trim().isEmpty()) {
                    builder.append("[No extractable text found. If this is a scanned PDF, upload an image/photo and I will OCR it.]");
                } else {
                    builder.append(truncate(text.trim(), 8000));
                }
            }
        }

        return builder.toString().trim();
    }

    private String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars) + "\n...[truncated]";
    }
    // ─────────────────────────────────────────
    //  UPLOAD OPTIONS (Camera or Phone)
    // ─────────────────────────────────────────

    private void showUploadOptionsDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Upload File")
                .setItems(new CharSequence[]{"📷 Take a Photo", "📁 Choose from Phone"}, (dialog, which) -> {
                    if (which == 0) {
                        launchCamera();
                    } else {
                        attachmentPicker.launch(new String[]{
                                "image/*",
                                "audio/*",
                                "application/pdf",
                                "text/plain"
                        });
                    }
                })
                .show();
    }

    private void launchCamera() {
        try {
            java.io.File photoFile = java.io.File.createTempFile(
                    "camera_capture_", ".jpg", getCacheDir());
            cameraImageUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".provider",
                    photoFile);
            cameraLauncher.launch(cameraImageUri);
        } catch (Exception e) {
            addBotMessage("Could not open camera: " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────
    //  VOICE INPUT
    // ─────────────────────────────────────────

    private void startVoiceInput() {
        // Use Android's built-in voice input dialog — most reliable across all devices
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your health question...");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

        try {
            voiceLauncher.launch(intent);
        } catch (android.content.ActivityNotFoundException e) {
            addBotMessage("Voice input is not available on this device.\nPlease type your question instead.");
        }
    }

}
