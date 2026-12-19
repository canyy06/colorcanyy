# ColorCanyy Android: analiz, plan ve durum

Bu dosya Faz 0'ın çıktısıdır ve her fazda güncellenir. Kurallar `COLORCANYY.md` içindedir.

## Durum

| Konu | Durum |
|---|---|
| Faz 0 (analiz) | Tamamlandı ve onaylandı (2026-12-18) |
| Faz 1 | Onaylandı, tamamını Enes yapıyor. Faz 1 bitti (2026-12-20): kod, derleme, telefon testleri ve Gradle dependency verification tamam. Push onayı bekleniyor, Faz 2 iş bölümü konuşulacak. Plan Bölüm 11'de |
| İş bölümü (Faz 1'den sonra) | Enes: motor ve köprü (Rust). Mert: arayüz (Kotlin/Compose). Ayrıntı `COLORCANYY.md` Bölüm 7'de |
| NDK | 28.2.13676358, iki bilgisayarda da bu sürüm kurulu olmalı (Enes: kurulu, Mert: kurulu). Faz 1'de Gradle `ndkVersion` ile sabitlenecek |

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
| Presetler | `preset.apply` (amount 0–200), `preset.create`, `preset.favorite`, `preset.import`; küçük resim için `preset_composed` ve `variant_job` |
| Maskeler | `mask.add`, `mask.addComponent` (add, subtract, intersect), `mask.brushStroke`, `mask.adjust`, `mask.update`, `mask.delete` |
| Rötuş | `spot.add` (remove, heal, clone, fill), `spot.update`, `spot.refreshSource`, `spot.delete`, `redeye.add`, `redeye.delete` |
| Kütüphane | `album.create`, `album.addPhotos`, `album.removePhotos`, `photo.flag`, `library.filter`, `library.sort` |
| Genel | `edit.undo`, `edit.redo`, `history.list`, `history.restore`, `develop.copy`, `develop.paste`, `develop.resetControl`, `develop.reset` |
| Dışa aktarma | `export::export_photo` (bayt döndürür), `ExportOptions` |

Notlar:

- `light.*`, `curve.*`, `wb.*`, `color.*`, `mixer.*`, `grading.*`, `effects.*`, `vignette.*`, `grain.*`, `detail.*` ve `crop.angle` komut değil,
  `develop.set` ile ayarlanan kontrol kimlikleridir. Köprünün izin listesine yalnızca komutlar girer.
- 41 hazır preset `crates/engine/src/presets.rs` içindedir (`builtin`) ve 10 kategoriye ayrılır.
- 3:4 ve 9:16 oranlarının hazır adı yok; `crop.aspect` komutuna `[3, 4]` ve `orientation: "given"` verilir.
- Gökyüzü ve konu maskesinin SAM'siz klasik yolu `crates/pipeline/src/masks.rs` içindedir. Kalitesi Faz 6'da test edilecek.
- `spot.findBlemishes` indirilen bir yüz modeli istiyor; v1'de kullanılmayacak.
- `ExportOptions::remove_location` her dışa aktarmada köprü tarafından açıkça ayarlanacak, varsayılanı açık olacak.
- Parlaklık için ayrı motor ayarı yok. Ton eğrisine eşleme Faz 3'te tasarlanacak.

## 6. Önerilen UniFFI arayüzü

Crate: `apps/colorcanyy-ffi` (`cdylib`). Komutlar için bir `execute` var; sık kullanılan ve büyük veri taşıyan işler ayrı fonksiyon.

`execute` **yalnızca izin listesindeki komutları** kabul eder, gerisine `InvalidRequest` döner. Liste Rust tarafında sabittir ve Bölüm 5'teki
komutlardan oluşur. Böylece `lens.downloadDatabase` ve `metadata.downloadPlaceNames` gibi indirme komutlarına köprüden ulaşılamaz. Model
indirmeleri, harita servisi ve `with_lens_auto_download` da köprüde kullanılmayacak. Listeyi bir Rust testi koruyacak.

```text
fn engine_version() -> String

object Editor
  open(files_dir, memory_budget_bytes) -> Editor               throws EditorError
  execute(command, params_json) -> String                     throws EditorError
  controls() -> [ControlInfo]
  import_photo(path) -> PhotoInfo                              throws EditorError
  photos(query) -> [PhotoInfo]
  request_preview(PreviewRequest, PreviewListener)             // son istek kazanır
  thumbnail(photo_id, long_edge) -> PixelImage                 throws EditorError
  presets() -> [PresetInfo]
  preset_thumbnail(photo_id, preset_id, long_edge) -> PixelImage  throws EditorError
  export(photo_id, ExportSettings) -> ExportedFile             throws EditorError
  // close() UniFFI'den gelir, hata döndürmez: kapanan Editor kütüphaneyi kaydeder

callback PreviewListener
  on_ready(request_id, PixelImage)
  on_error(request_id, EditorError)

record PixelImage      { width, height, rgba: bytes }
record PreviewRequest  { request_id, photo_id, max_width, max_height, before, draft, apply_crop }
record ControlInfo     { id, min, max, default, step, decimals }
record PhotoInfo       { id, file_name, width, height, is_raw, favorite, edited }
record PresetInfo      { id, name, group, favorite, builtin }
record ExportSettings  { format, quality, long_edge?, remove_location, remove_camera_info }
record ExportedFile    { file_name, mime_type, bytes }

error EditorError { Unsupported, TooLarge, Corrupt, OutOfMemory, NotSaved, LibraryInUse, InvalidRequest, Internal }
```

Reponun kendi denetimleri: yeni crate'ler `xtask/src/layers.rs` içindeki `TABLE` listesine eklendi, yoksa `cargo xtask layers` hata verir.
`xtask/src/roots.rs` için istisna gerekmedi: köprü `#![forbid(unsafe_code)]` ile derleniyor (Faz 0'daki tahmin yanlıştı). unwrap, expect ve
panic yasağı da geçerli.

İş parçacıkları: `Session` bir kilidin arkasında durur. `RenderJob` kilit altında hazırlanır, kilit dışında tek bir önizleme
thread'inde çalışır, sonucu `accept` ile geri verilir. Yeni istek gelince bekleyen eski istek atılır.

Motorun hata metinleri İngilizce ve "LightCraft" adını içerebiliyor. Kullanıcıya gösterilmez; Kotlin, `EditorError` türüne göre
kendi `strings.xml` metnini seçer.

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
  `LGPL-2.1-or-later` veya `Apache-2.0`; Apache-2.0 seçeneği kullanılacak. Dolaylı bağımlılıklar henüz taranmadı.
- Bu sürümlerin birlikte derlendiği henüz doğrulanmadı. Faz 1'in ilk işi.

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

## 9. Yapılmayan denetimler

- `serde_json` yükseltmesinden sonra `cargo check --workspace --locked` ve preset testleri geçti (158 test; 1 performans ölçümü atlandı).
  Testlerin geri kalanı çalıştırılmadı.
- Kotlin kütüphanelerinin dolaylı bağımlılık lisansları taranmadı.
- Hiçbir şey telefonda veya emülatörde denenmedi. Motorun orada çalıştığı henüz kanıtlanmadı.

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
| `allowBackup` | `false` | Fotoğraflar telefondan çıkmaz. Kütüphane yedeği Faz 7'de yeniden sorulacak |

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
- [x] Ayarlar ekranı motor sürümünü `engineVersion()` ile gösterir. Yer tutucu ikon kendi çizimimiz, `assets/ATTRIBUTION.md`'de kayıtlı.

**G6. Telefonda** (`android/app/src/androidTest`)

- [x] Köprü testi: sürüm okunur, `Editor` açılır, izinli komut çalışır, indirme komutu `InvalidRequest` verir.
- [x] Aktarım ölçümü: 1920×1080 (1080p, yani 2,07 MP) ve 1080×2400 (2,59 MP, tam telefon ekranı). Rust'tan `ByteArray`'e ve oradan
  `Bitmap`'e ayrı ayrı, medyan. 15 ms'den uzunsa yöntem önerilir, uygulanmaz.
  Ölçüm (Samsung SM-S721B, Android 17, arm64, 2026-12-20): 1920×1080 köprü medyan 9,9 ms (en kötü 12,2), `Bitmap` 0,4 ms; 1080×2400 köprü medyan 12,7 ms (en kötü 16,1), `Bitmap` 0,5 ms. Medyanlar 15 ms altında; tam ekran boyutunda en kötü değer 16,1 ms. Orta seviye telefonda Faz 3'te yeniden ölçülecek, yöntem kararı o zaman.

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
