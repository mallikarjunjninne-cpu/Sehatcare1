package com.example.sehatapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomnavigation.BottomNavigationView;

public class HomeActivity extends AppCompatActivity {

    LinearLayout cardChatBot, cardSymptoms, cardReports, cardEmergency;
    BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        cardChatBot = findViewById(R.id.cardChatBot);
        cardSymptoms = findViewById(R.id.cardSymptoms);
        cardReports = findViewById(R.id.cardReports);
        cardEmergency = findViewById(R.id.cardEmergency);
        bottomNav = findViewById(R.id.bottomNavigation);

        cardChatBot.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, ChatbotActivity.class)));

        cardSymptoms.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, SymptomCheckerActivity.class)));

        cardReports.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, ReportsActivity.class)));

        cardEmergency.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, EmergencyActivity.class)));

        bottomNav.setSelectedItemId(R.id.nav_home);

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();

            if (id == R.id.nav_home) {
                return true;
            } else if (id == R.id.nav_chat) {
                startActivity(new Intent(HomeActivity.this, ChatbotActivity.class));
                return true;
            } else if (id == R.id.nav_reports) {
                startActivity(new Intent(HomeActivity.this, ReportsActivity.class));
                return true;
            } else if (id == R.id.nav_profile) {
                startActivity(new Intent(HomeActivity.this, ProfileActivity.class));
                return true;
            }

            return false;
        });
    }
}