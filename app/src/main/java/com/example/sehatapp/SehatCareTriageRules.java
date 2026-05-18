package com.example.sehatapp;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SehatCareTriageRules {
    private static final List<String> SEVERITY_CRITICAL = Arrays.asList(
            "heart attack", "stroke", "paralysis", "diabetes", "hypertension",
            "hepatitis b", "hepatitis c", "hepatitis d", "hepatitis e",
            "aids", "tuberculosis", "malaria", "typhoid", "dengue", "pneumonia"
    );

    private static final List<String> SEVERITY_MODERATE = Arrays.asList(
            "jaundice", "chicken pox", "hepatitis a", "gastroenteritis",
            "bronchial asthma", "hyperthyroidism", "hypothyroidism",
            "urinary tract infection", "dimorphic hemmorhoids(piles)",
            "chronic cholestasis", "drug reaction", "alcoholic hepatitis"
    );

    private static final Map<String, String> DOCTOR_MAP = new HashMap<>();

    static {
        DOCTOR_MAP.put("heart attack", "Cardiologist");
        DOCTOR_MAP.put("hypertension", "Cardiologist");
        DOCTOR_MAP.put("varicose veins", "Cardiologist");
        DOCTOR_MAP.put("diabetes", "Endocrinologist");
        DOCTOR_MAP.put("hypothyroidism", "Endocrinologist");
        DOCTOR_MAP.put("hyperthyroidism", "Endocrinologist");
        DOCTOR_MAP.put("hypoglycemia", "Endocrinologist");
        DOCTOR_MAP.put("dengue", "General Physician or Infectious Disease Specialist");
        DOCTOR_MAP.put("malaria", "General Physician or Infectious Disease Specialist");
        DOCTOR_MAP.put("typhoid", "General Physician or Infectious Disease Specialist");
        DOCTOR_MAP.put("tuberculosis", "Pulmonologist");
        DOCTOR_MAP.put("pneumonia", "Pulmonologist");
        DOCTOR_MAP.put("bronchial asthma", "Pulmonologist");
        DOCTOR_MAP.put("hepatitis a", "Gastroenterologist or Hepatologist");
        DOCTOR_MAP.put("hepatitis b", "Gastroenterologist or Hepatologist");
        DOCTOR_MAP.put("hepatitis c", "Gastroenterologist or Hepatologist");
        DOCTOR_MAP.put("hepatitis d", "Gastroenterologist or Hepatologist");
        DOCTOR_MAP.put("hepatitis e", "Gastroenterologist or Hepatologist");
        DOCTOR_MAP.put("alcoholic hepatitis", "Gastroenterologist or Hepatologist");
        DOCTOR_MAP.put("jaundice", "Gastroenterologist");
        DOCTOR_MAP.put("gastroenteritis", "Gastroenterologist");
        DOCTOR_MAP.put("gerd", "Gastroenterologist");
        DOCTOR_MAP.put("peptic ulcer diseae", "Gastroenterologist");
        DOCTOR_MAP.put("fungal infection", "Dermatologist");
        DOCTOR_MAP.put("acne", "Dermatologist");
        DOCTOR_MAP.put("psoriasis", "Dermatologist");
        DOCTOR_MAP.put("impetigo", "Dermatologist");
        DOCTOR_MAP.put("aids", "Infectious Disease Specialist");
        DOCTOR_MAP.put("paralysis (brain hemorrhage)", "Neurologist");
        DOCTOR_MAP.put("migraine", "Neurologist");
        DOCTOR_MAP.put("cervical spondylosis", "Neurologist");
        DOCTOR_MAP.put("(vertigo) paroymsal  positional vertigo", "Neurologist");
        DOCTOR_MAP.put("arthritis", "Rheumatologist or Orthopedist");
        DOCTOR_MAP.put("osteoarthristis", "Rheumatologist or Orthopedist");
        DOCTOR_MAP.put("urinary tract infection", "Urologist or General Physician");
    }

    private SehatCareTriageRules() {
    }

    public static String getSeverity(String disease) {
        String normalized = disease.toLowerCase(Locale.US);
        for (String item : SEVERITY_CRITICAL) {
            if (normalized.contains(item)) {
                return "Critical";
            }
        }
        for (String item : SEVERITY_MODERATE) {
            if (normalized.contains(item)) {
                return "Moderate";
            }
        }
        return "Mild";
    }

    public static String getAdvice(String severity) {
        if ("Critical".equalsIgnoreCase(severity)) {
            return "Please visit a hospital or emergency room immediately.";
        }
        if ("Moderate".equalsIgnoreCase(severity)) {
            return "Consult a doctor within 24 hours and avoid self-medication.";
        }
        return "Monitor symptoms, rest, stay hydrated, and consult a doctor if symptoms persist or worsen.";
    }

    public static String getDoctor(String disease) {
        String normalized = disease.toLowerCase(Locale.US);
        return DOCTOR_MAP.getOrDefault(normalized, "General Physician");
    }

    public static String getDoctorQuery(String doctor) {
        return doctor + " near me";
    }
}
