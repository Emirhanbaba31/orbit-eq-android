# Tını tasarım sistemi

Bu belge 8.0.0 itibarıyla önceki tüm tasarım kurallarının yerini alır.

## Temel fikir
Bütün uygulama tek bir 3B sahnedir: **96.000 kum tanesi** (`SandScene`, `SandHost`). Sekme değiştikçe kamera hareket eder ve aynı taneler başka bir biçim alır:
- **Ses:** metal plaka üstünde seçili profilin desenini oluşturan kum (`PLATE`, 462 dp pencere).
- **Ekolayzer:** cam çerçevenin arkasında ±12 dB ölçeğine göre parmakla çizilen kum (`GLASS`, 512 dp pencere).
- **Otopilot:** dokuz kuyruklu tilki DJ (`FOX`, 530 dp pencere). Şarkı coştuğunda plakadan tilki maskesi yükselir, kum ve kontroller köz rengine döner.
- **Ayarlar:** kumdan kulaklık (`HEADPHONES`, 400 dp pencere).

## Malzeme
Uygulamada yalnız iki malzeme vardır: **metal** ve **kum**.
- Metal levhalar üstten alta yumuşak geçişlidir; oyuklar içe gölgeli, topuzlar tornalanmış ve dairesel parlama çizgilidir (`SandMaterial.kt`).
- Kum, tek bir gri tane dokusunun o anki renkle çarpılmasıyla çizilir (`GrainTile`); renk katmanı altına verildiği için taneler dokusunu korur.
- Siyah zemin üstünde cam efekti, parlama veya renkli blok kullanılmaz.

## Renkler
- **Zemin ve yüzey:** zemin `#000000`, yüzey `#000000`, yükseltilmiş yüzey `#1C1B19`, örtü `#000000` (%86).
- **Çizgi ve ızgara:** ayırıcı `#22211F`, ana ızgara `#45433E`, ikincil ızgara `#262522`.
- **Metin:** birincil `#F4F1EA`, ikincil `#B0ADA6`, soluk `#928F88`.
- **Vurgu ve uyarı:** varsayılan kum/vurgu `#F7BC6F`, sorun/uyarı `#FF7A66`.
- **Metal levha:** üst `#35342F`, orta `#262522`, alt `#1D1C1A`; oyuk `#0B0B0A`; topuz göbeği `#141312`.
- **Topuz ışığı:** `#F6F3EC`, `#87847D`, `#DCD9D1`, `#716E68`, `#F1EEE7`, `#85827B`, `#D2CFC7`, `#75726C`.
- **Ekolayzer çerçevesi:** direk `#4B4943` / `#A29E95` / `#2A2926`; taban `#8C887F` / `#3D3B36` / `#171614`.
- **Pasif profil plakası kumu:** `#B0ACA3`.

## Yazı tipi
Tek değişken dosya kullanılır: **Archivo** (`R.font.archivo`), ağırlık ve genişlik eksenli.
- **Geniş (`TiniWide`, 640 / 118):** sayfa başlıkları ve büyük başlıklar (`displayLarge` 34/40, `displayMedium` 28/34, `headlineLarge` 21/26, `headlineMedium` 20/26, `titleLarge` 18/24).
- **Yarı geniş (`TiniSemiWide`, 400/106 ve 615/111):** satır ve düğme adları (`titleMedium` 16/22, `titleSmall` 15/20, `labelLarge` 14/18).
- **Düz (`TiniFamily`, 400 / 540 / 610, genişlik 100):** açıklamalar ve etiketler (`bodyLarge` 16/24, `bodyMedium` 14/20, `bodySmall` 13/18, `labelMedium` 14/18, `labelSmall` 12/16).
- **Canlı sayılar (`ReadoutStyle`):** eşit genişlikli rakamlar (`tnum`) kullanılır; dB ve yüzde değişirken satır kaymaz.
- 12 sp altı boyut ve tamamı büyük harf kullanılmaz. Dar yerde yazı kesilmez ya da bölünmez, küçülür (`FittingText`).

## Boşluk ve ölçü
- Sayfa kenar boşluğu (`PageMargin`): **22 dp**. İçerik en fazla **720 dp** genişliğinde ortalanır.
- Dokunma alanı en az **48 dp** (düğme `48 dp`, bölmeli seçim `50 dp`, ayar satırı `60–64 dp`).
- Köşe yarıçapı: metal levha `13 dp`, kontrol çerçevesi `18 dp`, bölmeli seçim dış `15 dp` / iç `11 dp`.
- Sahne penceresi üstte `38 dp` durum çubuğu payıyla başlar; altta `34 dp` siyah geçişle içeriğe bağlanır.

