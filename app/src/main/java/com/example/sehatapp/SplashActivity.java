package com.example.sehatapp;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

public class SplashActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Login has been removed from the main user flow; start at Home.
        startActivity(new Intent(SplashActivity.this, HomeActivity.class));
        finish();
    }
}
