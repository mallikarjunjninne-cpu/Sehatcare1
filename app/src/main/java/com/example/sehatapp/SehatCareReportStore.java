package com.example.sehatapp;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SehatCareReportStore {
    private static final String PREFS = "sehatcare_reports";
    private static final String KEY_REPORTS = "reports.json";
    private static final int MAX_REPORTS = 50;

    private SehatCareReportStore() {}

    public static final class ReportItem {
        public final long createdAtEpochMs;
        public final String userQuestion;
        public final String attachmentSummary;
        public final String classifierSummary;
        public final String gemmaReply;

        public ReportItem(long createdAtEpochMs,
                          String userQuestion,
                          String attachmentSummary,
                          String classifierSummary,
                          String gemmaReply) {
            this.createdAtEpochMs = createdAtEpochMs;
            this.userQuestion = userQuestion == null ? "" : userQuestion;
            this.attachmentSummary = attachmentSummary == null ? "" : attachmentSummary;
            this.classifierSummary = classifierSummary == null ? "" : classifierSummary;
            this.gemmaReply = gemmaReply == null ? "" : gemmaReply;
        }
    }

    public static void add(Context context, ReportItem item) {
        if (context == null || item == null) return;
        SharedPreferences p = prefs(context);
        String raw = p.getString(KEY_REPORTS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            JSONObject obj = new JSONObject();
            obj.put("createdAt", item.createdAtEpochMs);
            obj.put("q", item.userQuestion);
            obj.put("attach", item.attachmentSummary);
            obj.put("classifier", item.classifierSummary);
            obj.put("gemma", item.gemmaReply);
            arr.put(obj);

            // Keep only last MAX_REPORTS
            JSONArray trimmed = new JSONArray();
            int start = Math.max(0, arr.length() - MAX_REPORTS);
            for (int i = start; i < arr.length(); i++) {
                trimmed.put(arr.getJSONObject(i));
            }
            p.edit().putString(KEY_REPORTS, trimmed.toString()).apply();
        } catch (Exception e) {
            // If corrupted, reset store with the single entry
            JSONArray arr = new JSONArray();
            try {
                JSONObject obj = new JSONObject();
                obj.put("createdAt", item.createdAtEpochMs);
                obj.put("q", item.userQuestion);
                obj.put("attach", item.attachmentSummary);
                obj.put("classifier", item.classifierSummary);
                obj.put("gemma", item.gemmaReply);
                arr.put(obj);
            } catch (Exception ignored) {}
            p.edit().putString(KEY_REPORTS, arr.toString()).apply();
        }
    }

    public static List<ReportItem> listLatestFirst(Context context) {
        if (context == null) return Collections.emptyList();
        String raw = prefs(context).getString(KEY_REPORTS, "[]");
        List<ReportItem> items = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject obj = arr.getJSONObject(i);
                items.add(new ReportItem(
                        obj.optLong("createdAt", 0L),
                        obj.optString("q", ""),
                        obj.optString("attach", ""),
                        obj.optString("classifier", ""),
                        obj.optString("gemma", "")
                ));
            }
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
        return items;
    }

    public static void clear(Context context) {
        if (context == null) return;
        prefs(context).edit().putString(KEY_REPORTS, "[]").apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}

