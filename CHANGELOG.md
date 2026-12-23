# Değişiklik günlüğü

Biçim [Keep a Changelog](https://keepachangelog.com/tr/1.1.0/) düzenini izler, sürüm numaraları [Semantik Sürümleme](https://semver.org/lang/tr/) mantığındadır.

## 1.1.0 - 2026-12-23

### Düzeltildi
- **Silme doğrulaması:** uygulama "silindi" demeden önce dosyanın galeriden gerçekten gittiğine bakar. Eskiden, Android erişimi kısıtlarsa ya da sorgu hata verirse dosya "silindi" sayılıp listeden atılıyordu, oysa galeride duruyordu. Artık emin olunamayan dosya listede kalır ve sebebi ekranda yazılır.
- Android "tamam" deyip dosyayı silmediyse bu durum ayrıca bildirilir; "Tüm dosyalara erişim" izni varsa işlem doğrudan denenir ve yine sorguyla doğrulanır.
- Liste eskimişse (dosya başka yerde silinmişse) işlemden önce fark edilip listeden kaldırılır. Her işlemden sonra galeri yeniden okunur.
- Temizlik geçmişine ve "kazanılan alan" toplamına yalnızca doğrulanmış işlemler yazılır.
- **Uygulama önbellekleri:** artık bütün uygulamalar listelenir (önceden yalnızca en büyük 25 ve 1 MB üstü), yalnızca önbellek boyutu gösterilir, toplam yazılır.

### Eklendi
- "Sırayla temizle" rehberi: en büyük önbellekten başlayarak her uygulamanın bilgi ekranını açar; temizlenen miktar ölçülerek gösterilir.
- Telefon üreticisinin kendi temizleyicisini (varsa) açan düğme.
- Android 15 "Kısıtlı ayar" engeli (Kullanım erişimi) için uygulama içinde adım adım yardım.
- Sonuç ekranında erişim durumu ve Android onayına dair kısa ayrıntı satırı; işlem sürerken "kontrol ediliyor" yazısı.
- Otomatik derleme akışı: depoya zip yüklenince açılır, APK derlenir, Releases sayfasına konur. Sabit anahtarla imzalama; Gradle sarmalayıcısı; `README.en.md`, `docs/YAYINLAMA.md`, LICENSE, CHANGELOG.

### Değişti
- Sürümler artık release olarak derlenir (debug değil) ve her sürümün sürüm kodu bir öncekinden büyüktür.
- Proje düzeni: Kotlin kaynakları standart paket klasörüne (`app/src/main/kotlin/com/swipeclean/app/`) taşındı.

## 1.0.0 - 2026-12-22

İlk ara paket (kullanıcı testine verilen sürüm).

### Eklendi
- Kaydırarak galeri temizliği: sağa kaydır sakla, sola kaydır silinecekler listesine at, yukarı favori, aşağı ayrıntılar.
- Anlık geri alma, videoların kendiliğinden oynaması ve GIF desteği.
- Sıralamalar: en büyükten küçüğe, yeniden eskiye, eskiden yeniye (ayrıca albüm ve tür); ay ay gruplama.
- Akıllı sekme: kopya, benzer, bulanık, boş/siyah, ekran görüntüsü, büyük ve eski dosya grupları.
- İstatistikler ve temizlik geçmişi; günlük hedef ve seri (tamamlanan/kaçırılan günler).
- Depolama paneli: tahmini ve ölçülen kazanç ayrı gösterilir.
- Telefon temizliği: artık/geçici dosya taraması, uygulamanın kendi önbelleği, uygulama önbellek boyutları.
- Çöp kutusuna taşıma ya da kalıcı silme (Android'in kendi onay penceresiyle) ve kazanılan alanın gösterilmesi.
- Koyu ve açık tema, Türkçe arayüz, tamamen çevrimdışı çalışma.
