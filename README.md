# Tını

Android için gerçek zamanlı ekolayzer (`minSdk 28`, `targetSdk 36`, sürüm 7.2.0). Eski adı ORBIT EQ; paket kimliği `com.orbiteq.app` ve imza aynı kaldığı için eski sürümün üzerine kurulur, ayarlar korunur.

- **Ses:** müziğin son saniyelerini ufka akan sıradağlar olarak gösteren 3B ses manzarası, beş ses profili (Dengeli, Bas, Detay, Yumuşak, Vokal), otopilot, bas ve tiz.
- **Ekolayzer:** on bant, ön kazanç ve cızırtı koruması, parametrik ekolayzer, kulak kalibrasyonu, ton, sıkıştırma, kör test, uyku zamanlayıcısı.
- **Ayarlar:** renk (tek renk, RGB ya da müziğe göre), kulaklık profilleri (AutoEQ), izinler, uygulama kuralları, son çalınanlar, yedek ve rapor.

**Otopilot** şarkının uzun süreli ses dengesini ölçer, iyi kaydedilmiş müziğin dengesiyle karşılaştırır ve yalnız farkı düzeltir (-4 ile +3,5 dB arası, yavaşça).

**Ses hattı:** ön kazanç, 5 bant sıkıştırma, 31 bant ekolayzer (Android `DynamicsProcessing`). `EqCompensator`, Android motorunun bastaki bulanıklığını önceden düzeltir: simülasyonda 250 Hz altındaki ortalama hata 1,4 dB'den 0,3 dB'ye iner. Desteklenmeyen cihazda sistem ekolayzeri kullanılır. Ses kaydı yapılmaz; `RECORD_AUDIO` yalnız çalan sesi ölçmek içindir.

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
