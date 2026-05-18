package com.example.sehatapp;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HybridHealthAssistant {
    public static class AssistantResult {
        public final String replyText;
        public final String doctorSearchQuery;

        public AssistantResult(String replyText, String doctorSearchQuery) {
            this.replyText = replyText;
            this.doctorSearchQuery = doctorSearchQuery;
        }
    }

    public interface Callback {
        void onSuccess(AssistantResult result);

        void onError(String message);
    }

    private final GemmaLocalManager gemmaLocalManager;
    private final Context appContext;
    private TFLiteDiseaseClassifier diseaseClassifier;
    private final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public HybridHealthAssistant(Context context) {
        this.appContext = context.getApplicationContext();
        this.gemmaLocalManager = new GemmaLocalManager(context);
    }

    public String getWelcomeMessage() {
        String classifierStatus = "Offline disease classifier will initialize on first analysis.";
        return "Describe your symptoms in plain English and I will analyze them fully on this Android device, explain what they may mean, and suggest the right specialist.\n\n"
                + classifierStatus
                + "\n"
                + gemmaLocalManager.getStartupStatus();
    }

    public void ask(String userMessage, Callback callback) {
        backgroundExecutor.execute(() -> {
            try {
                AssistantResult result = analyze(userMessage);
                postSuccess(callback, result);
            } catch (Exception exception) {
                postError(callback, buildErrorMessage(exception));
            }
        });
    }

    public void shutdown() {
        closeQuietly(diseaseClassifier);
        gemmaLocalManager.close();
        backgroundExecutor.shutdownNow();
    }

    private AssistantResult analyze(String userMessage) throws Exception {
        ensureClassifierLoaded();
        if (diseaseClassifier == null) {
            return analyzeWithGemmaOnly(userMessage);
        }

        TFLiteDiseaseClassifier.ClassificationResult classification = diseaseClassifier.classify(userMessage, 3);
        if (!gemmaLocalManager.isModelFilePresent()) {
            return new AssistantResult(buildClassifierOnlyReply(classification), classification.doctorQuery);
        }

        String gemmaPrompt =
                "You are SehatCare, a cautious medical triage assistant running fully offline on Android. "
                        + "Use the classifier result as strong context, but do not claim certainty. "
                        + "Analyze the symptoms and return valid JSON only, with no markdown and no extra text. "
                        + "Use this schema exactly: "
                        + "{\"likely_condition\":\"\",\"severity\":\"Mild|Moderate|Critical\",\"reasoning\":\"\",\"what_to_do_now\":\"\",\"doctor_specialist\":\"\",\"doctor_query\":\"\",\"safety_note\":\"\",\"reply_text\":\"\"}. "
                        + "Rules: do not claim certainty, do not prescribe medicines, recommend emergency care for red-flag symptoms, and make doctor_query suitable for maps like 'Cardiologist near me'.\n\n"
                        + "Symptoms from user: " + userMessage + "\n"
                        + "Top predicted disease: " + classification.topDisease + "\n"
                        + "Severity: " + classification.severity + "\n"
                        + "Advice: " + classification.advice + "\n"
                        + "Recommended specialist: " + classification.doctor + "\n"
                        + "Prediction summary:\n" + formatPredictionSummary(classification);

        String gemmaReply = gemmaLocalManager.generateReply(gemmaPrompt);
        JSONObject parsed = parseGemmaJson(gemmaReply);
        if (parsed != null) {
            String replyText = parsed.optString("reply_text", "").trim();
            if (!replyText.isEmpty()) {
                return new AssistantResult(
                        replyText,
                        parsed.optString("doctor_query", classification.doctorQuery)
                );
            }

            String structuredReply = buildStructuredReply(parsed, userMessage, classification);
            return new AssistantResult(
                    structuredReply,
                    parsed.optString("doctor_query", classification.doctorQuery)
            );
        }

        return new AssistantResult(buildPlainReply(gemmaReply, classification), classification.doctorQuery);
    }

    private AssistantResult analyzeWithGemmaOnly(String userMessage) throws Exception {
        String gemmaPrompt =
                "You are SehatCare, a cautious medical triage assistant running fully offline on Android. "
                        + "Analyze the symptoms and return valid JSON only, with no markdown and no extra text. "
                        + "Use this schema exactly: "
                        + "{\"likely_condition\":\"\",\"severity\":\"Mild|Moderate|Critical\",\"reasoning\":\"\",\"what_to_do_now\":\"\",\"doctor_specialist\":\"\",\"doctor_query\":\"\",\"safety_note\":\"\",\"reply_text\":\"\"}. "
                        + "Rules: do not claim certainty, do not prescribe medicines, recommend emergency care for red-flag symptoms, and make doctor_query suitable for maps like 'General Physician near me'.\n\n"
                        + "Symptoms from user: " + userMessage;

        String gemmaReply = gemmaLocalManager.generateReply(gemmaPrompt);
        JSONObject parsed = parseGemmaJson(gemmaReply);
        if (parsed != null) {
            String replyText = parsed.optString("reply_text", "").trim();
            if (!replyText.isEmpty()) {
                return new AssistantResult(replyText,
                        parsed.optString("doctor_query", "General Physician near me"));
            }
            return new AssistantResult(buildStructuredReply(parsed, userMessage, null),
                    parsed.optString("doctor_query", "General Physician near me"));
        }

        return new AssistantResult(buildPlainReply(gemmaReply, userMessage), "General Physician near me");
    }

    private JSONObject parseGemmaJson(String rawReply) {
        if (rawReply == null) {
            return null;
        }

        String trimmed = rawReply.trim();
        int jsonStart = trimmed.indexOf('{');
        int jsonEnd = trimmed.lastIndexOf('}');
        if (jsonStart < 0 || jsonEnd <= jsonStart) {
            return null;
        }

        String jsonPayload = trimmed.substring(jsonStart, jsonEnd + 1);
        try {
            return new JSONObject(jsonPayload);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String buildStructuredReply(JSONObject parsed, String userMessage, TFLiteDiseaseClassifier.ClassificationResult classification) {
        StringBuilder builder = new StringBuilder();
        builder.append("Likely condition:\n")
                .append(parsed.optString("likely_condition", "Not clear"))
                .append("\n\nWhy this may fit:\n")
                .append(parsed.optString("reasoning", "The symptom pattern may match this condition."))
                .append("\n\nWhat to do now:\n")
                .append(parsed.optString("what_to_do_now", "Monitor your symptoms and consult a doctor if needed."))
                .append("\n\nWhich doctor to consult:\n")
                .append(parsed.optString("doctor_specialist", "General Physician"))
                .append("\n\nSafety note:\n")
                .append(parsed.optString("safety_note", "This is not a confirmed diagnosis."))
                .append("\n\nSymptoms analyzed:\n")
                .append(userMessage)
                .append("\n\nSeverity:\n")
                .append(parsed.optString("severity", "Unknown"));
        if (classification != null) {
            builder.append("\n\nClassifier summary:\n").append(formatPredictionSummary(classification));
        }
        return builder.toString();
    }

    private String buildPlainReply(String gemmaReply, TFLiteDiseaseClassifier.ClassificationResult classification) {
        if (gemmaReply != null && !gemmaReply.trim().isEmpty()) {
            return gemmaReply.trim() + "\n\nClassifier summary:\n" + formatPredictionSummary(classification);
        }

        return "I could not generate a structured answer for these symptoms yet.\n\nSymptoms analyzed:\n"
                + classification.inputText
                + "\n\nClassifier summary:\n"
                + formatPredictionSummary(classification)
                + "\n\nPlease try again with more detail such as duration, severity, fever, pain location, and any breathing issues.";
    }

    private String buildPlainReply(String gemmaReply, String userMessage) {
        if (gemmaReply != null && !gemmaReply.trim().isEmpty()) {
            return gemmaReply.trim();
        }

        return "I could not generate a structured answer for these symptoms yet.\n\nSymptoms analyzed:\n"
                + userMessage
                + "\n\nPlease try again with more detail such as duration, severity, fever, pain location, and any breathing issues.";
    }

    private String buildClassifierOnlyReply(TFLiteDiseaseClassifier.ClassificationResult classification) {
        return "Likely condition:\n"
                + classification.topDisease
                + "\n\nWhy this may fit:\n"
                + "The on-device disease classifier matched your symptom description against trained medical classes."
                + "\n\nWhat to do now:\n"
                + classification.advice
                + "\n\nWhich doctor to consult:\n"
                + classification.doctor
                + "\n\nSafety note:\n"
                + "This is not a confirmed diagnosis. Seek urgent care for severe, sudden, or worsening symptoms."
                + "\n\nClassifier summary:\n"
                + formatPredictionSummary(classification);
    }

    private String formatPredictionSummary(TFLiteDiseaseClassifier.ClassificationResult classification) {
        StringBuilder builder = new StringBuilder();
        builder.append("Possible diseases:\n");
        for (TFLiteDiseaseClassifier.Prediction prediction : classification.predictions) {
            builder.append(prediction.rank)
                    .append(". ")
                    .append(prediction.disease)
                    .append(" - ")
                    .append(prediction.formatConfidence())
                    .append("\n");
        }
        builder.append("\nSeverity: ").append(classification.severity);
        builder.append("\nRecommended doctor: ").append(classification.doctor);
        return builder.toString().trim();
    }

    private String buildErrorMessage(Exception exception) {
        return "The offline health assistant could not complete the analysis.\n\n"
                + "Classifier: " + (diseaseClassifier != null ? "loaded" : "not loaded")
                + "\nGemma: " + gemmaLocalManager.getStartupStatus()
                + "\n\nDetails:\n"
                + exception.getMessage();
    }

    private void ensureClassifierLoaded() {
        if (diseaseClassifier != null) {
            return;
        }
        try {
            diseaseClassifier = new TFLiteDiseaseClassifier(appContext);
        } catch (IOException | RuntimeException exception) {
            diseaseClassifier = null;
        }
    }

    private void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
        }
    }

    private void postSuccess(Callback callback, AssistantResult result) {
        mainHandler.post(() -> callback.onSuccess(result));
    }

    private void postError(Callback callback, String message) {
        mainHandler.post(() -> callback.onError(message));
    }
}
