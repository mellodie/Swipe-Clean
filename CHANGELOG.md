# Değişiklik günlüğü

Biçim [Keep a Changelog](https://keepachangelog.com/tr/1.1.0/) düzenini izler, sürüm numaraları [Semantik Sürümleme](https://semver.org/lang/tr/) mantığındadır.

## 1.2.0 - 2026-12-25

### Eklendi
- **İngilizce arayüz.** Ayarlar → Dil: Sistem / Türkçe / English. Sayılar, tarihler, ay adları ve "1 dosya / 2 dosya" gibi çoğul biçimler seçili dile uyar. "Sistem" telefonun dilini izler (Türkçe dışındaki telefonlarda İngilizce açılır).
- **Canlı / Hareketli fotoğraf desteği.** Google "Hareketli Fotoğraf"ı, JPEG'in arkasına video ekleyen markalar (Samsung, Honor, Huawei, Xiaomi vb.) ve iPhone'dan gelen "fotoğraf + kısa .MOV" çiftleri tanınır; **CANLI** rozeti çıkar. Kart açılınca bir kez sessiz oynar (kapatılabilir), rozete dokunarak yeniden oynatılır. Eşli iPhone dosyaları tek fotoğraf sayılır ve birlikte silinir (kapatılabilir).
- **Tam özelleştirilebilir tema.** Ayarlar → Görünüm → Özel: 8 hazır tema; arka plan, kartlar ve vurgu için düz ya da geçişli renk (8 yön, 2 veya 3 renk); yazı ve diğer renkler için renk kodu ya da ton / canlılık / parlaklık kaydırıcıları; canlı önizleme. Okunabilirlik kontrolü yazı renklerini ölçer, zayıfsa "otomatik yap" önerir, ciddi okunmazlıkta "Uygula"yı kapalı tutar. "Standart temaya dön" her zaman vardır.
- **Açılamayan dosyalar için yedek yollar.** Resimde sırayla Glide, sistemin küçük resmi ve sistemin resim çözücüsü; videoda Glide, sistemin küçük resmi, birkaç farklı saniyeden kare ve gömülü kapak resmi denenir. Hiçbiri olmazsa dosyanın biçim adı ve "Önizleme yok" yazan bir yer tutucu çıkar; dosya yine kaydırılabilir.

### Düzeltildi
- Bazı video biçimlerinde ekranın sessizce siyah kalması: video hata verirse ya da zamanında ilk kare gelmezse, nedeni ve hata kodunu yazan bir kutu ve **Başka uygulamada aç** düğmesi gösterilir. Dosyaya yine kaydırarak karar verilebilir.
- Akıllı sekmedeki "Önerilen" ipuçları artık metne değil kod içindeki türe bakar; dil değişince bozulmaz.
- Özel temada açık renkli vurgu üstünde kaybolan beyaz yazı/simgeler (ana ekran "Devam et" kartı, logo, onay simgeleri, "Geri al" yazısı) okunur renge çevrildi.

### Değişti
- Sayılar, tarihler ve ay adları artık telefonun değil, uygulamada seçili dilin biçimini kullanır. Başlıklar büyük harfe seçili dile göre çevrilir (Türkçede i → İ, İngilizcede i → I).

### Bilinen sınırlar
- Telefonun kendi çözücüsünün açamadığı biçimler uygulamada da açılamaz; bu durumda yukarıdaki açıklama kutusu çıkar.
- MB / GB gibi dosya boyutları Android'in kendi biçimlendiricisiyle yazılır; ondalık işareti telefonun diline göre çıkar (uygulama dili telefondan farklıysa küçük fark olabilir).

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
