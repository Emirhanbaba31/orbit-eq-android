# Tını

Android için gerçek zamanlı ekolayzer (`minSdk 28`, `targetSdk 36`, sürüm 6.0.0). Eski adı ORBIT EQ; paket kimliği `com.orbiteq.app` ve imza aynı kaldığı için eski sürümün üzerine kurulur, ayarlar korunur.

- **Çal:** on bant, on tel. Teller müzikle titreşir, açık renkli mandal senin ayarın, renkli çentik o an uygulanan kazançtır. Beş karakter: Canlı, Gövde, Hava, Keçe, Söz. Otopilot parçayı dinleyip karakteri seçer.
- **Akort:** teller, ön kazanç ve cızırtı koruması, parametrik EQ, kulak kalibrasyonu, ton ve sıkıştırma, kör A/B testi, uyku zamanlayıcısı.
- **Ayar:** kulaklık profilleri (AutoEQ), izinler, uygulama kuralları, geçmiş, yedek ve tanılama raporu.

Ses hattı: 31 bant ön EQ, 5 bant sıkıştırma, 10 bant son EQ (Android `DynamicsProcessing`), desteklenmeyen cihazda sistem ekolayzeri. Ses kaydı yapılmaz; `RECORD_AUDIO` yalnız çalan sesin spektrumunu okumak içindir.

Ekran görüntüleri: `testDebugUnitTest --tests *ScreenshotTest`, çıktı `app/build/screens`.

---

## Local Build & Signing

### Prerequisites

- **JDK 21**
- **Android SDK** with `compileSdk = 36` and `buildToolsVersion = "36.0.0"`

### Run Unit Tests, Compile Compose UI Tests & Build Debug APK

```powershell
# Windows PowerShell
.\gradlew.bat :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug
```

```bash
# Linux / macOS
./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug
```

### Build a Signed Release APK

Release signing reads `keystore.properties` at the repository root (or `ORBIT_KEYSTORE_*` environment variables). Both `*.jks` and `keystore.properties` are gitignored and must never be committed.

1. Generate a local release keystore (example):

   ```bash
   keytool -genkeypair -v -keystore orbit-release.jks -storetype PKCS12 \
     -alias orbit_release -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Create `keystore.properties` at the repository root:

   ```properties
   storeFile=orbit-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=orbit_release
   keyPassword=YOUR_KEY_PASSWORD
   ```

   Alternatively, export `ORBIT_KEYSTORE_PATH`, `ORBIT_KEYSTORE_PASSWORD`, `ORBIT_KEYSTORE_ALIAS`, and `ORBIT_KEYSTORE_KEY_PASSWORD` in your environment (if neither is provided, Gradle falls back to debug signing so CI builds stay green).

3. Run tests and assemble the signed release APK:

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleRelease --console=plain
   ```

   Output APK: `app/build/outputs/apk/release/app-release.apk`
