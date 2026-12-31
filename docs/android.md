# ColorCanyy Android: analiz, plan ve durum

Bu dosya Faz 0'ın çıktısıdır ve her fazda güncellenir. Kurallar `COLORCANYY.md` içindedir.

## Durum

| Konu | Durum |
|---|---|
| Faz 0 (analiz) | Tamamlandı ve onaylandı (2026-12-18) |
| Faz 1 | Onaylandı, tamamını Enes yapıyor. Faz 1 bitti (2026-12-20): kod, derleme, telefon testleri ve Gradle dependency verification tamam. Plan Bölüm 11'de |
| İş bölümü (Faz 1'den sonra) | Enes: motor ve köprü (Rust). Mert: arayüz (Kotlin/Compose). Ayrıntı `COLORCANYY.md` Bölüm 7'de |
| NDK | 28.2.13676358, iki bilgisayarda da bu sürüm kurulu olmalı (Enes: kurulu, Mert: kurulu). Gradle'da `ndkVersion` ile sabit |
| Faz 2 köprüsü (Enes) | Sözleşme Bölüm 6'da (Mert onayladı, 2026-12-22). Kod yazıldı ve telefonda denendi (2026-12-23), ölçümler 6.8'de. RAW ve 4 GB cihaz ölçülmedi; dışa aktarma ve paylaşma arayüzü Mert'te |
| Faz 6 köprüsü (Enes) | Kırmızı maske katmanı, `toPhoto` ve `toScreen`, `mask.rename`, `mask.component`; sözleşmesi 6.2 "Maskeler" (Mert onayladı, 2026-12-24) |
| Faz 5 köprüsü (Enes) | Preset listesi, küçük resim, Miktar ile uygulama, kendi preseti, dosyadan içe aktarma; sözleşmesi 6.2 "Presetler" (Mert taslağı onayladı, 2026-12-24). Kod yazıldı ve telefonda denendi (S24 FE, 2026-12-25) |
| Faz 7 köprüsü (Enes) | Albüm listesi ve fotoğrafları, albüm adını değiştirme ve silme, son düzenleme zamanı; sözleşmesi 6.2 "Albümler ve son düzenlenenler" (Mert taslağı onayladı, 2026-12-24). Kod yazıldı ve telefonda denendi (S24 FE, 2026-12-26) |
| Silinen fotoğrafın izleri (Enes) | Küçük resimler ve günlük kayıtları silmeyle birlikte gidiyor; 6.2 "Silme" (2026-12-28). Köprü testleri geçti; telefonda 300 yapay fotoğraflık kütüphanede denendi (S24 FE, 2026-12-28, `DeleteBenchmark`): silme 55-250 ms. Gerçek fotoğraf ve RAW ile denenmedi |
| "Dijital" presetler ve tarih damgası (Enes) | Sözleşmesi 6.11 (Mert onayladı, 2026-12-26). İkisinin de kodu yazıldı ve telefonda testle denendi (S24 FE, 2026-12-26). Gerçek fotoğrafta denenmedi |
| Faz 2 arayüzü (Mert) | Birinci parça `mert/faz2-kutuphane` dalında: gezinme, Photo Picker ile ekleme, ızgara, silme, tam ekran fotoğraf. İkinci parça `mert/faz2-disa-aktar` dalında: dışa aktarma sayfası, galeriye kaydetme, paylaşma. İkisi de sahte motorla yazıldı; `mert/faz2-kopru` dalında sahte motor silindi, uygulama gerçek köprüyle çalışıyor. Emülatörde Android 9 ve 15'te test edildi; Android 8, gerçek telefon ve RAW dosyalar henüz denenmedi |
| Faz 3 arayüzü (Mert) | Birinci parça `mert/faz3-ayarlar` dalında (2026-12-24, push edildi): ortak slider, araç paneli ve sekmeler, Işık, Canlılık, Doygunluk, Efektler ve Detay slider'ları gerçek motorla. İkinci parça `mert/faz3-renk` dalında: parametrik Eğri, Karıştırıcı, Derecelendirme ve Parlaklık. Üçüncü parça `mert/faz3-menu` dalında: ⋮ menüsü (ayarları kopyala ve yapıştır, geçmiş, tümünü sıfırla, favori). Faz 8'in bir kısmı `mert/faz8-ayarlar` dalında: Ayarlar ekranı (tema, vurgu rengi, dinamik renk, panel yüksekliği, titreşim, dışa aktarma varsayılanları, Hakkında). Dil seçimi ve lisanslar ekranı yeni kütüphane kararı bekliyor. Dördüncü parça `mert/faz3-kalan` dalında: slider'lar `controls()`'tan okunuyor; beyaz dengesi ve damlalık, geri al ve yinele, önce/sonra, siyah-beyaz ve gri tonu karıştırıcısı, `renderRegion` ile yakınlaştırma. Nokta eğrisi (RGB, Kırmızı, Yeşil, Mavi) yerel `mert/nokta-egrisi` dalında (2026-12-29): okuma `develop.get`, yazma `develop.curve` |
| Faz 4 arayüzü (Mert) | Yerel `mert/faz4-kirpma` dalında (2026-12-24): serbest ve oranlı kırpma, düzleştirme, döndürme, çevirme, sıfırlama. Gerçek telefonda denenmedi |
| Faz 5 arayüzü (Mert) | Yerel `mert/faz5-presetler` dalında (2026-12-25), `enes/faz5-kopru` ile: grup çipleri, küçük resim şeridi, uygulama, Miktar, favori, kendi presetini kaydetme, yeniden adlandırma, silme, `.lcpreset` / `.xmp` içe aktarma, Türkçe adlar. Mert'in telefonunda elle denendi (2026-12-25); dosyadan içe aktarma telefonda denenmedi. "Dijital" grubunun adları ve maskesinin adı eklendi; grup, Miktar ve Flaş maskesi Mert'in telefonunda elle denendi (TECNO CK9n, Android 14, 2026-12-26) |
| Faz 6 arayüzü (Mert) | `mert/faz6-rotus` dalında (2026-12-24): Leke sil, İyileştir, Klonla ve Kırmızı göz; dokunma ve boyama, kaynağı sürükleme, yeni kaynak. Üstündeki `mert/faz6-maske` dalında: fırça, doğrusal ve radyal gradyan, Gökyüzü, Konu, Ekle / Çıkar / Kesiştir, maskeye özel ayarlar; telefonda denendi. Onun üstündeki yerel `mert/faz6-kopru-baglama` dalında (2026-12-25), bu köprüyle: "Maskeyi göster", yeniden adlandırma, tek şekil silme, lens düzeltmeli fotoğrafta doğru yer (`toPhoto` / `toScreen`). Bu son dal Mert'in telefonunda elle denendi (TECNO CK9n, Android 14); fotoğrafın kenarında ve uzun çizgide leke silme, #29 ile 2026-12-28'de |
| Faz 7 arayüzü (Mert) | Yerel `mert/faz7-kutuphane` dalında (2026-12-24): favoriler (`photo.flag`), favori ve düzenlendi rozetleri, Tümü/Favoriler çipleri, boş favori ekranı, seçimde Favori ve Ayarları yapıştır. Albümler ve Son düzenlenenler `mert/faz7-albumler` dalında (2026-12-27): albüm kartları ve ekranı, seçimden albüme ekleme ve albümden çıkarma, albüme galeriden ekleme (`docs/arayuz-tasarimi.md` Bölüm 2). Telefonda denendi (TECNO CK9n, Android 14, 2026-12-27) |
| Faz 9: lisanslar ekranı (Mert) | Yerel `mert/faz9-lisanslar` dalında (2026-12-25), `mert/faz5-presetler`'in üstünde: Ayarlar'dan açılan Lisanslar ve Lisans metni ekranları. Listelerin nasıl üretildiği ve lisans taraması Bölüm 8'de. Mert'in telefonunda elle denendi (2026-12-25) |
| Faz 9: gizlilik politikası (Mert) | Aynı dalda (2026-12-25): iki dilde metin, Ayarlar'da bağlantısı ve yeni gizlilik notu. Kuralı Bölüm 8'de. Mert'in telefonunda elle denendi; bağlantılar dal `android`'e birleşince açılır |
| Faz 8: uygulama dili (Mert) | Yerel `mert/dil-secimi` dalında (2026-12-26), `mert/faz9-lisanslar`'ın üstünde: Ayarlar'da Sistem / English / Türkçe. `MainActivity` ve temalar artık AppCompat'ın; davranışı `docs/arayuz-tasarimi.md` Bölüm 6'da. Dil seçimi ve uygulamayı kapatıp açma Mert'in telefonunda elle denendi (TECNO CK9n, Android 14, 2026-12-26) |
| Tarih damgası arayüzü (Mert) | `mert/tarih-damgasi` dalında (2026-12-27), `mert/faz7-albumler`'in üstünde, `enes/tarih-damgasi` ile: Düzenle'de Damga sekmesi, dışa aktarma sayfasında damga satırı, üç yazı tipinin lisansı. Davranışı `docs/arayuz-tasarimi.md` 4.9'da. Damga ayarı motorda değil, uygulamanın kendi kaydında (`data/Stamp.kt`) durur ve fotoğraf silinince silinir. Mert telefonda denedi (TECNO CK9n, Android 14, 2026-12-28): açma, yazı tipleri, kendi yazısı, renk, boyut, köşe, önce/sonra, yakınlaştırma, galeriye kaydetme ve WhatsApp'a paylaşma çalışıyor |
| Hata avı (Mert) | `mert/hata-avi` dalında (2026-12-28), `mert/tarih-damgasi`'nın üstünde: aceleyle iki kez basınca iki albüm ya da preset oluşması ve seçicinin iki kez açılması, yan ekranda büyük yazıyla düğmesi görünmeyen soru pencereleri, telefon doluyken galeriye kaydetmede yanlış mesaj. Her düzeltmenin testi var. Cihaz testleri Android 8.0 emülatöründe ilk kez koştu: 373/373. Damganın "Kendi yazım" penceresi, Dijital saatin yazamayacağı harflerde uyarıyor ve Terminal'e geçmeyi öneriyor. Mert telefonda denedi (TECNO CK9n, Android 14, 2026-12-28): albüm adında iki kez basma ve bu uyarı çalışıyor; öteki düzeltmeler telefonda denenmedi |

**Enes'in bilgisayarı:** Rust 1.100.1, Android hedefleri, NDK 28.2.13676358, `cargo-ndk`, `cargo-deny` ve `cargo-about` kurulu; `ANDROID_HOME` ve `ANDROID_NDK_HOME` ayarlı.
SDK platformu `android-37.1`, build-tools 37.0.0 ve `platform-tools` 37.0.4 de kurulu. Gradle, Eclipse Temurin JDK 21 ile komut satırından
çalışıyor (`JAVA_HOME` ayarlı); Android Studio şart değil. Visual Studio Build Tools kurulu olmadığı için derlemeler `RUSTUP_TOOLCHAIN=stable-x86_64-pc-windows-gnu` ile yapılıyor.

**Mert'in bilgisayarı:** Rust 1.100.1 (MSVC; Visual Studio Build Tools kurulu), Android hedefleri, NDK 28.2.13676358 (yanında 30.0.16248370),
`cargo-ndk` 4.1.2, `cargo-deny` 0.22.3, `cargo-about` 0.9.3, SDK platformu `android-37.0`, Build Tools 37.0.0 ve Android Studio'nun JDK 21'i
kurulu; `ANDROID_HOME`, `ANDROID_NDK_HOME` ve `JAVA_HOME` ayarlı. `cargo ndk -t arm64-v8a -P 26 check --locked -p lightcraft-engine` hatasız
bitti (2026-12-18). Not: sdkmanager'da API 37'nin paket adı `platforms;android-37.0`; `cargo-about` 0.9.3 ancak `--features cli` ile kurulur.
gitleaks 8.30.1 ve yerel pre-commit hook'u kurulu (Bölüm 10).

## 1. Kararlar (2026-12-18, Mert Can ve Enes)

Kuralların kendisi `COLORCANYY.md` Bölüm 5 madde 7 ve Bölüm 6 madde 4'tedir.

| Konu | Karar |
|---|---|
| `uniffi` crate'leri (`MPL-2.0`) | Kabul, `deny.toml` içinde crate bazında istisna |
| `option-ext` (`MPL-2.0`; `craft-control` → `dirs` üzerinden), `webpki-roots` (`CDLA-Permissive-2.0`; `lightcraft-fetch` üzerinden), `jpeg-encoder` (`IJG`) | Kabul, crate bazında istisna |
| Motordaki ağ kodu (`lightcraft-fetch`) | Motor değişmeyecek, kod kalacak. Faz 9'da yeniden değerlendirilecek |

Ağ kararının Faz 1'deki karşılığı:

- INTERNET testi yalnızca kaynak manifest'e değil, **birleştirilmiş** manifest'e bakmalı: bir Kotlin kütüphanesi de izin ekleyebilir.
- Köprü, motor komutlarını yalnızca bir **izin listesinden** geçirir (Bölüm 6).

Aynı gün onaylanan diğer kararlar: `serde_json` yükseltmesi ve kabul edilen güvenlik kayıtları (Bölüm 8), Faz 1'in ek istekleri
(`COLORCANYY.md` Bölüm 4).

## 2. Motor Android'de derleniyor mu?

**Evet. Derleniyor ve arm64 için `.so` olarak bağlanıyor.** `cargo check --locked -p lightcraft-engine --target aarch64-linux-android` hatasız bitti
(2026-12-18, Rust 1.100.1, varsayılan özellikler, motor kodunda değişiklik yok). Aynı deneme emülatör hedefi
`x86_64-linux-android` için de hatasız bitti.

- NDK kurulduktan sonra `cargo ndk -t arm64-v8a -P 26 check --locked -p lightcraft-engine` de hatasız bitti (NDK 28.2.13676358).
- **Bağlama:** Repo dışındaki geçici bir `cdylib`, kütüphane açma, komut, önizleme ve dışa aktarma yollarını çağırdı ve `--no-undefined` ile
  hatasız bağlandı. `.so` yalnızca `libc`, `libm` ve `libdl` istiyor; bölümleri 16 KB sayfa boyutuna hizalı.
- **Boyut:** Bu deneme derlemesi (dev profili, sembolleri atılmış) yaklaşık 56 MB. Release, LTO ve R8 ile boyut ölçülmedi; Faz 1'de ölçülmeli.
  Faz 2 köprüsüyle release derlemesi (2026-12-23, `dist` profili, R8 kapalı): `libcolorcanyy.so` 39,9 MiB, imzasız arm64 APK 49,1 MiB.
- `x86_64` hedefi yalnızca tür denetiminden geçti, bağlanmadı.
- Motor, Android'de `lightcraft-sysmem` bağımlılığının kullanılmadığı uyarısını veriyor. Bu, Bölüm 3'teki bellek bütçesi riskini
  doğruluyor: telefonun RAM miktarı okunmuyor.
- `craft-fonts` gömülmediği için motorun çizdiği Çince ve Japonca metinler (ör. filigran) boş kutu çıkar. v1'i etkilemez.

### Bağımlılık taraması

`cargo tree -p lightcraft-engine --target aarch64-linux-android -e normal,build`: 339 paket.

| Beklenen engel | Bulgu |
|---|---|
| C bağımlılıkları | Ağaçta `cc`, `cmake`, `bindgen`, `ring`, `aws-lc-sys` yok. `rav1e` (AVIF) var |
| `rfd`, `egui`, `winit` | Motorun Android ağacında yok |
| GPU | `wgpu` 30 ve `ash` (Vulkan) ağaçta |

## 3. Android'e özgü riskler

| Risk | Kaynak | Yapılacak |
|---|---|---|
| Bellek bütçesi telefonda çok büyük: `target_os = "android"` için RAM okunamıyor, bütçe 1,5 GiB varsayılıyor | `crates/engine/src/memory.rs`, `default_budget`, `total_ram` | Açılışta Kotlin `ActivityManager` değerini verir, köprü `Session::set_memory_budget` çağırır |
| Standart görüntülerde piksel sınırı 2^30 (yaklaşık 1 gigapiksel) | `crates/codecs/src/lib.rs`, `DecodeOptions` | Köprü, dosyayı açmadan önce `probe_bytes` ile boyutu okuyup kendi sınırını uygular |
| Ayar klasörü `XDG_CONFIG_HOME` veya `HOME` değişkeninden bulunuyor | `crates/engine/src/config.rs`, `config_dir` | Açılışta `set_profile_root(<filesDir>)` çağrılır. Aynı süreçte ikinci çağrı hata döndürür; köprü bunu ölümcül saymamalı |
| `Session::new()` sabit bir saat kullanıyor | `crates/engine/src/lib.rs` | `with_system_clock()` zorunlu; saat dilimi telefonda doğrulanacak |
| Motor fotoğrafı dosya yolundan okuyor, Photo Picker ise `content://` URI veriyor | `catalog::Source::File` | Fotoğraf uygulamanın özel depolamasına kopyalanır, katalog kopyayı gösterir |
| Katalog yeni dosyaları hard link ile yerleştirmeyi deniyor | `crates/catalog/src/safe_file.rs` | Hard link olmayan diskler için yedek yol var; telefonda test edilecek |
| Panic yakalama `catch_unwind` ile çalışıyor | `crates/engine/src/guard.rs` | Android derlemesinde `panic = "abort"` kullanılmayacak |

## 4. GPU kararı

**Öneri: önce CPU, GPU Faz 3'te ölçüldükten sonra.**

- CPU boru hattı motorun referansıdır; GPU onun kopyasıdır ve hata olursa CPU'ya düşer (`docs/gpu-pipeline.md`).
- GPU yolu shader aşaması başına en az 10 storage buffer istiyor (`crates/gpu/src/ctx.rs`). Bunu karşılamayan telefonlar CPU'da kalır.
- Sürücü içindeki bir çökme yakalanamaz. Motorun çökme işareti (`backend::set_init_marker`) Android'de de kurulmalı.
- Motorun kendi ölçümü masaüstünde (14 çekirdekli makine, 1920×1280) pozlama sürüklemesini CPU'da 22–42 ms, GPU'da 3,9 ms gösteriyor. Telefon
  CPU'su daha yavaş olacağı için önizleme boyutu ve `draft` kalitesi belirleyici.
- Henüz hiçbir telefonda ölçüm yok. Karar Faz 3'teki gecikme ölçümüyle kesinleşir.

## 5. v1 özellikleri için motor API'leri

Her işlem `Session::execute(id, params)` ile çalışan bir komuttur. Önizleme ve dışa aktarma ayrı işlerdir.

| Özellik | Motor API'si |
|---|---|
| Kütüphaneyi aç | `Session::new().with_fs().with_system_clock()`, `open_library(dir, false)` |
| Fotoğraf ekle | `files::probe_bytes`, `library.import` |
| Önizleme | `loupe_job`, `render_job` (önce/sonra için `before`), `region_job` (yakınlaştırma), `RenderJob::run`, `Session::accept` |
| Hızlı slider | `develop.beginInteraction`, `develop.set`, `develop.endInteraction`; `RenderJob::draft`, `with_stages` |
| Slider tanımları | `develop.controls`, `lightcraft_develop::controls` (kimlik, aralık, varsayılan, adım) |
| Işık | `light.exposure`, `light.contrast`, `light.highlights`, `light.shadows`, `light.whites`, `light.blacks` |
| Ton eğrisi | `curve.highlights`, `curve.lights`, `curve.darks`, `curve.shadows`; `develop.curve` (master, red, green, blue) |
| Renk | `wb.temp`, `wb.tint`, `color.vibrance`, `color.saturation`, `mixer.<renk>.<hue, sat, lum>`, `grading.*`, `develop.wbPick`, `develop.treatment` |
| Efekt | `effects.texture`, `effects.clarity`, `effects.dehaze`, `vignette.*`, `grain.*` |
| Detay | `detail.sharpenAmount`, `detail.sharpenRadius`, `detail.sharpenDetail`, `detail.sharpenMasking`, `detail.nrLuminance`, `detail.nrDetail`, `detail.nrContrast`, `detail.nrColor`, `detail.nrColorDetail`, `detail.nrColorSmoothness` |
| Kırpma | `crop.set`, `crop.straighten`, `crop.aspect`, `crop.autoStraighten`, `crop.reset`, `photo.rotateLeft`, `photo.rotateRight`, `photo.flipHorizontal`, `photo.flipVertical` |
| Presetler | `preset.create`, `preset.favorite`, `preset.rename`, `preset.delete`; küçük resim için `variant_job`. `preset.apply` ve `preset.import` köprüde kapalı, yerlerine 6.2 "Presetler" |
| Maskeler | `mask.add`, `mask.addComponent` (add, subtract, intersect), `mask.brushStroke`, `mask.adjust`, `mask.update`, `mask.delete` |
| Rötuş | `spot.add` (remove, heal, clone, fill), `spot.update`, `spot.refreshSource`, `spot.delete`, `redeye.add`, `redeye.delete` |
| Kütüphane | `album.create`, `album.addPhotos`, `album.removePhotos`, `album.rename`, `album.delete`, `photo.flag`, `library.filter`, `library.sort` |
| Genel | `history.previous`, `history.next` (geri al ve yinele, 6.3), `history.list`, `history.restore`, `develop.copy`, `develop.paste`, `develop.resetControl`, `develop.reset` |
| Dışa aktarma | `export::export_photo` (bayt döndürür), `ExportOptions` |

Notlar:

- `light.*`, `curve.*`, `wb.*`, `color.*`, `mixer.*`, `grading.*`, `effects.*`, `vignette.*`, `grain.*`, `detail.*` ve `crop.angle` komut değil,
  `develop.set` ile ayarlanan kontrol kimlikleridir. Köprünün izin listesine yalnızca komutlar girer.
- Motorun 41 hazır preseti `crates/engine/src/presets.rs` içindedir (`builtin`) ve 10 kategoriye ayrılır. Uygulamanın kendi beş preseti (`Digital`)
  `apps/colorcanyy-ffi/src/digital.rs` içindedir (6.11).
- 3:4 ve 9:16 oranlarının hazır adı yok; `crop.aspect` komutuna `[3, 4]` ve `orientation: "given"` verilir.
- Gökyüzü ve konu maskesinin SAM'siz klasik yolu `crates/pipeline/src/masks.rs` içindedir. Kalitesi Faz 6'da test edilecek.
- `spot.findBlemishes` indirilen bir yüz modeli istiyor; v1'de kullanılmayacak.
- `ExportOptions::remove_location` her dışa aktarmada köprü tarafından açıkça ayarlanacak, varsayılanı açık olacak.
- Parlaklık için ayrı motor ayarı yok; arayüz `curve.lights` ve `curve.darks`'ı birlikte kaydırır (Bölüm 6.10).

## 6. Köprü API'si (Faz 2)

Mert'in onayladığı sözleşme (2026-12-22); köprü kodu 2026-12-23'te yazıldı. Crate: `apps/colorcanyy-ffi`.

### 6.1 Kotlin arayüzü

Adlar ve türler, aynı imzalarla yazılmış geçici bir Rust crate'inden UniFFI 0.33 ile üretilip buraya sadeleştirildi (2026-12-22). Köprü
yazılınca bunların hepsi `com.mertcan.colorcanyy.engine` paketinde **üretilir**, elle yazılmaz.

Köprü bu türleri `engine` paketinde üretiyor. Arayüz köprüye bağlanana kadar sahte sürüm aynı adlarla başka bir pakette durur; bağlanınca
o paket silinir ve yalnızca `import` satırları değişir. `Editor.open` ve `engineVersion` arayüzün parçası
değildir.

```kotlin
interface EditorInterface {
    fun importPhoto(path: String): ImportResult
    fun photos(): List<PhotoInfo>
    fun photo(photoId: ULong): PhotoInfo
    fun deletePhotos(photoIds: List<ULong>)

    fun renderPreview(request: PreviewRequest): PixelImage
    fun renderRegion(request: RegionRequest): RegionImage
    fun thumbnail(photoId: ULong, longEdge: UInt): PixelImage
    fun trimMemory()

    /** Null when full size fits. */
    fun maxExportLongEdge(photoId: ULong): UInt?
    fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile

    fun controls(photoId: ULong): List<ControlInfo>

    fun toPhoto(photoId: ULong, points: List<ImagePoint>, space: PointSpace): List<ImagePoint>
    /** Null where the point has no place on the shown photo. */
    fun toScreen(photoId: ULong, points: List<ImagePoint>, space: PointSpace): List<ImagePoint?>

    fun presets(): List<PresetInfo>
    fun presetThumbnail(photoId: ULong, presetId: String, longEdge: UInt): PixelImage
    fun applyPreset(photoId: ULong, presetId: String, amount: UInt)
    /** Null when the photo's last change was not a preset. */
    fun appliedPreset(photoId: ULong): PresetAmount?
    fun importPresets(path: String): PresetImportResult

    fun albums(): List<AlbumInfo>
    fun albumPhotos(albumId: ULong): List<PhotoInfo>

    fun execute(photoId: ULong?, command: String, paramsJson: String): String
}

// class Editor : EditorInterface, AutoCloseable
// Editor.open(filesDir: String, deviceRamBytes: ULong): Editor
// engineVersion(): String

data class PhotoInfo(
    var id: ULong,
    var fileName: String,
    var width: UInt,
    var height: UInt,
    var isRaw: Boolean,
    var favorite: Boolean,
    var edited: Boolean,
    var revision: ULong,
    /** Size after cropping and turning. */
    var outputWidth: UInt = 0u,
    var outputHeight: UInt = 0u,
    /** Seconds since 1970 (UTC); null for a photo that is not edited. */
    var editedAt: ULong? = null,
    /** When the photo was taken, by the camera's clock: "2026-07-04T12:30:00" (6.11). */
    var capturedAt: String? = null,
)

data class AlbumInfo(
    var id: ULong,
    var name: String,
    var photoCount: UInt,
    /** The first photo of albumPhotos; null in an empty album. */
    var coverPhotoId: ULong?,
)

data class ImportResult(
    var photo: PhotoInfo,
    var alreadyInLibrary: Boolean,
    /** The file came with too many spots and masks: the photo was added without any of them. */
    var spotsAndMasksLeftOut: Boolean = false,
)

data class PreviewRequest(
    var photoId: ULong,
    var maxWidth: UInt, var maxHeight: UInt,
    var draft: Boolean,
    var before: Boolean = false,
    /** The mask to show in half-transparent red. */
    var maskOverlay: UInt? = null,
    /** A preset to show the photo with, without changing it. */
    var preset: PresetAmount? = null,
    /** The date stamp (6.11). */
    var stamp: DateStamp? = null,
)

/** The edges go from 0 to 1 across the photo as shown, cropped and turned. */
data class RegionRequest(
    var photoId: ULong,
    var left: Double, var top: Double, var right: Double, var bottom: Double,
    var maxWidth: UInt, var maxHeight: UInt,
    var before: Boolean = false,
    var draft: Boolean = false,
    var maskOverlay: UInt? = null,
    var preset: PresetAmount? = null,
    var stamp: DateStamp? = null,
)

/** The edges the image really has: the ones asked for, moved to whole pixels. */
data class RegionImage(
    var image: PixelImage,
    var left: Double, var top: Double, var right: Double, var bottom: Double,
    var reduced: Boolean,
)

data class ControlInfo(
    var id: String,
    var min: Double, var max: Double, var defaultValue: Double, var step: Double,
    var decimals: UInt,
    var value: Double,
    /** plain, centered, temp, tint, gradient, hue, sat, lum or rainbow */
    var trackKind: String,
    /** The colour band of a hue, sat or lum track, else 0. */
    var trackBand: UInt,
)

/** Parts of the width and the height; beside the photo they lie outside 0..1. */
data class ImagePoint(var x: Double, var y: Double)

enum class PointSpace {
    MASK,      // mask.* and develop.wbPick
    RETOUCH,   // spot.* and redeye.*
}

data class PresetInfo(var id: String, var name: String, var group: String, var favorite: Boolean, var builtIn: Boolean)

/** The amount is in percent, 0 to 200. */
data class PresetAmount(var presetId: String, var amount: UInt)

data class PresetImportResult(
    var imported: List<PresetInfo>,
    var alreadyThere: UInt,
    /** Ids of imported presets that also set something the app cannot do. */
    var incomplete: List<String>,
)

data class PixelImage(var width: UInt, var height: UInt, var rgba: ByteArray)

enum class ExportFormat { JPEG, PNG, WEBP }
enum class ExportMetadata { ALL, ALL_EXCEPT_CAMERA, NONE }
enum class ExportStage { RENDERING, SAVING }

data class ExportSettings(
    var format: ExportFormat,
    var quality: UInt,
    var longEdge: UInt?,
    var metadata: ExportMetadata,
    var removeLocation: Boolean = true,
    var stamp: DateStamp? = null,
)

data class ExportedFile(var path: String, var fileName: String, var mimeType: String, var width: UInt, var height: UInt)

interface ExportListener {
    /** false cancels the export. */
    fun onStage(stage: ExportStage): Boolean
}

sealed class EditorException(message: String) : Exception(message) {
    class InvalidRequest(message: String) : EditorException(message)
    class NotSaved(message: String) : EditorException(message)
    class LibraryInUse(message: String) : EditorException(message)
    class Unsupported(message: String) : EditorException(message)
    class TooLarge(message: String) : EditorException(message)
    class Corrupt(message: String) : EditorException(message)
    class OutOfMemory(message: String) : EditorException(message)
    class StorageFull(message: String) : EditorException(message)
    class Cancelled(message: String) : EditorException(message)
    class Internal(message: String) : EditorException(message)
}
```

### 6.2 Kurallar

**Genel**

- Bütün fonksiyonlar **bloklar** ve arka plan thread'inden çağrılır. `trimMemory` de öyle: `onTrimMemory` ana thread'de gelir, çağrı arka
  plana atılır. Hepsi `EditorException` fırlatabilir; tek istisna `trimMemory`.
- Uygulamada tek bir `Editor` vardır, `Application` tutar. `deviceRamBytes`, `ActivityManager.MemoryInfo.totalMem` değeridir. Önbellek
  bütçesini ve boyut sınırlarını köprü bundan hesaplar; Kotlin ayrıca bütçe seçmez.
- Hata metinleri İngilizcedir ve dosya yolu içerebilir: kullanıcıya gösterilmez, release'te log'a yazılmaz. Kotlin, hatanın türüne göre
  `strings.xml` metnini seçer.

**İçe aktarma**

- Kotlin, `content://` dosyasını kendi önbelleğine kopyalar ve yolunu verir. Köprü dosyayı kütüphaneye (`<filesDir>/library/Originals`)
  alır. **Her sonuçta** (başarı, zaten var, hata) önbellekteki dosyayı Kotlin siler; dosya o anda yoksa sorun değildir.
- Fotoğrafın adı, verilen yolun son parçasıdır. Kotlin görünen adı temizler (`/`, `\` ve `..` olmaz) ve uzantıyı korur; ad uzantısızsa
  uzantı MIME türünden eklenir. Motor, RAW biçiminin adını uzantıdan alıyor.
- Aynı içerik kütüphanede varsa yeni kayıt açılmaz: `alreadyInLibrary = true` ve var olan fotoğraf döner. Uygulamadaki kopyası kaybolmuş ya
  da kısalmışsa verilen dosyadan geri konur; düzenlemeler kalır.
- Desteklenmeyen tür (HEIC dahil) `Unsupported`, okunamayan dosya `Corrupt`, sınırı aşan dosya `TooLarge` verir. İçeriği tanınmayan bir
  dosyanın uzantısı jpg, jpeg, png, webp, tif ya da tiff ise `Corrupt`, değilse `Unsupported` olur. Boyut, pikseller açılmadan önce dosya
  başlığından okunur. Piksel verisi bozuk RAW, içindeki küçük JPEG ile açılmaz, `Corrupt` verir. Sınırın değeri düşük bellekli emülatörde ölçülerek seçilecek.
- Şimdiki sınırlar (geçici, `limits.rs`): dosya en çok RAM/16 (en fazla 512 MiB). Piksel sayısı en çok RAM/5 ÷ biçimin bayt/pikseli
  (6.9'daki tablo) ve en fazla 150 milyon. RAW'da kırpılmış boyuta değil, sensörün tamamına bakılır.
- Başka bir programda düzenlenmiş RAW, ayarlarını dosyanın içinde getirir ve köprü onları alır. Sınırlardan biri aşılırsa fotoğraf **hiçbir lekesi
  ve maskesi olmadan** eklenir, öbür ayarları kalır ve `spotsAndMasksLeftOut = true` döner; arayüz bunu kullanıcıya söyler (alanı Mert onayladı).
  Noktası olmayan lekeler her zaman atılır; bir şey çizmedikleri için `spotsAndMasksLeftOut` onları saymaz.
  Atılanlar geçmişte de yoktur, özgün dosya değişmez. Uygulama tam o sırada kapansa da ağır hâli kütüphanede kalmaz. Fotoğraf zaten
  kütüphanedeyse alan `false` gelir.
- Fotoğrafın sınırları (geçici, `limits.rs`): toplam 200 leke ve maske bileşeni (presetteki gibi; lekelerin noktaları da sayıldığı için tek noktalı
  en çok 197 leke) ve bundan ayrı olarak maskelerde 20.000 fırça noktası. Presette ise maske noktaları 200'ün içinde sayılır. Neden: motor
  bunları her önizlemede yeniden çiziyor. S24 FE'de, 24 MP DNG ile 1080×1620 önizleme:

  | Dosyadaki | Ekleme | Önizleme |
  |---|---|---|
  | düzenlemesiz | 0,6-0,8 sn | 0,3 sn |
  | 200 leke (boy 0,01) | 1,1 sn | 4,7-5,1 sn |
  | 20.000 fırça noktası (boy 0,03) | 1,3 sn | 4,5 sn |
  | 120 leke, 12 maskede 10.800 nokta | 1,1-1,3 sn | 4,1-5,6 sn |

  Süre boyla hızla artar: 100 leke 0,03 boyda 11 saniye, 2000 fırça noktası 0,1 boyda 5 saniye. Sınırlar boya bakmaz.
- Dosyanın içindeki ayarlar kaydedilemeyecek kadar büyük sayılar taşıyorsa `importPhoto` `Corrupt` verir ve fotoğraf eklenmez: böyle tek bir
  kayıt bütün kütüphanenin açılmasını engellerdi.
- Çoklu seçimde Kotlin dosyaları tek tek verir; ilerleme çubuğu ve hata listesi böylece Kotlin'de kalır.
- Dosya kütüphanenin kilidi dışında okunur: büyük bir fotoğraf eklenirken `photos()` ve diğer çağrılar onu beklemez.
- Kayıt diske yazılamazsa fotoğraf eklenmez ve `Internal` döner; `importPhoto` hiçbir zaman `NotSaved` vermez.
- `photos()` fotoğrafları eklenme sırasına göre, yeniden eskiye verir. `width` ve `height`, yönü düzeltilmiş özgün boyuttur;
  uygulamada yapılan döndürme ve kırpmayı yansıtmaz.
- `revision`, fotoğrafın görünümünü değiştiren her düzenlemede değişir: ayar, preset, kırpma, döndürme, maske, rötuş ve bunların geri
  alınması. Favori ve albüm değişiklikleri onu değiştirmez. Yalnızca eşitliği karşılaştırılır; büyüklüğünün anlamı yoktur ve uygulama
  kapanınca saklanmaz. Ekrandaki küçük resmin anahtarı `(id, revision, longEdge)` olur. Düzenleme ya da sürükleme bitince `photo(photoId)`
  ile yeniden okunur.

**Silme**

- `deletePhotos` kalıcıdır: kayıt silinir, sonra uygulamadaki kopya silinir. Çöp kutusu yoktur ve geri al ile dönmez. Köprü yalnızca
  `library/Originals` altındaki dosyaları siler; başka bir yolu asla silmez. Denetim, `..` ve sembolik bağlar çözülmüş yol üzerinde yapılır.
  Dosyayı kullanan başka bir kayıt varsa dosya kalır. `photo.delete` ve `photo.deletePermanently` izin listesine girmez.
- Silme `NotSaved` dönerse fotoğraf listeden çıkmıştır, kopyası durur: kayıt diskten silinmeden dosya silinmez, yoksa uygulama kapanınca
  fotoğraf dosyasız geri gelirdi. Kayıt yazılınca kopya da silinir (sonraki komut, ekleme, silme ya da kapanış). O zamana kadar aynı
  fotoğrafı eklemek `Internal` verir. Açılışta kayıtsız dosya aranmaz.
- Silme, fotoğrafın `library/thumbs`'taki küçük resimlerini ve önizlemelerini, `library/catalog.log`'daki kayıtlarını (dosya adı,
  düzenlemeler, konum) da kaldırır. Kalan fotoğrafların kütüphanede (512 px) ve düzenleyicide şu an görünen resimleri durur; eski
  hâllerininkiler de gider ve istenirse yeniden çizilir. Disk doluysa ya da uygulama o anda kapanırsa bu temizlik bir sonraki açılışta
  tamamlanır; uygulamaya hata dönmez.

**Önizleme**

- `renderPreview` tek bir görüntü döndürür; Bölüm 6'nın ilk hâlindeki `request_preview` ve `PreviewListener` kalktı. "Son istek kazanır"
  Kotlin'dedir: istekler `conflate` edilmiş bir akıştan, tek bir coroutine'de çalıştırılır. Başlamış bir render yarıda kesilemediği için
  geri çağrımın kazancı yoktu; bu hâlinin sahtesi de kolaydır.
- Sürüklerken `draft = true` ve yaklaşık yarı boyut; parmak kalkınca `draft = false` ve tam boyut. Render, motorun kilidi dışında çalışır;
  bu sırada diğer çağrılar beklemez.
- Önizleme, kırpılmış fotoğrafın kendi boyutundan büyütülmez. İstenen kutu en çok 4096 px kenarla sınırlanır.
- `trimMemory` çözülmüş kaynakları ve bellekteki önizlemeleri bırakır; o sırada süren önizleme de belleği yeniden doldurmaz. Diskteki küçük resimler kalır. Sonraki önizleme fotoğrafı yeniden
  çözer, yani yavaş olur. Öneri: `TRIM_MEMORY_UI_HIDDEN` ve üstünde çağrılsın.

- `before = true` fotoğrafı eklendiği hâliyle verir; şimdiki kırpma, döndürme ve çevirme kalır.

**Yakınlaştırma (`renderRegion`, Faz 3)**

- Yalnızca istenen alanı üretir. `%100` için gereken boyut `outputWidth` × `outputHeight`; bundan büyütülmez. Kenarlar 0..1 dışına taşarsa
  kesilir; alan boşsa ya da kenar sayı değilse `InvalidRequest`. Görüntüyü yerleştirirken yanıttaki kenarlar kullanılır.
- `reduced = true`, bellek yetmediği için istenenden az ayrıntı verildiğini söyler. O sırada dışa aktarma sürüyorsa ya da leke düzeltmeleri
  fotoğrafın tek seferde tutulamayacak kadar geniş bir alanını okuyorsa da böyledir. Bozuk ya da bulunamayan dosya yine `Corrupt` verir.
- Aynı anda tek bölge üretilir, ikincisi sırasını bekler. Slider değişikliği, `controls` ve önizleme beklemez. Ama işlemciyi paylaşırlar:
  bilgisayarda 24 MP'lik fotoğrafta taslak önizleme tek başına 17-20 ms, bölge üretilirken 33-137 ms sürdü (2026-12-24, telefonda ölçülmedi).
  Bu yüzden slider sürüklenirken yeni bölge istenmemesi önerilir.
- Bölge üretilirken başlatılan dışa aktarma, onun bitmesini bekler.
- İlk ayrıntılı bölge fotoğrafı tam boy açar, sonrakiler açılmış kopyayı kullanır.

**Dışa aktarma**

- Köprü, `outputDir` içine `<özgün ad>_colorcanyy.<uzantı>` dosyasını yazar ve yolunu döndürür. Klasör Kotlin'in önbelleğindedir. MediaStore'a
  kopyalama, paylaşma ve dosyayı silme Kotlin'in işidir. Hata ya da iptalde yarım dosya kalmaz.
- Bu yol Kotlin tarafında bayt dizisi oluşmasını önler. Kodlanmış dosya, yazılana kadar Rust belleğinde bir kez bütün olarak durur.
- `longEdge = null` tam boyuttur; fotoğraf büyütülmez. `metadata = NONE` iken `removeLocation` etkisizdir, çünkü hiçbir şey yazılmaz.
- **İlerleme yüzde değil, aşamadır.** Motor tek bir fotoğrafın içinde ilerleme bildirmiyor.
- **İptal, başlamış render'ı durdurmaz.** `onStage` `false` dönünce bir sonraki aşamaya geçilmez, dosya yazılmaz ve `Cancelled` fırlatılır.
  Arayüz sayfayı hemen kapatabilir, ama iş bitene kadar işlemci ve bellek kullanımda kalır; bu sırada yeni dışa aktarma başlatılmaz.
- **Bellek:** Gereken miktar düzenlemeye göre değişir (6.9): 24 MP'lik tam boy, düzenlenmemiş JPEG'de 0,9 GiB, RAW'da ya da ayrıntı ve maske
  ayarlarıyla 1,8 GiB'a kadar. Motorun bellek denetimi Android'de çalışmaz, çünkü RAM miktarını okuyamıyor.
  Denetimi köprü yapar: sığmıyorsa başlamadan `OutOfMemory` verir. Bu durumda uygun mesaj "daha küçük bir boyut seç" olmalı.
- `maxExportLongEdge`, bu fotoğrafın geçerli kırpmasıyla cihazın belleğine sığan en büyük uzun kenarı verir; `null`, tam boyutun sığdığı
  anlamına gelir; hiçbir boyut sığmıyorsa `0` döner. Denetim: 6.9'daki hesap ≤ RAM'in 3/10'u (sınır geçici). Değer düzenlemeyle de değişir. Aynı denetimi `exportPhoto` da kullanır, yani izin verilen bir boyut bu denetimden dönmez. Dışa aktarma sayfası her
  açıldığında çağrılır; sığmayan boyutlar baştan kapatılır, özel boyutun üst sınırı da bu değerdir. Render sırasında bellek yine de
  yetmeyebilir.
- Diskte yer yoksa `StorageFull`.
- WebP'nin bir kenarı en çok 16384 px olabilir. Daha uzunu başlamadan `TooLarge` verir; JPEG ve PNG'de bu sınır yoktur.
- Dosya önce `outputDir/.export.part` olarak yazılır. Uygulama tam o sırada kapanırsa bu dosya kalır; açılıştaki önbellek temizliği silmeli.
- **Köprü testi:** `removeLocation = true` iken JPEG, PNG ve WebP çıktısının ne EXIF'inde ne XMP'sinde konum kalır.

**Slider'lar (`controls`, Faz 3)**

- `controls(photoId)` bütün slider'ların bu fotoğraftaki aralığını, eklendiği andaki değerini (`defaultValue`) ve şimdiki değerini verir.
  Fotoğraf seçmez, süren sürüklemeyi bitirmez. Fotoğraf açılınca ve slider dışındaki her değişiklikten sonra (geri al, yinele, yapıştırma,
  preset, `develop.wbPick`) yeniden okunur.
- Beyaz dengesinin ölçeği fotoğrafa göredir. RAW: sıcaklık 2000..50000 kelvin, renk tonu -150..150. Diğerleri ve kamerasının ölçüsü
  bilinmeyen RAW'lar: ikisi de -100..100. Ayrım `isRaw` ile değil `max` ile yapılır. `develop.set` slider'daki değeri alır, motorun ölçeğine
  köprü çevirir; verilen değer `controls`tan aynen geri gelir. `develop.wbPick` yanıtındaki ve `develop.get` içindeki değerler ise motorun
  ölçeğindedir (hep kelvin), slider için kullanılmaz.
- `defaultValue`, `develop.set` ile verilince ya da `develop.resetControl` çağrılınca fotoğraf eklendiği andaki değere döner. Beyaz dengesinin
  iki slider'ı da dönmüşse sonuç "çekildiği gibi" olur: görüntü birebir aynıdır ve bu, düzenleme sayılmaz.
- `develop.controls` komutu geçici olarak duruyor ve aynı sayıları veriyor; uygulama `controls`a geçince kalkacak.
- `develop.get` bütün ayarları JSON verir; slider olmayanlar için: `treatment` (`"color"`, `"bw"`), `curve.master|red|green|blue`.

**Maskeler (Faz 6)**

- `maskOverlay = maskId`, `renderPreview` ve `renderRegion`da fotoğrafı maskenin seçtiği yer %50 kırmızı olarak verir. Maskenin etkisi altında
  görünmeye devam eder, taslakta da çalışır. Boş ya da silinmiş maskede fotoğraf katmansız gelir, hata vermez.
- Maske, rötuş ve damlalık komutları ekrandaki noktayı değil **kırpılmamış fotoğraftaki** noktayı ister. `toPhoto`, ekranda görünen fotoğraftaki
  noktayı (sol üst 0,0; sağ alt 1,1) komuta verilecek noktaya çevirir, `toScreen` geri çevirir. Kırpma, düzleştirme, döndürme, çevirme ve RAW'ın lens
  düzeltmesi hesaba katılır. Lens düzeltmesi varsa `MASK` ve `RETOUCH` farklı nokta verir.
- İkisi de noktaları 0..1'e **kırpmaz**: fotoğrafın dışındaki nokta dışarıda kalır, kırpılan alandaki maske noktası `toScreen`den 0..1 dışında gelir.
  `null`, lens ya da distorsiyon düzeltmesinin yer vermediği noktada gelir: genelde fotoğraftan çok uzakta, güçlü bir düzeltmede fotoğrafın kendi
  köşesinde de. Arayüz `null`ı her noktada karşılar. Sayı olmayan nokta `InvalidRequest` verir.
- İkisi de süren render'ı, içe ya da dışa aktarmayı beklemez ve fotoğraf seçmez. Liste alırlar: bir fırça yolu tek çağrıda çevrilir.
- `toPhoto` yalnızca noktaları çevirir. `spot.add` içindeki `source` ile `spot.update` içindeki `source`, `move` ve `moveSource` nokta değil
  **farktır** (`[dx, dy]`): iki ucu da `RETOUCH` ile çevir, farkı gönder (`source` için kaynak eksi hedef).
- `source` verilmeyen `spot.add` ile `spot.refreshSource`, kaynağı çizginin tamamına bakarak seçer (`spots.rs`): kaynak görünen fotoğrafın içinde
  ve çizginin dışındadır. Motor yalnızca ilk noktaya bakıyordu; kenardan başlayan çizgide yer bulamıyor, ortadakinde de kusuru çoğu zaman yine
  kusurla kapatıyordu. Çevresinde yer olan tek dokunuşta seçim motorundur. Uygun yer yoksa komut motora olduğu gibi gider: `spot.add` yine ekler.
- Bilinen sınır: motor kırmızı gözü lens düzeltmesinden önceki fotoğrafta arar. Lens düzeltmeli RAW'da kenara yakın bir gözde düzeltme gözün
  yanına düşebilir; hangi `PointSpace` verilirse verilsin değişmez.
- Fırçanın `size` değeri çapı değil **yarıçapıdır**. O da radyalin `rx` ve `ry` değerleri de kırpılmamış fotoğrafın uzun kenarının oranıdır.
- Bir fırça çizgisi: `develop.beginInteraction`, ilk noktayla `mask.brushStroke`, sonra çizginin bütün noktalarıyla `"continue": true`, en sonda
  `develop.endInteraction`. Böyle tek adım olur. `continue` son çizginin yerine yenisini koyar: her çağrı aynı `id`yi ve bütün fırça ayarlarını
  (`size`, `feather`, `flow`, `density`, `erase`, `autoMask`) yeniden verir, verilmeyen ayar varsayılana döner. `id` verilmezse son etkin maske boyanır.
- `develop.get` içindeki maske noktaları `{"x": …, "y": …}`, `mask.brushStroke` ve `mask.add` ise `[x, y]` alır. `mask.update`, `develop.get`teki
  `shape` biçimini ister.
- `mask.adjust` aralıkları: `exposure` -4..4; `contrast`, `highlights`, `shadows`, `whites`, `blacks`, `temp`, `tint`, `saturation`, `texture`,
  `clarity`, `dehaze`, `sharpness`, `noise` -100..100; hepsinin sıfırı 0. `controls()` bunları vermez.
- `mask.rename` (`{"id": 1, "name": "…"}`) ve `mask.add` içindeki `name`: baştaki ve sondaki boşluk atılır; boş ya da 100 karakterden uzun ad
  `InvalidRequest`. Ad değiştirmek geçmişe bir adım ekler. Ad verilmezse motor "Mask 1" yazar.
- `mask.component` (`{"id": 1, "component": 0, "action": "delete"}`) maskeden bir bileşeni siler; son bileşen silinince maske de silinir. Motor ilk
  bileşeni hep "ekle" sayar: sıradaki "çıkar" ya da "kesiştir" ise arayüz ilk bileşenin Sil düğmesini pasif yapar (Mert, 2026-12-24).
- Silinen son maskenin kimliği yeni maskeye verilebilir; maske resimleri yalnızca kimlikle önbelleklenmez, `revision` da eklenir.

**Presetler (Faz 5)**

- `presets()` önce motorun 41 hazır presetini verir (10 grup: `B&W`, `Color`, `Film`, `Food`, `Landscape`, `Portrait`, `Seasons`, `Style`, `Urban`,
  `Vintage`), ardından beş `Digital` preseti (6.11), sonra kullanıcınınkileri. Hazır ad ve gruplar İngilizcedir, çevirisini Kotlin yapar. Bir grubun presetleri art arda gelmeyebilir:
  `groupBy { it.group }`.
- `presetThumbnail` preseti %100 miktarla çizer; uzun kenar en çok 512 px, `0` `InvalidRequest` verir. Fotoğrafı değiştirmez, diğer çağrılar onu
  beklemez. Resim **uygulanmış presetten önceki** ayarlarla çizilir (uygulanmış preset yoksa şimdikilerle), yani preset uygulamak ya da Miktar'ı
  değiştirmek şeridi değiştirmez. `revision` bu resimler için yeterli bir anahtar değildir: ayarlar aynı, presetten önceki hâl farklı olabilir
  (ör. presetten sonra pozlama değiştirilip elle eski değerine getirilirse). Fotoğrafı değiştiren her çağrıdan sonra resimler yeniden istenir,
  yenisi gelene kadar eskisi durur; aynı kalanlar önbellekten gelir.
- **Miktar:** sürüklerken `renderPreview(preset = PresetAmount(id, amount), draft = true)`, parmak kalkınca bir kez `applyPreset`. `preset`
  fotoğrafı değiştirmeden, `applyPreset`ten sonra görünecek hâli verir; `renderRegion`da da çalışır. `before = true` iken etkisizdir.
- Miktar, renk derecelendirmede (`grading`: `shadows`, `midtones`, `highlights`, `global`) `hue` ve `sat`ı birlikte, renk olarak karıştırır (kural
  Mert'in, 2026-12-28). %100'e kadar fotoğrafın ve presetin rengi vektör olarak karışır; %100'ün üstünde `hue` presetinki, `sat` presetin `sat`ı x Miktar olur,
  en çok 100. Renkler birbirini tam götürürse `hue` presetinkidir. `lum` motordaki gibi ölçeklenir, %0 hiçbir şeyi değiştirmez. Örnek: turuncu (40, `sat` 30)
  üstüne mavi (215, `sat` 20) %50'de (50, 5), %100'de (215, 20), %200'de (215, 40). Kaydedilmiş presette renksiz bölge `hue` 0 ve `sat` 0'dır;
  o bölgede fotoğrafın rengi yalnızca solar, kırmızıya dönmez. Motor iki sayıyı ayrı ölçeklediği için bunu köprü yapar.
- `applyPreset` hep presetten önceki ayarların üstüne uygular, başka bir preset öncekinin yerine geçer. Dokunma ve ardından gelen Miktar
  değişiklikleri geçmişte tek adımdır, geri al presetten öncesine döner. Uygulanmış preset aynı miktarla yeniden uygulanınca hiçbir şey değişmez.
  Süren bir sürükleme önce biter ve kendi adımı olur. 200'den büyük miktar, bilinmeyen fotoğraf ya da preset `InvalidRequest`.
- `appliedPreset`: fotoğrafın şimdiki adımı bir presetse onu ve miktarını verir; uygulama yeniden açılmış ya da presetin adı değişmiş olsa da.
  Presetten sonra başka bir ayar değiştiyse ya da preset silindiyse `null` (silinenle aynı ayarları taşıyan başka bir preset varsa
  onu verir). Ayar değiştiyse sonraki preset şimdiki ayarların üstüne uygulanır. Ayrıca saklanmaz, geçmişten
  bulunur. Adı da etkisi de aynı olan iki presetten listedeki ilkini verir.
- Presetin `history.list` içindeki adı `Preset: <ad> <miktar>%` biçimindedir.
- `preset.create` (`{"name": "…", "group": "…", "groups": ["light", "color"]}` → `{"id": "…"}`) fotoğrafın şimdiki ayarlarını kaydeder. `group`
  verilmezse `User Presets`. `groups` verilmezse kırpma, maske, rötuş, kırmızı göz ve mercek bulanıklığı dışındaki her şey; adlar `develop.copy`deki gibi.
- `preset.rename` (`{"id": "…", "name": "…"}`), `preset.delete` (`{"id": "…"}`), `preset.favorite` (`{"id": "…", "favorite": true}`). Hazır presetin
  adı değiştirilemez, kendisi silinemez (`InvalidRequest`), ama favoriye eklenebilir. Ad ve grup kuralı maskedeki gibi: baştaki ve sondaki boşluk
  atılır; boş ya da 100 karakterden uzunu `InvalidRequest`. Aynı ad iki kez kullanılabilir.
- Preset silmek, uygulandığı fotoğrafları değiştirmez. Silinen presetin kimliği yeni bir presete verilebilir: silince ekrandaki resmi de bırakılır.
- `importPresets`, `importPhoto` gibi çalışır: Kotlin dosyayı önbelleğe kopyalar, yolunu verir ve **her sonuçta** siler. Her çağrı tek dosya alır,
  yalnızca `.lcpreset` ve `.xmp`. Preset dosyadaki adını ve grubunu alır; yoksa dosyanın adını ve `Imported Presets` grubunu.
- Listede zaten olan preset yeniden eklenmez, `alreadyThere` sayar. `incomplete`, eklenen ama uygulamada olmayan bir şey de isteyen presetlerdir:
  tanınmayan ayar, model gerektiren maske ya da gürültü azaltma, uygulamada olmayan renk profili, fotoğrafta ölçülmesi gereken otomatik beyaz
  dengesi. Gerisi çalışır, arayüz bunu söyler.
- Başka uzantı, klasör ve fırça ayarı taşıyan XMP `Unsupported`; okunamayan ya da içinde preset olmayan dosya `Corrupt`; sınırı aşan `TooLarge`;
  olmayan dosya `InvalidRequest`. Dosyadaki bir preset bile bozuksa hiçbiri eklenmez. Kaydedilemeyecek kadar büyük sayılar taşıyan bir preset
  bazen ancak uygulanırken anlaşılır: o zaman `applyPreset` `Corrupt` verir ve fotoğraf değişmez.
- Dosyadaki noktası olmayan lekeler alınmaz: motor onlar için bir şey çizmez, `incomplete` de saymaz. `develop.get` presetten böyle bir leke getirmez.
- Şimdiki sınırlar (geçici, `limits.rs`): dosya 4 MiB, dosyada 1000 preset, bir presette toplam 200 leke ve maske bileşeni (boyanmış çizgilerin 50
  noktası bir tane sayılır). Motor bunları tek tek çizer: sınırın hemen altındaki en ağır presetin küçük resmi bilgisayarda 6-16 saniye sürdü. Uzun adlar
  100 karaktere kısaltılır.
- Otomatik perspektif taşıyan preset başka bir fotoğrafın düzeltmesini getirmez: `applyPreset` onu bu fotoğrafta hesaplar. Bunun için fotoğrafı
  çözebilir ve uzun sürebilir; diğer çağrılar beklemez.
- Bilinen sınır: kırpma grubuyla kaydedilmiş bir preset fotoğrafı döndürüyorsa, fotoğrafta zaten olan maske ve lekeler küçük resimde ve
  `preset`li önizlemede döndürülmeden görünür. Preset uygulanınca doğru yerdedirler.

**Albümler ve son düzenlenenler**

- `albums()` yalnızca kullanıcının albümlerini verir; akıllı albüm, klasör ve hızlı koleksiyon görünmez ve albüm komutları onlarda
  `InvalidRequest` verir. Aynı adla ikinci albüm olabilir.
- Liste ada göredir, büyük ve küçük harf ayrılmaz; ama Ç, Ş, ı gibi harfler Z'den sonra gelir. Telefonun dilindeki sıra için Kotlin
  `java.text.Collator` ile yeniden sıralar.
- `albumPhotos` `photos()` ile aynı kayıtları aynı sırayla verir: kütüphaneye eklenme, yeniden eskiye. Albüme eklenme sırası kullanılmaz.
  Kapak bu listenin ilk fotoğrafıdır; silinen ya da albümden çıkarılan fotoğraf sayılmaz ve kapak olmaz. Olmayan albümde `InvalidRequest`.
- `album.create` yanıtında `id` vardır. Ad kuralı presetle aynıdır: 1-100 karakter, baştaki ve sondaki boşluk atılır, uymayan ad
  `InvalidRequest` verir. `album.rename` için de geçerlidir: `{"id": 3, "name": "..."}`.
- `album.delete` (`{"id": 3}`) yalnızca albümü siler, fotoğraflar kütüphanede kalır. Geri alması yoktur; silmeden önce onay sorulur. Her çağrı
  tek albüm alır, `ids` `InvalidRequest` verir.
- Favoriler: `photos().filter { it.favorite }`. Son düzenlenenler:
  `photos().filter { it.editedAt != null }.sortedByDescending { it.editedAt }`.
- `editedAt` her düzenlemede değişir: ayar, preset, kırpma, döndürme, maske, rötuş ve düzenlenmiş hâle dönen geri al ya da yinele. Favori ve
  albüm onu değiştirmez. Bütün düzenlemeler sıfırlanınca ya da geri alınınca `null` olur; `edited` ile her zaman birlikte değişir.
- Ayarlarını dosyanın içinde getiren fotoğraf (6.2 "İçe aktarma") düzenlenmiş sayılır ve `editedAt` eklenme zamanıdır.
- Bilinen sınır: motor zamanı telefonun gösterdiği saatle, dilimsiz saklar. Telefonun saat dilimi değişirse eski zamanlar kayar; başka
  dilimde ya da kış saatine geçilen saatte yapılmış düzenlemelerin sırası şaşabilir.

**Komutlar (`execute`)**

- Yalnızca izin listesindeki komutlar çalışır, gerisi `InvalidRequest` verir. İndirme komutlarına köprüden ulaşılamaz; listeyi bir Rust
  testi korur.
- Düzenleme komutları motorda **etkin** fotoğrafta çalışır. Kotlin seçim yapmaz, `photoId` verir; köprü gerekirse o fotoğrafı seçer.
  `library.select` bu yüzden izin listesine girmez. Köprü yalnızca etkin fotoğraf değişecekse seçim yapar: `library.select` açık slider
  hareketini bitirdiği için her çağrıda seçmek sürüklemeyi bölerdi.
- `NotSaved`, komutun çalıştığını ama diske yazılamadığını söyler; değişiklik bellekte bekler ve sonraki komutta yeniden denenir. Yazılamayan
  preset için de böyledir; `applyPreset` ve `importPresets` de bu kurala uyar. Yazılamayan, fotoğraf değişirken biten slider hareketi olsa da
  istenen komut yine çalışır. Yanıtı gereken bir okuma komutu yeniden çağrılabilir.
- `develop.paste` yalnızca ayarı değişecek fotoğraflara uygulanır; hiçbiri değişmeyecekse geçmişe adım eklenmez ve `{"changed": 0}` döner.
- Etkin fotoğraf isteyen bir komut `photoId = null` ile çağrılırsa `InvalidRequest`. `album.create` gibi komutlarda `null` verilir.
- `id` parametresi yalnızca albüm, preset ve maske komutlarında verilebilir (fotoğraf `photoId` ile adlandırılır). `photoId` ile `ids`
  birlikte verilmez; `album.create` `addSelected` almaz. `object` ve `prompt` türü maskeler `Unsupported` verir.
- `library.import` izin listesinde yoktur; içe aktarmanın tek yolu `importPhoto` olur. Komut `execute` ile açık kalsaydı, kayıt Kotlin'in
  sileceği önbellek dosyasını gösterebilir ya da dosya başka bir klasöre taşınabilirdi.
- `preset.apply` izin listesinde yoktur: uygulanmış bir presete başka miktar vermek hiçbir şeyi değiştirmiyor, geçmişe yine de adım ekliyordu.
  Yerine `applyPreset` var. `preset.import` da yoktur, tek yol `importPresets`.
- `edit.undo` ve `edit.redo` izin listesinde yoktur (6.3).

### 6.3 Geri alma

`edit.undo` oturumun tek yığınını kullanıyor: başka bir fotoğrafın düzenlemesini, içe aktarmayı ya da silmeyi geri alabilir.

**Karar:** Geri al ve yinele, motorda zaten bulunan fotoğraf geçmişiyle yapılır: `history.previous` ve `history.next`. Her fotoğrafın kendi
adım listesi ve konumu var; adımlar slider, eğri, kırpma, yön, maske ve rötuşun tamamını saklıyor. Kazançları: başka fotoğrafa dokunmaz,
silinen fotoğraf geri gelmez, uygulama yeniden açılınca da çalışır. Düğmelerin etkinliği `history.list` içindeki `cursor` ve liste
uzunluğundan bulunur.

- Favori ve albüm değişiklikleri bu geçmişe girmez, yani geri al düğmesi onları geri almaz.
- Testle doğrulandı (`history_tests.rs`, preset için `presets_tests.rs`): geri al yalnızca adı verilen fotoğrafı etkiler; sürükleme, preset, kırpma, döndürme, maske ve rötuş
  birer adımdır. Geri alınacak ya da yinelenecek adım yoksa komut hiçbir şey yapmaz, hata da vermez. Süren bir sürükleme önce biter, yani
  geri alınan adım o olur.

### 6.4 Sonraki fazlarda eklenecekler

Komutların hepsi motorda var; yazıldıkları fazda izin listesine girer.

| Faz | Eklenecek |
|---|---|
| 3 | Eklendi: `controls()`, `PreviewRequest.before`, `renderRegion`, `PhotoInfo.outputWidth` ve `outputHeight`, `develop.get`, `history.previous`, `history.next` |
| 4 | `PreviewRequest.applyCrop`, `crop.rotateAspect` |
| 5 | Eklendi: `presets`, `presetThumbnail`, `applyPreset`, `appliedPreset`, `importPresets`, `PreviewRequest.preset`, `RegionRequest.preset`, `preset.rename`, `preset.delete` (6.2 "Presetler") |
| 6 | Eklendi: `maskOverlay`, `toPhoto`, `toScreen`, `mask.rename`, `mask.component` (6.2 "Maskeler") |
| 7 | Eklendi: `albums`, `albumPhotos`, `PhotoInfo.editedAt`, `album.rename`, `album.delete` (6.2 "Albümler ve son düzenlenenler") |

Yeni kayıt alanları varsayılan değerle eklenir, var olan Kotlin çağrıları bozulmaz.

### 6.5 Mert'in kararları (2026-12-22)

1. **WebP v1'de kalır.** Motor WebP'yi yalnızca kayıpsız yazıyor (`encode_webp_lossless`), `quality` etkisiz. Kalite slider'ı yalnızca
   JPEG'de görünür, WebP "kayıpsız" diye yazılır.
2. **İlerleme ve iptal** yukarıdaki sınırlarla v1 için yeterli.
3. **Geri alma** 6.3'teki gibi, her fotoğrafın kendi geçmişiyle.

### 6.6 Repo denetimleri

Yeni crate'ler `xtask/src/layers.rs` içindeki `TABLE` listesindedir, yoksa `cargo xtask layers` hata verir. Köprü `#![forbid(unsafe_code)]`
ile derlenir; unwrap, expect ve panic yasağı geçerlidir.

### 6.7 Faz 2 kararları (2026-12-22, Mert Can ve Enes)

| Konu | Karar |
|---|---|
| İş bölümü | Enes: önizleme, içe ve dışa aktarma, silme, bellek, hata türleri. Mert: gezinme, Photo Picker, görüntüleme, dışa aktarma sayfası, paylaşma, galeriye kaydetme |
| Sıra | Önce bu API, onaydan sonra iki taraf paralel |
| Silme | v1'de çöp kutusu yok, silme kalıcı |
| Hız ölçümü | Mert'in telefonu: Tecno Camon 20 Premier 5G (Dimensity 8050, 8 GB RAM, 1080×2400) |
| Bellek denemesi | 4–6 GB RAM için düşük bellekli emülatör; hız orada ölçülmez. Gerçek düşük RAM'li telefon Faz 3'e kadar bulunacak |

### 6.8 Faz 2 köprü ölçümleri (2026-12-23)

Samsung Galaxy S24 FE (SM-S721B), Android 17, 8 GB RAM, debug APK. Fotoğraflar testte üretilen yatay JPEG'ler (renk geçişi);
bellek, sürecin ölçüm sırasındaki tepe değeridir (`VmHWM`).

| Fotoğraf | İçe aktarma | Önizleme çıktısı, tepe, ortanca süre | Taslak süre | Dışa aktarma |
|---|---|---|---|---|
| 12 MP | 345 MiB | 1080×810, 626 MiB, 62 ms | 25 ms | 706 MiB (tam boy) |
| 24 MP | 463 MiB | 1080×720, 590 MiB, 59 ms | 26 ms | 1163 MiB (tam boy) |
| 50 MP | 627 MiB | 1080×810, 829 MiB, 61 ms | 27 ms | 1787 MiB (uzun kenar 6911 px'e sınırlı) |

- Süreler, her turda pozlama değiştirilerek render ve `Bitmap` kopyasını kapsar. Fotoğrafın ilk önizlemesi (çözme dahil) 246-364 ms.
- Aktarım, 1080×2400: ortanca 12,6 ms, en kötü 17,4 ms (15 ms'nin üstünde). 540×1200: ortanca 3,3 ms.
- Dışa aktarmadaki bellek artışı, hesabın (kaynak × 12 + çıktı × 36) %83-85'i.
- Cihaz testleri: 14 testin 14'ü geçti (Mert'in `EditorContractTest`'i gerçek köprüyle).
- **Ölçülmedi:** dik fotoğraf (3:4 önizleme 1080×1440, piksel sayısı yaklaşık iki kat), gerçek çekim (yapay dosyalar çok küçük, içe aktarma
  iyimser), RAW, 4 GB'lık cihaz ya da emülatör. Sınırlar bu yüzden geçici.

### 6.9 Dışa aktarmanın bellek hesabı (2026-12-24)

Bilgisayarda, her bellek ayırmayı sayan geçici bir programla ölçüldü (6-50 MP; JPEG, PNG, WebP, DNG). Telefonda ölçülen sürecin tepesi daha
yüksektir: uygulamanın kendi belleği üstüne eklenir.

Hesap, iki adımın büyüğüdür (`limits.rs`, `export_bytes`):

- Çözme: kaynak piksel × 24, RAW'da × 29. Dik çekilmiş fotoğraf döndürülürken bellekte iki kopya durur. Eski hesap tek kopya sayıyordu: 24 MP dik fotoğraf
  2048 px'e aktarılırken 370 MiB hesaplanıyor, 537 MiB kullanılıyordu.
- İşleme: kaynak piksel × 12 + çıktı pikseli × katsayı.

| Düzenleme | Katsayı | 24 MP tam boy, ölçülen |
|---|---|---|
| Yok, pozlama, kontrast, beyazlar, siyahlar, renk, eğri, vinyet, gren, kırpma, geometri | 30 | 910 MiB |
| Bunlarla birlikte Parlak Alanlar ya da Gölgeler | 50 | 1,4 GiB |
| Diğer hepsi (netlik, doku, ayrıntı, maske, rötuş, saçak giderme) ve bütün RAW'lar | 82 | 1,8 GiB |

- **Sınır:** RAM'in 3/10'u. Dışa aktarmalar emülatörde 2 GB'ta 550 MB, 4 GB'ta 1203 MB kullanıp sorunsuz bitmişti; sınır buna yakın
  (yaklaşık 600 ve 1200 MB, uygulamanın kendi belleği hariç).
  4 GB'lık telefonda 24 MP tam boy tablonun ilk satırındaki düzenlemelerle sığar, diğerleriyle sığmaz. Gerçek telefonda henüz ölçülmedi.
- Uzun kenarı 1280'e kadar olan dışa aktarmalar hesaptan fazlasını isteyebilir (en çok 390 MiB ölçüldü), ama fotoğrafı ekranda açmak da aynı
  belleği ister.
- **Denendi, eklenmedi:** çıktıyı yatay parçalar halinde işlemek. Belleği yarıya indiriyor, ama Parlak Alanlar, Gölgeler, netlik ve pus giderme
  geniş bir komşuluğa baktığı için sert kenarlı fotoğrafta parça sınırında 15/255'e varan fark kalıyor. Farkı yok edecek kadar geniş pay,
  kazancın çoğunu geri alıyor.

**Fotoğraf eklenirken** dosyanın her pikseli için gereken bellek (`opening_bytes_per_pixel`, 8 MP ile ölçüldü). JPEG ve RAW çözülürken
küçültülür, diğerleri önce tam boy çözülür:

| Biçim | Ölçülen | Sınırda kullanılan |
|---|---|---|
| JPEG / dört renkli (CMYK) JPEG | 2-6 / 32 | 12 / 33 |
| RAW (yalnızca sıkıştırılmamış Bayer DNG ölçüldü) | 2,5 | 12 |
| PNG 8 bit / 16 bit | 16-21 / 17-37 | 21 / 37 |
| WebP, GIF, BMP | 16-21 | 21 |
| TIFF 8 bit / daha derin | 16-32 / 33-49 | 33 / 49 |
| AVIF | 28-46 | 47 |
| JPEG XL ve ölçülmeyen diğerleri | 44-69 | 69 |

Ekranda açmak bunun üstüne küçültme payı ekler (JPEG ve RAW dışında; 24 MP'de hesapça yaklaşık 175 MB). JPEG XL'in boyutu artık pikseller çözülmeden okunur.

### 6.10 Faz 3 kararları (2026-12-24, Mert Can ve Enes)

| Konu | Karar | Kim |
|---|---|---|
| Parlaklık | `curve.lights` ve `curve.darks` birlikte kayar, motorda ayrı ayar açılmaz. Eğri'deki slider'larla ilişkisi: `docs/arayuz-tasarimi.md` Bölüm 12 | Mert |
| Üst veride "Software" | Dışa aktarılan dosyada "LightCraft" yerine "ColorCanyy" yazacak | Enes |
| Dışa aktarma belleği | Bellek hesabı ve sınır düzeltilecek; arayüz `maxExportLongEdge`'i olduğu gibi kullanır | Enes |

### 6.11 Tarih damgası ve "Dijital" presetler (2026-12-26)

**Durum: Mert onayladı, 2026-12-26.** "Dijital" presetlerin ve tarih damgasının (`apps/colorcanyy-ffi/src/stamp.rs`) kodu yazıldı. İkisi de
telefonda testle denendi (S24 FE, 2026-12-26, `BridgeTest.kt`). Gerçek fotoğrafta denenmedi, presetlerin sayıları öneridir.

#### A) Tarih damgası

```kotlin
data class DateStamp(
    var text: String,
    var font: StampFont,
    /** 0xRRGGBB, sRGB. */
    var color: UInt,
    /** The height of a digit as a part of the photo's short edge, 0.01 to 0.15. */
    var size: Double,
    var corner: StampCorner,
)

enum class StampFont { SEGMENT, TERMINAL, PIXEL }
enum class StampCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

// PreviewRequest, RegionRequest ve ExportSettings'e eklenir:
    var stamp: DateStamp? = null,

// PhotoInfo'ya eklenir:
    /** When the photo was taken, by the camera's clock: "2026-07-04T12:30:00". Null when the file does not say. */
    var capturedAt: String? = null,
```

**Kurallar**

- Damga fotoğrafın düzenlemesi değildir: kütüphaneye yazılmaz, geçmişe adım eklemez, `revision` ve `editedAt` değişmez, `thumbnail` onu
  göstermez. Son seçilen damgayı Kotlin saklar.
- Metni Kotlin yazar, köprü tarih biçimlemez. `capturedAt` `null` ise damga kendiliğinden doldurulmaz, kullanıcı metni kendisi yazar.
- Metin tek satırdır, 1-40 karakter; boş metin, satır sonu, aralık dışı `size` ya da yazı tipinde olmayan karakter `InvalidRequest` verir. Yoksa
  o karakterin yerine boş kutu çizilirdi. `SEGMENT` yalnızca rakam, boşluk, `.`, `:` ve `-` alır; arayüz metin kutusunu buna göre sınırlar.
- Renk üç yazı tipinde de serbesttir. Hazır renkler ve renk seçici arayüzdedir (Mert).
- Boyut bir rakamın yüksekliğidir ve kısa kenara oranlıdır; üç yazı tipi aynı boyutta aynı yükseklikte durur. Kenar boşluğu sabittir (kısa kenarın %4'ü). Fotoğrafa sığmayan metin sığana kadar küçülür.
- Köşe, fotoğrafın ekranda görünen (kırpılmış ve döndürülmüş) hâline göredir.
- Önizleme, yakınlaştırılmış bölge ve dışa aktarma aynı çizimi kullanır. `renderRegion` damganın yalnızca o bölgeye düşen kısmını gösterir.
- `before = true` iken damga çizilmez; `preset` alanı da öyle davranıyor.
- Damga görüntünün parçasıdır: `ExportMetadata.NONE` ve `removeLocation` onu etkilemez. Üst verisi silinmiş dosyada da tarih okunur.

**Çekim tarihi**

- `capturedAt` saat dilimi taşımaz, bu yüzden `editedAt` gibi epoch saniye değil, metindir. Kotlin `LocalDateTime.parse` ile okur. Motorun
  tarihinde saat dilimi ya da milisaniye olabilir, köprü onları atar; yalnızca yıl ya da ay biliniyorsa `null` verir.
- Motor sırayla çekim, sayısallaştırma ve dosyadaki genel tarih alanına (`DateTime`) bakar. Yalnızca sonuncusu kalmışsa bu, fotoğrafı
  kaydeden başka bir uygulamanın yazdığı tarih olabilir; ayırt edilmez.
- Bugün motor, dosyada tarih yoksa yerine dosyanın değişme tarihini yazıyor (`import/job.rs`). Android'de dosya önbelleğe yeni kopyalandığı
  için bu, eklenme zamanıdır. Köprü `importPhoto`'da motora o tarihi vermez, alan `null` kalır. `crates/*` değişmez.
- Bu düzeltmeden önce eklenmiş, tarihsiz fotoğraflarda yanlış tarih kayıtlı kalır; ayırt edilemez. Silip yeniden eklemek gerekir. Uygulama
  yayımlanmadığı için yalnızca bizim test kütüphanelerimizi etkiler.

**Motorun damgası (`Watermark`) nasıl kullanılacak**

- Metin damgasının yazı tipi Inter'e sabit, ama damga metin yerine saydam bir resim de alabiliyor. Köprü yazıyı kendi yazı tipiyle resme çizer,
  dışa aktarırken motora o resmi verir; önizlemede ve bölgede aynı resmi kendisi yerleştirir. Motor değişmez.
- Çizim için `ab_glyph` kullanılır. Motor onu zaten kullandığından `Cargo.lock`'a yeni paket girmez, yalnızca köprünün `Cargo.toml`'u değişir.
- Testle denendi: damga önizlemede ve dışa aktarılan dosyada aynı piksellere düşüyor (tam boyut PNG'de renk farkı en çok 2 basamak).
- Bellek ölçüldü (2026-12-26, bilgisayarda, kalite 90 JPEG): 24 MP'de en yüksek an damgasız 916, damgalı 916 MiB; 50 MP'de ikisinde de 1914 MiB.
  En büyük damga (boyut 0,15, fotoğraf eninde) en çok 2 MiB ekliyor. Bu yüzden `maxExportLongEdge` değişmedi.
- Damga, telefonda 1080×2400 taslak kareye yaklaşık 4 ms ekliyor (97 yerine 101 ms).
- Damganın resmi, dışa aktarma sürerken `outputDir` içinde `.stamp.png` olarak durur ve sonunda silinir. Motor yeni damgayı dosyanın
  değişme zamanından tanır; köprü her damgaya ayrı bir zaman yazar, yoksa çok hızlı iki dışa aktarmanın ikincisine eski damga basılabilirdi.
  Motor son damganın açılmış hâlini bellekte tutar: her zamanki boyutta 1-2 MiB, en büyüğünde 13 MiB.

**Yazı tipleri**

| `StampFont` | Yazı tipi | Görünüm | Lisans | Türkçe harf |
|---|---|---|---|---|
| `SEGMENT` | DSEG7 Classic Bold (keshikan, v0.46) | Yedi parçalı dijital saat | OFL 1.1, ayrılmış ad "DSEG" | Yok; rakam, boşluk, `.`, `:` ve `-` |
| `TERMINAL` | VT323 (Peter Hull) | Eski terminal ekranı | OFL 1.1 | Hepsi var, `/` ve `'` da |
| `PIXEL` | Press Start 2P (CodeMan38) | 8 bit oyun | OFL 1.1, ayrılmış ad "Press Start 2P" | Hepsi var, `/` ve `'` da |

- Lisanslar 2026-12-26'da projelerin kendi lisans dosyalarından okundu. Karakterleri Mert dosyalarda denetledi: DSEG7'de `/`, `'`
  ve virgül yok. Bir test bunu dosyalarda yeniden denetliyor.
- **`SEGMENT`'te aralıkları köprü verir.** Yazı tipinin kendi genişlikleriyle nokta sıfır yer kaplar, "1" de hanesinin sağına yaslanır, "26.12.2026"
  yamuk durur. Köprü her karakteri çizilen kısmının sınırlarına göre yerleştirir ve aralarına eşit boşluk koyar: boşluk = 8'in hane
  genişliği eksi çizilen genişliği. Metindeki boşluk karakteri hane genişliğinin 0,55'i kadardır. Ölçüyü Mert denedi. Diğer iki yazı tipi kendi
  aralıklarıyla çizilir.
- Ayrılmış ad yüzünden dosyalar değiştirilmeden eklenir; karakter ayıklayıp küçültmek, adı da değiştirmeyi gerektirirdi.
- Dosyalar ve lisans metinleri `apps/colorcanyy-ffi/fonts/` altında durur; `assets/ATTRIBUTION.md`'ye satırları eklenir, `cargo xtask assets`
  denetler. Lisans metinleri uygulamadaki lisans ekranında da görünmeli (`COLORCANYY.md`).
- Üst projenin kuralı fontları ayrı bir depoda (`craft-fonts`) tutmaktır. O depo bizim olmadığı için burada istisna yapılır ve
  `assets/ATTRIBUTION.md`'deki nota yazılır.
- `docs/arayuz-tasarimi.md`'deki "APK'ya font gömülmez" kuralı arayüz içindir; damga yazı tipleri istisna olarak yazılmalı (Mert).

#### B) "Dijital" preset grubu

**Sorularının cevabı**

- Hazır preset maske taşıyabilir. Miktar maskeyi de ölçekler: maskenin gücü (`adjust.amount`) Miktar ile çarpılır, %200'de iki katına çıkar.
  %0'da maske hiç eklenmez.
- Radyal maske flaş için uygundur: merkez 0,5 / 0,5, yarıçap uzun kenarın oranı, yumuşak kenar.

**Yeni fonksiyon yok.** Presetler `presets()` listesine, var olan 41 hazır presetin ardından gelir; `presetThumbnail`, `applyPreset`,
`appliedPreset`, Miktar ve favori aynen çalışır. Hazır presetler `crates/engine` içinde tanımlı olduğu için bunları köprü kendi listesinden,
kütüphane açılmadan önce ekler. `builtIn = true` olur: adları değiştirilemez, silinemez, favorileri saklanır.

- Grup adı `Digital` (sabit, İngilizce; "Dijital"i `strings.xml` verir). Hazır preset sayısı 46, grup sayısı 11 olur.
- Kimlikler `cc.digital.` ile başlar ve bir daha değişmez.

| Kimlik | Ad | Görünüm | Flaş maskesi |
|---|---|---|---|
| `cc.digital.party-flash` | Party Flash | Patlak beyaz, sert kontrast, koyu kenar | Var, güçlü |
| `cc.digital.night-flash` | Night Flash | Koyu arka plan, soğuk gölge, belirgin gren | Var, güçlü |
| `cc.digital.pocket` | Pocket Digital | Canlı renk, sert kontrast, fazla keskinlik | Yok |
| `cc.digital.cold-sensor` | Cold Sensor | Soğuk ton, düşük doygunluk, hafif gren | Yok |
| `cc.digital.low-light` | Low Light | Soluk siyah, yoğun gren, vinyet | Var, hafif |

- Kullanılan ayarlar: `light`, `curve`, `color`, `vignette`, `grain`, `detail` ve radyal maske. Her presetten aynı fotoğrafta önce/sonra örneği
  PR'a eklenir; görünüşe birlikte karar verilir.
- Soğuk ton `wb` ile değil, kırmızı ve mavi kanalın eğrisiyle verilir. `wb.temp` RAW'da kelvindir ve kullanıcının beyaz dengesini ezer; akşam ışığında çekilmiş
  RAW ile JPEG'de aynı preset farklı görünürdü. `grading` da kullanılmaz: presetler yazılırken Miktar onun renk açısını kaydırıyordu (artık
  kaydırmıyor, 6.2 "Presetler").

**Arayüzde görülecekler ve sınırlar**

- Flaş, fotoğrafın maske listesinde "Flash" adıyla görünür; kullanıcı onu düzenleyip silebilir. O zaman `appliedPreset` `null` olur.
- Başka bir preset seçilince flaş da gider, geri al da onu kaldırır.
- **Presetten sonra başka bir ayar değişirse** sonraki preset şimdiki ayarların üstüne uygulanır (6.2) ve eski flaş yerinde kalır. Aynı preset
  %50 ile yeniden seçilince flaş eski gücünde kalırdı, çünkü motor aynı maskeyi ikinci kez eklemez; flaşı farklı bir preset seçilince de iki
  flaş üst üste binerdi. Bu yüzden köprü, yeri ve biçimi değiştirilmemiş eski "Digital" flaşını yeni preset uygulanırken kaldırır. Kullanıcının
  taşıdığı ya da kendi yaptığı maskeye dokunmaz. Yalnızca gücü değiştirilmiş flaş da kalkar. %0'da preset hiçbir şeyi değiştirmez, eski flaş da
  kalır.
- **Kopyala/yapıştır flaşı taşımaz:** `develop.copy` maskeleri varsayılan olarak almaz. Kullanıcı presetli bir fotoğrafın ayarlarını
  yapıştırırsa renkler gelir, flaş gelmez; isteyen kopyalama penceresinde "Maskeler"i işaretler. `preset.create` de maskeleri kendiliğinden almaz.
- Maskenin yeri kırpılmamış fotoğrafa göredir: yana kırpılmış fotoğrafta flaş ortada durmaz.
- Testle denendi: Miktar flaşın gücünü ölçekliyor, `appliedPreset` beşinde de doğru dönüyor. %50, %100 ve %200 görünümüne yapay sahnelerde
  bakıldı. Gerçek fotoğraflarda görünüşe daha bakılacak.
- Süre (S24 FE, 11 MP, `PreviewBenchmark`, ortanca): 540×1200 taslak kare "Dijital" presetlerle 110-121 ms, karşılaştırma için Warm Glow ile
  95 ms. Kaynak bellekteyken küçük resim 1,6-1,7 ms.

#### Kararlar (2026-12-26, Mert)

| Konu | Karar |
|---|---|
| `capturedAt` | Metin |
| Yazı tipleri | DSEG7 Classic Bold, VT323, Press Start 2P. DSEG7'nin ince hâli fotoğrafta zor okunuyor |
| `SEGMENT` aralıkları | Çizilen kısma göre, yukarıdaki ölçüyle |
| `SEGMENT` metni | Arayüz rakam ve işaretle sınırlar |
| Renk | Üç yazı tipinde de serbest, `color` alanı yeterli |
| Kopyalama | Kural değişmez, flaş kendiliğinden taşınmaz |
| Eski flaş | Yeni preset seçilince kalkar; kullanıcının taşıdığı ya da kendi yaptığı maskeye dokunulmaz |
| Presetler | Beş ad ve flaşlı olanlar uygun |

Sıra: önce "Dijital" presetler, sonra tarih damgası; ikisi ayrı dal ve PR.

## 7. Sürümler (2026-12-18'de resmi depolardan okundu)

| Bileşen | Sürüm |
|---|---|
| minSdk / targetSdk / compileSdk | 26 / 36 / 37.1 (Compose 1.13 en az 37.1 istiyor; paket `platforms;android-37.1`, iki bilgisayarda da gerekli) |
| Build Tools / NDK | 37.0.0 / 28.2.13676358 |
| Gradle / Android Gradle Plugin | 9.9.4 / 9.5.3 |
| Kotlin | 2.5.0 |
| Compose BOM / Material 3 | 2026.12.00 / 1.5.0 |
| Navigation Compose | 2.10.2 |
| Lifecycle ViewModel Compose | 2.11.1 |
| Activity Compose | 1.13.0 |
| AppCompat | 1.8.0 (yalnızca uygulama dili için) |
| Coroutines | 1.11.0 |
| DataStore | 1.3.0 |
| Core KTX | 1.20.0 |
| JNA | 5.19.1 |
| AboutLibraries | 15.3.0 |
| Coil (gerekirse) | 3.7.0 |
| UniFFI / cargo-ndk | 0.33.0 / 4.1.2 |

- **targetSdk 36:** Google Play, 31 Ağustos 2026'dan beri yeni uygulamalar ve güncellemeler için API 36 veya üstünü istiyor
  ([kaynak](https://developer.android.com/google/play/requirements/target-sdk)).
- **Lisanslar:** Tablodaki AndroidX, Compose, Coroutines, AboutLibraries ve Coil paketlerinin POM dosyaları Apache-2.0 diyor. JNA
  `LGPL-2.1-or-later` veya `Apache-2.0`; Apache-2.0 seçeneği kullanılacak. Dolaylı bağımlılıkların taraması Bölüm 8'de.
- Bu sürümler Faz 1'de birlikte derlendi (DataStore ve Coil projede yok). AboutLibraries'in yalnızca Gradle eklentisi kullanılıyor;
  uygulamaya kitaplığı girmiyor.

## 8. Lisans ve güvenlik denetimi (`cargo-deny` 0.22.3, 2026-12-18)

Denetim `lightcraft-engine` için, repo kökündeki `deny.toml` ve Android hedefleriyle çalıştırıldı. Komut dosyanın başında yazıyor.

| Denetim | Sonuç |
|---|---|
| Kaynaklar (yalnızca crates.io ve `storytold`) | Geçti |
| Lisanslar | Geçti. İstisnalar kaldırılınca yalnızca `option-ext`, `webpki-roots` ve `jpeg-encoder` kalıyor. `uniffi` istisnaları crate henüz ağaçta olmadığı için "not encountered" uyarısı veriyor |
| Güvenlik kayıtları (RustSec) | Geçti: `serde_json` yükseltildi, kalan 9 kayıt gerekçesiyle kabul edildi |

**Düzeltilen:** `serde_json` 1.0.154 → 1.0.157 (RUSTSEC-2026-0649, -0650, -0659). `Cargo.lock`'ta
başka paket değişmedi. -0649 ve -0650 yalnızca `serde_json`'ın `raw_value` özelliği açıkken geçerli. Workspace'te bu özelliği yalnızca
`lightcraft-mcp` açıyor; motorun Android derlemesinde kapalı. Yani Faz 0 raporundaki "kötü niyetli bir preset uygulamayı çökertebilir"
ifadesi Android için yanlıştı. Yükseltme, `lightcraft-mcp` içeren derlemeleri korumak ve denetimi temiz tutmak için yapıldı.

**Bilinen ve kabul edilen** (`deny.toml` içinde `ignore`, Faz 9'da yeniden değerlendirilecek):

| Paket | Kayıtlar | Gerekçe |
|---|---|---|
| `rustls-webpki` 0.102.8 | RUSTSEC-2026-0049, -0098, -0099, -0104, -0382 | Yalnızca `lightcraft-fetch` üzerinden gelen ağ kodu; INTERNET izni yok |
| `rsa` 0.9.10 | RUSTSEC-2023-0071 | Aynı |
| `curve25519-dalek` 4.1.3 | RUSTSEC-2026-0620 | Aynı |
| `crypto-bigint` 0.5.5 | RUSTSEC-2026-0387 | Aynı |
| `chrono` 0.4.45 | RUSTSEC-2026-0543 | Bakımı bırakılmış, güvenli sürüm yok. Motor genelinde kullanılıyor |

`cargo deny` ayrıca crates.io'dan geri çekilmiş (yanked) paketler için uyarı veriyor; bunlar denetimi düşürmüyor. `serde_core` 1.0.229 bunlardan
biri, ama `serde_json` yükseltmesi onun değişmesini gerektirmedi.

**2026-12-23:** Faz 2 köprüsü (`apps/colorcanyy-ffi`) üzerinden `cargo deny check`: güvenlik kayıtları, yasaklar, lisanslar ve kaynaklar geçti.
`cargo check --workspace --locked`, `cargo xtask layers` ve `roots`, köprü testleri (65) ve clippy de geçti.

### Lisanslar ekranı ve Kotlin taraması (2026-12-25)

**Kotlin:** Release uygulamasına giren bütün kütüphaneler, dolaylı olanlar dahil, Apache-2.0. Tek çift lisanslı paket JNA; Apache-2.0
seçeneğiyle kullanılıyor. JNA'nın `.so` dosyasının içinde MIT lisanslı `libffi` de var; POM'da yazmadığı için listeye elle eklendi
(metni `android/licenses/libffi.txt`, JNA 5.19.1'in kaynağından).

**Rust:** `cargo-about` 327 crate listeliyor (motorun kendi crate'leri hariç; onlar LightCraft satırında). Hepsi Bölüm 5'teki izinli
listede ya da `deny.toml`'daki istisnalarda. `cargo-about` yalnızca crate'lerin lisansına bakar: motorun içindeki veriler için `NOTICE`
geçerlidir (ör. CIE renk eşleme fonksiyonları, CC-BY-4.0) ve metni LightCraft satırında, craft-libs'inki `craft-*` satırlarında görünür.

| Liste | Nasıl üretilir | Ne zaman hata verir |
|---|---|---|
| Android kütüphaneleri | AboutLibraries Gradle eklentisi, her derlemede, çevrimdışı | Apache-2.0 dışında bir lisans gelirse derleme durur (`aboutLibraries`, `android/app/build.gradle.kts`) |
| Rust crate'leri | `cd android && ./gradlew updateRustLicenses`; çıktısı `android/app/src/main/res/raw/rust_libraries.json`, repoda durur | Liste uygulamaya giren crate'lerle aynı değilse paketleme durur (`verifyRustLicenses`) |
| Diğerleri (Rust standart kütüphanesi, Material Symbols, `libffi`, Inter) | Elle, `Licenses.kt` | |

- **Rust bağımlılığı değişince:** `updateRustLicenses` çalıştırılır ve JSON dosyası aynı commit'e girer. `cargo-about` yalnızca bunun için
  gerekir; normal derleme ve CI onsuz çalışır. Yeni bir lisans istisnası gelirse `deny.toml` ile `android/licenses/about.toml` birlikte
  değişir.
- **Kotlin bağımlılığı değişince:** AboutLibraries bütün POM dosyalarını okur, bu yüzden `verification-metadata.xml` onları da içerir:
  `./gradlew --write-verification-metadata sha256 :app:prepareLibraryDefinitionsRelease`.
- Eklenti yalnızca Gradle'ın eklenti deposunda var. `settings.gradle.kts` o depoyu yalnızca bu eklentiye açar. Dosyaya eklenen 141
  sağlama toplamının hepsi resmi depolardan ayrıca indirilip karşılaştırıldı.

### Gizlilik politikası (2026-12-25)

Metin iki dilde ve aslı bu iki dosyadır: `docs/gizlilik-politikasi.md` ve `docs/privacy-policy.md`. Uygulama, Ayarlar'daki "Gizlilik politikası" satırından
GitHub'daki `android` dalında duran metni açar; bu yüzden dosyaların adı ve yeri değişmez.

**Kural:** Yeni bir özellik yeni bir bilgi kullanır ya da saklarsa, veya izin isterse, iki dildeki politika da **aynı PR'da** güncellenir
(üstteki tarih dahil). Bu, köprüdeki ve motordaki değişiklikler için de geçerlidir: dışa aktarılan dosyaya yazılan bilgiler, silinen
fotoğraftan kalan kayıtlar, geçici dosyalar.

**Silinen fotoğraf (2026-12-28):** Köprü, silme sırasında fotoğrafın kopyasını, `library/thumbs`'taki resimlerini ve `library/catalog.log`'daki
kayıtlarını birlikte kaldırır (6.2 "Silme"). Paylaşım için hazırlanan kopyayı (`cache/share`) uygulama siler (`Exporter.photosRemoved`).
**Dikkat:** Motor, kayıt biçimi değişen bir sürüme geçince ya da bozuk bir günlük bulunca eski dosyaların kopyasını saklar
(`catalog.snap.v*`, `catalog.log.v*`, `catalog.log.damaged-*`; `docs/catalog-persistence.md`). Köprü bunları temizlemiyor. Bugün böyle bir
kopya oluşturan sürüm geçişi yok; motor güncellenirken bakılacak.

## 9. Yapılmayan denetimler

- `serde_json` yükseltmesinden sonra `cargo check --workspace --locked` ve preset testleri geçti (158 test; 1 performans ölçümü atlandı).
  Testlerin geri kalanı çalıştırılmadı.
- Motor Faz 1'de telefonda çalıştı (Bölüm 11, G6). Emülatörde henüz denenmedi.

## 10. Sır denetimi: yerel pre-commit hook'u

Her bilgisayarda commit'ten önce stage'lenmiş değişiklikler gitleaks ile taranır (`COLORCANYY.md` Bölüm 6 madde 2). Hook yalnızca o
bilgisayardadır, repoya girmez. Sır bulunursa ya da gitleaks bulunamazsa commit durur. `--no-verify` kullanılmaz.

1. `winget install --id Gitleaks.Gitleaks` (MIT lisanslı). winget programı kendi paket klasörüne kurup PATH'e ekler; açık kabuklar
   yeni PATH'i ancak yeniden başlayınca görür. Hook bu yüzden winget klasörlerine de bakar.
2. Aşağıdaki içeriği `.git/hooks/pre-commit` olarak, LF satır sonuyla kaydet.
3. Dene: rastgele bir sahte anahtar (ör. `ghp_` ve 36 harf/rakam) yazılmış bir dosyayı stage'le; `git commit` durmalı. Sonra
   `git restore --staged <dosya>` ile çıkar ve dosyayı sil.

```sh
#!/bin/sh
# Local hook (not committed): stops the commit if gitleaks finds a secret in the staged changes,
# or if gitleaks cannot be found. A shell opened before `winget install` lacks the new PATH, so look in winget's folders too.
bin=$(command -v gitleaks 2>/dev/null)
if [ -z "$bin" ] && [ -n "$LOCALAPPDATA" ]; then
    lad=$(cygpath -u "$LOCALAPPDATA" 2>/dev/null || printf '%s' "$LOCALAPPDATA")
    for c in "$lad/Microsoft/WinGet/Links/gitleaks.exe" "$lad"/Microsoft/WinGet/Packages/Gitleaks.Gitleaks_*/gitleaks.exe; do
        [ -x "$c" ] && bin=$c && break
    done
fi
[ -n "$bin" ] || { echo "pre-commit: gitleaks not found, commit stopped (winget install --id Gitleaks.Gitleaks)" >&2; exit 1; }
"$bin" git --pre-commit --staged --redact --no-banner --verbose ||
    { echo "pre-commit: gitleaks found a possible secret in the staged changes, commit stopped" >&2; exit 1; }
```

## 11. Faz 1 planı (2026-12-18)

**Amaç:** Motorun sürümünü Rust'tan okuyup gösteren, `./gradlew installDebug` ile telefona kurulan uygulama iskeleti.

**Yapı:** `apps/colorcanyy-ffi` motoru UniFFI ile dışarı açar. Gradle, `.so` dosyasını `cargo ndk` ile derler, Kotlin bağlamalarını bu
`.so`'dan üretir, sonra uygulamayı derler. Üretilen dosyalar commit'lenmez. Kurallar `COLORCANYY.md` Bölüm 2, 5, 6 ve 7'dedir.

### Planda verilen kararlar

| Konu | Karar | Neden |
|---|---|---|
| `.so` ve bağlamaların yeri | `android/app/build/` altı, varyant başına ayrı. `src/main/jniLibs/` önerisinden farklı | Debug ve release farklı Rust profiliyle derleniyor; ortak klasörde biri diğerinin üzerine yazardı |
| Rust profili | Debug: `release`. Release: mevcut `dist` (thin LTO, `codegen-units = 1`, `panic = unwind`) | Kök `Cargo.toml` değişmiyor. Sembolleri Android Gradle Plugin atıyor |
| Bağlama üreticisi | Ayrı küçük crate: `apps/colorcanyy-bindgen` | Köprü crate'inin içinde olsaydı motor bir de Windows için derlenirdi |
| Derleyici seçimi | Köprü en az Rust 1.98 ister (eski sürümler Android'de dosya kilitleyemiyor). Araç zinciri için repoda ayar yok; gereken bilgisayarda `RUSTUP_TOOLCHAIN` ortam değişkeni | Enes'te MSVC yok, Mert'te olabilir |
| `Editor.close()` | Yazılmayacak | UniFFI her nesneye kendi `close()` fonksiyonunu üretiyor, adlar çakışır |
| `allowBackup` | `false` | Fotoğraflar telefondan çıkmaz. Kütüphane yedeklenmez, ilk sürümde böyle kalıyor (karar: Mert ve Enes, 2026-12-28) |

### Gözden kaçabilecek durumlar

1. Kapatılan kütüphane aynı süreçte yeniden açılabilir. Hâlâ açıksa ikinci `Editor.open` `LibraryInUse` ile reddedilir, veri kaybı olmaz.
   Bu yüzden Kotlin tarafı tek bir `Editor` tutmalı (ekran dönünce yenisini açmamalı; Faz 2). (G1)
2. İzin listesinde olmayan komut, özellikle indirme komutları: `InvalidRequest`. (G1)
3. Bozuk JSON ya da nesne olmayan parametre: `InvalidRequest`, çökme yok. (G1)
4. Göreli veya boş klasör yolu: `InvalidRequest`, hiçbir yere dosya yazılmaz. (G1)
5. Bir Kotlin kütüphanesi birleştirilmiş manifest'e izin ekler: derleme denetimi kalır. (G4)

### Görevler

**G1. Köprü crate'i** (`apps/colorcanyy-ffi`: `Cargo.toml`, `uniffi.toml`, `src/lib.rs`, `src/commands.rs`; test önce)

- [x] `engine_version() -> String`. Test: motorun kendi sürümüyle aynı.
- [x] `EditorError { InvalidRequest, NotSaved, LibraryInUse, Internal }`. Diğer türler gerektiği fazda eklenir.
- [x] `Editor::open(files_dir: String, memory_budget_bytes: u64) -> Result<Arc<Editor>, EditorError>`. Kütüphane `<files_dir>/library`
  altında. Testler: boş kütüphane açılır; kapatılıp yeniden açılır; göreli yol reddedilir.
- [x] `Editor::execute(command: String, params_json: String) -> Result<String, EditorError>`. Testler: izinli komut çalışır; indirme
  komutları ve bilinmeyen komut reddedilir; bozuk JSON reddedilir; listedeki her komut motorda gerçekten var.
- [x] `bench` özelliği (yalnızca debug derlemede): `bench_image(width: u32, height: u32) -> PixelImage { width, height, rgba }`.

**G2. Repo denetimleri** (`xtask/src/layers.rs`, `deny.toml`, `NOTICE`, `CLAUDE.md`, `.gitignore`)

- [x] Önce `cargo xtask layers` yeni crate'ler yüzünden kalır, sonra iki kayıtla geçer. Değişen upstream dosyalara fork notu.
- [x] `cargo deny` köprü crate'i üzerinden çalışır; `uniffi` istisnaları artık kullanılır.

**G3. Gradle projesi** (`android/`: wrapper, `libs.versions.toml`, `app/build.gradle.kts`)

- [x] Varyant başına görevler: `cargoNdk<Varyant>`, ardından `uniffiBindings<Varyant>`. ABI varsayılanı `arm64-v8a` ve `x86_64`;
  `-Pcolorcanyy.abis=arm64-v8a` ile daraltılır. `ndkVersion = "28.2.13676358"`.
- [x] Bölüm 7'deki sürümler birlikte derlenir. `./gradlew assembleDebug` geçer.

**G4. İzin testi**

- [x] `verify<Varyant>Permissions` görevi birleştirilmiş manifest'i okur ve izin listesinde olmayan her izinde kalır. `check` ve APK/AAB
  paketleyen her görev bunu çalıştırır. Kanıt: manifest'e geçici olarak `INTERNET` eklenince kalır, geri alınınca geçer.

**G5. Tema ve ekranlar** (`android/app/src/main`)

- [x] Koyu füme palet, tipografi, boşluklar (açık tema Faz 8'de); Kütüphane / Düzenle / Ayarlar gezinmesi; metinler `strings.xml`'de.
- [x] Ayarlar ekranı motor sürümünü `engineVersion()` ile gösterir. Uygulama ikonu kendi çizimimiz (papağan, 2026-12-26'da yer tutucunun
  yerine geçti), `assets/ATTRIBUTION.md`'de kayıtlı; mağaza için olanlar `android/store/` altında, APK'ya girmez.

**G6. Telefonda** (`android/app/src/androidTest`)

- [x] Köprü testi: sürüm okunur, `Editor` açılır, izinli komut çalışır, indirme komutu `InvalidRequest` verir.
- [x] Aktarım ölçümü: 1920×1080 (1080p, yani 2,07 MP) ve 1080×2400 (2,59 MP, tam telefon ekranı). Rust'tan `ByteArray`'e ve oradan
  `Bitmap`'e ayrı ayrı, medyan. 15 ms'den uzunsa yöntem önerilir, uygulanmaz.
  Ölçüm (Samsung SM-S721B, Android 17, arm64, 2026-12-20): 1920×1080 köprü medyan 9,9 ms (en kötü 12,2), `Bitmap` 0,4 ms; 1080×2400 köprü medyan 12,7 ms (en kötü 16,1), `Bitmap` 0,5 ms. Medyanlar 15 ms altında; tam ekran boyutunda en kötü değer 16,1 ms. Release yalnızca arm64 olduktan sonraki ikinci ölçümde 1080×2400 medyan 12,5 ms, en kötü 17,7 ms. Orta seviye telefonda Faz 3'te yeniden ölçülecek, yöntem kararı o zaman.
  Orta seviye telefon (Mert'in Tecno Camon 20 Premier 5G'si, TECNO CK9n, Android 14, 2026-12-22'de iletildi): 1920×1080 köprü medyan 21,8 ms (en kötü 61,8),
  `Bitmap` 1,3 ms (en kötü 5,4); 1080×2400 köprü medyan 38,9 ms (en kötü 66,3), `Bitmap` 1,8 ms (en kötü 3,9). İki boyut da 15 ms hedefini aşıyor.
  Yöntem şimdilik değişmez, karar Faz 3'te: sürüklerken kullanılacak yarı boyut (540×1200) ölçüme eklendi, `renderPreview` hazır olunca işleme ve aktarım
  birlikte ölçülecek.

**G7. Kapanış**

- [x] Release `.so` boyutu ölçülür. Gradle dependency verification açılır.
- [x] `cargo check --workspace`, `cargo xtask layers`, `cargo deny check`, köprü testleri. Durum güncellenir, rapor yazılır, **durulur**.

### Faz 1 sonrası kararlar (2026-12-20, Mert Can ve Enes)

| Konu | Karar |
|---|---|
| `colorcanyy-bindgen` lisansı | Denetimde kalır. `target-lexicon` için `deny.toml`'a crate bazında istisna eklendi (`Apache-2.0 WITH LLVM-exception`): yalnızca derleme aracı, APK'ya girmez |
| Release ABI'leri | Release derlemelerine yalnızca `arm64-v8a` girer. `x86_64` yalnızca debug (emülatör) içindir |
| Önizleme aktarımı | Yöntem değişmez. Slider sürüklenirken önizleme yaklaşık yarı boyutta ve `draft` kalitesinde, parmak kalkınca tam çözünürlükte üretilir |
| Gradle dependency verification | Ayrı bir commit ile açıldı |

**Önizleme için köprü durumu (2026-12-20 kontrolü):** Motorun istek tipi `RenderRequest` (`crates/pipeline/src/lib.rs`). Boyut sınırı `max_w` ve `max_h`, kalite `quality: Quality` (`Draft` ve `Full`). Alanlar kararı karşılıyor, ama adları `max_width`/`max_height`/`draft` değil. Köprüde önizleme üreten bir yol **yok**: `ALLOWED` listesinde görüntü üreten komut bulunmuyor. Önizleme `Session` içindeki iş akışıyla çalışıyor, komut olarak açılmamış. Bu yüzden Faz 2'de köprüye ayrı bir önizleme fonksiyonu eklenecek (ör. genişlik, yükseklik ve kalite alarak RGBA döndüren). Sürükleme sırasında yarım boyut ve `Draft`, bırakınca tam boyut ve `Full` istemek köprünün değil, çağıran Kotlin kodunun işi olacak.

**Güncelleme (2026-12-23):** Önizleme fonksiyonu Faz 2'de eklendi (`renderPreview`, Bölüm 6).
