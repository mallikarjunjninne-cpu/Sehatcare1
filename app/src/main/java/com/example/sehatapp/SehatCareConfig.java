package com.example.sehatapp;

public final class SehatCareConfig {
    public static final String API_BASE_URL = "http://10.0.2.2:8000";
    public static final String GEMMA_MODEL_FILENAME = "gemma-4-E2B-it.litertlm";
    public static final String GEMMA_DEVICE_FALLBACK_PATH = "/data/local/tmp/llm/" + GEMMA_MODEL_FILENAME;
    public static final String GEMMA_DOWNLOAD_FALLBACK_PATH = "/sdcard/Download/" + GEMMA_MODEL_FILENAME;

    private SehatCareConfig() {
    }

    public static String predictUrl() {
        return API_BASE_URL + "/predict";
    }
}
