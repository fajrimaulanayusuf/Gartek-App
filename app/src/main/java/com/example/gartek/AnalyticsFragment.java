package com.example.gartek;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AnalyticsFragment extends Fragment implements GardenRepository.Listener {

    private GardenRepository repo;
    private ChipGroup chipGroupAnalyticsFilter;
    private TextView tvTotalCycles;
    private TextView tvTotalDuration;
    private TextView tvChartSubtitle;
    private LinearLayout chartContainer;
    private LinearLayout logListContainer;
    private MaterialButton btnExportReport;
    private MaterialButton btnClearLogs;

    private int selectedDays = 1;
    private List<PumpLogDbHelper.PumpLogEntry> currentLogs;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_analytics, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repo = GardenRepository.getInstance(requireContext());

        chipGroupAnalyticsFilter = view.findViewById(R.id.chipGroupAnalyticsFilter);
        tvTotalCycles = view.findViewById(R.id.tvTotalCycles);
        tvTotalDuration = view.findViewById(R.id.tvTotalDuration);
        tvChartSubtitle = view.findViewById(R.id.tvChartSubtitle);
        chartContainer = view.findViewById(R.id.chartContainer);
        logListContainer = view.findViewById(R.id.logListContainer);
        btnExportReport = view.findViewById(R.id.btnExportReport);
        btnClearLogs = view.findViewById(R.id.btnClearLogs);

        chipGroupAnalyticsFilter.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipToday) {
                selectedDays = 1;
            } else if (id == R.id.chipWeek) {
                selectedDays = 7;
            } else {
                selectedDays = 30;
            }
            refreshData();
        });

        btnExportReport.setOnClickListener(v -> exportCsv());
        btnClearLogs.setOnClickListener(v -> {
            repo.getDbHelper().clearAll();
            refreshData();
            Toast.makeText(requireContext(), "Riwayat lokal berhasil dihapus.", Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        repo.addListener(this);
        refreshData();
    }

    @Override
    public void onPause() {
        super.onPause();
        repo.removeListener(this);
    }

    private void refreshData() {
        if (!isAdded() || getContext() == null) return;

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (selectedDays > 1) {
            cal.add(Calendar.DAY_OF_YEAR, -(selectedDays - 1));
        }

        currentLogs = repo.getDbHelper().getLogsSince(cal.getTimeInMillis());
        int totalCycles = currentLogs.size();
        int totalSec = 0;
        for (PumpLogDbHelper.PumpLogEntry e : currentLogs) {
            totalSec += e.durationSec;
        }

        tvTotalCycles.setText(totalCycles + " Kali");
        tvTotalDuration.setText(formatDuration(totalSec));

        renderChart();
        renderLogs();
    }

    private void renderChart() {
        chartContainer.removeAllViews();
        Map<String, Integer> dailyAvg = repo.getDbHelper().getDailyAverageSoil();
        SimpleDateFormat dayLabelFmt = new SimpleDateFormat("EEE", new Locale("id", "ID"));

        int sum = 0;
        int count = 0;
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -6);

        for (int i = 0; i < 7; i++) {
            long ts = cal.getTimeInMillis();
            String key = PumpLogDbHelper.formatDayKey(ts);
            Integer val = dailyAvg.get(key);
            boolean isToday = (i == 6);

            if (val != null) {
                sum += val;
                count++;
            }

            LinearLayout col = new LinearLayout(requireContext());
            col.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);

            TextView tvVal = new TextView(requireContext());
            tvVal.setText(val != null ? (val + "%") : "-");
            tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tvVal.setTextColor(ContextCompat.getColor(requireContext(),
                    isToday ? R.color.primary_green : R.color.text_muted));
            if (isToday) tvVal.setTypeface(null, Typeface.BOLD);
            col.addView(tvVal);

            int barHeightDp = val != null ? Math.max(8, val) : 6;
            View bar = new View(requireContext());
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(16), dp(barHeightDp));
            barLp.topMargin = dp(4);
            bar.setLayoutParams(barLp);
            bar.setBackgroundResource(isToday && val != null
                    ? R.drawable.bg_chart_bar_active
                    : R.drawable.bg_chart_bar_light);
            if (val == null) bar.setAlpha(0.35f);
            col.addView(bar);

            TextView tvDay = new TextView(requireContext());
            LinearLayout.LayoutParams dayLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dayLp.topMargin = dp(6);
            tvDay.setLayoutParams(dayLp);
            tvDay.setText(isToday ? "Kini" : dayLabelFmt.format(new Date(ts)));
            tvDay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvDay.setTextColor(ContextCompat.getColor(requireContext(),
                    isToday ? R.color.primary_green : R.color.text_secondary));
            if (isToday) tvDay.setTypeface(null, Typeface.BOLD);
            col.addView(tvDay);

            chartContainer.addView(col);
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }

        if (count > 0) {
            int avg = Math.round((float) sum / count);
            tvChartSubtitle.setText("Rata-rata " + avg + "% dari " + count + " hari terekam");
        } else {
            tvChartSubtitle.setText(R.string.chart_soil_subtitle);
        }
    }

    private void renderLogs() {
        logListContainer.removeAllViews();
        if (currentLogs == null || currentLogs.isEmpty()) {
            MaterialCardView emptyCard = createCard();
            TextView tvEmpty = new TextView(requireContext());
            tvEmpty.setPadding(dp(16), dp(18), dp(16), dp(18));
            tvEmpty.setText(R.string.log_empty_message);
            tvEmpty.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            tvEmpty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvEmpty.setGravity(Gravity.CENTER);
            emptyCard.addView(tvEmpty);
            logListContainer.addView(emptyCard);
            return;
        }

        SimpleDateFormat fmt = new SimpleDateFormat("dd MMM • HH:mm:ss", new Locale("id", "ID"));
        for (PumpLogDbHelper.PumpLogEntry entry : currentLogs) {
            MaterialCardView card = createCard();
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16), dp(14), dp(16), dp(14));

            TextView tvTitle = new TextView(requireContext());
            tvTitle.setText("Penyiraman " + entry.mode + " (" + entry.durationSec + " detik)");
            tvTitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tvTitle.setTypeface(null, Typeface.BOLD);
            row.addView(tvTitle);

            TextView tvTime = new TextView(requireContext());
            tvTime.setText(fmt.format(new Date(entry.timestampMs)) + " WIB");
            tvTime.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_green));
            tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            row.addView(tvTime);

            TextView tvDetail = new TextView(requireContext());
            tvDetail.setText(String.format(Locale.US,
                    "Tanah: %d%% → %d%% (batas %d%%) • Suhu: %.1f°C • Udara: %.0f%%",
                    entry.soilBefore, entry.soilAfter, entry.threshold, entry.temp, entry.hum));
            tvDetail.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            tvDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(4);
            tvDetail.setLayoutParams(dlp);
            row.addView(tvDetail);

            card.addView(row);
            logListContainer.addView(card);
        }
    }

    private void exportCsv() {
        if (currentLogs == null || currentLogs.isEmpty()) {
            Toast.makeText(requireContext(), "Belum ada data log untuk diekspor.", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder csv = new StringBuilder();
        csv.append("Waktu,Mode,Durasi_Detik,Tanah_Awal_Pct,Tanah_Akhir_Pct,Batas_Pct,Suhu_C,Udara_Pct\n");
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        for (PumpLogDbHelper.PumpLogEntry e : currentLogs) {
            csv.append(iso.format(new Date(e.timestampMs))).append(',')
                    .append(e.mode).append(',')
                    .append(e.durationSec).append(',')
                    .append(e.soilBefore).append(',')
                    .append(e.soilAfter).append(',')
                    .append(e.threshold).append(',')
                    .append(String.format(Locale.US, "%.1f", e.temp)).append(',')
                    .append(String.format(Locale.US, "%.1f", e.hum)).append('\n');
        }

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Riwayat Penyiraman Gartek (CSV)");
        sendIntent.putExtra(Intent.EXTRA_TEXT, csv.toString());
        startActivity(Intent.createChooser(sendIntent, "Bagikan / Simpan CSV Riwayat"));
    }

    private MaterialCardView createCard() {
        MaterialCardView card = new MaterialCardView(requireContext());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        card.setRadius(dp(16));
        card.setCardElevation(dp(1));
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ContextCompat.getColor(requireContext(), R.color.card_stroke));
        card.setCardBackgroundColor(ContextCompat.getColor(requireContext(), R.color.card_bg));
        return card;
    }

    private String formatDuration(int totalSeconds) {
        if (totalSeconds < 60) {
            return totalSeconds + " dtk";
        }
        int min = totalSeconds / 60;
        int sec = totalSeconds % 60;
        return sec == 0 ? (min + " mnt") : (min + "m " + sec + "s");
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    @Override
    public void onStateChanged(GardenStatus status, boolean connected, String errorMessage) {
    }

    @Override
    public void onQuickWaterTick(int secondsRemaining) {
    }

    @Override
    public void onAlert(String message) {
        if (isAdded() && message != null && message.contains("BERHENTI")) {
            refreshData();
        }
    }
}
