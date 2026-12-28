# ColorCanyy: Photo Editor — Proje Kılavuzu (Claude Code için)

Bu dosya, bu fork'ta çalışan her Claude Code oturumunun kılavuzudur. Her oturumun başında bu dosyayı ve
`docs/android.md` içindeki **Durum** bölümünü oku, kaldığın yerden devam et.

## 0. Öncelik ve AGENTS.md

- Bu repo, storytold/lightcraft'ın fork'udur: `github.com/canyy06/colorcanyy`. Upstream'e PR açılmayacak.
- **Ekip:** Mert Can Yıldırım (GitHub: canyy06, repo sahibi) ve Enes Küçükşahin (GitHub: enes2q). İkisi de bu projenin
  operatörüdür; her biri kendi bilgisayarında kendi Claude Code oturumuyla çalışır. Oturumun başında, onunla kimin çalıştığını
  bilmiyorsan sor (git config user.name da ipucu verir). İkisinin talimatları çelişirse dur ve sor; birinin işini diğerine sormadan
  geri alma ya da üzerine yazma. Bu dosyada "ben", "bana", "onayım" o anda oturumda seninle çalışan kişiyi ifade eder.
- Bu fork'ta, bu dosya ile AGENTS.md çelişirse **bu dosya geçerlidir**.
- AGENTS.md'nin upstream iş akışı kuralları bu fork'ta **uygulanmaz**: issue claim, storytold'a PR, kodu craft-libs'e taşıma,
  craft-contrib RFC'leri ve "apps Rust only" kuralı (11. madde). Bu projede Android arayüzü bilinçli bir kararla Kotlin ile yazılıyor.
- AGENTS.md'nin kod kalitesi kuralları **uygulanmaya devam eder**: clean-room çalışma, Rust'ta unwrap/expect/panic yok,
  unsafe yalnızca gerektiği yerde ve `// SAFETY:` yorumuyla, girdiden türeyen indekslerde kontrollü erişim, her yeni asset
  için `assets/ATTRIBUTION.md` kaydı, desteklenmeyen bir özelliği çalışıyormuş gibi göstermeme.

## 1. Ürün

