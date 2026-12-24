package com.example.gartek;

import android.app.TimePickerDialog;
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
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;
import java.util.Locale;

public class ScheduleFragment extends Fragment {

    private static final String[] DAY_LETTERS = {"S", "S", "R", "K", "J", "S", "M"};

    private PumpLogDbHelper dbHelper;
    private MaterialButton btnAddSchedule;
    private TextView tvScheduleSummaryTitle;
    private TextView tvScheduleSummaryDesc;
    private LinearLayout scheduleListContainer;
    private MaterialSwitch switchHolidayMode;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_schedule, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        dbHelper = GardenRepository.getInstance(requireContext()).getDbHelper();

        btnAddSchedule = view.findViewById(R.id.btnAddSchedule);
        tvScheduleSummaryTitle = view.findViewById(R.id.tvScheduleSummaryTitle);
        tvScheduleSummaryDesc = view.findViewById(R.id.tvScheduleSummaryDesc);
        scheduleListContainer = view.findViewById(R.id.scheduleListContainer);
        switchHolidayMode = view.findViewById(R.id.switchHolidayMode);

        switchHolidayMode.setChecked(
                GardenPrefs.getScheduleFlag(requireContext(), GardenPrefs.KEY_SCHED_HOLIDAY, false));

        btnAddSchedule.setOnClickListener(v -> showScheduleDialog(null));

        switchHolidayMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            GardenPrefs.setScheduleFlag(requireContext(), GardenPrefs.KEY_SCHED_HOLIDAY, isChecked);
            Toast.makeText(requireContext(),
                    "Proteksi Hujan/Libur: " + (isChecked ? "Aktif (tunda jika tanah ≥ 50%)" : "Nonaktif"),
                    Toast.LENGTH_SHORT).show();
        });

        renderSchedules();
    }

    @Override
    public void onResume() {
        super.onResume();
        renderSchedules();
    }

    private void renderSchedules() {
        if (!isAdded() || getContext() == null) return;
        List<ScheduleItem> items = dbHelper.getAllSchedules();
        scheduleListContainer.removeAllViews();

        for (ScheduleItem item : items) {
            scheduleListContainer.addView(buildScheduleCard(item));
        }

        updateSummaryCount(items);

        if (items.isEmpty()) {
            MaterialCardView emptyCard = createCard();
            TextView tvEmpty = new TextView(requireContext());
            tvEmpty.setPadding(dp(16), dp(20), dp(16), dp(20));
            tvEmpty.setGravity(Gravity.CENTER);
            tvEmpty.setText("Belum ada jadwal. Tekan \"+ Tambah Jadwal\" untuk membuat jadwal baru.");
            tvEmpty.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            tvEmpty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            emptyCard.addView(tvEmpty);
            scheduleListContainer.addView(emptyCard);
        }
    }

    private void updateSummaryCount() {
        updateSummaryCount(dbHelper.getAllSchedules());
    }

    private void updateSummaryCount(List<ScheduleItem> items) {
        int activeCount = 0;
        for (ScheduleItem item : items) {
            if (item.enabled) activeCount++;
        }
        tvScheduleSummaryTitle.setText(activeCount + " Jadwal Aktif");
        tvScheduleSummaryDesc.setText(
                "Tersimpan lokal di HP. Otomatis memicu pompa saat aplikasi terhubung ke ESP32. Ketuk kartu untuk ubah atau hapus.");
    }

    private MaterialCardView buildScheduleCard(ScheduleItem item) {
        MaterialCardView card = createCard();
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> showScheduleDialog(item));

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout topRow = new LinearLayout(requireContext());
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout timeWrap = new LinearLayout(requireContext());
        timeWrap.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeWrap.setOrientation(LinearLayout.HORIZONTAL);
        timeWrap.setGravity(Gravity.BOTTOM);

        TextView tvTime = new TextView(requireContext());
        tvTime.setText(item.getFormattedTime());
        tvTime.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
        tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        tvTime.setTypeface(null, Typeface.BOLD);
        timeWrap.addView(tvTime);

        TextView tvWib = new TextView(requireContext());
        tvWib.setText("WIB");
        tvWib.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
        tvWib.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvWib.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams wibLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wibLp.setMarginStart(dp(6));
        wibLp.bottomMargin = dp(4);
        tvWib.setLayoutParams(wibLp);
        timeWrap.addView(tvWib);

        topRow.addView(timeWrap);

        MaterialSwitch sw = new MaterialSwitch(requireContext());
        sw.setChecked(item.enabled);
        sw.setThumbTintList(ContextCompat.getColorStateList(requireContext(), R.color.switch_thumb_color));
        sw.setTrackTintList(ContextCompat.getColorStateList(requireContext(), R.color.switch_track_color));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            dbHelper.setScheduleEnabled(item.id, isChecked);
            updateSummaryCount();
            Toast.makeText(requireContext(),
                    item.label + " (" + item.getFormattedTime() + "): " + (isChecked ? "Aktif" : "Nonaktif"),
                    Toast.LENGTH_SHORT).show();
        });
        topRow.addView(sw);
        content.addView(topRow);

        TextView tvLabel = new TextView(requireContext());
        tvLabel.setText(item.label);
        tvLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
        tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvLabel.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = dp(6);
        tvLabel.setLayoutParams(labelLp);
        content.addView(tvLabel);

        TextView tvTag = new TextView(requireContext());
        tvTag.setText("Kangkung Darat • " + item.durationSec + " Detik");
        tvTag.setBackgroundResource(R.drawable.bg_badge_live);
        tvTag.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_green));
        tvTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvTag.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagLp.topMargin = dp(6);
        tvTag.setLayoutParams(tagLp);
        content.addView(tvTag);

        LinearLayout daysRow = new LinearLayout(requireContext());
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        daysRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams daysLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        daysLp.topMargin = dp(12);
        daysRow.setLayoutParams(daysLp);

        for (int i = 0; i < 7; i++) {
            boolean active = item.isDayActive(i);
            TextView tvDay = new TextView(requireContext());
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(26), dp(26));
            if (i > 0) dlp.setMarginStart(dp(8));
            tvDay.setLayoutParams(dlp);
            tvDay.setGravity(Gravity.CENTER);
            tvDay.setText(DAY_LETTERS[i]);
            tvDay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvDay.setBackgroundResource(active ? R.drawable.bg_day_active : R.drawable.bg_day_inactive);
            tvDay.setTextColor(ContextCompat.getColor(requireContext(),
                    active ? R.color.white : R.color.text_secondary));
            if (active) tvDay.setTypeface(null, Typeface.BOLD);
            daysRow.addView(tvDay);
        }
        content.addView(daysRow);

        card.addView(content);
        return card;
    }

    private void showScheduleDialog(@Nullable ScheduleItem existing) {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_schedule_editor, null, false);

        TextInputEditText etLabel = dialogView.findViewById(R.id.etScheduleLabel);
        MaterialButton btnPickTime = dialogView.findViewById(R.id.btnPickTime);
        TextInputEditText etDuration = dialogView.findViewById(R.id.etScheduleDuration);

        int[] dayChipIds = {
                R.id.chipDayMon, R.id.chipDayTue, R.id.chipDayWed,
                R.id.chipDayThu, R.id.chipDayFri, R.id.chipDaySat, R.id.chipDaySun
        };
        Chip[] dayChips = new Chip[7];
        for (int i = 0; i < 7; i++) {
            dayChips[i] = dialogView.findViewById(dayChipIds[i]);
        }

        final int[] selectedTime = {
                existing != null ? existing.hour : 7,
                existing != null ? existing.minute : 0
        };

        if (existing != null) {
            etLabel.setText(existing.label);
            etDuration.setText(String.valueOf(existing.durationSec));
            for (int i = 0; i < 7; i++) {
                dayChips[i].setChecked(existing.isDayActive(i));
            }
        }
        btnPickTime.setText(String.format(Locale.US, "%02d:%02d WIB", selectedTime[0], selectedTime[1]));

        btnPickTime.setOnClickListener(v -> {
            TimePickerDialog picker = new TimePickerDialog(
                    requireContext(),
                    (view, hourOfDay, minute) -> {
                        selectedTime[0] = hourOfDay;
                        selectedTime[1] = minute;
                        btnPickTime.setText(String.format(Locale.US, "%02d:%02d WIB", hourOfDay, minute));
                    },
                    selectedTime[0],
                    selectedTime[1],
                    true
            );
            picker.show();
        });

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(existing == null ? "Tambah Jadwal Penyiraman" : "Ubah Jadwal Penyiraman")
                .setView(dialogView)
                .setPositiveButton("Simpan", null)
                .setNegativeButton("Batal", null);

        if (existing != null) {
            builder.setNeutralButton("Hapus", (dialog, which) -> {
                dbHelper.deleteSchedule(existing.id);
                renderSchedules();
                Toast.makeText(requireContext(), "Jadwal dihapus.", Toast.LENGTH_SHORT).show();
            });
        }

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String label = etLabel.getText() != null ? etLabel.getText().toString().trim() : "";
            if (label.isEmpty()) {
                label = "Penyiraman Kangkung";
            }

            String durText = etDuration.getText() != null ? etDuration.getText().toString().trim() : "";
            int durationSec;
            try {
                durationSec = Integer.parseInt(durText);
            } catch (NumberFormatException e) {
                Toast.makeText(requireContext(), "Durasi harus berupa angka (5–600 detik).", Toast.LENGTH_SHORT).show();
                return;
            }
            if (durationSec < 5 || durationSec > 600) {
                Toast.makeText(requireContext(), "Durasi harus di antara 5 sampai 600 detik.", Toast.LENGTH_SHORT).show();
                return;
            }

            int daysMask = 0;
            for (int i = 0; i < 7; i++) {
                if (dayChips[i].isChecked()) {
                    daysMask |= (1 << i);
                }
            }
            if (daysMask == 0) {
                Toast.makeText(requireContext(), "Pilih minimal satu hari aktif.", Toast.LENGTH_SHORT).show();
                return;
            }

            if (existing == null) {
                dbHelper.insertSchedule(label, selectedTime[0], selectedTime[1], durationSec, daysMask, true);
                Toast.makeText(requireContext(),
                        "Jadwal \"" + label + "\" ditambahkan.", Toast.LENGTH_SHORT).show();
            } else {
                dbHelper.updateSchedule(existing.id, label, selectedTime[0], selectedTime[1],
                        durationSec, daysMask, existing.enabled);
                Toast.makeText(requireContext(),
                        "Jadwal \"" + label + "\" diperbarui.", Toast.LENGTH_SHORT).show();
            }

            renderSchedules();
            dialog.dismiss();
        }));
        dialog.show();
    }

    private MaterialCardView createCard() {
        MaterialCardView card = new MaterialCardView(requireContext());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        card.setRadius(dp(18));
        card.setCardElevation(dp(1));
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ContextCompat.getColor(requireContext(), R.color.card_stroke));
        card.setCardBackgroundColor(ContextCompat.getColor(requireContext(), R.color.card_bg));
        return card;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
