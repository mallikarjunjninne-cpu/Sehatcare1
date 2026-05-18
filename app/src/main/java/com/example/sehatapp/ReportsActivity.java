package com.example.sehatapp;

import android.os.Bundle;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class ReportsActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reports);

        RecyclerView recycler = findViewById(R.id.recyclerReports);
        Button clearButton = findViewById(R.id.btnClearReports);

        List<SehatCareReportStore.ReportItem> items = SehatCareReportStore.listLatestFirst(this);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(new ReportsAdapter(items));

        clearButton.setOnClickListener(v -> {
            SehatCareReportStore.clear(this);
            recycler.setAdapter(new ReportsAdapter(SehatCareReportStore.listLatestFirst(this)));
        });
    }
}
