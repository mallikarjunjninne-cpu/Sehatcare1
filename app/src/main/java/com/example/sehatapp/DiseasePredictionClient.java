package com.example.sehatapp;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DiseasePredictionClient {
    public static class PredictionResult {
        public final String formattedResult;
        public final String topDisease;
        public final String severity;
        public final String advice;
        public final String doctorSpecialist;
        public final String doctorSearchQuery;

        public PredictionResult(
                String formattedResult,
                String topDisease,
                String severity,
                String advice,
                String doctorSpecialist,
                String doctorSearchQuery
        ) {
            this.formattedResult = formattedResult;
            this.topDisease = topDisease;
            this.severity = severity;
            this.advice = advice;
            this.doctorSpecialist = doctorSpecialist;
            this.doctorSearchQuery = doctorSearchQuery;
        }
    }

    public interface Callback {
        void onSuccess(PredictionResult result);

        void onError(String message);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void predict(String symptoms, Callback callback) {
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(SehatCareConfig.predictUrl());
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setRequestProperty("Accept", "application/json");
                connection.setDoOutput(true);

                JSONObject payload = new JSONObject();
                payload.put("symptoms", symptoms);
                payload.put("top_k", 3);

                try (OutputStream outputStream = connection.getOutputStream();
                     BufferedWriter writer = new BufferedWriter(
                             new OutputStreamWriter(outputStream, StandardCharsets.UTF_8))) {
                    writer.write(payload.toString());
                }

                int responseCode = connection.getResponseCode();
                InputStream responseStream = responseCode >= 200 && responseCode < 300
                        ? connection.getInputStream()
                        : connection.getErrorStream();
                String response = readResponse(responseStream);

                if (responseCode < 200 || responseCode >= 300) {
                    postError(callback, "Model server error: " + responseCode + "\n" + response);
                    return;
                }

                JSONObject json = new JSONObject(response);
                postSuccess(callback, parsePrediction(json));
            } catch (Exception exception) {
                postError(callback, "Could not reach model server. Start FastAPI on port 8000 and try again.\n\n"
                        + exception.getMessage());
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    private String readResponse(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    private PredictionResult parsePrediction(JSONObject json) throws Exception {
        StringBuilder builder = new StringBuilder();
        JSONArray predictions = json.getJSONArray("predictions");
        String topDisease = predictions.length() > 0
                ? predictions.getJSONObject(0).getString("disease")
                : "General illness";
        String severity = json.optString("severity", "Unknown");
        String advice = json.optString("advice", "Please consult a doctor if symptoms continue.");
        String doctorSpecialist = json.optString("doctor", "General Physician");
        String doctorSearchQuery = json.optString("doctor_query", doctorSpecialist + " near me");

        builder.append("Possible diseases:\n\n");
        for (int index = 0; index < predictions.length(); index++) {
            JSONObject prediction = predictions.getJSONObject(index);
            builder.append(prediction.getInt("rank"))
                    .append(". ")
                    .append(prediction.getString("disease"))
                    .append(" - ")
                    .append(prediction.getString("confidence"))
                    .append("\n");
        }

        if (json.has("severity")) {
            builder.append("\nSeverity: ").append(severity).append("\n");
        }

        if (json.has("advice")) {
            builder.append("\nAdvice: ").append(advice).append("\n");
        }

        if (!doctorSpecialist.isEmpty()) {
            builder.append("\nRecommended doctor: ").append(doctorSpecialist).append("\n");
        }

        if (json.has("disclaimer")) {
            builder.append("\n").append(json.getString("disclaimer"));
        }

        return new PredictionResult(
                builder.toString(),
                topDisease,
                severity,
                advice,
                doctorSpecialist,
                doctorSearchQuery
        );
    }

    private void postSuccess(Callback callback, PredictionResult result) {
        mainHandler.post(() -> callback.onSuccess(result));
    }

    private void postError(Callback callback, String message) {
        mainHandler.post(() -> callback.onError(message));
    }
}
