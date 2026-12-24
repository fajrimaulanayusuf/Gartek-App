package com.example.gartek;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.Locale;

public class HomeFragment extends Fragment implements GardenRepository.Listener {

    private GardenRepository repo;
    private boolean isUpdatingUi = false;

    private TextView tvConnectionBadge;
    private TextView tvRawAdcChip;
    private ImageView ivBannerIcon;
    private TextView tvBannerTitle;
    private TextView tvBannerDesc;
    private TextView btnRefreshHome;

    private MaterialCardView cardSoil;
    private MaterialCardView cardTemp;
    private MaterialCardView cardAir;
    private MaterialCardView cardThreshold;

    private TextView tvSoilValue;
    private TextView tvSoilDesc;
    private TextView tvTempValue;
    private TextView tvTempDesc;
    private TextView tvAirValue;
    private TextView tvAirDesc;
    private TextView tvThresholdValue;
    private TextView tvThresholdDesc;

    private MaterialSwitch switchAutoMode;
    private MaterialSwitch switchManualPump;
    private TextView tvPumpBadge;
    private TextView tvManualPumpDesc;
    private MaterialButton btnQuickWater;
    private TextView tvFooterStatus;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repo = GardenRepository.getInstance(requireContext());
        initViews(view);
        setupListeners();
    }

    @Override
    public void onResume() {
        super.onResume();
        repo.addListener(this);
        repo.pollNow();
    }

    @Override
    public void onPause() {
        super.onPause();
        repo.removeListener(this);
    }

    private void initViews(View view) {
        tvConnectionBadge = view.findViewById(R.id.tvConnectionBadge);
        tvRawAdcChip = view.findViewById(R.id.tvRawAdcChip);
        ivBannerIcon = view.findViewById(R.id.ivBannerIcon);
        tvBannerTitle = view.findViewById(R.id.tvBannerTitle);
        tvBannerDesc = view.findViewById(R.id.tvBannerDesc);
        btnRefreshHome = view.findViewById(R.id.btnRefreshHome);

        cardSoil = view.findViewById(R.id.cardSoil);
        cardTemp = view.findViewById(R.id.cardTemp);
        cardAir = view.findViewById(R.id.cardAir);
        cardThreshold = view.findViewById(R.id.cardThreshold);

        tvSoilValue = view.findViewById(R.id.tvSoilValue);
        tvSoilDesc = view.findViewById(R.id.tvSoilDesc);
        tvTempValue = view.findViewById(R.id.tvTempValue);
        tvTempDesc = view.findViewById(R.id.tvTempDesc);
        tvAirValue = view.findViewById(R.id.tvAirValue);
        tvAirDesc = view.findViewById(R.id.tvAirDesc);
        tvThresholdValue = view.findViewById(R.id.tvThresholdValue);
        tvThresholdDesc = view.findViewById(R.id.tvThresholdDesc);

        switchAutoMode = view.findViewById(R.id.switchAutoMode);
        switchManualPump = view.findViewById(R.id.switchManualPump);
        tvPumpBadge = view.findViewById(R.id.tvPumpBadge);
        tvManualPumpDesc = view.findViewById(R.id.tvManualPumpDesc);
        btnQuickWater = view.findViewById(R.id.btnQuickWater);
        tvFooterStatus = view.findViewById(R.id.tvFooterStatus);
    }

    private void setupListeners() {
        tvConnectionBadge.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openSettingsTab();
            }
        });

        btnRefreshHome.setOnClickListener(v -> {
            repo.pollNow();
            String sourceLabel = GardenPrefs.isFirebaseMode(requireContext())
                    ? "Firebase Cloud"
                    : GardenPrefs.getEsp32Ip(requireContext());
            Toast.makeText(requireContext(),
                    "Memperbarui data dari " + sourceLabel + "...",
                    Toast.LENGTH_SHORT).show();
        });

        switchAutoMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingUi) return;
            repo.setAutoMode(isChecked, new Esp32ApiClient.Callback<Void>() {
                @Override
                public void onSuccess(Void result) {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(),
                            isChecked
                                    ? "AUTO MODE aktif (ikuti batas adaptif & henti 50%)"
                                    : "MANUAL MODE aktif (pompa dapat dikendalikan)",
                            Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onError(String message) {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), "Gagal mengubah mode: " + message, Toast.LENGTH_SHORT).show();
                    repo.pollNow();
                }
            });
        });

        switchManualPump.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingUi) return;
            repo.setManualPump(isChecked, new Esp32ApiClient.Callback<Void>() {
                @Override
                public void onSuccess(Void result) {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(),
                            isChecked ? "Pompa dinyalakan secara manual" : "Pompa dimatikan",
                            Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onError(String message) {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), "Gagal kontrol pompa: " + message, Toast.LENGTH_SHORT).show();
                    repo.pollNow();
                }
            });
        });

        btnQuickWater.setOnClickListener(v -> {
            if (repo.getQuickWaterRemaining() > 0) {
                repo.cancelQuickWater();
                Toast.makeText(requireContext(), "Siram cepat dibatalkan, pompa dimatikan.", Toast.LENGTH_SHORT).show();
            } else {
                repo.startQuickWater(30, new Esp32ApiClient.Callback<Void>() {
                    @Override
                    public void onSuccess(Void result) {
                        if (!isAdded()) return;
                        Toast.makeText(requireContext(),
                                "Siram Cepat dimulai selama 30 detik!",
                                Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String message) {
                        if (!isAdded()) return;
                        Toast.makeText(requireContext(), "Gagal memulai siram cepat: " + message, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });

        cardSoil.setOnClickListener(v -> {
            GardenStatus s = repo.getLastStatus();
            if (s == null) {
                showToast("Belum ada data dari sensor LM393 (GPIO 34).");
            } else {
                showToast("Soil Moisture: " + s.soil + "% | Raw ADC: " + s.raw + " (Kering=4095, Basah=1400)");
            }
        });

        cardTemp.setOnClickListener(v -> {
            GardenStatus s = repo.getLastStatus();
            if (s == null) {
                showToast("Belum ada data dari sensor DHT11 (GPIO 4).");
            } else {
                String comp = s.temp >= 32.0 ? " (+5% kompensasi panas aktif)" : " (normal)";
                showToast(String.format(Locale.US, "Suhu Udara: %.1f°C%s", s.temp, comp));
            }
        });

        cardAir.setOnClickListener(v -> {
            GardenStatus s = repo.getLastStatus();
            if (s == null) {
                showToast("Belum ada data kelembapan udara dari DHT11.");
            } else {
                String comp = (s.hum > 0 && s.hum <= 35.0) ? " (+5% kompensasi udara kering)" : " (normal)";
                showToast(String.format(Locale.US, "Kelembapan Udara: %.0f%%%s", s.hum, comp));
            }
        });

        cardThreshold.setOnClickListener(v -> {
            GardenStatus s = repo.getLastStatus();
            if (s == null) {
                showToast("Batas dasar: 35% (+5% suhu ≥ 32°C, +5% udara ≤ 35%). Henti di 50%.");
            } else {
                showToast("Batas aktif saat ini: " + s.threshold + "% (pompa mati saat ≥ 50%).");
            }
        });
    }

    @Override
    public void onStateChanged(GardenStatus status, boolean connected, String errorMessage) {
        if (!isAdded() || getContext() == null) return;
        boolean firebaseMode = GardenPrefs.isFirebaseMode(requireContext());
        String sourceLabel = firebaseMode
                ? "Firebase Cloud"
                : GardenPrefs.getEsp32Ip(requireContext());

        isUpdatingUi = true;
        try {
            if (!connected || status == null) {
                tvConnectionBadge.setText(R.string.status_offline);
                tvConnectionBadge.setBackgroundResource(R.drawable.bg_badge_offline);
                tvConnectionBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_offline_text));

                ivBannerIcon.setImageResource(R.drawable.ic_wifi);
                ivBannerIcon.setColorFilter(ContextCompat.getColor(requireContext(), R.color.badge_offline_text));
                tvBannerTitle.setText(R.string.banner_title_offline);
                tvBannerDesc.setText(errorMessage != null && !errorMessage.isEmpty()
                        ? errorMessage
                        : "Pastikan ESP32 aktif dan terhubung ke " + sourceLabel + ".");

                switchAutoMode.setEnabled(false);
                switchManualPump.setEnabled(false);
                btnQuickWater.setEnabled(false);
                tvManualPumpDesc.setText(R.string.desc_manual_pump_offline);

                tvPumpBadge.setText("OFF");
                tvPumpBadge.setBackgroundResource(R.drawable.bg_badge_offline);
                tvPumpBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));

                tvFooterStatus.setText("Status: Terputus (" + sourceLabel + ") | Uptime: --");
                if (status == null) {
                    tvSoilValue.setText(R.string.val_placeholder);
                    tvTempValue.setText(R.string.val_placeholder);
                    tvAirValue.setText(R.string.val_placeholder);
                    tvRawAdcChip.setText("ADC: ----");
                }
                return;
            }

            tvConnectionBadge.setText(R.string.status_live_connected);
            tvConnectionBadge.setBackgroundResource(R.drawable.bg_badge_live);
            tvConnectionBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_live_text));

            tvRawAdcChip.setText("ADC: " + status.raw);
            tvSoilValue.setText(status.soil + "%");
            tvSoilDesc.setText("Batas siram adaptif: " + status.threshold + "%");
            tvTempValue.setText(String.format(Locale.US, "%.1f°C", status.temp));
            tvTempDesc.setText(status.temp >= 32.0 ? "Panas (+5% batas)" : "Sensor DHT11");
            tvAirValue.setText(Math.round(status.hum) + "%");
            tvAirDesc.setText((status.hum > 0 && status.hum <= 35.0) ? "Kering (+5% batas)" : "Mikroklimat sekitar");
            tvThresholdValue.setText(status.threshold + "%");
            tvThresholdDesc.setText(status.threshold > 35
                    ? "Kompensasi aktif • henti 50%"
                    : "Batas normal • henti 50%");

            if (status.pumpOn) {
                ivBannerIcon.setImageResource(R.drawable.ic_water_drop);
                ivBannerIcon.setColorFilter(ContextCompat.getColor(requireContext(), R.color.sensor_air_icon));
                tvBannerTitle.setText("Pompa Sedang Menyiram");
                tvBannerDesc.setText("Mode " + (status.autoMode ? "AUTO" : "MANUAL")
                        + " aktif • Kelembapan tanah saat ini " + status.soil + "%.");
            } else if (status.soil < status.threshold) {
                ivBannerIcon.setImageResource(R.drawable.ic_info);
                ivBannerIcon.setColorFilter(ContextCompat.getColor(requireContext(), R.color.badge_warning_text));
                tvBannerTitle.setText("Tanah Kering (" + status.soil + "% < " + status.threshold + "%)");
                tvBannerDesc.setText(status.autoMode
                        ? "Auto Mode akan segera mengaktifkan pompa."
                        : "Auto Mode nonaktif. Aktifkan pompa atau Auto Mode.");
            } else {
                ivBannerIcon.setImageResource(R.drawable.ic_check_circle);
                ivBannerIcon.setColorFilter(ContextCompat.getColor(requireContext(), R.color.primary_green));
                tvBannerTitle.setText("Kondisi Tanaman Kangkung Baik");
                tvBannerDesc.setText("Batas siram adaptif " + status.threshold + "% • Henti otomatis di 50%.");
            }

            switchAutoMode.setEnabled(true);
            switchAutoMode.setChecked(status.autoMode);

            switchManualPump.setChecked(status.pumpOn);
            switchManualPump.setEnabled(!status.autoMode);
            btnQuickWater.setEnabled(true);

            tvManualPumpDesc.setText(status.autoMode
                    ? getString(R.string.desc_manual_pump_auto)
                    : getString(R.string.desc_manual_pump_manual));

            if (status.pumpOn) {
                tvPumpBadge.setText("ON");
                tvPumpBadge.setBackgroundResource(R.drawable.bg_badge_live);
                tvPumpBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_live_text));
            } else {
                tvPumpBadge.setText("OFF");
                tvPumpBadge.setBackgroundResource(R.drawable.bg_badge_offline);
                tvPumpBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_offline_text));
            }

            tvFooterStatus.setText("Status: Terhubung (" + sourceLabel + ") | Uptime: " + status.uptimeSec + " detik");
        } finally {
            isUpdatingUi = false;
        }
    }

    @Override
    public void onQuickWaterTick(int secondsRemaining) {
        if (!isAdded()) return;
        if (secondsRemaining > 0) {
            btnQuickWater.setText("Hentikan Siram Cepat (" + secondsRemaining + "s)");
        } else {
            btnQuickWater.setText(R.string.btn_quick_water);
        }
    }

    @Override
    public void onAlert(String message) {
        if (!isAdded()) return;
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    private void showToast(String msg) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }
}
