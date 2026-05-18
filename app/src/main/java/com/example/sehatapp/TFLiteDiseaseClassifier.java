package com.example.sehatapp;

import android.content.Context;
import android.content.res.AssetFileDescriptor;

import org.tensorflow.lite.InterpreterApi;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class TFLiteDiseaseClassifier implements AutoCloseable {
    public static class Prediction {
        public final int rank;
        public final String disease;
        public final float confidence;

        public Prediction(int rank, String disease, float confidence) {
            this.rank = rank;
            this.disease = disease;
            this.confidence = confidence;
        }

        public String formatConfidence() {
            return String.format(Locale.US, "%.1f%%", confidence * 100f);
        }
    }

    public static class ClassificationResult {
        public final String inputText;
        public final List<Prediction> predictions;
        public final String topDisease;
        public final String severity;
        public final String advice;
        public final String doctor;
        public final String doctorQuery;

        public ClassificationResult(
                String inputText,
                List<Prediction> predictions,
                String topDisease,
                String severity,
                String advice,
                String doctor,
                String doctorQuery
        ) {
            this.inputText = inputText;
            this.predictions = predictions;
            this.topDisease = topDisease;
            this.severity = severity;
            this.advice = advice;
            this.doctor = doctor;
            this.doctorQuery = doctorQuery;
        }
    }

    private static final String MODEL_ASSET = "model.tflite";
    private static final String LABELS_ASSET = "labels.txt";
    private static final String VOCAB_ASSET = "vocab.txt";
    private static final int MAX_SEQ_LEN = 128;

    private final InterpreterApi interpreter;
    private final BertWordPieceTokenizer tokenizer;
    private final List<String> labels;

    public TFLiteDiseaseClassifier(Context context) throws IOException {
        InterpreterApi.Options options = new InterpreterApi.Options();
        options.setNumThreads(4);
        interpreter = InterpreterApi.create(loadModelFile(context, MODEL_ASSET), options);
        tokenizer = new BertWordPieceTokenizer(context, VOCAB_ASSET);
        labels = loadLabels(context, LABELS_ASSET);
    }

    public ClassificationResult classify(String symptomText, int topK) {
        String normalized = symptomText.trim().toLowerCase(Locale.US);
        if (!normalized.startsWith("patient has")) {
            normalized = "patient has " + normalized;
        }

        BertWordPieceTokenizer.EncodedInput encoded = tokenizer.encode(normalized, MAX_SEQ_LEN);

        int[][] inputIds = new int[1][MAX_SEQ_LEN];
        int[][] attentionMask = new int[1][MAX_SEQ_LEN];
        System.arraycopy(encoded.inputIds, 0, inputIds[0], 0, MAX_SEQ_LEN);
        System.arraycopy(encoded.attentionMask, 0, attentionMask[0], 0, MAX_SEQ_LEN);

        Object[] inputs = new Object[]{inputIds, attentionMask};
        float[][] logits = new float[1][labels.size()];
        interpreter.runForMultipleInputsOutputs(inputs, java.util.Collections.singletonMap(0, logits));

        float[] probabilities = softmax(logits[0]);
        List<Prediction> predictions = topPredictions(probabilities, topK);
        String topDisease = predictions.isEmpty() ? "General illness" : predictions.get(0).disease;
        String severity = SehatCareTriageRules.getSeverity(topDisease);
        String advice = SehatCareTriageRules.getAdvice(severity);
        String doctor = SehatCareTriageRules.getDoctor(topDisease);

        return new ClassificationResult(
                symptomText,
                predictions,
                topDisease,
                severity,
                advice,
                doctor,
                SehatCareTriageRules.getDoctorQuery(doctor)
        );
    }

    @Override
    public void close() {
        interpreter.close();
    }

    private List<Prediction> topPredictions(float[] probabilities, int topK) {
        Integer[] indices = new Integer[probabilities.length];
        for (int i = 0; i < probabilities.length; i++) {
            indices[i] = i;
        }
        Arrays.sort(indices, Comparator.comparingDouble((Integer i) -> probabilities[i]).reversed());

        int count = Math.min(topK, indices.length);
        List<Prediction> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int labelIndex = indices[i];
            result.add(new Prediction(
                    i + 1,
                    toTitleCase(labels.get(labelIndex)),
                    probabilities[labelIndex]
            ));
        }
        return result;
    }

    private float[] softmax(float[] logits) {
        float max = Float.NEGATIVE_INFINITY;
        for (float value : logits) {
            if (value > max) {
                max = value;
            }
        }

        float sum = 0f;
        float[] exps = new float[logits.length];
        for (int i = 0; i < logits.length; i++) {
            exps[i] = (float) Math.exp(logits[i] - max);
            sum += exps[i];
        }

        for (int i = 0; i < exps.length; i++) {
            exps[i] = exps[i] / sum;
        }
        return exps;
    }

    private ByteBuffer loadModelFile(Context context, String assetName) throws IOException {
        // Fast path: memory-map the asset inside the APK (requires noCompress for .tflite).
        try {
            AssetFileDescriptor fileDescriptor = context.getAssets().openFd(assetName);
            try (FileInputStream inputStream = new FileInputStream(fileDescriptor.getFileDescriptor());
                 FileChannel fileChannel = inputStream.getChannel()) {
                return fileChannel.map(
                        FileChannel.MapMode.READ_ONLY,
                        fileDescriptor.getStartOffset(),
                        fileDescriptor.getDeclaredLength()
                );
            }
        } catch (IOException openFdError) {
            // Fallback: stream-copy into a direct buffer (more tolerant if packaging differs).
            try (InputStream inputStream = context.getAssets().open(assetName)) {
                byte[] bytes = readAllBytes(inputStream);
                ByteBuffer buffer = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
                buffer.put(bytes);
                buffer.rewind();
                return buffer;
            } catch (IOException streamError) {
                IOException combined = new IOException("Could not load " + assetName + " from app assets.", streamError);
                combined.addSuppressed(openFdError);
                throw combined;
            }
        }
    }

    private byte[] readAllBytes(InputStream inputStream) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, read);
        }
        return outputStream.toByteArray();
    }

    private List<String> loadLabels(Context context, String assetName) throws IOException {
        List<String> loadedLabels = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(context.getAssets().open(assetName), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    loadedLabels.add(line.trim());
                }
            }
        }
        return loadedLabels;
    }

    private String toTitleCase(String value) {
        String[] parts = value.split("\\s+");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1));
            }
        }
        return builder.toString();
    }
}
