package com.example.gartek;

import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Locale;

public class SettingsFragment extends Fragment implements GardenRepository.Listener {

    private GardenRepository repo;

    private TextView tvSettingsDeviceStatus;
    private TextView tvSettingsOnlineBadge;
    private TextView tvCurrentThresholdBadge;
    private ChipGroup chipGroupConnMode;
    private LinearLayout layoutFirebaseConfig;
    private LinearLayout layoutLocalConfig;
    private TextInputEditText etFirebaseUrl;
    private TextInputEditText etEsp32Ip;
    private TextInputEditText etWifiSsid;
    private MaterialButton btnTestConnection;
    private View btnSetThresholdMin;
    private View btnSetThresholdMax;
    private MaterialSwitch switchNotifDry;
    private MaterialSwitch switchNotifPump;
    private MaterialSwitch switchDarkMode;
    private MaterialButton btnCheckUpdate;
    private MaterialButton btnSaveSettings;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repo = GardenRepository.getInstance(requireContext());

        initViews(view);
        loadSavedValues();
        setupDarkMode();
        setupListeners();
    }

    @Override
    public void onResume() {
        super.onResume();
        repo.addListener(this);
    }

    @Override
    public void onPause() {
        super.onPause();
        repo.removeListener(this);
    }

    private void initViews(View view) {
        tvSettingsDeviceStatus = view.findViewById(R.id.tvSettingsDeviceStatus);
        tvSettingsOnlineBadge = view.findViewById(R.id.tvSettingsOnlineBadge);
        tvCurrentThresholdBadge = view.findViewById(R.id.tvCurrentThresholdBadge);
        chipGroupConnMode = view.findViewById(R.id.chipGroupConnMode);
        layoutFirebaseConfig = view.findViewById(R.id.layoutFirebaseConfig);
        layoutLocalConfig = view.findViewById(R.id.layoutLocalConfig);
        etFirebaseUrl = view.findViewById(R.id.etFirebaseUrl);
        etEsp32Ip = view.findViewById(R.id.etEsp32Ip);
        etWifiSsid = view.findViewById(R.id.etWifiSsid);
        btnTestConnection = view.findViewById(R.id.btnTestConnection);
        btnSetThresholdMin = view.findViewById(R.id.btnSetThresholdMin);
        btnSetThresholdMax = view.findViewById(R.id.btnSetThresholdMax);
        switchNotifDry = view.findViewById(R.id.switchNotifDry);
        switchNotifPump = view.findViewById(R.id.switchNotifPump);
        switchDarkMode = view.findViewById(R.id.switchDarkMode);
        btnCheckUpdate = view.findViewById(R.id.btnCheckUpdate);
        btnSaveSettings = view.findViewById(R.id.btnSaveSettings);
    }

    private void loadSavedValues() {
        boolean firebaseMode = GardenPrefs.isFirebaseMode(requireContext());
        chipGroupConnMode.check(firebaseMode ? R.id.chipModeFirebase : R.id.chipModeLocal);
        updateModeVisibility(firebaseMode);

        etFirebaseUrl.setText(GardenPrefs.getFirebaseUrl(requireContext()));
        etEsp32Ip.setText(GardenPrefs.getEsp32Ip(requireContext()));
        etWifiSsid.setText(GardenPrefs.getWifiSsid(requireContext()));
        switchNotifDry.setChecked(GardenPrefs.isNotifDryEnabled(requireContext()));
        switchNotifPump.setChecked(GardenPrefs.isNotifPumpEnabled(requireContext()));
    }

    private void updateModeVisibility(boolean firebaseMode) {
        layoutFirebaseConfig.setVisibility(firebaseMode ? View.VISIBLE : View.GONE);
        layoutLocalConfig.setVisibility(firebaseMode ? View.GONE : View.VISIBLE);
    }

    private void setupDarkMode() {
        int currentNightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean isCurrentlyDark = (currentNightMode == Configuration.UI_MODE_NIGHT_YES);
        switchDarkMode.setChecked(isCurrentlyDark);

        switchDarkMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked == isCurrentlyDark) return;
            GardenPrefs.setDarkMode(requireContext(), isChecked);
            AppCompatDelegate.setDefaultNightMode(
                    isChecked ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        });
    }

    private void setupListeners() {
        chipGroupConnMode.setOnCheckedStateChangeListener((group, checkedIds) -> {
            boolean isFirebase = checkedIds.isEmpty() || checkedIds.get(0) == R.id.chipModeFirebase;
            updateModeVisibility(isFirebase);
        });

        btnTestConnection.setOnClickListener(v -> {
            boolean firebaseSelected = chipGroupConnMode.getCheckedChipId() == R.id.chipModeFirebase;
            String rawTarget = firebaseSelected
                    ? (etFirebaseUrl.getText() != null ? etFirebaseUrl.getText().toString() : "")
                    : (etEsp32Ip.getText() != null ? etEsp32Ip.getText().toString() : "");
            String target = firebaseSelected
                    ? Esp32ApiClient.normalizeFirebaseUrl(rawTarget)
                    : Esp32ApiClient.normalizeIp(rawTarget);

            if (target.isEmpty()) {
                Toast.makeText(requireContext(),
                        firebaseSelected ? "Masukkan URL Firebase terlebih dahulu." : "Masukkan alamat IP ESP32 terlebih dahulu.",
                        Toast.LENGTH_SHORT).show();
                return;
            }

            btnTestConnection.setEnabled(false);
            btnTestConnection.setText("Menguji koneksi...");
            repo.testConnection(firebaseSelected, target, new Esp32ApiClient.Callback<GardenStatus>() {
                @Override
                public void onSuccess(GardenStatus result) {
                    if (!isAdded()) return;
                    btnTestConnection.setEnabled(true);
                    btnTestConnection.setText(R.string.btn_test_connection);
                    Toast.makeText(requireContext(),
                            String.format(Locale.US,
                                    "Berhasil terhubung! Tanah: %d%% | Suhu: %.1f°C | Uptime: %ds",
                                    result.soil, result.temp, result.uptimeSec),
                            Toast.LENGTH_LONG).show();
                }

                @Override
                public void onError(String message) {
                    if (!isAdded()) return;
                    btnTestConnection.setEnabled(true);
                    btnTestConnection.setText(R.string.btn_test_connection);
                    Toast.makeText(requireContext(),
                            "Gagal terhubung (" + message + ")",
                            Toast.LENGTH_LONG).show();
                }
            });
        });

        btnSetThresholdMin.setOnClickListener(v ->
                Toast.makeText(requireContext(),
                        "Diatur di firmware ESP32: dasar 35%, +5% jika suhu ≥ 32°C, +5% jika udara ≤ 35%.",
                        Toast.LENGTH_LONG).show());

        btnSetThresholdMax.setOnClickListener(v ->
                Toast.makeText(requireContext(),
                        "Diatur di firmware ESP32: pompa otomatis berhenti saat kelembapan tanah ≥ 50%.",
                        Toast.LENGTH_LONG).show());

        switchNotifDry.setOnCheckedChangeListener((buttonView, isChecked) -> {
            GardenPrefs.setNotifDryEnabled(requireContext(), isChecked);
            Toast.makeText(requireContext(),
                    isChecked ? "Peringatan tanah kering aktif" : "Peringatan tanah kering nonaktif",
                    Toast.LENGTH_SHORT).show();
        });

        switchNotifPump.setOnCheckedChangeListener((buttonView, isChecked) -> {
            GardenPrefs.setNotifPumpEnabled(requireContext(), isChecked);
            Toast.makeText(requireContext(),
                    isChecked ? "Notifikasi status pompa aktif" : "Notifikasi status pompa nonaktif",
                    Toast.LENGTH_SHORT).show();
        });

        btnCheckUpdate.setOnClickListener(v -> {
            Toast.makeText(requireContext(), "Mengecek versi terbaru di GitHub...", Toast.LENGTH_SHORT).show();
            AppUpdateChecker.checkForUpdate(requireActivity(), true);
        });

        btnSaveSettings.setOnClickListener(v -> {
            boolean firebaseSelected = chipGroupConnMode.getCheckedChipId() == R.id.chipModeFirebase;
            if (firebaseSelected) {
                String rawUrl = etFirebaseUrl.getText() != null ? etFirebaseUrl.getText().toString() : "";
                String normalized = Esp32ApiClient.normalizeFirebaseUrl(rawUrl);
                if (normalized.isEmpty()) {
                    Toast.makeText(requireContext(), "URL Firebase tidak boleh kosong.", Toast.LENGTH_SHORT).show();
                    return;
                }
                GardenPrefs.setConnectionMode(requireContext(), GardenPrefs.MODE_FIREBASE);
                GardenPrefs.setFirebaseUrl(requireContext(), normalized);
                etFirebaseUrl.setText(normalized);
                repo.pollNow();
                Toast.makeText(requireContext(), "Tersimpan! Mode Firebase Cloud aktif.", Toast.LENGTH_LONG).show();
            } else {
                String ipInput = etEsp32Ip.getText() != null ? etEsp32Ip.getText().toString() : "";
                String ssidInput = etWifiSsid.getText() != null ? etWifiSsid.getText().toString() : "";
                String normalized = Esp32ApiClient.normalizeIp(ipInput);
                if (normalized.isEmpty()) {
                    Toast.makeText(requireContext(), "Alamat IP ESP32 tidak boleh kosong.", Toast.LENGTH_SHORT).show();
                    return;
                }
                GardenPrefs.setConnectionMode(requireContext(), GardenPrefs.MODE_LOCAL);
                GardenPrefs.setEsp32Ip(requireContext(), normalized);
                GardenPrefs.setWifiSsid(requireContext(), ssidInput);
                etEsp32Ip.setText(normalized);
                repo.pollNow();
                Toast.makeText(requireContext(), "Tersimpan! Mode WiFi Lokal: http://" + normalized, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onStateChanged(GardenStatus status, boolean connected, String errorMessage) {
        if (!isAdded() || getContext() == null) return;
        if (connected && status != null) {
            tvSettingsOnlineBadge.setText(R.string.status_live_connected);
            tvSettingsOnlineBadge.setBackgroundResource(R.drawable.bg_badge_live);
            tvSettingsOnlineBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_live_text));
            tvSettingsDeviceStatus.setText("ESP32 aktif • Uptime: " + status.uptimeSec + " detik");
            tvCurrentThresholdBadge.setText(status.threshold + "%");
        } else {
            tvSettingsOnlineBadge.setText(R.string.status_offline);
            tvSettingsOnlineBadge.setBackgroundResource(R.drawable.bg_badge_offline);
            tvSettingsOnlineBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_offline_text));
            tvSettingsDeviceStatus.setText(R.string.device_name_desc);
            tvCurrentThresholdBadge.setText("35%");
        }
    }

    @Override
    public void onQuickWaterTick(int secondsRemaining) {
    }

    @Override
    public void onAlert(String message) {
    }
}
