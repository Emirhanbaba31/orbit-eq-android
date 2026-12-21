# Tını

Android için gerçek zamanlı ekolayzer (`minSdk 28`, `targetSdk 36`, sürüm 8.0.0). Eski adı ORBIT EQ; paket kimliği `com.orbiteq.app` ve imza aynı kaldığı için eski sürümün üzerine kurulur, ayarlar korunur.

- **Ses:** kumun metal plaka üstünde müzikle şekil aldığı ana sahne, beş ses profili (Dengeli, Bas, Detay, Yumuşak, Vokal), yoğunluk, bas ve tiz, kısık ses dengesi, hazır ayarlar, kulaklık testi.
- **Ekolayzer:** kumun önündeki cam üstünde parmakla çizilen on bant, ön kazanç ve cızırtı koruması, parametrik ekolayzer, kulak kalibrasyonu, ton, sıkıştırma, uyku zamanlayıcısı.
- **Otopilot:** kumdan dokuz kuyruklu tilki DJ, canlı bas/vokal/tiz düzeltmeleri, ses tercihi ve zevk testi, şarkıyla yükselme, uyum hızı, kör test.
- **Ayarlar:** kulaklık profilleri (AutoEQ), kum rengi (tek renk, RGB ya da müziğe göre), izinler, uygulama kuralları, son çalınanlar, yedek ve rapor.

**Otopilot** şarkının ses dengesini, her anı gerçek yüksekliğiyle tartarak ölçer. Referansı 2000 sonrası liste başı şarkıların ölçülmüş ortalamasıdır (Pestana ve ark., AES 135, 2013). Yalnız türler arası doğal farkı aşan sapmayı düzeltir (-4 ile +3,5 dB arası, yavaşça) ve şarkıyı hatırlar: ikinci dinleyişte düzeltme baştan hazırdır.

- **Zevk testi:** çalan şarkının eşit yükseklikte iki hâlini karşılaştıran 12 soruyla kişisel bas, vokal ve tiz dengesini bulur.
- **Şarkıyla yükselme:** sakin bölümleri en çok 2,4 dB geri çeker, nakarat tam seviyede gelir. Hiçbir zaman yükseltmez, bu yüzden kırpılmaya yol açmaz.
- **Kısık ses dengesi:** ISO 226 eşit yükseklik eğrilerine göre, kısık seste kulağın kaçırdığı bas ve tizi ekler.
- **Kulaklıklar:** 34 modelin çevrim dışı eğrisi, AutoEq'teki bağımsız ölçümlerin ortancasıdır (`licenses/AutoEq-MIT.txt`). Q30 için Soundcore uygulamasında Soundcore Signature seçili olmalıdır; ölçümler onunla yapılmıştır.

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
