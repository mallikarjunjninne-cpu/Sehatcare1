package com.example.sehatapp;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class ReportsAdapter extends RecyclerView.Adapter<ReportsAdapter.ReportViewHolder> {
    private final List<SehatCareReportStore.ReportItem> items;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());

    public ReportsAdapter(List<SehatCareReportStore.ReportItem> items) {
        this.items = items;
    }

    @NonNull
    @Override
    public ReportViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_report, parent, false);
        return new ReportViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ReportViewHolder holder, int position) {
        SehatCareReportStore.ReportItem item = items.get(position);
        holder.date.setText(dateFormat.format(item.createdAtEpochMs));
        holder.question.setText(item.userQuestion == null || item.userQuestion.isEmpty() ? "(no question)" : item.userQuestion);
        holder.classifier.setText(item.classifierSummary == null || item.classifierSummary.isEmpty()
                ? "Classifier: (none)" : "Classifier:\n" + item.classifierSummary);
        holder.gemma.setText(item.gemmaReply == null || item.gemmaReply.isEmpty()
                ? "Gemma: (none)" : "Gemma:\n" + item.gemmaReply);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ReportViewHolder extends RecyclerView.ViewHolder {
        final TextView date;
        final TextView question;
        final TextView classifier;
        final TextView gemma;

        ReportViewHolder(@NonNull View itemView) {
            super(itemView);
            date = itemView.findViewById(R.id.tvReportDate);
            question = itemView.findViewById(R.id.tvReportQuestion);
            classifier = itemView.findViewById(R.id.tvReportClassifier);
            gemma = itemView.findViewById(R.id.tvReportGemma);
        }
    }
}

