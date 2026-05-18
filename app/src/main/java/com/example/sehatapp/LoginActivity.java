package com.example.sehatapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class LoginActivity extends AppCompatActivity {

    Button btnLogin;
    TextView tvSignup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        btnLogin = findViewById(R.id.btnLogin);
        tvSignup = findViewById(R.id.tvSignup);

        btnLogin.setOnClickListener(v -> {
            Toast.makeText(LoginActivity.this, "Login clicked", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(LoginActivity.this, HomeActivity.class));
        });

        tvSignup.setOnClickListener(v -> {
            Toast.makeText(LoginActivity.this, "Signup clicked", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(LoginActivity.this, SignupActivity.class));
        });
    }
}