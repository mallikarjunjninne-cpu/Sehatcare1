package com.example.sehatapp;

import android.content.Context;
import android.content.SharedPreferences;

public final class SehatCareSessionStore {
    private static final String PREFS = "sehatcare_session_store";

    private static final String KEY_SYMPTOMS = "latest.symptoms";
    private static final String KEY_TOP_DISEASE = "latest.topDisease";
    private static final String KEY_TOP_CONFIDENCE = "latest.topConfidence";
    private static final String KEY_SEVERITY = "latest.severity";
    private static final String KEY_ADVICE = "latest.advice";
    private static final String KEY_DOCTOR = "latest.doctor";
    private static final String KEY_DOCTOR_QUERY = "latest.doctorQuery";
    private static final String KEY_SUMMARY = "latest.classifierSummary";

    private static final String KEY_GEMMA_MODEL_REF = "gemma.modelRef";
    private static final String KEY_GEMMA_COPIED_FROM = "gemma.copiedFrom";

    private SehatCareSessionStore() {}

    public static final class LatestSymptomSession {
        public final String symptomText;
        public final String topDisease;
        public final float topConfidence;
        public final String severity;
        public final String advice;
        public final String doctor;
        public final String doctorQuery;
        public final String classifierSummary;

        public LatestSymptomSession(
                String symptomText,
                String topDisease,
                float topConfidence,
                String severity,
                String advice,
                String doctor,
                String doctorQuery,
                String classifierSummary
        ) {
            this.symptomText = symptomText;
            this.topDisease = topDisease;
            this.topConfidence = topConfidence;
            this.severity = severity;
            this.advice = advice;
            this.doctor = doctor;
            this.doctorQuery = doctorQuery;
            this.classifierSummary = classifierSummary;
        }

        public boolean isValid() {
            return symptomText != null && !symptomText.trim().isEmpty()
                    && topDisease != null && !topDisease.trim().isEmpty();
        }
    }

    public static void saveLatestSymptomSession(Context context, LatestSymptomSession session) {
        if (context == null || session == null) {
            return;
        }

        prefs(context).edit()
                .putString(KEY_SYMPTOMS, session.symptomText)
                .putString(KEY_TOP_DISEASE, session.topDisease)
                .putFloat(KEY_TOP_CONFIDENCE, session.topConfidence)
                .putString(KEY_SEVERITY, session.severity)
                .putString(KEY_ADVICE, session.advice)
                .putString(KEY_DOCTOR, session.doctor)
                .putString(KEY_DOCTOR_QUERY, session.doctorQuery)
                .putString(KEY_SUMMARY, session.classifierSummary)
                .apply();
    }

    public static LatestSymptomSession getLatestSymptomSession(Context context) {
        SharedPreferences preferences = prefs(context);
        LatestSymptomSession session = new LatestSymptomSession(
                preferences.getString(KEY_SYMPTOMS, ""),
                preferences.getString(KEY_TOP_DISEASE, ""),
                preferences.getFloat(KEY_TOP_CONFIDENCE, -1f),
                preferences.getString(KEY_SEVERITY, ""),
                preferences.getString(KEY_ADVICE, ""),
                preferences.getString(KEY_DOCTOR, ""),
                preferences.getString(KEY_DOCTOR_QUERY, ""),
                preferences.getString(KEY_SUMMARY, "")
        );
        return session.isValid() ? session : null;
    }

    public static void setGemmaModelReference(Context context, String modelRef) {
        if (context == null) {
            return;
        }
        prefs(context).edit().putString(KEY_GEMMA_MODEL_REF, modelRef == null ? "" : modelRef.trim()).apply();
    }

    public static String getGemmaModelReference(Context context) {
        return prefs(context).getString(KEY_GEMMA_MODEL_REF, "");
    }

    public static void setGemmaCopiedFrom(Context context, String modelRef) {
        if (context == null) {
            return;
        }
        prefs(context).edit().putString(KEY_GEMMA_COPIED_FROM, modelRef == null ? "" : modelRef.trim()).apply();
    }

    public static String getGemmaCopiedFrom(Context context) {
        return prefs(context).getString(KEY_GEMMA_COPIED_FROM, "");
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
