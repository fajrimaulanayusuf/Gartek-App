#include <WiFi.h>
#include <WebServer.h>
#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#include <DHT.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>

// ==========================================
// 1. KONFIGURASI WIFI & FIREBASE
// ==========================================
const char* ssid = "Pak Jono_4G";
const char* password = "Ramadhan";

const char* FIREBASE_HOST = "gartek-69d6c-default-rtdb.asia-southeast1.firebasedatabase.app";
const char* FIREBASE_URL  = "https://gartek-69d6c-default-rtdb.asia-southeast1.firebasedatabase.app";

// ==========================================
// 2. KONFIGURASI PIN & HARDWARE
// ==========================================
#define PIN_SOIL      34
#define PIN_DHT       4
#define PIN_RELAY     5
#define PIN_BUTTON    0

#define DHTTYPE       DHT11
#define SCREEN_WIDTH  128
#define SCREEN_HEIGHT 64
#define OLED_RESET    -1

#define RELAY_ACTIVE_LOW true

// ==========================================
// 3. KALIBRASI SENSOR & LOGIKA KANGKUNG
// ==========================================
const int SOIL_DRY_VALUE = 4095;
const int SOIL_WET_VALUE = 1400;

const int BASE_DRY_THRESHOLD = 35;
const int WET_STOP_THRESHOLD = 50;

// ==========================================
// 4. OBJEK & VARIABEL GLOBAL
// ==========================================
DHT dht(PIN_DHT, DHTTYPE);
Adafruit_SSD1306 display(SCREEN_WIDTH, SCREEN_HEIGHT, &Wire, OLED_RESET);
WebServer server(80);

// Dua klien TLS terpisah:
// 1) streamClient khusus mendengar perintah Firebase secara real-time (SSE)
// 2) statusClient khusus mengirim data sensor dengan koneksi keep-alive
WiFiClientSecure streamClient;
WiFiClientSecure statusClient;
HTTPClient statusHttp;
bool statusHttpReady = false;

float temperature = 0.0;
float airHumidity = 0.0;
int soilMoisture = 0;
int rawSoilADC = 0;
int activeDryThreshold = BASE_DRY_THRESHOLD;

bool autoMode = true;
bool pumpState = false;
bool firebaseControlInitialized = false;
bool statusDirty = true;

// State parser SSE
bool streamConnected = false;
String currentEvent = "";
unsigned long lastStreamActivity = 0;
unsigned long lastStreamRetry = 0;
const unsigned long STREAM_TIMEOUT_MS = 45000;
const unsigned long STREAM_RETRY_MS   = 2000;

unsigned long lastSensorRead = 0;
const unsigned long SENSOR_INTERVAL = 2000;

unsigned long lastStatusPush = 0;
const unsigned long STATUS_INTERVAL = 2500;

unsigned long ipDisplayUntil = 0;

// ==========================================
// 5. FUNGSI KONTROL POMPA & RELAY
// ==========================================
void setPump(bool state) {
  if (pumpState != state) {
    pumpState = state;
    statusDirty = true;
  }
  if (RELAY_ACTIVE_LOW) {
    digitalWrite(PIN_RELAY, state ? LOW : HIGH);
  } else {
    digitalWrite(PIN_RELAY, state ? HIGH : LOW);
  }
}

// ==========================================
// 6. PEMBACAAN SENSOR & LOGIKA ADAPTIF
// ==========================================
void readSensorsAndControl() {
  rawSoilADC = analogRead(PIN_SOIL);
  int mappedSoil = map(rawSoilADC, SOIL_DRY_VALUE, SOIL_WET_VALUE, 0, 100);
  soilMoisture = constrain(mappedSoil, 0, 100);

  float t = dht.readTemperature();
  float h = dht.readHumidity();
  if (!isnan(t)) temperature = t;
  if (!isnan(h)) airHumidity = h;

  activeDryThreshold = BASE_DRY_THRESHOLD;
  if (temperature >= 32.0) {
    activeDryThreshold += 5;
  }
  if (airHumidity > 0 && airHumidity <= 35.0) {
    activeDryThreshold += 5;
  }

  if (autoMode) {
    if (soilMoisture < activeDryThreshold && !pumpState) {
      setPump(true);
    } else if (soilMoisture >= WET_STOP_THRESHOLD && pumpState) {
      setPump(false);
    }
  }
}

