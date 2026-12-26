# Yayınlama rehberi: telefondan zip yükle, APK al

Bu rehber, hiç bilgisayar kullanmadan, sadece telefondaki tarayıcıyla (Chrome) projeyi GitHub'a koyup APK almayı anlatır.
Hepsi **bir kere** kurulur; sonraki güncellemeler tek dosya yüklemekten ibarettir.

**Mantık (3 cümle):** Sen GitHub'a yalnızca proje `.zip` dosyasını yüklersin. GitHub'daki otomatik akış (`build.yml`) zip'i kendisi açar,
eski dosyaları temizler, zip'i siler, uygulamayı derler ve APK'yı **Releases** sayfasına koyar. Depo her zaman düzenli kalır, zip dosyası ortada durmaz.

---

## Bir kerelik kurulum

### Adım 1: Depo (repo) oluştur
1. Telefonda Chrome ile **github.com** adresine gir ve hesabına gir.
2. Sağ üstteki **+** işaretine dokun, **New repository**'yi seç.
3. **Repository name** kutusuna `SwipeClean` yaz.
4. **Public**'i seç (ücretsiz ve sınırsız derleme için en iyisi).
5. "Add a README file" kutusunu **işaretleme**. Boş kalsın.
6. En alttaki **Create repository** düğmesine dokun.

### Adım 2: Derleme dosyasını oluştur (sadece bir kere)
1. Açılan boş depo sayfasında **creating a new file** yazısına dokun.
2. Üstteki **Name your file...** kutusuna aynen şunu yaz: `.github/workflows/build.yml`
   (Eğik çizgiler klasör açar, kendiliğinden olur.)
3. Aşağıdaki geniş kutuya `build.yml` dosyasının içeriğini yapıştır:
   sana ayrıca gönderilen `build.yml` dosyasını aç, **tümünü seç**, **kopyala**, buraya **yapıştır**.
4. Sağ üstteki **Commit changes...** düğmesine, sonra açılan pencerede yine **Commit changes**'e dokun.

Bu işlemden sonra **Actions** sekmesinde yeşil bir tik görürsün. Henüz proje olmadığı için "Henüz proje yok" yazar. Normal.

> Bu dosya GitHub'ın güvenlik kuralı yüzünden zip içinden **güncellenemez**. Sadece bu adımda elle konur.

### Adım 3: Sabit imza anahtarı (bir kere, çok önerilir)
**Neden?** Anahtar olmazsa her derleme farklı bir "imza"yla çıkar ve yeni APK, eskisinin **üstüne kurulmaz**; eskisini silmen gerekir (kararların ve istatistiklerin de gider).
Sabit anahtarla bütün sürümler birbirinin üstüne kurulur.

1. Depo sayfasında üstteki sekmelerden **Settings**'e dokun. (Sekmeler yana kayar. Bulamazsan Chrome'da ⋮ menüsünden **Masaüstü sitesi**'ni aç.)
2. Soldaki menüden (ya da açılır listeden) **Secrets and variables**'ı, sonra **Actions**'ı seç.
3. **New repository secret** düğmesine dokun.
4. **Name** kutusuna aynen yaz: `KEYSTORE_B64`
5. **Secret** kutusuna, sana gönderilen `anahtar.txt` dosyasının içeriğini yapıştır: dosyayı aç, **tümünü seç**, **kopyala**, yapıştır. (Uzun bir yazı olacak, normal.)
6. **Add secret**'a dokun.

**Önemli:**
- `anahtar.txt` dosyasını **kimseyle paylaşma**.
- **Kaybetme.** Kaybedersen sonraki sürümler eskisinin üstüne kurulmaz. Telefonda güvenli bir yere (örn. kendine e-posta) yedekle.
- Bu dosya zip'in içinde **yoktur**, GitHub depona da **konmaz**. Sadece o Secret kutusuna yapıştırılır ve orada gizli kalır.

### Adım 4: Projeyi yükle
1. Depo sayfasında **Code** sekmesine dokun.
2. **Add file** düğmesine, sonra **Upload files**'a dokun.
3. **choose your files** yazısına dokun ve telefondan `SwipeClean-....zip` dosyasını seç.
   **Zip'i açma, olduğu gibi yükle.**
4. Yükleme bitince en alttaki **Commit changes** düğmesine dokun.

