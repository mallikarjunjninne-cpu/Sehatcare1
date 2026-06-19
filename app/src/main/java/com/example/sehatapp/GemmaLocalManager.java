package com.example.sehatapp;

import android.content.Context;
import android.net.Uri;
import android.os.StatFs;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Content;
import com.google.ai.edge.litertlm.Contents;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.Message;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GemmaLocalManager {
    public interface StreamingCallback {
        void onUpdate(String partialText);

        void onDone(String finalText);

        void onError(String message);
    }

    public interface PrepareCallback {
        void onSuccess(String resolvedPath);

        void onError(String message);
    }

    private final Context context;
    private Engine engine;
    private Conversation conversation;
    private String lastStatusMessage;
    private String resolvedModelPath;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    public GemmaLocalManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public synchronized void reset() {
        closeRuntime();
        lastStatusMessage = null;
        resolvedModelPath = null;
    }

    public synchronized boolean isModelFilePresent() {
        return resolveModelFile() != null;
    }

    public synchronized String getStartupStatus() {
        if (!isModelFilePresent()) {
            return "Gemma model is not configured yet. In Chat with Bot, choose the .litertlm file (or paste its path/URI) so the assistant can run fully offline.";
        }

        if (conversation != null) {
            return "Gemma local model is ready on this device at " + resolvedModelPath;
        }

        if (lastStatusMessage != null && !lastStatusMessage.isEmpty()) {
            return lastStatusMessage;
        }

        return "Gemma model file detected at " + resolvedModelPath + ". The app will initialize the local model on the first health question.";
    }

    public synchronized String generateReply(String prompt) throws Exception {
        initializeIfNeeded();
        Message response = conversation.sendMessage(prompt, Collections.emptyMap());
        return extractText(response).trim();
    }

    public void generateReplyStreaming(String prompt, StreamingCallback callback) {
        generateReplyStreaming(Collections.singletonList(new Content.Text(prompt)), callback);
    }

    public void generateReplyStreaming(List<Content> userContents, StreamingCallback callback) {
        if (callback == null) {
            return;
        }
        ioExecutor.execute(() -> {
            try {
                initializeIfNeeded();
                Contents contents = Contents.Companion.of(userContents);
                conversation.sendMessageAsync(contents, new com.google.ai.edge.litertlm.MessageCallback() {
                    private String lastChunk = "";
                    private final StringBuilder accumulated = new StringBuilder();

                    @Override
                    public void onMessage(Message message) {
                        String chunk = extractText(message);
                        if (chunk == null || chunk.isEmpty()) {
                            return;
                        }

                        // LiteRT-LM may stream either:
                        // 1) the full transcript so far (prefix-growing), or
                        // 2) tiny deltas (token/word fragments).
                        // We handle both: prefer the full transcript when detected, otherwise append deltas.
                        String acc = accumulated.toString();
                        if (!acc.isEmpty() && chunk.startsWith(acc)) {
                            accumulated.setLength(0);
                            accumulated.append(chunk);
                        } else if (!acc.isEmpty() && acc.endsWith(chunk)) {
                            // Duplicate chunk, ignore.
                        } else if (!lastChunk.isEmpty() && chunk.startsWith(lastChunk) && chunk.length() > lastChunk.length()) {
                            // Growing chunk; treat as transcript so far.
                            accumulated.setLength(0);
                            accumulated.append(chunk);
                        } else {
                            accumulated.append(chunk);
                        }

                        lastChunk = chunk;
                        callback.onUpdate(accumulated.toString());
                    }

                    @Override
                    public void onDone() {
                        callback.onDone(accumulated.toString());
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        String msg = throwable == null ? "Unknown error" : (throwable.getMessage() == null ? throwable.toString() : throwable.getMessage());
                        callback.onError(msg);
                    }
                }, Collections.emptyMap());
            } catch (Exception e) {
                callback.onError(e.getMessage() == null ? e.toString() : e.getMessage());
            }
        });
    }

    public synchronized void close() {
        closeRuntime();
        ioExecutor.shutdownNow();
    }

    public synchronized void cancelGeneration() {
        try {
            if (conversation != null && conversation.isAlive()) {
                conversation.cancelProcess();
            }
        } catch (Exception ignored) {
        }
    }

    private void closeRuntime() {
        closeQuietly(conversation);
        closeQuietly(engine);
        conversation = null;
        engine = null;
    }

    public void prepareModelAsync(String modelRef, PrepareCallback callback) {
        if (modelRef == null || modelRef.trim().isEmpty()) {
            if (callback != null) {
                callback.onError("Gemma model reference is empty.");
            }
            return;
        }

        String trimmed = modelRef.trim();
        ioExecutor.execute(() -> {
            try {
                File file = prepareModelFromReference(trimmed);
                if (file == null) {
                    throw new IllegalStateException("Could not access the selected model file.");
                }
                if (callback != null) {
                    callback.onSuccess(file.getAbsolutePath());
                }
            } catch (Exception e) {
                if (callback != null) {
                    callback.onError(e.getMessage() == null ? e.toString() : e.getMessage());
                }
            }
        });
    }

    private void initializeIfNeeded() throws Exception {
        if (conversation != null) {
            return;
        }

        File modelFile = resolveModelFile();
        if (modelFile == null) {
            lastStatusMessage = "Gemma model file not found on the device.";
            throw new IllegalStateException(lastStatusMessage);
        }
        resolvedModelPath = modelFile.getAbsolutePath();

        // Basic preflight so failures are easier to understand.
        long modelBytes = modelFile.length();
        long freeCacheBytes = getAvailableBytes(context.getCacheDir().getAbsolutePath());
        if (modelBytes > 0 && modelBytes < 1_000_000_000L) {
            lastStatusMessage = "Gemma model file looks too small (" + formatMb(modelBytes)
                    + " MB). The copy/download may be incomplete.";
        }
        if (freeCacheBytes > 0 && freeCacheBytes < 750_000_000L) {
            lastStatusMessage = "Low free space in cache dir (" + formatMb(freeCacheBytes)
                    + " MB). Gemma may fail to compile. Free up storage and try again.";
        }

        Backend.CPU cpuBackend = new Backend.CPU();
        EngineConfig engineConfig = new EngineConfig(
                resolvedModelPath,
                cpuBackend,
                cpuBackend,
                cpuBackend,
                null,
                null,
                context.getCacheDir().getAbsolutePath()
        );
        Engine localEngine = new Engine(engineConfig);
        try {
            localEngine.initialize();
        } catch (Exception engineInitError) {
            throw new IllegalStateException(
                    "Failed to initialize Gemma engine.\n"
                            + "Model: " + resolvedModelPath + " (" + formatMb(modelBytes) + " MB)\n"
                            + "Cache free: " + formatMb(freeCacheBytes) + " MB\n\n"
                            + "Details:\n" + (engineInitError.getMessage() == null ? engineInitError.toString() : engineInitError.getMessage()),
                    engineInitError
            );
        }
        Conversation localConversation = localEngine.createConversation(new ConversationConfig());

        engine = localEngine;
        conversation = localConversation;
        lastStatusMessage = "Gemma local model initialized successfully.";
    }

    private long getAvailableBytes(String path) {
        try {
            return new StatFs(path).getAvailableBytes();
        } catch (Exception ignored) {
            return -1L;
        }
    }

    private String formatMb(long bytes) {
        if (bytes < 0) {
            return "unknown";
        }
        return String.valueOf(bytes / (1024L * 1024L));
    }

    private File resolveModelFile() {
        // 1) User-configured model reference from inside the app.
        String modelRef = SehatCareSessionStore.getGemmaModelReference(context);
        if (modelRef != null && !modelRef.trim().isEmpty()) {
            File resolved = resolveFromModelReference(modelRef.trim());
            if (resolved != null) {
                return resolved;
            }
        }

        // 2) App-specific external storage (recommended).
        File appExternalDir = context.getExternalFilesDir("models");
        if (appExternalDir != null) {
            File appModel = new File(appExternalDir, SehatCareConfig.GEMMA_MODEL_FILENAME);
            if (appModel.exists()) {
                return appModel;
            }
        }

        File fallbackTmp = new File(SehatCareConfig.GEMMA_DEVICE_FALLBACK_PATH);
        if (fallbackTmp.exists()) {
            return fallbackTmp;
        }

        File fallbackDownload = new File(SehatCareConfig.GEMMA_DOWNLOAD_FALLBACK_PATH);
        if (fallbackDownload.exists()) {
            return fallbackDownload;
        }

        return null;
    }

    private File resolveFromModelReference(String modelRef) {
        try {
            if (modelRef.startsWith("content://")) {
                // Do not copy on the UI thread during app startup. If the user previously selected a URI,
                // we will only return the already-copied file (if present).
                File modelsDir = context.getExternalFilesDir("models");
                if (modelsDir != null) {
                    File target = new File(modelsDir, SehatCareConfig.GEMMA_MODEL_FILENAME);
                    String copiedFrom = SehatCareSessionStore.getGemmaCopiedFrom(context);
                    if (target.exists() && target.length() > 0 && modelRef.equals(copiedFrom)) {
                        return target;
                    }
                }
                return null;
            }

            File file = new File(modelRef);
            return file.exists() ? file : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private File prepareModelFromReference(String modelRef) throws Exception {
        if (modelRef.startsWith("content://")) {
            return copyContentUriToAppModels(Uri.parse(modelRef));
        }
        File file = new File(modelRef);
        return file.exists() ? file : null;
    }

    private File copyContentUriToAppModels(Uri uri) throws Exception {
        File modelsDir = context.getExternalFilesDir("models");
        if (modelsDir == null) {
            throw new IllegalStateException("External storage is not available on this device.");
        }
        if (!modelsDir.exists() && !modelsDir.mkdirs()) {
            throw new IllegalStateException("Could not create models directory: " + modelsDir.getAbsolutePath());
        }

        File target = new File(modelsDir, SehatCareConfig.GEMMA_MODEL_FILENAME);
        String refString = uri.toString();
        String copiedFrom = SehatCareSessionStore.getGemmaCopiedFrom(context);
        if (target.exists() && target.length() > 0 && refString.equals(copiedFrom)) {
            return target;
        }
        if (target.exists() && !target.delete()) {
            throw new IllegalStateException("Could not replace existing Gemma model at " + target.getAbsolutePath());
        }

        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IllegalStateException("Could not open the selected model file.");
            }
            try (FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[1024 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            }
        }

        SehatCareSessionStore.setGemmaCopiedFrom(context, refString);
        return target.exists() ? target : null;
    }

    private String extractText(Message message) {
        if (message == null || message.getContents() == null) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        List<Content> contents = message.getContents().getContents();
        if (contents == null) {
            return message.toString();
        }

        for (Content content : contents) {
            if (content instanceof Content.Text) {
                if (builder.length() > 0) {
                    builder.append("\n");
                }
                builder.append(((Content.Text) content).getText());
            }
        }

        return builder.length() > 0 ? builder.toString() : message.toString();
    }

    private void closeQuietly(AutoCloseable target) {
        if (target == null) {
            return;
        }

        try {
            target.close();
        } catch (Exception ignored) {
        }
    }
}