// ==========================================
// 7. FIREBASE STATUS (KEEP-ALIVE) & STREAM (SSE REAL-TIME)
// ==========================================
void pushFirebaseControl(bool autoVal, bool pumpVal) {
  if (WiFi.status() != WL_CONNECTED) return;
  HTTPClient http;
  http.setReuse(false);
  String url = String(FIREBASE_URL) + "/gartek/control.json";
  if (http.begin(statusClient, url)) {
    http.addHeader("Content-Type", "application/json");
    String payload = "{\"auto\":" + String(autoVal ? "true" : "false")
                   + ",\"pump\":" + String(pumpVal ? "true" : "false") + "}";
    http.PUT(payload);
    http.end();
  }
  statusHttpReady = false;
}

void pushStatusToFirebase() {
  if (WiFi.status() != WL_CONNECTED) return;

  if (!statusHttpReady) {
    statusHttp.setReuse(true);
    statusHttp.setTimeout(3000);
    String url = String(FIREBASE_URL) + "/gartek/status.json";
    statusHttpReady = statusHttp.begin(statusClient, url);
    if (!statusHttpReady) return;
  }

  statusHttp.addHeader("Content-Type", "application/json");
  String json = "{";
  json += "\"soil\":" + String(soilMoisture) + ",";
  json += "\"raw\":" + String(rawSoilADC) + ",";
  json += "\"temp\":" + String(temperature, 1) + ",";
  json += "\"hum\":" + String(airHumidity, 1) + ",";
  json += "\"threshold\":" + String(activeDryThreshold) + ",";
  json += "\"auto\":" + String(autoMode ? "true" : "false") + ",";
  json += "\"pump\":" + String(pumpState ? "true" : "false") + ",";
  json += "\"uptime\":" + String(millis() / 1000) + ",";
  json += "\"lastSeen\":{\".sv\":\"timestamp\"}";
  json += "}";

  int code = statusHttp.PUT(json);
  if (code == 200) {
    statusDirty = false;
  } else {
    Serial.printf("Firebase status PUT gagal: HTTP %d\n", code);
    statusHttp.end();
    statusHttpReady = false;
  }
}

void connectFirebaseStream() {
  if (WiFi.status() != WL_CONNECTED) return;

  streamClient.stop();
  streamConnected = false;
  currentEvent = "";

  if (!streamClient.connect(FIREBASE_HOST, 443)) {
    Serial.println("Stream SSE gagal terhubung, coba lagi...");
    return;
  }

  streamClient.print(
    String("GET /gartek/control.json HTTP/1.1\r\n") +
    "Host: " + FIREBASE_HOST + "\r\n" +
    "Accept: text/event-stream\r\n" +
    "Cache-Control: no-cache\r\n" +
    "Connection: keep-alive\r\n\r\n"
  );

  streamConnected = true;
  lastStreamActivity = millis();
  Serial.println("Firebase SSE Stream aktif (kontrol real-time tanpa delay)!");
}

void applyControlJson(String dataLine) {
  dataLine.replace(" ", "");
  bool changed = false;

  if (dataLine.indexOf("\"path\":\"/auto\"") >= 0) {
    if (dataLine.indexOf("\"data\":true") >= 0) {
      if (!autoMode) { autoMode = true; changed = true; }
    } else if (dataLine.indexOf("\"data\":false") >= 0) {
      if (autoMode) { autoMode = false; changed = true; }
    }
  } else if (dataLine.indexOf("\"path\":\"/pump\"") >= 0) {
    if (!autoMode) {
      if (dataLine.indexOf("\"data\":true") >= 0 && !pumpState) {
        setPump(true);
        changed = true;
      } else if (dataLine.indexOf("\"data\":false") >= 0 && pumpState) {
        setPump(false);
        changed = true;
      }
    }
  } else if (dataLine.indexOf("\"path\":\"/\"") >= 0) {
    if (dataLine.indexOf("\"auto\":true") >= 0 && !autoMode) {
      autoMode = true;
      changed = true;
    } else if (dataLine.indexOf("\"auto\":false") >= 0 && autoMode) {
      autoMode = false;
      changed = true;
    }
    if (!autoMode) {
      if (dataLine.indexOf("\"pump\":true") >= 0 && !pumpState) {
        setPump(true);
        changed = true;
      } else if (dataLine.indexOf("\"pump\":false") >= 0 && pumpState) {
        setPump(false);
        changed = true;
      }
    }
  }

  if (changed) {
    if (autoMode) {
      readSensorsAndControl();
    }
    updateOLED();
    statusDirty = true;
    lastStatusPush = 0;
    Serial.printf("[INSTANT] Mode: %s | Pompa: %s\n",
                  autoMode ? "AUTO" : "MANUAL", pumpState ? "ON" : "OFF");
  }
}

