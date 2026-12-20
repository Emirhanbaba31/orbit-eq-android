# Tını tasarım sistemi

Hedef: sade, profesyonel bir ses uygulaması. Kullanıcı 6.0'daki tel ve mandal benzetmesini "garip, kasıntı" buldu: benzetme, süs ve şiirsel isim yok.

## Kurallar
- Standart kontroller: anahtar, sürgü, bölmeli seçim, ikonlu alt menü. Yeni bir etkileşim icat etme.
- Siyah zemin, `SectionCard` ile gruplanmış koyu yüzeyler (16dp köşe). Kart içinde ince ayırıcı çizgi.
- Tek vurgu rengi turuncu `#F0A63C`: yalnız etkin kontrol, uygulanan eğri ve canlı durum. Kırmızı `#FF6F61` yalnız sorun.
- Yazı: Archivo Regular ve SemiBold (OFL, `licenses/`). Boyutlar yalnız `MaterialTheme.typography`, canlı sayılar `ReadoutStyle`. 11sp altı ve tamamı büyük harf yok.
- Metin günlük Türkçe: ne işe yaradığını söyle, teknik adı değil ("DSP", "headroom", "FFT" arayüzde geçmez).
- Yatay boşluk 16dp, kartlar arası 12dp, dokunma alanı en az 44dp.

## Renk
Zemin `#000000`, yüzey `#141517`, kontrol `#212327`, çizgi `#2A2C30`, ray `#3A3D43`, metin `#F2F3F5`, `#ABAFB6`, `#878C94`.

## Parçalar (`ui/components`)
`AppKit.kt`: `SectionCard`, `AppSwitch`, `SwitchRow`, `AppSlider`, `SegmentedRow`, `TonalButton`, `ReadoutPair`. `EqGraph.kt`: `ResponseGraph`, `FaderBank`.

Kod içi adlar (`Orbit*`, `PleasureMode.NOVA`) kayıtlı ayarlar bozulmasın diye değişmedi.
