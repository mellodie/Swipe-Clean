plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// İmza anahtarı: GitHub Actions, KEYSTORE_B64 gizli değerinden anahtar dosyasını çıkarır ve bu ortam
// değişkenlerini verir (bkz. .github/workflows/build.yml). Değişkenler yoksa (örn. yerelde derlerken)
// Android'in varsayılan "debug" anahtarı kullanılır. Aynı anahtarla imzalanan her sürüm bir öncekinin
// ÜSTÜNE kurulur (veri kaybolmaz); farklı anahtarla imzalanan sürüm için eskisini silmek gerekir.
val scKeystore: String = System.getenv("SC_KEYSTORE").orEmpty()

android {
    namespace = "com.swipeclean.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.swipeclean.app"
        minSdk = 30
        // targetSdk bilerek 34'te: 35 ve üstünde Android "kenardan kenara" çizimi zorunlu kılıyor ve
        // arayüzümüz henüz buna göre düzenlenmedi (üst/alt çubukların altına taşar). İleride ele alınacak.
        targetSdk = 34
        // Her derleme bir öncekinden büyük bir sürüm kodu alır; böylece yeni APK eskisinin üstüne kurulabilir.
        // (Dakika cinsinden zaman damgası: tek yönlü artar, Int sınırına yüzyıllarca var.)
        versionCode = System.getenv("SC_VERSION_CODE")?.toIntOrNull() ?: (System.currentTimeMillis() / 60000L).toInt()
        versionName = "1.2.0"
    }

    signingConfigs {
        if (scKeystore.isNotEmpty()) {
            create("shared") {
                storeFile = file(scKeystore)
                storePassword = System.getenv("SC_STORE_PASS")
                keyAlias = System.getenv("SC_KEY_ALIAS")
                keyPassword = System.getenv("SC_KEY_PASS")
            }
        }
    }

    buildTypes {
        debug {
            if (scKeystore.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("shared")
            }
        }
        release {
            // R8 (küçültme/gizleme) bilerek kapalı: çalışan bir cihazda deneyemediğimiz için, yansıma
            // kullanan kütüphanelerde (Glide) sessizce bozulma riskini almıyoruz. APK birkaç MB büyük kalır.
            isMinifyEnabled = false
            signingConfig = if (scKeystore.isNotEmpty()) {
                signingConfigs.getByName("shared")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    // Lint uyarıları derlemeyi düşürmesin (APK üretimi lint raporuna bağlı değil).
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