- **Ad:** ColorCanyy: Photo Editor (kısa ad: ColorCanyy)
- **Paket adı:** `com.mertcan.colorcanyy`
- **Platform:** Yalnızca Android. ABI: arm64-v8a, emülatör için x86_64. minSdk 26. targetSdk: Play Store'un o tarihte zorunlu
  tuttuğu sürüm (Faz 0'da kontrol et).
- **Ücretsiz.** Reklam yok, hesap yok, **INTERNET izni yok**. Fotoğraflar telefondan çıkmaz. Bu bir satış noktası, bozma.
- **Arayüz dili:** İngilizce varsayılan, Türkçe çeviri (Android `strings.xml`). Kodda sabit metin yok.
- "LightCraft", "ArtCraft", "Lightroom" ve "Adobe" adları uygulama adında, ikonda, paket adında, splash ekranında ve mağaza
  metninde **geçmeyecek**.

## 2. Mimari (karar verildi: Kotlin arayüz + Rust motor)

- **Arayüz:** Kotlin + Jetpack Compose + Material 3. Native Android hissi öncelikli.
- **Motor:** LightCraft'ın Rust crate'leri (`lightcraft-engine` ve altındakiler). Motoru kopyalama ya da çatallama; yeniden kullan.
- **Köprü:** UniFFI (proc-macro modu) ile Rust'tan Kotlin bağlamaları üretilecek. Elle JNI yazma.
- **Önerilen yerleşim** (Faz 0'da doğrula):
  - `apps/colorcanyy-ffi/`: Rust, `cdylib`, UniFFI arayüzü. Workspace üyesi.
  - `android/`: Gradle projesi (Kotlin/Compose). `apps/*` altına koyma; Cargo `apps/*` glob'u Cargo.toml'u olmayan klasörde hata verir.
  - `.so` dosyaları `cargo-ndk` ile `android/app/src/main/jniLibs/` altına derlensin; Gradle'da bunu tetikleyen bir görev olsun.
  - **NDK sürümü sabit: 28.2.13676358.** Gradle'da `ndkVersion` ile yazılır; iki bilgisayarda da bu sürüm kurulu olur.
- **Motor özellikleri:** `lightcraft-engine` varsayılan özelliklerle (yani `sam`, `denoise`, `rawnind-model` kapalı) kullanılacak.
  `lightcraft-codecs` için `heif` kapalı.
- **Görüntü akışı:** Rust, önizlemeyi ekran çözünürlüğünde RGBA8 olarak üretir; Kotlin bunu `Bitmap`'e kopyalayıp Compose'da gösterir.
  Slider oynarken "son istek kazanır" mantığı: araya giren istekler atılır, ekranda takılma olmaz. Tam çözünürlük yalnızca dışa
  aktarmada. Ağır işler arka plan thread'inde; UI thread'i asla bloklanmaz.
- **GPU:** Motorun wgpu boru hattı Android'de Vulkan ile çalışabiliyorsa kullan; sorun çıkarırsa önce CPU yoluyla ilerle, GPU'yu
  sonra ekle. Kararı Faz 0 raporunda gerekçesiyle yaz.
- **Düzenleme tahribatsız:** Orijinal dosyaya asla dokunulmaz. Ayarlar motorun kendi formatında (katalog / XMP) saklanır.
- **Kotlin kütüphaneleri** (yalnızca izinli lisanslı, Faz 0'da sürümleri belirle): Compose BOM, Material 3, Navigation Compose,
  Lifecycle/ViewModel, Kotlin Coroutines, DataStore (ayarlar), Activity Result API (Photo Picker), JNA (UniFFI'nin gerektirdiği;
  LGPL-2.1 **veya** Apache-2.0 çift lisanslı, **Apache-2.0 seçeneğiyle** kullanılıyor, lisans ekranında böyle yaz),
  AboutLibraries (lisans listesi). Gerekirse Coil. Başka bir kütüphane eklemeden önce lisansını kontrol et.

## 3. İlk sürümün özellikleri (v1.0)

Hepsi motorda mevcut. İş, bunların mobil arayüzünü yapmak.

1. **Aç / göster / kaydet:** Android Photo Picker ile aç (izin istemeden). JPEG, PNG, DNG ve motorun desteklediği diğer RAW ve
   görüntü formatları (HEIC hariç, bkz. Bölüm 5). Dışa aktarma: JPEG/PNG/WebP, boyut ve kalite seçimi, konum bilgisini kaldırma
   (varsayılan açık), MediaStore ile galeriye kaydetme, Android paylaş menüsü (FileProvider).
2. **Presetler:** `crates/engine/src/presets.rs` içindeki 41 hazır preset kategorileriyle (B&W, Color, Film, Food,
   Landscape, Portrait, Seasons, Style, Urban, Vintage).
   Fotoğrafın altında kategori sekmeleri ve yatay kayan küçük resim şeridi; her küçük resim o presetin bu fotoğraftaki önizlemesi
   (düşük çözünürlük, arka planda, önbellekli). Seçili preset için Amount slider'ı (%0–200). Kullanıcı kendi presetini kaydedebilir,
   favoriye ekleyebilir, `.lcpreset` ve XMP preset dosyalarını dosya seçiciyle içe aktarabilir.
3. **Kırpma:** Kırp, döndür (90°), düzleştir (serbest açı + otomatik), yatay/dikey çevir, en-boy oranları
   (serbest, orijinal, 1:1, 4:5, 5:7, 2:3, 3:4, 9:16, 16:9), kılavuz çizgileri.
4. **Işık:** Pozlama, **Parlaklık**, kontrast, açık tonlar, gölgeler, beyazlar, siyahlar, ton eğrisi (parametrik + RGB/R/G/B nokta).
   Parlaklık motorda ayrı bir ayar değil: ton eğrisinin orta tonları üzerinden, telefon galerilerindeki gibi davranan bir kolaylık
   kontrolü olarak uygula ve nasıl eşlediğini dokümante et.
5. **Renk:** Sıcaklık, renk tonu, canlılık, doygunluk, beyaz dengesi damlalığı, renk karıştırıcı (8 bant HSL), renk derecelendirme
   (gölge/orta/açık tekerlekler), siyah-beyaz.
6. **Efektler:** Doku, netlik (clarity), pus giderme, vinyet, gren.
7. **Detay:** Keskinlik, parlaklık ve renk gürültüsü azaltma (klasik; AI denoise yok).
8. **Maskeleme:** Fırça (boyut, yumuşaklık, akış, silgi), doğrusal ve radyal gradyan, gökyüzü/konu seçimi (motordaki klasik yöntem;
   SAM yok), maske ekle/çıkar/kesiştir, maske başına ayarlar.
9. **Rötuş:** Leke silme, iyileştirme, klonlama (otomatik kaynak), kırmızı göz.
10. **Kütüphane:** Albümler, son düzenlenenler, favoriler. Motorun katalog crate'ini uygulamanın özel depolamasında kullan.
11. **Genel:** Geri al/yinele, düzenleme geçmişi, önce/sonra (uzun basınca orijinal), ayarları kopyala/yapıştır,
    slider'a çift dokununca sıfırlama, iki parmakla yakınlaştırma, çift dokununca sığdır/%100.
12. **Görünüş ve ayarlar:** Varsayılan tema **koyu füme** (Lightroom'un renklerinin birebir kopyası değil, kendi paletimiz).
    Ayarlarda: açık/koyu/sistem teması, vurgu rengi seçimi, varsayılan dışa aktarma ayarları, dil.
    Büyük dokunma alanları, dikey ve yatay ekran desteği, Material 3 dinamik renk isteğe bağlı.

**v1'de bilerek yok:** AI denoise, SAM ile nesne/tarif seçimi, HDR/panorama birleştirme, baskı, slayt gösterisi, video.
Bunlar menüde "yakında" diye bile görünmesin.

## 4. Fazlar

Her fazın sonunda **dur**, Türkçe kısa bir rapor ver (ne yapıldı, ne eksik, bilinen sorunlar), telefonda test etmem için adımları
yaz ve onayımı bekle. Her fazda `docs/android.md` içindeki **Durum** bölümünü güncelle (yeni oturum oradan devam edecek).

- **Faz 0 – Analiz ve plan (kod yazma):** README.md, AGENTS.md, NOTICE, docs/architecture.md, docs/web.md, docs/gpu-pipeline.md,
  docs/brand/LICENSE-brand.txt ve kök Cargo.toml'u oku. Motorun `cargo ndk -t arm64-v8a check -p lightcraft-engine` ile Android'de
  derlenip derlenmediğini dene; engelleri listele (C bağımlılıkları, dosya sistemi varsayımları, rfd, GPU backend). v1 özellikleri
  için motordaki ilgili API'leri bul (aç, ayar uygula, önizleme üret, dışa aktar, presetler, maskeler, rötuş, katalog) ve önerilen
  UniFFI arayüzünü (fonksiyon/tip listesi) çıkar. Kotlin kütüphane sürümlerini ve targetSdk'yı belirle. Hepsini `docs/android.md`'ye yaz.
- **Faz 1 – İskelet ve tasarım sistemi:** `android/` Gradle projesi, `apps/colorcanyy-ffi` crate'i, UniFFI bağlamaları,
  cargo-ndk derleme görevi. Rust'tan gelen motor sürümünü gösteren bir ekran. Compose teması (koyu füme palet, tipografi, boşluklar)
  ve gezinme iskeleti (Kütüphane / Düzenle / Ayarlar). Yer tutucu ikon (kendi tasarımımız; 2026-12-26'da yerine
  papağan ikonu geçti). `./gradlew installDebug` ile kurulsun.
  Faz 1'in tamamını Enes yapar. Ek istekler (2026-12-18):
  - Köprüden 1080p ve yaklaşık 2 MP'lik RGBA görüntü aktarımının süresini telefonda ölç, rapora yaz. Yaklaşık 15 ms'den uzun sürerse
    başka bir aktarım yöntemi öner ama uygulamadan dur.
  - Release `.so` boyutunu ölç (LTO ve sembol temizliğiyle, `panic=unwind` korunarak).
  - INTERNET izni testi birleştirilmiş manifest'e baksın.
  - `CLAUDE.md`'ye ve değişen `xtask` dosyalarına "bu fork'ta değiştirildi" notunu ekle.
  - Faz sonunda `cargo check --workspace`, `cargo xtask layers` ve `cargo deny check` sonuçlarını rapora yaz. `apps/colorcanyy-ffi`
    oluşunca `cargo deny` o crate üzerinden çalıştırılır; yoksa `uniffi` denetlenmez.
- **Faz 2 – Aç, göster, kaydet:** Özellik 1. Bellek sınırları (4–6 GB RAM'li orta seviye telefon), büyük RAW'da çökme yok,
  hata olursa kullanıcıya anlaşılır mesaj. Kütüphaneden silinen fotoğrafın uygulama klasöründeki kopyası da silinir. Android
  `onTrimMemory` gönderdiğinde önizleme ve küçük resim önbellekleri boşaltılır.
- **Faz 3 – Temel ayarlar:** Özellik 4, 5, 6, 7 ve 11. Akıcılık burada test edilir; önizleme gecikmesini ölç ve raporla.
- **Faz 4 – Kırpma:** Özellik 3.
- **Faz 5 – Presetler:** Özellik 2.
- **Faz 6 – Maskeleme ve rötuş:** Özellik 8 ve 9.
- **Faz 7 – Kütüphane:** Özellik 10.
- **Faz 8 – Ayarlar ve cila:** Özellik 12, Türkçe çeviri, boş durum ekranları, yükleme göstergeleri, haptik geri bildirim.
- **Faz 9 – Lisans, güvenlik ve yayın hazırlığı:** Bölüm 5 ve Bölüm 6'nın tamamı. R8 ile küçültme, imzalı release AAB yapılandırması
  (keystore'u Mert Can oluşturacak, Claude Code oluşturmayacak; şifreler `keystore.properties` gibi commit'lenmeyen bir dosyadan okunsun).
  Play Console "Veri güvenliği" formu için not: uygulama veri toplamıyor, internete çıkmıyor.

## 5. Lisans ve telif — zorunlu

1. `LICENSE-MIT`, `LICENSE-APACHE` ve `NOTICE` dosyalarını silme; mevcut metni değiştirme. `NOTICE`'a bu fork için bir bölüm ekle:
   "ColorCanyy: Photo Editor (Android) by Mert Can Yıldırım and Enes Küçükşahin, based on LightCraft by the ArtCraft team and the
   LightCraft contributors",
   ve değiştirilen upstream dosyaların özeti.
2. Değiştirdiğin her upstream dosyanın başına, dosyanın bu fork'ta değiştirildiğini belirten kısa bir not ekle (Apache-2.0 §4b).
   Yeni dosyalarımız `MIT OR Apache-2.0` lisanslı olsun.
3. `docs/brand/` içindeki ArtCraft adı ve logoları uygulamaya, ikona, splash ekranına ve mağaza materyaline **girmeyecek**
   (`docs/brand/LICENSE-brand.txt` fork'ların bunları kaldırmasını şart koşuyor). Hakkında ekranında yalnızca düz metinle
   "Based on LightCraft by the ArtCraft team" yazılıp repoya link verilebilir.
4. Adobe/Lightroom'dan hiçbir ikon, preset, profil, LUT, ekran görüntüsü, metin ya da birebir renk paleti kullanma.
   Özellik adlarını kendi kelimelerimizle yaz (AGENTS.md 22. madde ve docs/feature-names.md ile aynı ruh).
5. `sam`, `denoise`, `rawnind-model` ve `heif` özellikleri mobil derlemede kapalı kalacak. APK'ya hiçbir model ağırlığı gömülmeyecek.
6. GPL/LGPL/AGPL lisanslı kod ya da crate ekleme (JNA istisnası Apache-2.0 seçeneğiyle, yukarıda). darktable, RawTherapee, LibRaw,
   dcraw kodunu okuma ya da kopyalama (clean-room).
7. `cargo-deny` ile Rust lisans kontrolü: izin verilenler MIT, Apache-2.0, BSD-2-Clause, BSD-3-Clause, ISC, Zlib, Unicode-3.0,
   OFL-1.1, CC0-1.0; GPL ailesi yasak. Her fazın sonunda çalıştır, sonucu rapora yaz.
   **Crate bazında istisnalar** (2026-12-18, Mert Can ve Enes; `deny.toml` içinde). Genel izin değildir: bu lisanslardan biriyle başka
   bir crate gelirse dur ve sor.
   - `uniffi` ve `uniffi_*` (MPL-2.0): Crate dosyaları ve UniFFI'nin ürettiği bağlama dosyaları elle değiştirilmeyecek, gerekirse
     yeniden üretilecek. Lisanslar ekranında kaynak linkiyle listelenecek.
   - `option-ext` (MPL-2.0) ve `webpki-roots` (CDLA-Permissive-2.0).
   - `target-lexicon` (`Apache-2.0 WITH LLVM-exception`, 2026-12-20): yalnızca derleme aracında (`colorcanyy-bindgen`), APK'ya girmez.
   - `jpeg-encoder` (IJG): "This software is based in part on the work of the Independent JPEG Group." cümlesi `NOTICE`'ta kalacak ve
     lisanslar ekranına eklenecek.

   **Veri istisnası** (2026-12-28, Mert Can ve Enes): CC-BY-4.0 yalnızca veri için ve kaynak gösterilerek kabul edilir. Bugün kapsamı motordaki
   CIE renk verisidir (CIE 1931 renk eşleme fonksiyonları); kaynağı `NOTICE`'ta ve lisanslar ekranında yazılı kalacak. Kod, crate,
   görsel ve font için geçerli değildir; `deny.toml`'a eklenmez. Bu lisansla başka bir veri gelirse dur ve sor.
8. `cargo-about` ile Rust bağımlılıklarının lisans listesini, AboutLibraries ile Kotlin bağımlılıklarının listesini üret. İkisi birlikte
   uygulamadaki "Açık kaynak lisansları" ekranında görünsün. Inter ve diğer OFL fontların lisans metinleri dahil.
9. Yeni eklenen her asset (ikon, font, görsel) `assets/ATTRIBUTION.md`'ye eklensin.

## 6. Güvenlik ve gizlilik — zorunlu

**Gizli bilgiler ve API anahtarları**
1. Uygulamanın sunucusu yok, internete çıkmıyor; bu yüzden **hiçbir API anahtarı gerekmiyor ve eklenmeyecek**. İleride biri gerekirse
   APK'ya, koda, `BuildConfig`'e ya da repoya asla gömülmeyecek; önce bana sorulacak.
2. Repoya hiçbir sır girmeyecek: keystore, şifre, token, `.env`, `local.properties`, `keystore.properties`. Bunları `.gitignore`'a ekle
   ve bir pre-commit kontrolü (ör. gitleaks) kur. Her commit'ten önce sır içerip içermediğini kontrol et.
3. İmzalama: keystore repo dışında durur, release imzası Play App Signing ile yapılır. Şifreler yalnızca commit'lenmeyen dosyadan
   ya da ortam değişkeninden okunur.

**Kullanıcı gizliliği**
4. **INTERNET izni yok.** Analitik, reklam, crash raporlama SDK'sı (Firebase, Crashlytics vb.) eklenmeyecek.
   Motordaki ağ kodu (`lightcraft-fetch`) için karar (2026-12-18, Mert Can ve Enes): motor değiştirilmeyecek, kod kalacak. Şartlar:
   - Manifest'te INTERNET izni olmadığını kontrol eden otomatik bir test eklenecek.
   - Köprü katmanından `lightcraft-fetch`'e giden hiçbir yol açılmayacak.
   - Karar Faz 9'da APK boyutu ve güvenlik özetiyle birlikte yeniden değerlendirilecek.
5. **En az izin:** Fotoğraf açmak için Photo Picker (READ_MEDIA_IMAGES gibi geniş medya izinleri yok). Galeriye kaydetme API 29+ için
   izinsiz MediaStore ile; API 26–28 için yalnızca `WRITE_EXTERNAL_STORAGE` ve `android:maxSdkVersion="28"`. Kamera, konum, rehber,
   mikrofon izni yok. Manifest'e eklenen her izni rapora yaz.
6. **Konum bilgisi:** Dışa aktarmada "konum bilgisini kaldır" seçeneği olsun ve **varsayılan olarak açık** gelsin (motorun dışa aktarma
   meta veri politikası). Kullanıcı isterse kamera bilgisi gibi diğer EXIF alanlarını da silebilsin.
7. Kütüphane, katalog ve önbellek yalnızca uygulamanın özel depolamasında tutulur, başka uygulamalar okuyamaz. Paylaşım için oluşturulan
   geçici dosyalar paylaşım bittikten sonra ve uygulama açılışında temizlensin.
8. Yedekleme: `dataExtractionRules` / `fullBackupContent` açıkça tanımlansın; önbellek ve geçici dosyalar yedeğe girmesin.
9. Release derlemede kullanıcıya ait dosya yolu, dosya adı ya da görüntü içeriği log'a yazılmasın; `debuggable=false`, log seviyesi düşük.

**Uygulama güvenliği**
10. Fotoğraf dosyaları güvenilmeyen girdidir: bozuk ya da kötü niyetli hazırlanmış bir JPEG/RAW uygulamayı çökertmemeli. Rust tarafında
    panic yok, FFI sınırında her hata Kotlin'e düzgün bir hata olarak geçsin (UniFFI hata tipleri) ve kullanıcıya mesaj gösterilsin.
    Çok büyük çözünürlüklü dosyalar için boyut ve bellek sınırı olsun ("decompression bomb" koruması).
11. Manifest: yalnızca başlatıcı Activity ve gerçekten gereken intent filtreleri (ör. başka uygulamadan "Düzenle / Paylaş" ile gelen
    görseller) `exported=true` olsun. Dışarıdan gelen her intent ve URI doğrulansın; yalnızca beklenen MIME türleri kabul edilsin.
12. `FileProvider` yalnızca paylaşım için ayrılmış tek bir önbellek klasörünü açsın, `exported=false`, `grantUriPermissions=true`.
13. WebView kullanılmayacak.
14. Bağımlılık güvenliği: `cargo deny check` (RustSec dahil) her fazın sonunda, `deny.toml`'un başında yazan tam komutla çalıştırılsın:
    Android derlemesini denetler, masaüstü uygulamasını değil. Bilinen ve kabul edilen kayıtlar gerekçesiyle `deny.toml`'dadır, Faz 9'da
    yeniden değerlendirilir. Yeni bir kayıt çıkarsa listeye ekleme, dur ve sor. Kotlin bağımlılıklarının sürümleri sabitlensin
    (version catalog), Gradle dependency verification açılsın. GitHub'da Dependabot ve secret scanning'i açmamı hatırlat.
15. Release derlemede R8 açık olsun; UniFFI ve JNA için gerekli ProGuard kuralları eklensin ve release APK telefonda test edilsin.
16. Faz 9'da tüm bu maddeleri tek tek kontrol eden bir güvenlik özeti çıkar ve `docs/android.md`'ye yaz.

## 7. Çalışma kuralları

**Ekip çalışması ve dallar**
- `android` dalı projenin ana dalıdır. Faz 0 ve Faz 1 doğrudan `android` dalında yapılabilir. Faz 1 bittikten sonra kimse doğrudan
  `android`'e commit atmaz: her iş kendi dalında yapılır (`mert/<konu>` veya `enes/<konu>`, ör. `enes/faz3-ayarlar`) ve GitHub'da
  `android`'e Pull Request ile girer. PR'ı diğer ekip üyesi inceler.
- İş bölümü (Faz 1'den sonra; Faz 1'in tamamını Enes yapar):
  - **Enes Küçükşahin (enes2q):** motor ve köprü (Rust): `apps/colorcanyy-ffi`, önizleme, dışa aktarma, performans, bellek bütçesi,
    maske ve rötuşun motor tarafı.
  - **Mert Can Yıldırım (canyy06):** arayüz (Kotlin/Compose): ekranlar, tema ayrıntıları, kırpma, preset şeridi, kütüphane, ayarlar,
    lisanslar ekranı.
  - Değişirse burası ve `docs/android.md`'deki **Durum** bölümü birlikte güncellenir.
- Her oturumun başında `git fetch` yap ve `android` dalındaki yenilikleri kendi dalına al; eski kodun üstüne çalışma.
- Diğer kişinin alanındaki dosyaları (ör. arayüz tarafındaysan Rust köprüsünü) değiştirmen gerekirse önce sor ve PR açıklamasında belirt.
- Ortak dosyalarda (tema, `docs/android.md`, `COLORCANYY.md`, Gradle ve Cargo yapılandırması) çakışma riskine dikkat et: küçük ve
  odaklı değişiklik yap. **Durum** bölümünü güncellerken yalnızca kendi satırlarını değiştir.
- **Push etme.** Commit'leri sen at; push'u ve PR'ı, oturumdaki kişi istediğinde ve onayladığında yap. Başka bir dala ya da `android`'e
  force-push asla yapma.
- Keystore, şifre, `.env`, `local.properties`, `keystore.properties` commit'lenmesin; `.gitignore`'a ekle.
- Masaüstü ve web derlemelerini bozma: her fazdan sonra `cargo check --workspace` ve ilgili testler geçsin.

**Genel**
- Kod, yorumlar ve commit mesajları İngilizce; bana raporlar Türkçe.
- Emin olmadığın yerde tahmin yürütme, bana sor. Bir şey yapılamıyorsa ya da yarımsa açıkça söyle.
