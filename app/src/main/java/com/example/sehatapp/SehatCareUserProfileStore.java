package com.example.sehatapp;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

public final class SehatCareUserProfileStore {
    private static final String PREFS = "sehatcare_user_profile";
    private static final String KEY_AGE = "age";
    private static final String KEY_GENDER = "gender";
    private static final String KEY_WEIGHT = "weightKg";
    private static final String KEY_HEIGHT = "heightCm";
    private static final String KEY_LOCATION = "location";

    private SehatCareUserProfileStore() {}

    public static final class UserProfile {
        public final int ageYears;
        public final String gender;
        public final float weightKg;
        public final float heightCm;
        public final String location;

        public UserProfile(int ageYears, String gender, float weightKg, float heightCm, String location) {
            this.ageYears = ageYears;
            this.gender = gender == null ? "" : gender.trim();
            this.weightKg = weightKg;
            this.heightCm = heightCm;
            this.location = location == null ? "" : location.trim();
        }

        public boolean isEmpty() {
            return ageYears <= 0
                    && gender.isEmpty()
                    && weightKg <= 0f
                    && heightCm <= 0f
                    && location.isEmpty();
        }
    }

    public static UserProfile load(Context context) {
        SharedPreferences p = prefs(context);
        return new UserProfile(
                p.getInt(KEY_AGE, 0),
                p.getString(KEY_GENDER, ""),
                p.getFloat(KEY_WEIGHT, 0f),
                p.getFloat(KEY_HEIGHT, 0f),
                p.getString(KEY_LOCATION, "")
        );
    }

    public static void save(Context context, UserProfile profile) {
        if (context == null || profile == null) return;
        prefs(context).edit()
                .putInt(KEY_AGE, profile.ageYears)
                .putString(KEY_GENDER, profile.gender)
                .putFloat(KEY_WEIGHT, profile.weightKg)
                .putFloat(KEY_HEIGHT, profile.heightCm)
                .putString(KEY_LOCATION, profile.location)
                .apply();
    }

    /** Builds a single sentence that can be used as extra context for both the classifier and Gemma prompts. */
    public static String toPromptSentence(UserProfile profile) {
        if (profile == null || profile.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("Patient details: ");

        boolean first = true;
        if (profile.ageYears > 0) {
            sb.append(profile.ageYears).append(" years old");
            first = false;
        }
        if (!profile.gender.isEmpty()) {
            if (!first) sb.append(", ");
            sb.append("gender ").append(profile.gender);
            first = false;
        }
        if (profile.weightKg > 0f) {
            if (!first) sb.append(", ");
            sb.append(String.format(Locale.US, "weight %.1f kg", profile.weightKg));
            first = false;
        }
        if (profile.heightCm > 0f) {
            if (!first) sb.append(", ");
            sb.append(String.format(Locale.US, "height %.0f cm", profile.heightCm));
            first = false;
        }
        if (!profile.location.isEmpty()) {
            if (!first) sb.append(", ");
            sb.append("location ").append(profile.location);
        }

        sb.append(".");
        return sb.toString();
    }

    /**
     * Combines symptom text + profile details into one classifier-friendly string.
     * We keep the symptom text first (more important signal) and append the profile sentence at the end.
     */
    public static String buildClassifierInput(Context context, String symptomText) {
        String s = symptomText == null ? "" : symptomText.trim();
        UserProfile profile = load(context);
        String suffix = toPromptSentence(profile);
        if (suffix.isEmpty()) return s;
        if (s.isEmpty()) return suffix;
        return s + " " + suffix;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
