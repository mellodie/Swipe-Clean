<div align="center">

# Swipe Clean

**Galerini Tinder gibi kaydırarak temizle.**<br>
Sağa kaydır: sakla · Sola kaydır: silinecekler listesine at · Yukarı: favori · Aşağı: ayrıntılar

[![Lisans: MIT](https://img.shields.io/badge/lisans-MIT-blue)](LICENSE)
[![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)](#kurulum)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](#kendin-derle)
[![İnternet izni yok](https://img.shields.io/badge/internet%20izni-yok-success)](#gizlilik)
[![Reklam yok](https://img.shields.io/badge/reklam%20%2F%20takip-yok-success)](#gizlilik)

[**İndir (APK)**](../../releases/latest) · [Kurulum](#kurulum) · [Silme nasıl çalışır?](#silme-nasıl-çalışır) · [SSS](#sss-ve-sorun-giderme) · [English](README.en.md)

</div>

---

## Ne işe yarar?

Telefonundaki binlerce fotoğraf ve videoyu tek tek açmadan, parmağını kaydırarak hızlıca ayıklarsın.
Sakladıkların yerinde kalır, sola attıkların **Silinecekler** listesinde toplanır; son kararı sen verirsin.
Hiçbir dosya senin onayın olmadan silinmez. Uygulama tamamen çevrimdışı çalışır.

## Özellikler

**Kaydırarak temizlik**
- Sağa kaydır: sakla · Sola kaydır: silinecekler listesi · Yukarı: favori (ayarlardan "sonra bak" yapılabilir) · Aşağı: ayrıntılar
- Anlık geri alma, çift dokunma ve çimdikle yakınlaştırma
- Videolar kendiliğinden oynar (ayarlardan kapatılabilir), GIF'ler oynar
- **Canlı / Hareketli fotoğraflar:** Google "Hareketli Fotoğraf"ı, Samsung / Honor / Huawei / Xiaomi gibi markaların JPEG içine gömülü kısa videoları ve iPhone'dan gelen "fotoğraf + kısa .MOV" çiftleri **CANLI** rozetiyle gösterilir. Kart açılınca bir kez sessizce oynar (kapatılabilir), rozete dokunarak istediğin an yeniden oynatırsın. Eşli iPhone dosyaları tek fotoğraf sayılır, silince ikisi birlikte gider (ayarlardan kapatılabilir)
- **Açılamayan dosya siyah ekran bırakmaz:** önizleme birkaç yoldan denenir. Telefon yine de açamazsa nedeni yazılır, "Başka uygulamada aç" düğmesi çıkar ve dosyaya yine de karar verebilirsin

**Düzen ve sıralama**
- Sıralama: en büyükten küçüğe, yeniden eskiye, eskiden yeniye, albüm, dosya türü
- Ay ay gruplama; kamera, ekran görüntüleri, indirilenler, WhatsApp, favoriler gibi hazır kategoriler

**Akıllı sekme**
- Yinelenen fotoğraflar ve videolar, benzer fotoğraflar, bulanık olabilecekler, siyah/boş görüntüler
- Büyük fotoğraf ve videolar, uzun videolar, 2 yıldan eski dosyalar, düşük çözünürlüklüler
- Not: benzerlik ve bulanıklık tahminidir; her karar sende. Video karşılaştırması örnekleme ile yapılır, %100 kesin değildir.

**Alan kazancı ve istatistik**
- Silme sonrası kazanılan alan: *beklenen* (dosya boyutları) ve *ölçülen* (telefonun boş alanındaki gerçek artış) ayrı gösterilir
- Temizlik geçmişi, istatistikler
- Günlük hedef: "günde 500 dosya" gibi hedef koy; uygulama bitiş gününü hesaplar, seriyi, tamamlanan ve kaçırılan günleri gösterir

**Telefon temizliği**
- Gereksiz dosya taraması: küçük resim önbellekleri, geçici ve log dosyaları, yarım kalmış indirmeler, eski APK'lar. Silmeden önce listeyi sen seçersin
- Uygulama önbellekleri: **bütün uygulamaların** yalnızca önbellek boyutu (veriler değil), "sırayla temizle" rehberi
- Swipe Clean'in kendi önbelleğini temizleme

**Görünüm ve dil**
- Koyu, açık ya da **tamamen özel tema:** her rengi tek tek ayarla (renk kodu veya kaydırıcılar), düz renk ya da geçişli renk (8 yön, 2 veya 3 renk), hazır temalar. Yazıyı okunmaz yapan renk seçimleri uygulanmadan önce uyarılır
- **Türkçe ve İngilizce** arayüz (Ayarlar → Dil; "Sistem" telefonun dilini izler)

**Diğer**
- Çöp kutusuna taşı (30 gün geri alınabilir) ya da kalıcı sil
- Tamamen çevrimdışı

> Sürüm 1.2.0'da henüz **olmayanlar** için [Yol haritası](#yol-haritası) bölümüne bak.

## Kurulum

Gereken: Android 11 veya üstü. (Test edilen cihaz: Honor 90, Android 15.)

1. [Releases sayfasından](../../releases/latest) **SwipeClean.apk** dosyasını indir.
2. İndirdiğin dosyaya dokun ve **Kur** de. Telefon "bu kaynaktan uygulama yüklemeye izin ver" diye sorarsa, tarayıcın (Chrome vb.) için izin ver.
3. Uygulamayı aç ve galeri iznini ver. **"Tümüne izin ver"** seçeneğini seç. ("Seçili fotoğraflar" seçersen uygulama yalnızca onları görür.)

**Güncelleme:** yeni APK'yı aynı şekilde kur; eskisinin üstüne yüklenir, kararların ve istatistiklerin kalır.
Sürüm notlarında yazan imza parmak izi her sürümde aynıysa güncelleme üstüne kurulur. Eski test sürümlerinden birinin imzası farklıysa, o ilk geçişte eski uygulamayı bir kere silmen gerekir.

### İzinler ve neden gerekli

| İzin | Ne için? | Gerekli mi? |
|---|---|---|
| Fotoğraflar ve videolar | Galerini okumak ve (onayınla) temizlemek | Evet |
| Tüm dosyalara erişim | "Telefon temizliği": gereksiz geçici dosyaları taramak | Hayır, istersen verme |
| Kullanım erişimi | Uygulamaların önbellek boyutlarını okumak | Hayır, istersen verme |
| Yüklü uygulamaları görme | Önbellek listesinde uygulama adı ve simgesini göstermek | Hayır (yalnızca bu liste için) |

Hiçbiri internet erişimi vermez; uygulamanın **internet izni yoktur** (`AndroidManifest.xml` dosyasından kendin kontrol edebilirsin).

## Kurulumda çıkabilecek uyarılar

Swipe Clean Play Store'da değil, bu yüzden Android bazı ek uyarılar gösterebilir. Bunlar her "Play Store dışı" uygulama için normaldir. Uyarıları **gizlemeye ya da kapatmaya çalışmıyoruz**, Play Protect'i kapatmanı da önermiyoruz.

| Gördüğün şey | Anlamı | Ne yapmalı? |
|---|---|---|
| "Play Protect bu uygulamayı daha önce görmedi, taramak için gönder" | Uygulama yeni ve Play Store dışından geldi | **Taramaya gönder** (ya da "Yine de yükle") |
| "Bilinmeyen uygulamaları yükle" izni | Tarayıcıdan indirilen dosyayı kurmak için gerekli | Tarayıcın için izin ver |
| Üretici güvenlik taraması (örn. Honor Telefon Yöneticisi) "yeni/bilinmeyen uygulama" diyebilir | Üreticinin tarayıcısı tanımadığı her uygulamada uyarır | Taramayı bitir, sorun çıkmazsa "Yine de yükle" |
| "Kısıtlı ayar" (Kullanım erişimi anahtarı gri) | Android 15, Play Store dışından kurulan uygulamalarda bu izni korur | Aşağıdaki adımlar |

**"Kısıtlı ayar" çıkarsa (Android 15):**
1. Uygulamada *Telefon temizliği → Uygulama önbellekleri → Kullanım erişimi ver*'e dokun, anahtarı açmayı dene (engel çıkar).
2. *Ayarlar → Uygulamalar → Swipe Clean* sayfasını aç, sağ üstteki **⋮** menüden **"Kısıtlanmış ayarlara izin ver"**'i seç.
3. Geri dön, *Kullanım erişimi*'ni tekrar aç.

Bu, uygulamanın zararlı olduğu anlamına gelmez; Android bu izni sadece Play Store dışından gelen uygulamalarda böyle ekstra korur. Uygulama Erişilebilirlik, bildirim dinleme, başka uygulamaların üstüne çizme gibi "kısıtlı" izinlerin **hiçbirini** istemez.

**Güvenmen için:** kodun tamamı bu depoda; internet izni yok; reklam ve takip yok; her sürüm aynı anahtarla imzalanır (parmak izi sürüm notunda yazar).

**Geliştirici doğrulaması hakkında:** Google, Android'e "geliştirici doğrulaması" getiriyor (2026'da bazı ülkelerde, 2027'de dünya genelinde). Play Store dışındaki uygulamaların geliştiricilerinin kayıt olması gerekecek; öğrenci ve hobi geliştiriciler için kimlik doğrulaması istemeyen bir "sınırlı dağıtım" hesabı planlanıyor. Güncel bilgi için resmi sayfa: <https://developer.android.com/developer-verification>

## Silme nasıl çalışır?

1. Sola attığın dosyalar **hemen silinmez**; "Silinecekler" listesine girer.
2. Listeden istediklerini seçip **Sil…** dersin ve iki seçenekten birini seçersin:
   - **Çöp kutusuna taşı:** 30 gün içinde geri alabilirsin. Alan, çöp boşalınca açılır.
   - **Kalıcı sil:** geri alınamaz, alan hemen açılır.
3. Android işlemi kendi onay penceresiyle sorar. Onaylamazsan hiçbir şey olmaz.
4. **Sonuç doğrulanır.** Uygulama "silindi" demeden önce dosyanın galeriden gerçekten gittiğine bakar. Emin olamazsa (örneğin Android erişimi kısıtladıysa) dosyayı **listeden çıkarmaz** ve sebebini ekranda yazar.

## Gizlilik

- Fotoğrafların ve videoların telefondan **çıkmaz**: uygulamada internet izni yok.
- Reklam, analitik, izleme yok. Tek harici kütüphane Glide (resim önizleme, açık kaynak).
- Kararların (sakla/sil/favori), istatistiklerin ve analizlerin yalnızca telefondaki uygulama verisinde durur. Uygulamayı silince ya da ayarlardan "Her şeyi sıfırla" deyince gider. Yedeğe de alınmaz.

## SSS ve sorun giderme

**Silinen dosyalar galeride duruyor.**
Sonuç ekranını oku: uygulama artık dosyanın gerçekten gittiğini doğruluyor ve gitmediyse nedenini söylüyor. "Emin olamadım" diyorsa galeri iznin kısıtlıdır: *Ayarlar → Uygulamalar → Swipe Clean → İzinler → Fotoğraflar ve videolar → Tümüne izin ver*.

**Çöpe taşıdım ama yer açılmadı.**
Normal. Çöpteki dosyalar yer kaplamaya devam eder; çöp kutusundan silince ya da 30 gün dolunca alan açılır.

**Sadece birkaç fotoğraf görünüyor.**
Galeri iznini "seçili fotoğraflar" olarak vermişsin. Yukarıdaki gibi *Tümüne izin ver* yap.

**Uygulama önbellekleri listesi boş ya da Kullanım erişimi açılmıyor.**
[Kısıtlı ayar adımlarına](#kurulumda-çıkabilecek-uyarılar) bak.

**Bir video siyah ekran gösteriyor ya da "oynatılamadı" diyor.**
Swipe Clean, telefonunun kendi video ve resim çözücülerini kullanır; telefonun açamadığı biçimi (örneğin eski bir telefonda bazı HEVC/AV1 ya da 10-bit HDR videolar) uygulama da açamaz. Böyle bir durumda siyah ekran yerine nedeni ve hata kodu yazılır, **Başka uygulamada aç** düğmesi çıkar. Dosyayı yine kaydırarak saklayabilir ya da silebilirsin.

**Canlı fotoğraf oynamıyor ya da "CANLI" rozeti yok.**
Rozet, dosyanın içinde gerçekten gömülü bir video bulunursa (ya da iPhone'dan gelen fotoğraf + kısa video çifti varsa) çıkar. Telefon kamerası fotoğrafı sıradan çekmişse ya da video kısmı kırpılmışsa rozet olmaz. Ayarlardan "Canlı fotoğraflar kendiliğinden oynasın" ve "Eşli dosyaları tek fotoğraf say" seçeneklerini değiştirebilirsin.

**Özel tema uygulamıyor ya da renklerim çok soluk.**
Yazı rengi arka plana çok yakınsa uygulama bunu uyarır ve "Yazı renklerini otomatik yap" önerir; ciddi okunmazlıkta "Uygula" kapalı kalır. Tema ekranından *Standart temaya dön* ile her zaman eski görünüme dönebilirsin.

**Tek dokunuşla bütün uygulamaların önbelleğini neden silemiyor?**
Android 11'den beri hiçbir uygulama başka bir uygulamanın önbelleğini kendi başına silemez. Swipe Clean'in sunduğu en kısa yollar: telefonun kendi temizleyicisini açmak (varsa) ya da "Sırayla temizle" rehberi. Temizlenen miktar tahmin değil, ölçülerek gösterilir.

**Yeni sürümü kurarken "uygulama yüklenemedi / çakışma" diyor.**
Eski sürüm farklı bir imzayla kurulmuş. Eskisini bir kere sil, yenisini kur. Sonraki sürümler üstüne kurulur.

## Yol haritası

Henüz yok, planlanıyor (sıra ve tarih sözü yok):
- "Birlikte": arkadaşlarla aynı odada galeri inceleme (sesli, uçtan uca şifreli)
- Depolama analizi (büyük dosyalar, klasör haritası), uygulama ve pil merkezi
- Dosya yöneticisi, şifreli kasa, video sıkıştırma, rapor dışa aktarma

Fikir ya da hata bildirimi için **Issues** sekmesini kullanabilirsin.

## Kendin derle

Gerekenler: JDK 17, Android SDK 35.

```bash
./gradlew assembleDebug      # APK: app/build/outputs/apk/debug/app-debug.apk
```

GitHub üzerinden otomatik derleme için bkz. [docs/YAYINLAMA.md](docs/YAYINLAMA.md).

## Proje yapısı

```
.
├── .github/workflows/build.yml     zip'i açar, APK'yı derler, Releases sayfasına koyar
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/com/swipeclean/app/   uygulama kodu (tek paket)
│       └── res/                         simge ve tema
├── docs/                           rehberler
├── gradle/wrapper/                 Gradle sarmalayıcısı
├── CHANGELOG.md · LICENSE · README.md · README.en.md
└── build.gradle.kts · settings.gradle.kts · gradle.properties · gradlew
```

Kod, ekranları programla kuran sade Kotlin: XML düzeni, Compose ve AndroidX kodu yok; tek bağımlılık Glide.

## Lisans

[MIT](LICENSE)
