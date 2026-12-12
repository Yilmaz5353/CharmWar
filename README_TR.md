# CharmWar 1.0.0 — Spigot 26.2

Kula savaşı sunucusu için altı özel çarm, ortak seçim menüsü, cooldown sistemi ve oyuncu öldürme skor tablosu.

## Gereksinimler

- Minecraft Java 26.2
- Spigot 26.2
- Java 25 veya üzeri (Minecraft 26.x sunucusu için)
- Derlemek için Maven 3.9+

## Derleme

1. Java 25 JDK ve Maven 3.9+ kurulu olsun.
2. Windows'ta `build.bat` dosyasını çalıştır.
3. Derleme başarılı olursa `target/CharmWar-1.0.0.jar` oluşur.
4. JAR dosyasını Spigot sunucusunun `plugins` klasörüne kopyala.
5. Sunucuyu yeniden başlat.

Komut satırından manuel derleme:

```bash
mvn -U clean package
```

Spigot API, resmi Spigot snapshot deposundan alınır. API sunucuya `provided` olarak bağlanır; JAR içine Bukkit/Spigot sınıfları paketlenmez.

> **Derleme durumu:** Kaynak kodu ve yapılandırma dosyaları statik olarak kontrol edildi. Bu çalışma ortamında JDK 25 ve Maven bulunmadığından derlenmiş JAR üretilemedi ve canlı Spigot sunucusunda oyun içi test yapılamadı. Bu nedenle pakette kaynak proje bulunur; JAR'ı yukarıdaki adımlarla kendi JDK 25 + Maven ortamında üretmelisin.

## Komutlar

| Komut | İşlev |
|---|---|
| `/charmshop` | Henüz seçim yapmamış çevrimiçi oyuncuların tamamına seçim menüsünü açar. |
| `/charmclear` | Çevrimiçi oyuncuların özel çarm eşyalarını siler; kayıtlı seçimleri ve çarm cooldown'larını sıfırlar. Offline oyuncuların eski çarm eşyaları da ilk girişlerinde temizlenir. |
| `/start` | 3-2-1 geri sayımı yapar, herkese “OYUN BAŞLADI!” başlığını gösterir ve öldürme skor tablosunu açar. |

Üç komut da `charmwar.admin` izni ister. Varsayılan olarak OP oyuncular kullanabilir.

## Çarm listesi

| Çarm | Görünüm | Kullanım |
|---|---|---|
| Uçuş | Tüy (`FEATHER`) | Sağ tıkla yaklaşık 10 blok yukarı fırlatır. 3 kullanım; her kullanım item açıklamasında azalır. Üçüncü kullanımda item tükenir. |
| Tavşan Çarmı | Tavşan Ayağı (`RABBIT_FOOT`) | Sağ tıkla 20 saniye Zıplama II verir. 3 dakika cooldown. |
| Ateş Kalkanı Çarmı | Blaze Tozu (`BLAZE_POWDER`) | Genişleyen alev halkası; 5x5 yatay alanda ve yakındaki yükseklik aralığında düşman oyunculara 10 can puanı (5 kalp) hasar, 4 saniye yanma ve yaklaşık 10 blokluk geri savurma (engel ve zemin koşullarına bağlı). 5 dakika cooldown. |
| Zıplatma | Balçık Topu (`SLIME_BALL`) | Animasyonlu yeşil slime halkası; 5x5 alandaki düşman oyuncuları yaklaşık 50 blok yukarı fırlatır. 3 dakika cooldown. |
| Buz Mührü | Kartopu (`SNOWBALL`) | Bir oyuncuya doğrudan sağ tıkla. Hedef 5 saniye hareket edemez ve bakış yönünü değiştiremez; donma ekran efekti freeze-tick ile gösterilir. 3 dakika cooldown. |
| Işınlanma Çarmı | Phantom Zarı (`PHANTOM_MEMBRANE`) | İlk sağ tıkta konuma dönen, hareketli portal parçacıklarıyla işaret bırakır. 30 saniye içinde tekrar sağ tıklayınca o konuma geri ışınlar. |

Ateş Kalkanı ve Zıplatma kendisini ve aynı ana scoreboard takımında olan oyuncuları hedef almaz. Takım kontrolü Spigot ana scoreboard takımlarını kullanır. Takım eklentin ayrı/private scoreboard kullanıyorsa takım kontrolünü ona göre uyarlamak gerekir.

## Seçim ve eşya koruması

- Her oyuncu aynı anda yalnızca bir çarm seçebilir.
- Seçim menüsünde çarm ikonları parıltılı büyü efektlidir; isim ve açıklama lore içinde görünür.
- Seçilen çarm oyuncunun envanterine eklenir ve menü kapanır.
- Özel çarm itemleri yere atılamaz ve normal envanter tıklamasıyla sandıklara aktarılamaz.
- Ölümden sonra seçili çarm, kalan Uçuş kullanım sayısıyla birlikte yeniden verilir.
- Seçimler, cooldown'lar ve öldürme sayıları `plugins/CharmWar/data.yml` içinde saklanır.
- `/charmclear` sadece özel çarm itemlerini temizler; oyuncuların diğer eşyalarına dokunmaz.

## Ayarlanabilir değerler

`plugins/CharmWar/config.yml` üzerinden uçuş hızını, yetenek sürelerini, cooldown'ları, alan ölçülerini, hasarı, ateş süresini ve fırlatma hızını değiştirebilirsin. Değişikliklerden sonra `/reload` yerine sunucuyu yeniden başlat.

## Önemli uygulama notları

- `/charmshop`, `/charmclear` ve `/start` yönetici komutlarıdır. `/charmshop` menüyü bütün çevrimiçi oyunculara açar; daha önce çarm seçmiş oyuncular menüyü tekrar açamaz.
- `/start` her yeni maçta öldürme skorlarını sıfırlar. Skor yalnızca başka bir oyuncuyu öldüren oyuncuya +1 olarak eklenir; mob öldürmek puan vermez.
- Skor tablosu oyuncu başına ayrı scoreboard'da oluşturulur ve ana scoreboard takımları kopyalanır.
- Buz Mührü'nde hareket/bakış kilidi Bukkit `PlayerMoveEvent` üzerinden uygulanır. Başka pluginlerin aynı anda teleport veya hareket müdahalesi varsa etkileşim testi yapılmalıdır.
- 50 blokluk fırlatma çok yüksek bir oyun içi hareket oluşturur; arena tavanı ve düşme hasarı ayarlarıyla birlikte test edilmesi önerilir.