### Adım 5: Derlemeyi izle
1. **Actions** sekmesine dokun. "APK derle" adlı bir çalışma görürsün.
2. Sarı daire: çalışıyor (5-8 dakika sürer). Yeşil tik: bitti. Kırmızı çarpı: hata var ([aşağıya bak](#hata-olursa)).
3. Bittiğinde **Code** sekmesine dön: zip kendiliğinden silinmiş, klasörler düzenli görünür.

### Adım 6: APK'yı indir ve kur
1. Depo ana sayfasında sağ tarafta (ya da aşağıda) **Releases** bölümünü bul, **Swipe Clean 1.2.0**'a dokun.
2. **SwipeClean.apk** dosyasına dokunarak indir.
3. İndirilen dosyaya dokun, **Kur** de. Uyarılar çıkarsa [README'deki uyarılar bölümüne](../README.md#kurulumda-çıkabilecek-uyarılar) bak.

> **İlk geçişte bir kere:** daha önce kurduğun eski test sürümü (rastgele imzayla derlenmişti) bu yeni sürümün üstüne kurulamaz.
> Eski Swipe Clean'i bir kere sil, yenisini kur. Bundan sonraki bütün sürümler üstüne kurulur.

---

## Güncelleme nasıl yapılır?

Yeni zip geldiğinde sadece **Adım 4 → Adım 5 → Adım 6**. Eski zip'i silmene gerek yok, akış zaten siliyor.
Zip'in içindeki her şey depoyu **birebir** değiştirir: zip'te olmayan eski dosyalar depodan silinir. (`.github` klasörü ve `docs/screenshots` klasörü bundan etkilenmez.)

## Ekran görüntüsü ekleme

Resimleri `docs/screenshots` klasörüne koy: **Code → docs → screenshots → Add file → Upload files**.
Bu klasör zip güncellemelerinde silinmez. (README'de görünmeleri için README'deki ilgili satırlar da eklenmeli.)
Kendi galerinden ekran görüntüsü alıyorsan **kişisel fotoğraflarının görünmediğinden emin ol**; depo herkese açık.

## Hata olursa

**Actions** sekmesi → kırmızı çarpılı çalışmaya dokun → kırmızı çarpılı adıma dokun → açılan yazıları ekran görüntüsü al ve gönder.

> **Önemli ipucu (derleme hatasında):** gerçek hata mesajı logun **sonunda değil**, yukarılarda durur; sonda sadece uzun bir teknik döküm olur.
> Bu yüzden kırmızı adımı açınca üstteki **Search logs** (arama) kutusuna `e:` yaz. Sadece hata satırları kalır
> (örnek: `e: file:///.../Preview.kt:61:13 'onLoadFailed' overrides nothing`). O satırların ekran görüntüsü yeter.
> Hiçbir şey çıkmazsa `error` ya da `What went wrong` yaz.

| Gördüğün | Anlamı | Ne yap? |
|---|---|---|
| "Zip içinde ... bulunamadı ... Depoya DOKUNULMADI" | Yanlış ya da eksik yüklenmiş zip | Doğru zip'i yeniden yükle. Depo bozulmaz |
| "Zip açılamadı" | Zip yarım yüklenmiş | Zip'i yeniden yükle |
| Sarı uyarı: "KEYSTORE_B64 ... tanımlı değil / geçersiz" | Sabit anahtar yok ya da yanlış yapıştırılmış | Adım 3'ü tekrarla. Derleme yine de biter ama imza geçici olur |
| Sarı uyarı: "build.yml farklı" | Zip'teki derleme dosyası yeni | İstersen Adım 2'deki gibi `build.yml`'i GitHub'da elle değiştir. Yoksa eskisiyle devam eder |
| "Derleme" adımı kırmızı | Kod ya da araç hatası | Yukarıdaki ipucu: arama kutusuna `e:` yaz, çıkan satırların ekran görüntüsünü gönder |
| "Değişiklikler depoya gönderilemedi" | Aynı anda iki işlem olmuş | Zip'i bir daha yükle |
| Release yok | Derleme henüz bitmemiş ya da hata vermiş | Actions sekmesine bak |

## Güvenlik notları

- Anahtarın kendisi (`anahtar.txt`) yalnızca GitHub Secrets'ta durur. Başkası göremez, sen de tekrar göremezsin; yedeğini sakla.
- Anahtarın parolası derleme dosyasında yazar (`swipeclean`). Bu önemli değil: anahtar dosyasına erişemeyen biri parolayla bir şey yapamaz.
- Anahtar dosyasını kaybedersen ya da başkasına verdiysen yeni bir tane üretilir; ama o durumda kullanıcıların uygulamayı bir kere silip yeniden kurması gerekir.
- Bu akış üçüncü taraf eklenti kullanmaz: yalnızca GitHub'ın kendi eklentileri ve `gh` aracı kullanılır.
