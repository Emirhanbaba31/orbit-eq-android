# Tını tasarım sistemi

Hedef: bütün uygulama tek bir 3B ses manzarası; kontroller sade, ince ve beyaz. 6.0 (tel ve mandal) "kasıntı", 6.1 (düz kartlar) "basit", 7.0 taslağı (aynı kartlar + manzara) "eğri dışında fark yok", dev yazılı ve renk bloklu düzen "profesyonellikten uzak" bulundu. Onaylanan: `denemeler/tek-sahne.html` (2026-12-21).

## Tek sahne
- `LandscapeScene`: 50 sırt, 64 sütun, tek `drawVertices`. `SceneHost` onu bütün sayfaların arkasına bir kez çizer; her sayfanın ilk öğesi `SceneWindow` yerini bildirir, manzara sayfayla kayar.
- Sekme = kamera açısı (`SceneView`): Ses alçaktan, Ekolayzer tam karşıdan (dB doğru okunur), Ayarlar yukarıdan.
- Zeminin ön kenarı uygulanan EQ'dur. Her sırt doğduğu andaki EQ'yu taşır, değişiklik geriye doğru yayılır.
- Müzik yokken sakin tepeler görünür ve kare istenmez. En çok 60 fps. RGB sessizlikte bilerek durur (pil).

## Parçalar
- `AppSlider`: sürekli her değer için ince cetvel, sabit iğnenin altında kayar. `EqHandles`: tut çek, yana sürükleyip çiz, çift dokun sıfırla; çizgiden 56 dp uzakta sayfa kayar.
- `ProfileStrip`: profiller kendi eğrisinin katmanlı kesiti. `FoldSection`: ayarlarda açılır satır. `SectionCard`: kart değil, ince çizgiyle biten bölüm.
- **Otopilot DJ'i, dokuz kuyruklu kitsune** (kullanıcı seçti, 2026-12-21): beyaz maske, siyah ceket, kuyruklar manzaranın çizgilerinden. `KitsuneMotion` ne yapacağına karar verir ve iskeleti yaylarla sürer, `BeatClock` tempoyu vuruşlardan bulur, `KitsuneRenderer`/`KitsuneView` OpenGL ES 3 ile çizer, `DjStage` iki iş parçacığını bağlar.
  - Süs hareketi değil: sürgüler gerçek düzeltme (0,35 dB üstü hemen, küçüğü 4 sn sonra), her kuyruk bir frekans bandı, boyu o bandın düzeltmesine bağlı, yeni şarkı plak değişimi + dinleme, ani yükselişte takla ya da zıplama.
  - Kör testte iki taraf aynı görünür. Müzik yokken 25 sn, kapalıyken 5 sn sonra kare istemez. OpenGL açılamazsa bölüm karaktersiz çalışır.
  - Numara peş peşe gelmez: müzikte 16 vuruşluk DJ'lik cümleleri, müzik yokken bekleme. Takla yalnız coşkuya girerken.
  - Aura: dokuz kuyruğun ucunda dokuz tilki ateşi, şarkı kendi ortalamasının üstüne çıktıkça tek tek yanar.
- **Coşku** (`SongShow`): şarkı kendi son yarım dakikasına göre yükselince bütün uygulama birlikte değişir. Tema dalga olarak kitsune'den yayılır, manzara tilki yüzüne döner, cetveller zıplar. Renk kullanıcının renginden türer, yanıp sönme yok, yazı ve düğme sarsılmaz, kontrolün üstü kapanmaz. Kör testte, otopilot kapalıyken ve hareketi azaltan ayarda çıkmaz.
  - Model `assets/kitsune` (1,4 MB); üretimi `denemeler/dj/kitsune`, aynı gölgelendiriciler bilgisayarda da çizilebiliyor.
- Renk yalnız sahnede, dolu cetvel çizgisinde ve seçili işaretinde. Dolu renk bloğu, cam, parlama yok. Yazı 12 ile 23 sp arası.
- Renk modları (`ColorMode`): tek renk, RGB, müziğe göre. Hareketli renk yalnız çizerken okunur (`rememberLiveAccent`); yazılar bu modlarda beyaz. Seçilen renk siyah üstünde 4,5:1 olana dek açılır.
- `LocalReducedMotion` açıksa kamera atlar, sahne tek kare çizilir.

## Kurallar
- Standart kontroller: anahtar, sürgü, bölmeli seçim, ikonlu alt menü. Yeni bir etkileşim icat etme.
- Siyah zemin, `SectionCard` ile gruplanmış koyu yüzeyler (16dp köşe). Kart içinde ince ayırıcı çizgi.
- Tek vurgu rengi kullanıcının seçtiğidir (varsayılan `#FF8A3D`): yalnız etkin kontrol, uygulanan eğri ve canlı durum. Kırmızı `#FF6F61` yalnız sorun.
- Yazı: Archivo Regular ve SemiBold (OFL, `licenses/`). Boyutlar yalnız `MaterialTheme.typography`, canlı sayılar `ReadoutStyle`. 11sp altı ve tamamı büyük harf yok.
- Metin günlük Türkçe: ne işe yaradığını söyle, teknik adı değil ("DSP", "headroom", "FFT" arayüzde geçmez).
- Yatay boşluk 16dp, kartlar arası 12dp, dokunma alanı en az 44dp.

## Renk
Zemin `#000000`, yüzey `#141517`, kontrol `#212327`, çizgi `#2A2C30`, ray `#3A3D43`, metin `#F2F3F5`, `#ABAFB6`, `#878C94`.

## Parçalar (`ui/components`)
`AppKit.kt`: `SectionCard`, `AppSwitch`, `SwitchRow`, `AppSlider`, `SegmentedRow`, `TonalButton`, `ReadoutPair`. `EqGraph.kt`: `ResponseGraph`, `FaderBank`.

Kod içi adlar (`Orbit*`, `PleasureMode.NOVA`) kayıtlı ayarlar bozulmasın diye değişmedi.
