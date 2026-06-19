package com.example.sehatapp;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SymptomCheckerActivity extends AppCompatActivity {
    public static final String EXTRA_AUTO_EXPLAIN = "com.example.sehatapp.extra.AUTO_EXPLAIN";
    public static final String EXTRA_GEMMA_ATTACHMENT_URI = "com.example.sehatapp.extra.GEMMA_ATTACHMENT_URI";
    public static final String EXTRA_GEMMA_ATTACHMENT_MIME = "com.example.sehatapp.extra.GEMMA_ATTACHMENT_MIME";
    public static final String EXTRA_GEMMA_ATTACHMENT_NAME = "com.example.sehatapp.extra.GEMMA_ATTACHMENT_NAME";

    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private TFLiteDiseaseClassifier diseaseClassifier;
    private String classifierLoadError = "Unknown error";
    private TextView resultText;
    private EditText symptomInput;
    private Button findDoctorButton;
    private Button discussBotButton;
    private String lastDoctorSearchQuery;

    // Basic details
    private EditText etAge;
    private EditText etGender;
    private EditText etWeight;
    private EditText etHeight;
    private EditText etLocation;

    private ImageButton voiceButton;
    private ActivityResultLauncher<Intent> voiceLauncher;

    // ── Upload / attachment fields ──
    private ActivityResultLauncher<String[]> attachmentPicker;
    private ActivityResultLauncher<Uri> cameraLauncher;
    private Uri cameraImageUri;
    private Uri pendingAttachmentUri = null;
    private String pendingAttachmentName = null;
    private String pendingAttachmentMime = null;
    private Uri latestGemmaAttachmentUri = null;
    private String latestGemmaAttachmentName = null;
    private String latestGemmaAttachmentMime = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_symptom_checker);

        PDFBoxResourceLoader.init(getApplicationContext());

        resultText = findViewById(R.id.tvSymptomResult);
        symptomInput = findViewById(R.id.etSymptomInput);
        findDoctorButton = findViewById(R.id.btnFindDoctor);
        discussBotButton = findViewById(R.id.btnDiscussBot);
        Button checkButton = findViewById(R.id.btnCheckSymptoms);
        ImageButton uploadButton = findViewById(R.id.btnUploadSymptom);

        etAge = findViewById(R.id.etAge);
        etGender = findViewById(R.id.etGender);
        etWeight = findViewById(R.id.etWeight);
        etHeight = findViewById(R.id.etHeight);
        etLocation = findViewById(R.id.etLocation);
        Button btnSaveProfile = findViewById(R.id.btnSaveProfile);

        diseaseClassifier = createClassifier();
        checkButton.setOnClickListener(view -> predictSelectedSymptoms());
        findDoctorButton.setOnClickListener(view -> openNearbyDoctorSearch());
        discussBotButton.setOnClickListener(view -> openChatWithLatestResult());

        // Load saved details
        loadProfileIntoUi();
        if (btnSaveProfile != null) {
            btnSaveProfile.setOnClickListener(v -> {
                saveProfileFromUi();
                Toast.makeText(this, "Saved basic details.", Toast.LENGTH_SHORT).show();
            });
        }

        // ── Camera launcher ──
        cameraLauncher = registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
            if (success && cameraImageUri != null) {
                handleAttachment(cameraImageUri);
            }
        });

        // ── File picker launcher ──
        attachmentPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            handleAttachment(uri);
        });

        // ── Upload button ──
        if (uploadButton != null) {
            uploadButton.setOnClickListener(v -> showUploadOptionsDialog());
        }

        // Voice input
        voiceLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        List<String> matches = result.getData()
                                .getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        if (matches != null && !matches.isEmpty()) {
                            String recognized = matches.get(0).trim();
                            if (!recognized.isEmpty()) {
                                symptomInput.setText(recognized);
                                symptomInput.setSelection(recognized.length());
                            }
                        }
                    }
                });

        voiceButton = findViewById(R.id.btnVoiceSymptom);
        if (voiceButton != null) {
            voiceButton.setOnClickListener(v -> startVoiceInput());
        }
    }

    private void predictSelectedSymptoms() {
        String symptomText = symptomInput.getText().toString().trim();
        if (symptomText.isEmpty() && pendingAttachmentUri == null) {
            resultText.setText("Please describe at least one symptom or attach a file.");
            return;
        }

        if (diseaseClassifier == null) {
            resultText.setText("The offline symptom model could not load.\n\n" + classifierLoadError);
            return;
        }

        // Persist latest profile edits automatically before analysis
        saveProfileFromUi();

        // If a file is attached, extract its content first then classify
        if (pendingAttachmentUri != null) {
            extractAndAnalyze(symptomText);
            return;
        }

        runClassifierOnText(symptomText);
    }

    private void openChatWithLatestResult() {
        Intent intent = new Intent(this, ChatbotActivity.class);
        intent.putExtra(EXTRA_AUTO_EXPLAIN, true);
        if (latestGemmaAttachmentUri != null && isMultimodalGemmaAttachment(latestGemmaAttachmentMime)) {
            intent.putExtra(EXTRA_GEMMA_ATTACHMENT_URI, latestGemmaAttachmentUri.toString());
            intent.putExtra(EXTRA_GEMMA_ATTACHMENT_MIME, latestGemmaAttachmentMime);
            intent.putExtra(EXTRA_GEMMA_ATTACHMENT_NAME, latestGemmaAttachmentName);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        startActivity(intent);
    }

    private void openNearbyDoctorSearch() {
        if (TextUtils.isEmpty(lastDoctorSearchQuery)) {
            Toast.makeText(this, "Run a symptom check first.", Toast.LENGTH_SHORT).show();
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

    private void startVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe your symptoms...");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

        try {
            voiceLauncher.launch(intent);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "Voice input is not available on this device.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executorService.shutdownNow();
        if (diseaseClassifier != null) {
            diseaseClassifier.close();
        }
    }

    private TFLiteDiseaseClassifier createClassifier() {
        try {
            return new TFLiteDiseaseClassifier(this);
        } catch (IOException | RuntimeException exception) {
            classifierLoadError = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            return null;
        }
    }

    private String buildClassifierSummary(TFLiteDiseaseClassifier.ClassificationResult result) {
        StringBuilder builder = new StringBuilder();
        builder.append("Possible diseases:\n");
        for (TFLiteDiseaseClassifier.Prediction prediction : result.predictions) {
            builder.append(prediction.rank)
                    .append(". ")
                    .append(prediction.disease)
                    .append(" - ")
                    .append(prediction.formatConfidence())
                    .append("\n");
        }
        builder.append("\nSeverity: ").append(result.severity);
        builder.append("\nRecommended doctor: ").append(result.doctor);
        return builder.toString().trim();
    }

    private String formatClassifierResult(TFLiteDiseaseClassifier.ClassificationResult result) {
        return "Likely condition:\n"
                + result.topDisease
                + "\n\nGiven Symptoms:\n"
                + result.inputText
                + "\n\nWhat to do now:\n"
                + result.advice
                + "\n\nWhich doctor to consult:\n"
                + result.doctor
                + "\n\nClassifier summary:\n"
                + buildClassifierSummary(result);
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
                    "symptom_capture_", ".jpg", getCacheDir());
            cameraImageUri = FileProvider.getUriForFile(
                    this, getPackageName() + ".provider", photoFile);
            cameraLauncher.launch(cameraImageUri);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open camera: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // ─────────────────────────────────────────
    //  ATTACHMENT HANDLING (same logic as ChatbotActivity)
    // ─────────────────────────────────────────

    private void handleAttachment(Uri uri) {
        String mime = getContentResolver().getType(uri);
        String name = getDisplayName(uri);

        if (!isSupportedAttachment(mime)) {
            String ext = name != null && name.contains(".")
                    ? name.substring(name.lastIndexOf('.')) : "unknown";
            resultText.setText("⚠️ Cannot read this file type (" + ext + ").\n\nSupported types:\n• Images: JPG, PNG, WEBP, BMP\n• Audio: MP3, WAV, M4A, AAC, OGG\n• Documents: PDF, TXT");
            return;
        }

        pendingAttachmentUri = uri;
        pendingAttachmentName = name;
        pendingAttachmentMime = mime;
        if (isMultimodalGemmaAttachment(mime)) {
            latestGemmaAttachmentUri = uri;
            latestGemmaAttachmentName = name;
            latestGemmaAttachmentMime = mime;
        } else {
            latestGemmaAttachmentUri = null;
            latestGemmaAttachmentName = null;
            latestGemmaAttachmentMime = null;
        }

        String label = name != null ? name : "file";
        String typeHint;
        if (mime != null && mime.startsWith("audio/")) {
            typeHint = "Audio attached. Add typed symptoms for the classifier, or tap Discuss with Bot so Gemma can listen directly.";
            discussBotButton.setEnabled(true);
        } else if (mime != null && mime.startsWith("image/")) {
            typeHint = "Image attached. Tap Analyze Symptoms to OCR it for the classifier, or Discuss with Bot for direct Gemma vision.";
        } else {
            typeHint = "File attached. Tap Analyze Symptoms to process it.";
        }
        resultText.setText("📎 Attached: " + label + "\n" + typeHint);
    }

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

    private boolean isMultimodalGemmaAttachment(String mime) {
        return mime != null && (mime.startsWith("image/") || mime.startsWith("audio/"));
    }

    /**
     * Extracts content from the pending attachment and appends it to the symptom text,
     * then runs the classifier. Called from predictSelectedSymptoms when a file is pending.
     */
    private void extractAndAnalyze(String symptomText) {
        final Uri uri = pendingAttachmentUri;
        final String mime = pendingAttachmentMime;
        final String name = pendingAttachmentName;

        pendingAttachmentUri = null;
        pendingAttachmentMime = null;
        pendingAttachmentName = null;

        if (mime != null && mime.startsWith("audio/")) {
            if (symptomText == null || symptomText.trim().isEmpty()) {
                resultText.setText("Audio is ready for Gemma. Tap Discuss with Bot and ask what you want it to understand from the recording.");
                discussBotButton.setEnabled(true);
            } else {
                resultText.setText("Audio saved for Gemma. Running the text symptom classifier on your typed symptoms...");
                runClassifierOnText(symptomText);
            }
            return;
        }

        if (mime != null && mime.startsWith("image/")) {
            // Always offline — ML Kit OCR + Image Labeling
            resultText.setText("🔍 Analysing image offline...");
            try {
                InputImage image = InputImage.fromFilePath(this, uri);
                final String[] ocrText = {""};
                final StringBuilder detectedLabels = new StringBuilder();

                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        .process(image)
                        .addOnCompleteListener(ocrTask -> {
                            if (ocrTask.isSuccessful() && ocrTask.getResult() != null) {
                                ocrText[0] = ocrTask.getResult().getText().trim();
                            }
                            ImageLabelerOptions labelerOptions = new ImageLabelerOptions.Builder()
                                    .setConfidenceThreshold(0.60f).build();
                            ImageLabeling.getClient(labelerOptions)
                                    .process(image)
                                    .addOnCompleteListener(labelTask -> {
                                        if (labelTask.isSuccessful() && labelTask.getResult() != null) {
                                            for (ImageLabel label : labelTask.getResult()) {
                                                detectedLabels.append(label.getText())
                                                        .append(" (")
                                                        .append(Math.round(label.getConfidence() * 100))
                                                        .append("%), ");
                                            }
                                        }
                                        StringBuilder combined = new StringBuilder(symptomText);
                                        if (!ocrText[0].isEmpty()) {
                                            combined.append("\n\nText from image:\n")
                                                    .append(truncate(ocrText[0], 3000));
                                        }
                                        if (detectedLabels.length() > 0) {
                                            combined.append("\n\nDetected in image: ")
                                                    .append(detectedLabels);
                                        }
                                        runClassifierOnText(combined.toString().trim());
                                    });
                        });
            } catch (Exception e) {
                runClassifierOnText(symptomText + "\n[Image could not be read: " + e.getMessage() + "]");
            }
            return;
        }

        // PDF or text → extract in background then classify
        resultText.setText("Reading file...");
        executorService.execute(() -> {
            String extracted;
            try {
                if (mime != null && mime.startsWith("text/")) {
                    extracted = readTextAttachment(uri, name);
                } else if ("application/pdf".equals(mime)) {
                    extracted = readPdfAttachment(uri, name);
                } else {
                    extracted = "";
                }
            } catch (Exception e) {
                extracted = "";
            }
            final String combined = extracted.isEmpty()
                    ? symptomText
                    : symptomText + "\n\nExtracted from file:\n" + extracted;
            runOnUiThread(() -> runClassifierOnText(combined.trim()));
        });
    }

    /** Runs TFLite classifier on the given text — called after extraction is done. */
    private void runClassifierOnText(String symptomText) {
        if (diseaseClassifier == null) {
            resultText.setText("The offline symptom model could not load.\n\n" + classifierLoadError);
            return;
        }

        // IMPORTANT: Do not mix profile details into the TFLite classifier input.
        // The classifier was trained primarily on symptom text; adding age/gender/etc can degrade predictions.
        // Profile details are still saved and will be used as context in the Gemma chatbot prompts.
        String classifierInput = symptomText;
        resultText.setText("Analyzing symptoms with your offline TFLite model...");
        findDoctorButton.setEnabled(false);
        discussBotButton.setEnabled(false);
        lastDoctorSearchQuery = null;

        executorService.execute(() -> {
            try {
                TFLiteDiseaseClassifier.ClassificationResult result =
                        diseaseClassifier.classify(classifierInput, 3);
                SehatCareSessionStore.saveLatestSymptomSession(
                        this,
                        new SehatCareSessionStore.LatestSymptomSession(
                                result.inputText, result.topDisease,
                                result.predictions.isEmpty() ? -1f : result.predictions.get(0).confidence,
                                result.severity, result.advice, result.doctor,
                                result.doctorQuery, buildClassifierSummary(result)
                        )
                );

                // Log a symptom-check report entry (Gemma reply will be added when user chats).
                SehatCareReportStore.add(
                        this,
                        new SehatCareReportStore.ReportItem(
                                System.currentTimeMillis(),
                                "Check Symptoms",
                                null,
                                buildClassifierSummary(result),
                                formatClassifierResult(result)
                        )
                );
                String formatted = formatClassifierResult(result);
                runOnUiThread(() -> {
                    resultText.setText(formatted);
                    lastDoctorSearchQuery = result.doctorQuery;
                    findDoctorButton.setEnabled(!TextUtils.isEmpty(lastDoctorSearchQuery));
                    discussBotButton.setEnabled(true);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    resultText.setText("Could not run the offline symptom model.\n\n" + exception.getMessage());
                    findDoctorButton.setEnabled(false);
                    discussBotButton.setEnabled(false);
                });
            }
        });
    }

    private String getDisplayName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return cursor.getString(idx);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String readTextAttachment(Uri uri, String name) throws Exception {
        StringBuilder builder = new StringBuilder();
        builder.append("Text attachment: ").append(name == null ? "document" : name).append("\n");
        int maxChars = 6000, current = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("Could not open the selected text file.");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (current + line.length() + 1 > maxChars) { builder.append("\n...[truncated]"); break; }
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
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("Could not open the selected PDF.");
            try (PDDocument document = PDDocument.load(in)) {
                PDFTextStripper stripper = new PDFTextStripper();
                String text = stripper.getText(document);
                if (text == null || text.trim().isEmpty()) {
                    builder.append("[No extractable text found in PDF.]");
                } else {
                    builder.append(truncate(text.trim(), 8000));
                }
            }
        }
        return builder.toString().trim();
    }

    private String truncate(String text, int maxChars) {
        if (text == null) return "";
        return text.length() <= maxChars ? text : text.substring(0, maxChars) + "\n...[truncated]";
    }

    private void loadProfileIntoUi() {
        SehatCareUserProfileStore.UserProfile profile = SehatCareUserProfileStore.load(this);
        if (etAge != null && profile.ageYears > 0) etAge.setText(String.valueOf(profile.ageYears));
        if (etGender != null && !profile.gender.isEmpty()) etGender.setText(profile.gender);
        if (etWeight != null && profile.weightKg > 0f) etWeight.setText(String.valueOf(profile.weightKg));
        if (etHeight != null && profile.heightCm > 0f) etHeight.setText(String.valueOf(profile.heightCm));
        if (etLocation != null && !profile.location.isEmpty()) etLocation.setText(profile.location);
    }

    private void saveProfileFromUi() {
        int age = parseIntSafe(etAge != null ? etAge.getText().toString() : "");
        String gender = etGender != null ? etGender.getText().toString() : "";
        float weight = parseFloatSafe(etWeight != null ? etWeight.getText().toString() : "");
        float height = parseFloatSafe(etHeight != null ? etHeight.getText().toString() : "");
        String location = etLocation != null ? etLocation.getText().toString() : "";

        SehatCareUserProfileStore.save(this,
                new SehatCareUserProfileStore.UserProfile(age, gender, weight, height, location));
    }

    private int parseIntSafe(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private float parseFloatSafe(String value) {
        try {
            return Float.parseFloat(value.trim());
        } catch (Exception ignored) {
            return 0f;
        }
    }
}
