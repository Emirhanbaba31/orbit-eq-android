# Tını tasarım sistemi

Kaynak fikir: kanun. Ekolayzer bantları tel, anahtarlar mandal. Yeni ekran önce bu benzetmeye uymalı, sonra güzel olmalı.

## Kurallar
- Zemin saf siyah. Kart, çerçeveli kutu, hap, gradyan, parlama, gölge, renkli durum noktası yok. Bölüm ayırma: `TiniSection` (tek ince çizgi) ve boşluk.
- Tek vurgu rengi `primaryAccent`: çalan karakterin tel malzemesi. Aktif ya da canlı demektir. `danger` yalnız gerçek sorun için.
- Yazı: National Park (OFL, `licenses/`). Boyutlar yalnız `MaterialTheme.typography`; canlı sayılar `ReadoutStyle` (eşit genişlikli rakam). 12sp altı, tamamı büyük harf ve eş aralıklı yazı tipi yok.
- Dokunma alanı en az 48dp. Teller yatay sürüklenir, böylece dikey kaydırmayı yakalamaz.
- Yatay boşluk 20dp, bölümler arası 22dp.

## Renk
| Ad | Değer | Anlam |
|---|---|---|
| Canlı (NOVA) | `#E0BC5A` | pirinç |
| Gövde (GRAVITY) | `#DB9165` | bakır |
| Hava (HORIZON) | `#A9C6D4` | çelik |
| Keçe (ECLIPSE) | `#BFA98C` | bağırsak |
| Söz (COMMS) | `#A9C07A` | kamış |
| Metin | `#EDF0EF`, `#AAB1B0`, `#858D8C` | ana, ikincil, sönük |
| Çizgi | `#2B3131`, `#3A4242` | bölüm, tel |
| Sorun | `#FF6F61` | |

## Parçalar (`ui/components`)
`TelBank`, `Mandal`, `MandalRow`, `MandalSwitch`, `TelSlider`, `WordChoiceRow`, `WordButton`, `ReadoutPair`, `TiniSection`.

Kod içi adlar (`Orbit*`, `PleasureMode.NOVA`…) kayıtlı ayarlar bozulmasın diye değişmedi.