void handleFirebaseStream() {
  if (WiFi.status() != WL_CONNECTED) {
    streamConnected = false;
    return;
  }

  if (!streamConnected || !streamClient.connected()
      || (millis() - lastStreamActivity > STREAM_TIMEOUT_MS)) {
    if (millis() - lastStreamRetry >= STREAM_RETRY_MS) {
      lastStreamRetry = millis();
      connectFirebaseStream();
    }
    return;
  }

  while (streamClient.available()) {
    String line = streamClient.readStringUntil('\n');
    line.trim();
    lastStreamActivity = millis();

    if (line.startsWith("event:")) {
      currentEvent = line.substring(6);
      currentEvent.trim();
    } else if (line.startsWith("data:")) {
      String payload = line.substring(5);
      payload.trim();
      if (currentEvent == "put" || currentEvent == "patch") {
        if (payload != "null" && payload.length() > 2) {
          applyControlJson(payload);
        }
      }
    }
  }
}

// ==========================================
// 8. TAMPILAN LAYAR OLED SSD1306
// ==========================================
void updateOLED() {
  display.clearDisplay();
  display.setTextColor(SSD1306_WHITE);

  if (millis() < ipDisplayUntil) {
    display.setTextSize(1);
    display.setCursor(0, 0);
    display.println("ALAMAT WEB DASHBOARD");
    display.drawLine(0, 10, 128, 10, SSD1306_WHITE);

    display.setCursor(0, 20);
    display.print("WiFi: ");
    display.println(ssid);

    display.setCursor(0, 36);
    display.println("Buka di Browser:");
    display.setCursor(0, 48);
    display.println(WiFi.localIP());
    display.display();
    return;
  }

  display.setTextSize(1);
  display.setCursor(0, 0);
  display.print("SMART GARDEN KANGKUNG");
  display.drawLine(0, 10, 128, 10, SSD1306_WHITE);

  display.setCursor(0, 15);
  display.print("Tanah : ");
  display.print(soilMoisture);
  display.print("% (Min:");
  display.print(activeDryThreshold);
  display.println("%)");

  display.setCursor(0, 27);
  display.print("Suhu  : ");
  display.print(temperature, 1);
  display.println(" C");

  display.setCursor(0, 39);
  display.print("Udara : ");
  display.print(airHumidity, 0);
  display.println(" %");

  display.drawLine(0, 50, 128, 50, SSD1306_WHITE);
  display.setCursor(0, 54);
  display.print(autoMode ? "AUTO" : "MANUAL");
  display.print(" | POMPA: ");
  display.println(pumpState ? "ON" : "OFF");

  display.display();
}