## Kontroller ve kullanım yeri
- `PowerButton`: 50 dp yuvarlak metal düğme; yalnız uygulamanın ana aç/kapat işlemi.
- `ProfilePlates`: 60 dp beş metal plaka; her biri kendi profilinin desenini taşır. Profil seçimi için.
- `AppSlider`: metal oyuk içinde kum dolan, tornalanmış topuzlu sürgü (`48 dp`). Sürekli ayarlar ve renk seçimi (`bed`) için. Çift dokunma sıfır merkezli aralıkları 0'a çeker.
- `SandGauge`: tutamaksız, ince (`40 dp`) gösterge. Kullanıcının elle değiştirmediği, otopilotun yaptığı düzeltmeleri göstermek için.
- `AppSwitch` / `SwitchRow`: `62×34 dp` oyukta dönen topuzlu ve kum dolan anahtar. Açık/kapalı ayarlar için.
- `SegmentedRow`: oyuk içinde kayan metal levha ve altında kum çizgisi. 2–5 seçenekli tercih ve sayfa içi sekme için.
- `TonalButton` / `MainButton`: metal levha düğme. `MainButton` yalnız onay/birincil işlemde tek kum çizgisi taşır.
- `SectionCard`: kenarlıksız, altta `1 dp` `#22211F` çizgiyle biten grup.
- `LinkRow`: başka pencereye veya teste giden `64 dp` satır + ok.
- `FoldSection`: yerinde açılıp kapanan ayar satırı; sağda güncel özeti gösterir.
- `SandEqualizer`: cam çerçeve üstünde parmakla çizilen 10 bant ekolayzer; sürüklerken değer levhası çıkar, çerçevenin dışından sayfa kayar.

## Hareket
- **Hareket edenler:** 96.000 kum tanesi, sekme geçişinde kamera hareketi, sayfa açılışında öğelerin sırayla yükselmesi (`rise`, 50 ms aralıkla), anahtar topuzunun dönüşü, sürgü topuzu ve kum sıçraması, bölmeli seçim levhası, seçili profil plakasının yükselmesi (`-5 dp`, `%109`), şarkı coşunca dalga ve hafif plaka sarsıntısı (`SongShow`).
- **Asla hareket etmeyenler:** metinler, düğme etiketleri, dB/yüzde sayıları ve sayfa iskeleti. Yanıp sönme yoktur.
- **Hareketi azalt (`LocalReducedMotion`):** kamera anında hedefe atlar, sahne tek karede yerleşir, açılış yükselmesi ve kum sıçraması kapanır, coşku gösterisi çalışmaz.

## Renk modları
- **Tek renk (`SOLID`):** kullanıcının seçtiği sabit renk. Siyah üstünde okunabilirliği korunur.
- **RGB (`RGB`):** müzik çalarken renk çemberi akar; sessizlikte durur.
- **Müziğe göre (`REACTIVE`):** baskın frekansın rengi öne çıkar.
- Hareketli renkler yalnız çizim anında okunur (`rememberLiveAccent` / `LocalLiveColor`); yazılar her zaman `#F4F1EA` kalır.

## Dil
- Sade, günlük Türkçe ve **siz** dili kullanılır ("Açın", "Seçin", "Parmağınızla çizin").
- Şiirsel benzetme ve teknik jargon arayüzde geçmez: "DSP", "headroom", "FFT" yerine "güvenli motor", "ek tepe payı", "canlı ses analizi" denir.

## Bildirim ve widget
- **Bildirim:** aktif profili, otopilot özetini, aktif ekolayzer eğrisini ve hızlı işlemleri (profil, A/B, otopilot, "Cızırtı duydum", aç/kapat) gösterir.
- **Widget:** güç, A/B (veya oto), profil değiştirme düğmelerini ve canlı/sabit/efekt kapalı durumunu sade şekilde sunar.
- İkisi de uygulamanın koyu tonunu, sade Türkçesini ve tek vurgu düzenini korur.

## Başarım sınırları
- Toplam **96.000** kum tanesi.
- En fazla **60 kare/sn** (`~14,5 ms`); pil tasarrufu, ısınma veya tilki beklemedeyken **30 kare/sn** (`~30 ms`). Sekme geçişi ve dokunmada tam hız.
- Sahne çözünürlüğü en fazla `2,5 px/dp`.
- Müzik yokken sahne **5 sn** sonra durur ve kare istemez; kulaklık **25 sn** sonra hareketsiz kalır. OpenGL açılamazsa sabit yedek çizim (`SandStill`) kullanılır.

## Yasaklar
- Kenarlıklı kartlar (yalnız altta tek çizgi `SectionCard`).
- Kullanıcı seçimi dışında yeni vurgu rengi.
- Standart Material düğme, anahtar ve sürgüleri.
- Bir kontrol başına birden fazla süsleme (tek kum çizgisi veya tek plaka işareti yeter).
- 12 sp altı yazı ve tamamı büyük harf.
- Kör testte iki tarafı ayıran görsel ipucu veya coşku gösterisi.