// ==========================================
// 9. HALAMAN WEB DASHBOARD & API LOKAL
// ==========================================
const char INDEX_HTML[] PROGMEM = R"rawliteral(
<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>Smart Garden Monitor - Kangkung</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
    body { background: #f4f7f5; color: #1f2937; padding: 16px; }
    .container { max-width: 680px; margin: 0 auto; }
    header { background: #15803d; color: #ffffff; padding: 20px; border-radius: 12px; margin-bottom: 16px; }
    header h1 { font-size: 1.35rem; margin-bottom: 4px; }
    header p { font-size: 0.88rem; opacity: 0.9; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 12px; margin-bottom: 16px; }
    .card { background: #ffffff; border: 1px solid #e5e7eb; border-radius: 12px; padding: 16px; }
    .card-label { font-size: 0.82rem; color: #6b7280; text-transform: uppercase; letter-spacing: 0.04em; margin-bottom: 6px; }
    .card-value { font-size: 1.9rem; font-weight: 700; color: #111827; }
    .card-sub { font-size: 0.82rem; color: #4b5563; margin-top: 6px; }
    .control-row { display: flex; justify-content: space-between; align-items: center; padding: 14px 0; border-bottom: 1px solid #f3f4f6; }
    .control-row:last-child { border-bottom: none; padding-bottom: 0; }
    .control-title { font-weight: 600; font-size: 1rem; }
    .control-desc { font-size: 0.82rem; color: #6b7280; margin-top: 2px; }
    .switch { position: relative; display: inline-block; width: 52px; height: 28px; }
    .switch input { opacity: 0; width: 0; height: 0; }
    .slider { position: absolute; cursor: pointer; inset: 0; background-color: #cbd5e1; transition: .25s; border-radius: 28px; }
    .slider:before { position: absolute; content: ""; height: 20px; width: 20px; left: 4px; bottom: 4px; background-color: white; transition: .25s; border-radius: 50%; }
    input:checked + .slider { background-color: #16a34a; }
    input:checked + .slider:before { transform: translateX(24px); }
    input:disabled + .slider { opacity: 0.45; cursor: not-allowed; }
    .badge { display: inline-block; padding: 4px 10px; border-radius: 999px; font-size: 0.78rem; font-weight: 600; }
    .badge-on { background: #dcfce7; color: #166534; }
    .badge-off { background: #f3f4f6; color: #4b5563; }
    footer { text-align: center; font-size: 0.8rem; color: #6b7280; margin-top: 16px; }
  </style>
</head>
<body>
  <div class="container">
    <header>
      <h1>Smart Garden Monitor</h1>
      <p>Sistem Penyiraman Otomatis &amp; Pemantauan Budidaya Kangkung</p>
    </header>
    <div class="grid">
      <div class="card">
        <div class="card-label">Kelembapan Tanah</div>
        <div class="card-value"><span id="soil">--</span>%</div>
        <div class="card-sub">Batas siram adaptif: <strong id="thresh">35</strong>%</div>
      </div>
      <div class="card">
        <div class="card-label">Suhu Udara</div>
        <div class="card-value"><span id="temp">--</span>&deg;C</div>
        <div class="card-sub">Sensor DHT11</div>
      </div>
      <div class="card">
        <div class="card-label">Kelembapan Udara</div>
        <div class="card-value"><span id="hum">--</span>%</div>
        <div class="card-sub">Mikroklimat sekitar</div>
      </div>
    </div>
    <div class="card">
      <div class="control-row">
        <div>
          <div class="control-title">AUTO MODE</div>
          <div class="control-desc">Siram otomatis jika tanah di bawah batas adaptif, berhenti di 50%</div>
        </div>
        <label class="switch">
          <input type="checkbox" id="autoToggle" onchange="toggleAuto()">
          <span class="slider"></span>
        </label>
      </div>
      <div class="control-row">
        <div>
          <div class="control-title">PUMP CONTROL <span id="pumpBadge" class="badge badge-off">OFF</span></div>
          <div class="control-desc" id="pumpHint">Matikan Auto Mode untuk menyalakan pompa secara manual</div>
        </div>
        <label class="switch">
          <input type="checkbox" id="pumpToggle" onchange="togglePump()">
          <span class="slider"></span>
        </label>
      </div>
    </div>
    <footer>
      Status Perangkat: Terhubung | Uptime: <span id="uptime">0</span> detik
    </footer>
  </div>
  <script>
    function updateDashboard() {
      fetch('/status').then(res => res.json()).then(data => {
        document.getElementById('soil').innerText = data.soil;
        document.getElementById('temp').innerText = data.temp.toFixed(1);
        document.getElementById('hum').innerText = Math.round(data.hum);
        document.getElementById('thresh').innerText = data.threshold;
        document.getElementById('uptime').innerText = data.uptime;
        const autoEl = document.getElementById('autoToggle');
        const pumpEl = document.getElementById('pumpToggle');
        const badge = document.getElementById('pumpBadge');
        const hint = document.getElementById('pumpHint');
        autoEl.checked = data.auto;
        pumpEl.checked = data.pump;
        pumpEl.disabled = data.auto;
        badge.innerText = data.pump ? 'ON' : 'OFF';
        badge.className = data.pump ? 'badge badge-on' : 'badge badge-off';
        hint.innerText = data.auto
          ? 'Matikan Auto Mode terlebih dahulu untuk kontrol manual'
          : 'Kontrol manual aktif: geser tuas untuk menyalakan/mematikan pompa';
      }).catch(err => console.error('Gagal mengambil data:', err));
    }
    function toggleAuto() {
      fetch('/setAuto?state=' + (document.getElementById('autoToggle').checked ? 1 : 0)).then(() => updateDashboard());
    }
    function togglePump() {
      fetch('/setPump?state=' + (document.getElementById('pumpToggle').checked ? 1 : 0)).then(() => updateDashboard());
    }
    setInterval(updateDashboard, 2000);
    window.onload = updateDashboard;
  </script>
</body>
</html>
)rawliteral";

void handleRoot() {
  server.send(200, "text/html", INDEX_HTML);
}

void handleStatus() {
  String json = "{";
  json += "\"soil\":" + String(soilMoisture) + ",";
  json += "\"raw\":" + String(rawSoilADC) + ",";
  json += "\"temp\":" + String(temperature, 1) + ",";
  json += "\"hum\":" + String(airHumidity, 1) + ",";
  json += "\"threshold\":" + String(activeDryThreshold) + ",";
  json += "\"auto\":" + String(autoMode ? "true" : "false") + ",";
  json += "\"pump\":" + String(pumpState ? "true" : "false") + ",";
  json += "\"uptime\":" + String(millis() / 1000);
  json += "}";
  server.send(200, "application/json", json);
}

void handleSetAuto() {
  if (server.hasArg("state")) {
    autoMode = (server.arg("state") == "1");
    if (autoMode) {
      readSensorsAndControl();
    }
    statusDirty = true;
    lastStatusPush = 0;
    pushFirebaseControl(autoMode, pumpState);
  }
  server.send(200, "text/plain", "OK");
}

void handleSetPump() {
  if (!autoMode && server.hasArg("state")) {
    setPump(server.arg("state") == "1");
    statusDirty = true;
    lastStatusPush = 0;
    pushFirebaseControl(autoMode, pumpState);
  }
  server.send(200, "text/plain", "OK");
}

// ==========================================
// 10. SETUP & LOOP UTAMA
// ==========================================
void setup() {
  Serial.begin(115200);

  pinMode(PIN_RELAY, OUTPUT);
  setPump(false);

  pinMode(PIN_BUTTON, INPUT_PULLUP);
  analogReadResolution(12);

  dht.begin();
  Wire.begin(21, 22);

  if (!display.begin(SSD1306_SWITCHCAPVCC, 0x3C)) {
    Serial.println(F("OLED SSD1306 tidak terdeteksi!"));
  } else {
    display.clearDisplay();
    display.setTextSize(1);
    display.setTextColor(SSD1306_WHITE);
    display.setCursor(0, 20);
    display.println("Menghubungkan WiFi...");
    display.display();
  }

  WiFi.begin(ssid, password);
  Serial.print("Menghubungkan ke WiFi");
  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }

  Serial.println("\nWiFi Terhubung!");
  Serial.print("Alamat IP Web Dashboard: http://");
  Serial.println(WiFi.localIP());

  streamClient.setInsecure();
  streamClient.setTimeout(200);
  statusClient.setInsecure();

  ipDisplayUntil = millis() + 5000;

  server.on("/", handleRoot);
  server.on("/status", handleStatus);
  server.on("/setAuto", handleSetAuto);
  server.on("/setPump", handleSetPump);
  server.begin();

  readSensorsAndControl();
  updateOLED();

  if (!firebaseControlInitialized) {
    pushFirebaseControl(autoMode, pumpState);
    firebaseControlInitialized = true;
  }
  pushStatusToFirebase();
  connectFirebaseStream();
}

void loop() {
  server.handleClient();
  handleFirebaseStream();

  if (digitalRead(PIN_BUTTON) == LOW) {
    ipDisplayUntil = millis() + 5000;
    updateOLED();
  }

  if (millis() - lastSensorRead >= SENSOR_INTERVAL) {
    lastSensorRead = millis();
    readSensorsAndControl();
    updateOLED();

    Serial.printf("ADC: %d | Tanah: %d%% (Batas: %d%%) | Suhu: %.1fC | Udara: %.0f%% | Mode: %s | Pompa: %s\n",
                  rawSoilADC, soilMoisture, activeDryThreshold, temperature, airHumidity,
                  autoMode ? "AUTO" : "MANUAL", pumpState ? "ON" : "OFF");
  }

  if (statusDirty || (millis() - lastStatusPush >= STATUS_INTERVAL)) {
    lastStatusPush = millis();
    pushStatusToFirebase();
  }
}
