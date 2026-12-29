# ColorCanyy arayüz tasarımı (v1)

Bu belge v1 arayüzünün tasarımıdır; kod içermez. Kapsam `COLORCANYY.md` Bölüm 3'teki özellik listesidir. Arayüz Mert'in alanıdır
(`COLORCANYY.md` Bölüm 7); Faz 1 bittikten sonra Kotlin/Compose ile bu belgeye göre yapılır. Motor komutları ve kontrol kimlikleri
`docs/android.md` Bölüm 5'tedir; burada yalnızca arayüzün onları nasıl kullandığı yazar.

Genel kurallar:

- Native Android hissi: Material 3 bileşenleri, sistem geri hareketi, sistem paylaş menüsü, Photo Picker.
- Kendi görsel dilimiz: palet, ikon seçimi ve metinler başka bir fotoğraf uygulamasından alınmaz (`COLORCANYY.md` Bölüm 5 madde 4).
- Arayüz metinleri `strings.xml` üzerinden gelir: İngilizce varsayılan, Türkçe çeviri. Bu belgede metinler "EN / TR" olarak verilir.
- v1'de olmayan özellikler (AI gürültü azaltma, nesne/tarif seçimi, HDR/panorama, baskı, slayt gösterisi, video) hiçbir menüde,
  "yakında" diye bile görünmez.
- İnternet izni yok: arayüz hiçbir şeyi indirmez, çevrim içi yardım ya da hesap göstermez.

## 0. Kararlar

**Mert'in verdiği kararlar (2026-12-19):**

| Konu | Karar |
|---|---|
| Ana gezinme | Alt gezinme çubuğu yok. Uygulama Kütüphane ile açılır, fotoğrafa dokununca Düzenle tam ekran açılır, Ayarlar sağ üstteki simgeden |
| Varsayılan vurgu rengi | Kehribar (`#F2B441` koyu temada). Diğer vurgu renkleri Ayarlar'dan seçilir |
| Yazı tipi | Arayüz sistem yazı tipini kullanır (çoğu telefonda Roboto), bunun için APK'ya font gömülmez. **İstisna** (Mert ve Enes, 2026-12-26): tarih damgasının üç yazı tipi (DSEG7 Classic Bold, VT323, Press Start 2P; hepsi OFL-1.1) motorun içindedir ve yalnızca fotoğrafın üstüne çizilir, arayüzde kullanılmaz |
| Araç paneli (dikey) | Sabit yükseklikte panel. Yüksekliği Ayarlar'dan değiştirilebilir: Kompakt / Standart / Geniş |

**Bu belgenin önerdiği kararlar** (gerekçeli; itiraz edilirse değişir):

| Konu | Öneri | Gerekçe |
|---|---|---|
| Düzenle ekranının teması | Açık temada da koyu kalır | Fotoğraf nötr, koyu bir çevrede doğru değerlendirilir; açık çerçeve parlaklık algısını kaydırır. Açık tema Kütüphane, Ayarlar ve Lisanslar'a uygulanır |
| Varsayılan tema | Koyu (Sistem değil) | `COLORCANYY.md` Bölüm 3 madde 12: varsayılan koyu füme |
| Favori | Motorun "pick" bayrağı (`photo.flag`) | Motorda ayrı bir favori alanı yok; "reject" bayrağı v1'de kullanılmaz |
| Slider'a dokunma | Dokunulan noktaya atlamaz; sürükleme göreli çalışır | Yanlışlıkla büyük değişiklikleri önler, ince ayar kolaylaşır |
| Kırpma onayı | "Uygula / İptal" yok; değişiklikler anında ve geri alınabilir | Düzenleme tahribatsız, geri al her zaman var |
| İkonlar | Material Symbols (Apache-2.0), yalnızca kullanılanlar vektör olarak eklenir | Ek kütüphane yok; her ikon `assets/ATTRIBUTION.md`'ye yazılır |

## 1. Ekranlar ve geçişler

| Ekran | Rota (Navigation Compose) | Ne işe yarar |
|---|---|---|
| Kütüphane | `library` | Başlangıç ekranı: fotoğraf ızgarası, Favoriler, Son düzenlenenler, Albümler |
| Albüm | `library/album/{albumId}` | Bir albümün fotoğrafları |
| Düzenle | `editor/{photoId}` | Tam ekran düzenleyici, 9 araç sekmesi |
| Dışa aktar | Düzenle içinde alt sayfa (rota değil) | Biçim, boyut, kalite, meta veri; galeriye kaydet ya da paylaş |
| Ayarlar | `settings` | Görünüş, düzenleme, dışa aktarma varsayılanları, dil, hakkında |
| Lisanslar | `settings/licenses` | Açık kaynak lisansları listesi |
| Lisans metni | `settings/licenses/{entryId}` | Tek bir bileşenin lisans metni |

```mermaid
flowchart LR
    L[Kütüphane] -->|fotoğrafa dokun| E[Düzenle]
    L -->|Fotoğraf ekle| P[(Photo Picker)] -->|seçilenler içe aktarılır| L
    L -->|albüme dokun| A[Albüm] -->|fotoğrafa dokun| E
    L -->|Ayarlar simgesi| S[Ayarlar]
    S --> LI[Lisanslar] --> LT[Lisans metni]
    E -->|Dışa aktar| X[Dışa aktarma sayfası]
    X -->|Galeriye kaydet| E
    X -->|Paylaş| SH[(Android paylaş menüsü)]
    IN[(Başka uygulamadan Düzenle veya Paylaş)] -->|içe aktar| E
```

Geçiş kuralları:

- **Geri:** Düzenle → geldiği yer (Kütüphane ya da Albüm). Düzenlemeler motorda anında kaydedildiği için "Kaydet" ya da
  "Değişiklikleri at?" sorusu yoktur. Dışa aktarma sayfası açıksa geri önce sayfayı kapatır. Kırp sekmesinde geri, sekmeden çıkmaz,
  ekrandan çıkar (kırpma zaten uygulanmıştır).
- **Dışarıdan gelen görsel** (`ACTION_SEND`, `ACTION_EDIT`, yalnızca `image/*` ve desteklenen türler): fotoğraf kütüphaneye kopyalanır
  ve Düzenle açılır. Desteklenmeyen tür gelirse Kütüphane açılır ve hata mesajı gösterilir (Bölüm 10). URI ve MIME türü doğrulanır
  (`COLORCANYY.md` Bölüm 6 madde 11).
- **Döndürme ve süreç ölümü:** açık fotoğraf, seçili araç sekmesi ve alt bölüm, yakınlaştırma durumu `SavedStateHandle` ile korunur.
  Düzenlemelerin kendisi motorda saklıdır.

## 2. Kütüphane

- **Üst çubuk:** solda uygulama adı "ColorCanyy", sağda Ayarlar simgesi (EN "Settings" / TR "Ayarlar").
- **Filtre çipleri** (üst çubuğun altında, yatay kayar): Tümü / Favoriler / Son düzenlenenler / Albümler
  (EN "All", "Favorites", "Recently edited", "Albums").
  - Çipler dar ekrana sığmaz (360dp'de Türkçede "Albümler" dışarıda kalır). Devamı olan kenar solar, yoksa satır orada bitmiş görünür.
  - Tümü: eklenme tarihine göre, yeniden eskiye.
  - Favoriler: pick bayraklı fotoğraflar. Favorilerden ya da Son düzenlenenler'den fotoğraf eklenince Tümü'ne dönülür, yoksa eklenen görünmezdi.
  - Seçim sürerken çipler pasiftir: seçili bir fotoğraf gözden kaybolmaz. Kütüphane boşken çip yoktur; ama albüm varsa
    çipler kalır, çünkü albümler fotoğraflar silinse de durur.
  - Son düzenlenenler: `editedAt` dolu olan fotoğraflar, yeniden eskiye. Sıfırlanan fotoğrafın zamanı kalmaz, listeden çıkar.
  - Albümler: albüm kartları ızgarası (en az 144dp genişlik, dikey telefonda 2 sütun). İlk kart "Yeni albüm" (EN "New album"), ötekilerde
    kapak, en çok iki satır ad ve fotoğraf sayısı. Kapak albümün ilk fotoğrafı, albüm boşsa albüm ikonu. Burada "Seç" ve "Fotoğraf ekle" yoktur.
    Sıra `java.text.Collator` ile, uygulamanın diline göre (Ç, C'den sonra gelir); aynı adlılarda önce açılan önce gelir.
- **Izgara:** kare kırpılmış küçük resimler; dikey telefonda 3 sütun, yatayda ve tablette en az 112dp genişlikte uyarlanır, 2dp boşluk.
  Rozetler sol alt köşede ikonla gösterilir, yalnızca renkle değil: kalp (favori), kaydırıcı ikonu (düzenlenmiş). TalkBack dosya adından
  sonra "Favori" ve "Düzenlendi" der.
- **Fotoğraf ekle:** sağ altta genişletilmiş FAB, EN "Add photos" / TR "Fotoğraf ekle". Photo Picker yalnızca görsellerle, çoklu seçim.
  İçe aktarma ızgaranın üstünde ince bir ilerleme çubuğuyla gösterilir; bitince snackbar: "3 fotoğraf eklendi".
- **Seçim modu:** bir fotoğrafa uzun basınca ya da üst çubuktaki "Seç" (EN "Select") düğmesiyle açılır; düğme, kütüphane boşken görünmez.
  TalkBack seçili fotoğrafta "Seç" yerine EN "Remove from selection" / TR "Seçimden çıkar" der.
  Üst çubuk seçili sayıyı gösterir. Sistemin geri tuşu ve kapatma simgesi seçimi kapatır, uygulamadan çıkmaz. İşlemler: Favori yap/kaldır, Albüme ekle, Ayarları yapıştır
  (pano doluysa), Kütüphaneden kaldır. Her işlem seçimi bitirir ve sonucunu snackbar ile söyler.
  - Favori: seçilenlerin hepsi favoriyse kalp dolu görünür ve favorilerden çıkarır; değilse hepsini ekler.
  - Ayarları yapıştır: değişen her fotoğrafın geçmişine tek adım eklenir, yani her birinde geri alınabilir.
  - Kaldırma onay penceresi: EN "Remove 3 photos from ColorCanyy? Their edits are deleted too, and this can't be undone. The originals
    in your gallery are not touched." / TR "3 fotoğraf ColorCanyy'den kaldırılsın mı? Düzenlemeleri de kalıcı olarak silinir ve bu
    geri alınamaz. Galerindeki orijinallere dokunulmaz." Onay düğmesi EN "Remove" / TR "Kaldır". Kayıt, düzenlemeler ve uygulamanın
    kendi kopyası kalıcı olarak silinir; çöp kutusu yoktur, geri al ile dönmez (`deletePhotos`, `docs/android.md` 6.2).
- **Çoklu eklemenin sonucu:** dosyalar tek tek içe aktarılır. Bitince tek snackbar sonucu özetler; ayrıntı için "Ayrıntılar" eylemi
  dosya adlarını ve nedenlerini listeleyen bir pencere açar. Metinler Bölüm 10'da. Zaten kütüphanede olan fotoğraf
  (`alreadyInLibrary`) hata sayılmaz, yeniden eklenmez ve sayıda ayrı gösterilir.
- **Albüm oluşturma:** ad sorulur (1-100 karakter, baştaki ve sondaki boşluk atılır; aynı ad ikinci kez kullanılabilir). Karttan açılan
  albümün ekranı hemen açılır, çünkü boştur. Seçimden ("Albüme ekle" → "Yeni albüm") açılanda ekran değişmez, snackbar söyler.
- **Albüme ekle** (EN "Add to album"): alttan açılan listede önce "Yeni albüm", sonra albümler. Albümün içindeyken o albüm listede yoktur.
  Snackbar: EN "Added to “Trip”" / TR "“Tatil” albümüne eklendi"; hepsi zaten oradaysa EN "Already in “Trip”" / TR "Zaten “Tatil” albümünde".
- **Albüm ekranı:** üst çubukta geri, albümün adı (tek satır, sığmazsa …), "Seç" ve ⋮ menüsü: Albümü yeniden adlandır / Albümü sil
  (EN "Rename album" / "Delete album").
  - "Fotoğraf ekle" galeriyi açar (Mert, 2026-12-27). Seçilenler hem kütüphaneye hem bu albüme girer; zaten kütüphanede olan yalnızca
    albüme eklenir, düzenlemeleri durur. Snackbar'daki sayı albüme yeni girenleri sayar. Ekleme sürerken ekrandan çıkılırsa ekleme
    kütüphanede devam eder ve sonucunu orada söyler; bu sürede ⋮ menüsü pasiftir.
  - Silme onayı: EN "Delete the album “Trip”? Its photos stay in your library. This can't be undone." / TR "“Tatil” albümü silinsin mi?
    Fotoğrafları kütüphanende kalır. Bu geri alınamaz."
  - Albüm başka bir yerden silindiyse ekran kapanır, Albümler'e dönülür.
- **Albümün içinde seçim:** iki çıkarma birbirine karışmasın diye yerleri, yazıları ve davranışları ayrıdır.
  - "Albümden çıkar" (EN "Remove from album"): ekranın en altında, yazıyla. Sormaz (Mert, 2026-12-27); fotoğraf kütüphanede kalır. Snackbar:
    EN "3 photos removed from the album" / TR "3 fotoğraf albümden çıkarıldı" ve "Geri al" (EN "Undo").
  - "Kütüphaneden kaldır" (EN "Remove from library"): yalnızca ⋮ menüsünde, hata renginde. Yukarıdaki onay penceresini açar, geri alınamaz.
    Albümde çöp kutusu simgesi yoktur.

## 3. Düzenle ekranı

### 3.1 Yerleşim

Dikey tutuş, yukarıdan aşağıya:

1. **Üst çubuk (56dp):** Geri · Geri al · Yinele · Önce/Sonra · ⋮ menü · **Dışa aktar** (vurgu renkli, metinli düğme; büyük
   yazıyla dar ekrana sığmazsa aynı adla ikon düğmesi).
   ⋮ menü: Ayarları kopyala, Ayarları yapıştır, Geçmiş, Tümünü sıfırla, Favori yap/kaldır.
2. **Tuval:** fotoğraf ekrana sığdırılmış, koyu tuval rengi üzerinde. Kalan alanın tamamı.
3. **Araç paneli:** sabit yükseklik; içerik sığmazsa panel kendi içinde dikey kayar. Yükseklik Ayarlar'dan:

   | Ayar | Dikey: ekran yüksekliğinin | Yatay: panel genişliği |
   |---|---|---|
   | Kompakt | %28 | 300dp |
   | Standart (varsayılan) | %35 | 360dp |
   | Geniş | %45 | 420dp |

   Hangi ayarda olursa olsun panel en az iki slider satırını gösterecek kadar yüksek tutulur ve fotoğraftan fazla yer almaz:
   sekmelerin üstündeki alanın en çok yarısıdır, yani küçük ekranda Geniş %45'e ulaşmayabilir. Maske aracında maske listesi de
   panelde olduğu için en az yükseklik 200dp yerine 284dp'dir.
4. **Araç sekmeleri (64dp):** 9 sekme, ikon + etiket. Telefon dar ise yatay kayar ve seçili sekme görünür tutulur; devamı olan kenar
   solar.
   Seçili sekme: vurgu renkli ikon ve etiket, altında kısa bir çizgi; yani renk tek işaret değildir.

Yatay tutuş ve tablet: tuval solda; panel sağda (genişliği yukarıdaki tablodan); sekmeler en sağda dikey bir şerit (navigation rail).

Düzenle açıldığında son kullanılan sekme seçilidir; ilk kullanımda Presetler. Hazır olmayan sekme hiç gösterilmez: her biri kendi
fazında gelir.

### 3.2 Araç sekmeleri

| Sekme EN / TR | İkon önerisi (Material Symbols) | İçerik (alt bölümler) |
|---|---|---|
| Presets / Presetler | `photo_filter` | Kategori çipleri, küçük resim şeridi, Miktar |
| Crop / Kırp | `crop` | Oran, düzleştir, döndür, çevir |
| Light / Işık | `light_mode` | Ayarlar \| Eğri |
| Color / Renk | `palette` | Temel \| Karıştırıcı \| Derecelendirme |
| Effects / Efektler | `grain` | Temel \| Vinyet \| Gren |
| Detail / Detay | `details` | Keskinlik \| Gürültü |
| Masks / Maske | `ink_highlighter` | Maske listesi; Şekil \| Ayarlar |
| Retouch / Rötuş | `healing` | Leke sil, İyileştir, Klonla, Kırmızı göz |
| Stamp / Damga | `approval` | Tarih damgası: yazı tipi, metin, renk, boyut, köşe |

Motorda olup bu belgede olmayan kontroller (ör. Vinyet "Açık tonlar") v1'de gösterilmez. Bunları kullanan bir preset yine doğru
görünür, yalnızca ayrı slider'ı olmaz (Mert, 2026-12-24).

Birden fazla alt bölümü olan panellerin üstünde Material 3 segmentli düğme durur; büyük yazıda ya da dar ekranda kelimeler
bölünmez, düğmeler yatay kayar. Böylece panel kısa kalır ve uzun kaydırma gerekmez.
İngilizce etiketler motorun kendi bölüm adlarıyla aynıdır (`crates/develop/src/controls.rs`: Light, Tone Curve, Color, Color Mixer,
Color Grading, Effects, Vignette, Grain, Detail). Yeni eklediğimiz adlar (Presets, Crop, Masks, Retouch, Brightness) sıradan,
betimleyici kelimelerdir; başka bir ürünün özellik adı kullanılmaz (`AGENTS.md` 22. madde, `docs/feature-names.md`).

### 3.3 Slider davranışı

Bütün sayısal ayarlar aynı slider bileşenini kullanır. Aralık, varsayılan, adım ve ondalık sayısı motordan gelir (`controls()`).
Arayüzde sabit sayı yazılmaz.

- **Satır (64dp):** üstte solda etiket, sağda değer; altta ray. Değer sabit genişlikli rakamlarla (tabular) yazılır; sıfırın iki yanına
  giden ayarlarda işaretlidir: "+0,35", "−12". Ondalık ayırıcı dile göre değişir.
- **Ray:** sıfırın iki yanına giden ayarlarda dolgu ortadan başlar. Sıcaklık (mavi → sarı), renk tonu (yeşil → macenta) ve karıştırıcı
  bantlarında ray renkli gradyandır; bu renkler yalnızca süs, değerin kendisi her zaman yazıyla görünür.
- **Sürükleme:** tutamaktan ya da satırın herhangi bir yerinden göreli sürüklenir; raya dokunmak değeri o noktaya atlatmaz.
  Parmak inince `develop.beginInteraction`, sürüklerken `develop.set` ("son istek kazanır", taslak kalitede önizleme), parmak kalkınca
  `develop.endInteraction` ve tam kalitede önizleme. Bir sürükleme tek bir geri alma adımıdır.
- **Çift dokunma = sıfırla:** varsayılana döner (`develop.resetControl`), hafif titreşim; TalkBack duyurusu
  EN "Exposure reset to 0.00" / TR "Pozlama sıfırlandı: 0,00" (değer değişken olduğu için Türkçe ek almayan bir cümle).
- **Değere dokunma = sayı girişi:** değer metnine dokununca küçük bir sayı alanı açılır; aralık dışı değer motorun sınırına çekilir.
  Değere çift dokunmak da sıfırlar; bu yüzden alan, çift dokunma süresi (yaklaşık 0,3 sn) dolunca açılır.
- **Aynı anda tek slider:** biri tutulurken diğerleri yerinde kalır ve bırakılınca sıçramaz.
- **Ekran kenarı:** ray şeridinde sistemin geri hareketi kapalıdır; en uçtaki tutamak sürüklenebilir.
- **Titreşim:** sürüklerken varsayılan değerden geçerken ve uçlara gelince tek kısa tık. Ayarlar'dan kapatılabilir.
- **Erişilebilirlik:** rolü slider, adı etiketiyle başlar, durum metni biçimli değerdir; TalkBack ile yukarı/aşağı kaydırma motorun
  adımı kadar değiştirir.

### 3.4 Önce / sonra, yakınlaştırma, geçmiş

- **Uzun basma = orijinal:** tuvale uzun basılı tutulduğu sürece düzenlemesiz hâl gösterilir (`before` önizlemesi), sol üstte
  "Önce / Before" etiketi çıkar; bırakınca geri döner. Kırp, Maske ve Rötuş sekmelerinde tuvaldeki dokunuşlar düzenleme yaptığı için
  uzun basma orada kapalıdır; üst çubuktaki düğme her sekmede çalışır.
- **Üst çubuktaki Önce/Sonra düğmesi:** dokununca karşılaştırma açılıp kapanır (TalkBack kullanıcıları için de erişilebilir yol).
  Açıkken herhangi bir düzenleme yapılırsa ya da damlalık açılırsa kendiliğinden kapanır. Önce görüntüsü kırpmayı geri almaz, iki görüntü üst üste oturur
  (Mert, 2026-12-24).
- **Yakınlaştırma:** iki parmakla 1×–8×; %100'ü 8×'ten ileride olan çok büyük fotoğrafta %100'e kadar. Çift dokunma: sığdır ↔ dokunulan
  noktada %100. %100 ekrana sığmış hâlin 1,5 katından yakın değilse 2×'e gider.
  - Ekrandaki parça, fotoğraf durduktan 0,15 saniye sonra köprüden tam ayrıntıyla istenir (`renderRegion`). Gelene kadar eldeki önizleme
    büyütülmüş hâlde durur, ekran hiç boş kalmaz. Slider sürüklenirken yeni parça istenmez; taslak büyütülerek gösterilir.
  - Bellek yetmediği için ayrıntı eksik geldiyse (`reduced`) sağ üstte EN "Not all detail fits in memory right now" / TR "Ayrıntının
    tamamı şu an belleğe sığmıyor" yazar; dışa aktarma bitince ayrıntı yeniden istenir.
  - %100, telefon dönünce de %100 kalır.
  - Kırp aracına geçince ve fotoğrafın boyutu değişince (kırpma, geri alma) sığdırılmış hâle döner. Önce/sonra yakınken de çalışır.
  - Klavyede + ve − ile oklar, çift dokunma yerine Enter ya da boşluk, TalkBack'te çift dokunma ve taşıma eylemleri aynı işi görür; yakınlık yüzde olarak okunur.
  - Yakınlaşmışken tek parmak kaydırır. Fırça ve rötuş araçlarında tek parmak boyadığı için kaydırma iki parmakla yapılır.
- **Geri al / yinele:** üst çubukta; yapılacak bir şey yoksa pasiftir ve klavye odağı diğerine geçer. O sırada bir slider'ı tutan parmak
  kalkana kadar bir şey değiştirmez, yoksa geri alınan düzenleme hemen geri gelirdi. Her fotoğrafın kendi geçmişi vardır: geri al, yinele ve Geçmiş
  yalnızca açık fotoğrafın adımlarında çalışır. Başka bir fotoğrafa geçip geri dönünce o fotoğrafın geçmişi kaldığı yerden devam eder;
  bir fotoğrafta geri almak başka bir fotoğrafı asla değiştirmez. Motor bu geçmişi fotoğraf başına katalogda tutar; düğmeler
  `history.previous` ve `history.next` komutlarını çağırır. Motorun `edit.undo` / `edit.redo` komutları kullanılmaz: onlar tek bir
  oturum yığınıdır ve açık fotoğraftan bağımsız olarak son işlemi (kütüphane işlemleri dahil) geri alır.
- **Geçmiş:** ⋮ → Geçmiş, alt sayfada en yeniden eskiye liste. Bir kayda dokunmak o hâle döndürür (`history.restore`). Kayıt adları
  motorun İngilizce metninden değil, komut ve kontrol kimliğinden `strings.xml` ile çevrilir; tanınmayan kayıt "Düzenleme / Edit" yazar.
- **Ayarları kopyala:** alt sayfada grup onay kutuları. Varsayılan seçim motorunkiyle aynıdır: kırpma, maskeler, rötuş ve kırmızı göz
  hariç hepsi. **Yapıştır** açık fotoğrafa ya da Kütüphane'deki seçili fotoğraflara uygulanır (`develop.paste`).
- **Tümünü sıfırla:** onay penceresiyle; geri alınabilir olduğu pencerede yazar.

## 4. Araçlar

### 4.1 Presetler (preset şeridi)

Köprü sözleşmesi `docs/android.md` 6.2 "Presetler (Faz 5)"dedir; ayrıldıkları yerde o geçerlidir.

- **Kategori çipleri** (yatay kayar): Favoriler, Kendi presetlerim (motorun `User Presets` grubu), ardından hazır
  11 grup (10'u motorun, Digital uygulamanın; `docs/android.md` 6.11):

  | Motor grubu | TR |
  |---|---|
  | B&W | Siyah-beyaz |
  | Color | Renk |
  | Digital | Dijital |
  | Film | Film |
  | Food | Yemek |
  | Landscape | Manzara |
  | Portrait | Portre |
  | Seasons | Mevsimler |
  | Style | Stil |
  | Urban | Şehir |
  | Vintage | Eski tarz |

  İçe aktarılan dosyaların ve kullanıcının kendi adlandırdığı gruplar çiplerin sonuna eklenir; motorun `Imported Presets` grubu "İçe aktarılanlar"
  yazar. Preset adları motordan İngilizce gelir; 46 hazır preset adının Türkçesi `strings.xml`'dedir. Eşleme presetin İngilizce adıyla yapılır,
  çünkü geçmiş kaydında (`Preset: <ad> <miktar>%`) yalnızca ad vardır.
- **Flaşlı presetler:** Digital grubunun üç preseti fotoğrafa "Flash" (TR "Flaş") adlı radyal bir maske ekler. Maske aracında öteki maskeler gibi
  görünür, düzenlenir ve silinir; o zaman presetin çerçevesi kalkar. Başka bir preset ya da geri al maskeyi de kaldırır.
- **İlk açılan grup:** fotoğrafa uygulanmış presetin grubu, yoksa favori varsa Favoriler, o da yoksa Siyah-beyaz. Preset uygulamak ya da favoriye
  eklemek açık grubu değiştirmez.
- **Küçük resim şeridi:** yatay kayan liste. Her öğe 72dp kare küçük resim (Kompakt panelde 64dp) ve altında en fazla iki satır ad; büyük yazıda
  öğe genişler (en çok iki katına), sözcükler bölünmez. Küçük resim presetin **bu fotoğraftaki** hâlidir: uygulanmış preset varsa ondan önceki, yoksa şimdiki ayarların
  üstüne (`presetThumbnail`, 192px). Yani preset uygulamak ya da Miktar'ı değiştirmek şeridi değiştirmez.
  - En çok üç resim aynı anda çizilir, ekrandan çıkanın sırası iptal olur. Bellekte 8 MB tutulur, `onTrimMemory`'de boşaltılır; diske yazılmaz.
  - Hazır olana kadar nötr bir yer tutucu hafifçe nabız atar, çizilemeyenin yerinde kırık resim ikonu durur.
  - Fotoğraf değişince resimler yeniden istenir ve **yenisi gelene kadar eskisi durur**; yalnızca Presetler sekmesi açıkken.
- **Dokunma:** preseti %100 uygular (`applyPreset`). Başka bir preset öncekinin **yerine geçer**. Uygulanmış presete yeniden dokunmak bir şey
  değiştirmez, Miktar'ı da korur. Seçili öğe 3dp vurgu çerçevesi ve köşede onay ikonuyla belirtilir. Presetten sonra başka bir ayar değişirse
  işaret kalkar; geri alınca döner.
- **Miktar:** şeridin altında slider, EN "Amount" / TR "Miktar", %0–200, varsayılan %100; çift dokunma %100'e döner. Yalnızca bir preset
  uygulanmışken görünür. Sürüklerken yalnızca önizlenir, parmak kalkınca bir kez uygulanır; dokunma ve ardından gelen Miktar değişiklikleri tek
  geri alma adımıdır.
- **Uzun basma menüsü:** Favorilere ekle / Favorilerden çıkar; kendi presetlerinde ve içe aktarılanlarda ayrıca Yeniden adlandır ve Sil (onaylı).
  Aynı eylemler, uygulanmış preset açık gruptaysa Miktar'ın altında düğme olarak da durur (Bölüm 11). Silmek fotoğrafları değiştirmez.
- **"+" düğmesi** (çip satırının sonunda, sabit): "Preset oluştur" ve "Preset içe aktar". Tek düğme, çünkü iki düğme dar telefonda çiplere yer bırakmıyordu.
  - Oluştur: ad (1–100 karakter), grup (varsayılan "Kendi presetlerim"; hazır bir grubun görünen adı yazılırsa oraya girer, "Favoriler"
    yazılırsa "Kendi presetlerim"e favori olarak) ve dahil edilecek
    ayar grupları (kopyala ile aynı liste; kırpma, maske, rötuş ve kırmızı göz seçili gelmez) sorulur. Kaydedince o grup açılır. Preset
    fotoğrafa uygulanmış sayılmaz.
  - İçe aktar: sistem dosya seçicisi (`ACTION_OPEN_DOCUMENT`, çoklu). Android bu dosya türlerini tanımadığı için seçici bütün dosyaları gösterir;
    yalnızca `.lcpreset` ve `.xmp` uzantıları kabul edilir, gerisi kopyalanmadan reddedilir. Dosya önce uygulamanın önbelleğine kopyalanır
    (16 MB'ı geçerse durur), içe aktarılır, kopya her sonuçta silinir. İlk yeni presetin grubu açılır. Mesajlar Bölüm 10'da.
    Sürerken fotoğrafın üstünde EN "Importing presets" / TR "Presetler içe aktarılıyor" yazar ve duyurulur. Fotoğraftan çıkmak durdurmaz;
    sonucu bir sonraki açılan fotoğraf söyler.

### 4.2 Kırp

- **Tuval:** sekme açıkken fotoğrafın kırpılmamış hâli görünür (`apply_crop` kapalı). Kırpma çerçevesinin dışı %60 siyahla karartılır.
  Köşelerde L biçimli tutamaklar (görünen 24dp, dokunma alanı 48dp), kenar ortalarında kısa çizgiler. Sekmeden çıkınca kırpılmış sonuç
  görünür.
- **Hareketler:** tutamak sürüklemek boyutlandırır (oran kilitliyse oranı korur); çerçevenin içini sürüklemek kırpma alanını taşır.
  Sürükleme sırasında yalnızca yerel çizim değişir; parmak kalkınca tek `crop.set`, tek geri alma adımı.
- **Kılavuz çizgileri:** sürüklerken görünür. Panelden seçilir: Üçler (varsayılan) / Izgara / Kapalı.
- **Panel:**
  1. Oran çipleri: Serbest, Orijinal, 1:1, 4:5, 5:7, 2:3, 3:4, 9:16, 16:9. Yanında, satır kaydırılınca da görünen "Yönü değiştir" düğmesi (ör. 4:5 ↔ 5:4;
     yalnızca sayısal oranlarda açık). Oranlar yazıldığı gibi uygulanır (`crop.aspect`, `orientation: "given"`).
  2. Düzleştir: −45°…+45° slider (motorun `crop.angle` kontrolü, standart slider davranışı) ve "Otomatik" düğmesi (`crop.autoStraighten`).
  3. Düğmeler: 90° döndür (saat yönünün tersine), Yatay çevir, Dikey çevir, Sıfırla (`crop.reset`).
- "Uygula / İptal" yok; her adım geri alınabilir.
- **Ayrıntılar (2026-12-24):**
  - Kenar ortaları da tutulur; oran kilitliyken onlar da oranı korur. En küçük çerçeve, fotoğrafın kısa kenarının %5'idir.
  - Düzleştirirken fotoğraf çerçevenin arkasında döner. Çerçeve fotoğrafın dışına taşacaksa kendi ortasına doğru küçülür;
    en küçük hâlinde de sığmıyorsa fotoğrafın ortasına kayar.
  - Düğmeler ekranda görünene göre çalışır: çevrilmiş bir fotoğrafta da "Sola döndür" sola döndürür.
  - Kırp ilk sekmedir ama ekran Işık ile açılır.
  - TalkBack ve klavye: çerçevenin Büyüt, Küçült ve dört yöne Taşı eylemleri var. Ok tuşları taşır, + ve − boyutlandırır.
    Kenara dayanmış çerçevede ok tuşu odağı çerçeveden çıkarır. Döndürme, çevirme, sıfırlama, yön değiştirme ve Otomatik'in sonucu sesli okunur.
  - Çerçeve parmak altındayken bir düğmeye basılırsa sürükleme orada biter; parmağın devamı yeni kırpmayı değiştirmez.

### 4.3 Işık

**Ayarlar:** Pozlama (−5…+5, iki ondalık), Parlaklık, Kontrast, Açık tonlar, Gölgeler, Beyazlar, Siyahlar.

| EN | TR | Motor |
|---|---|---|
| Exposure | Pozlama | `light.exposure` |
| Brightness | Parlaklık | Motorda ayrı ayar yok: `curve.lights` ve `curve.darks` birlikte kayar (Bölüm 12) |
| Contrast | Kontrast | `light.contrast` |
| Highlights | Açık tonlar | `light.highlights` |
| Shadows | Gölgeler | `light.shadows` |
| Whites | Beyazlar | `light.whites` |
| Blacks | Siyahlar | `light.blacks` |

**Eğri:** üstte kanal çipleri, metinle: Parametrik / RGB / Kırmızı / Yeşil / Mavi.

- Parametrik: yalnızca dört slider: Açık tonlar, Açıklar, Koyular, Gölgeler (`curve.highlights`, `curve.lights`, `curve.darks`,
  `curve.shadows`). Eğri resmi yoktur (karar, 2026-12-29).
- Nokta eğrisi (RGB, Kırmızı, Yeşil, Mavi): kare düzenleme alanı (160-184dp; panele sığmazsa panel kayar), köşegen taban çizgisi, ızgara.
  Boş yere dokunmak nokta ekler; nokta sürüklenir; noktaya çift dokunmak ya da kutunun 24dp dışına sürüklemek siler, parmak kalkmadan
  geri dönünce nokta da geri gelir. Uçtaki iki nokta silinmez ama taşınır. Boş yerden başlayan sürükleme nokta eklemez, paneli kaydırır.
- Karenin yanında seçili noktanın giriş ve çıkış değeri 0-255 arasında yazılır, seçili nokta yokken kısa bir yardım durur. Altında
  "Eğriyi sıfırla" düğmesi: yalnızca o kanalı sıfırlar, sıfırlanacak bir şey yokken pasiftir.
- Bir sürükleme, ekleme, silme ya da sıfırlama Geçmiş'te tek adımdır; adımın adı kanaldır, yeri "Işık · Eğri".
- Çizilen eğri motorunkidir: hesap `crates/color/src/spline.rs`'ten `ToneCurve.kt`'ye taşındı, orası değişirse burası da değişmeli.
- Klavye: oklar seçili noktayı bir adım taşır, gidecek yer kalmayınca sonraki düğmeye geçer; Enter sonraki noktayı seçer, + en geniş
  aralığa nokta ekler, Sil noktayı siler. TalkBack'te aynı işler eylem olarak var; oradaki taşıma beşer adımdır.

### 4.4 Renk

**Temel:**

- Siyah-beyaz anahtarı (`develop.treatment`), en üstte; o anki durum `develop.get`'ten okunur. Canlılık ve Doygunluk siyah-beyazda da
  durur: tek başlarına bir şey değiştirmezler ama gri tonu karıştırıcısının ne kadar etkili olduğunu belirlerler.
- Beyaz dengesi: Sıcaklık, Renk tonu ve damlalık düğmesi. RAW'da sıcaklık Kelvin'dir (2000–50000 K); JPEG ve PNG'de motorun göreli
  ölçeği kullanılır. Bu fark arayüzde birimle görünür ("5500 K" ya da "+12"). Kelvin rayı eşit aralıklı değildir: en çok kullanılan
  2000–7000 K rayın yarısıdır (motorun masaüstü uygulamasıyla aynı).
  - Damlalık: düğmeye basınca bir nokta sorulur. Parmak fotoğraftayken büyüteç açılır, kalkınca o nokta nötr kabul edilir
    (`develop.wbPick`); fotoğrafın dışında kalkarsa ya da ikinci bir parmak değerse bir şey seçilmez. Geri, başka bir bölüme geçmek ya da düğmeye tekrar basmak iptal
    eder. Klavyede ok tuşları ve Enter, TalkBack'te taşıma eylemleri ve çift dokunma aynı işi görür. Yardım satırı: EN "Tap something that should be neutral grey" / TR "Nötr gri olması gereken bir yere dokun".
- Canlılık, Doygunluk.

**Karıştırıcı:** 8 bant seçici: Kırmızı, Turuncu, Sarı, Yeşil, Su yeşili, Mavi, Mor, Macenta. Her bant renkli bir daire ve altında tam
adıdır (kısaltma yok; dar ekranda ve büyük yazıda sıra yatay kayar); seçili olanın etrafında halka vardır. Seçili bandın üç slider'ı: Ton, Doygunluk, Parlaklık (`mixer.<bant>.hue|sat|lum`).
Siyah-beyaz açıksa bu bölümde bant seçici yerine her bant için bir slider durur (`bw.<bant>`), başlık "Gri tonu karıştırıcı / Grey mixer"
olur. İki karıştırıcının değerleri ayrı saklanır; siyah-beyaz kapanınca renkler eskisi gibidir.

**Derecelendirme:** bölge çipleri: Gölgeler / Orta tonlar / Açık tonlar. Seçili bölge için renk tekerleği: açı tonu, merkeze uzaklık
doygunluğu belirler. Puck, slider'lar gibi göreli sürüklenir: dokunmak onu atlatmaz. Bir sürükleme ton ve doygunluğu tek geri alma
adımında değiştirir; doygunluk sıfıra inince ton korunur. Çift dokunma bölgenin üç değerini birlikte sıfırlar. Tekerleğin altında aynı bölgenin Ton, Doygunluk ve Parlaklık
slider'ları durur; bunlar hem hassas ayar hem de erişilebilir yoldur. En altta bütün bölgeler için Karışım ve Denge
(`grading.blending`, `grading.balance`).

### 4.5 Efektler

- **Temel:** Doku, Netlik, Pus giderme (`effects.texture`, `effects.clarity`, `effects.dehaze`).
- **Vinyet:** Miktar, Orta nokta, Yuvarlaklık, Yumuşaklık.
- **Gren:** Miktar, Boyut, Pürüzlülük.

### 4.6 Detay

- **Keskinlik:** Miktar (0–150), Yarıçap (0,5–3,0), Detay, Maskeleme.
- **Gürültü:** Parlaklık gürültüsü: Miktar, Detay, Kontrast. Renk gürültüsü: Miktar, Detay, Yumuşaklık.
- Panelin üstünde ipucu ve düğme: EN "Judge detail at 100%" + "Zoom to 100%" / TR "Ayrıntıyı %100'de değerlendir" + "%100'e yakınlaştır".
  %100'deyken düğme "Zoom to fit" / "Ekrana sığdır" olur. Ekrandan küçük fotoğrafta ikisi de görünmez.

### 4.7 Maske

- **Maske listesi** (panelin üstünde yatay): her maske türünün ikonu ve adıyla bir kart ("Maske 1"). Sonda göz simgeli "Maskeyi göster" ve "+" düğmesi; "+" menüsü:
  Fırça, Doğrusal gradyan, Radyal gradyan, Gökyüzü, Konu. Yalnızca bu beş tür vardır, yapay zekâ modeli isteyen türler gösterilmez.
  Maske yokken alt bölümler görünmez. Yeni şekil, fotoğrafın ekranda görünen bölümünün ortasına gelir.
- Seçili maskenin iki alt bölümü:
  - **Şekil:** birden çok bileşen varsa bileşen listesi; altta "Başka bir şekille birleştir": Ekle, Çıkar, Kesiştir
    (`mask.addComponent`, aynı beş tür) ve Maskeyi sil. Fırça seçiliyken Boyut, Yumuşaklık, Akış slider'ları (sonraki çizgi için)
    ve ilk çizgiden sonra Silgi anahtarı.
  - **Ayarlar:** maskeye özel slider'lar (`mask.adjust`): Pozlama, Kontrast, Açık tonlar, Gölgeler, Beyazlar, Siyahlar; Sıcaklık, Renk tonu,
    Doygunluk; Doku, Netlik, Pus giderme; Keskinlik, Gürültü.
- **Maskeyi göster** (EN "Show mask"): seçili maskenin aldığı yer, iki bölümde de yarı saydam kırmızı görünür; başka maske seçilince katman
  ona geçer. Yakınlaştırılmış fotoğrafta da vardır, "önce" görüntüsünde yoktur. Maske aracı kapanınca kendiliğinden kapanır, maske yokken
  düğme görünmez. Dışa aktarmaya girmez.
- **Tuvalde** (yalnızca Şekil bölümünde; Ayarlar'da dokunuşlar yine önce/sonra ve yakınlaştırmadır): Fırça tek parmakla canlı boyar,
  boyanan alanın kenarı çizgiyle görünür. Boyut ya da Yumuşaklık değişirken fotoğrafın ortasında fırçanın gerçek kalınlığında bir halka
  durur, içindeki geçiş yumuşaklığı gösterir; parmak slider'dan kalkınca bir saniye sonra kaybolur. Doğrusal gradyanda üç çizgi (başlangıç, orta, bitiş); radyalde elips, kenar tutamakları,
  döndürme tutamağı ve yumuşaklık halkası. Elipsin ortasından tutan parmak, tutamaklar yakın olsa da onu taşır. Kaydırma ve yakınlaştırma
  iki parmakla yapılır; ikinci parmak gelince yarım çizgi ya da sürükleme geri alınır. Bir parmak yalnızca dokunduğu şekli değiştirir:
  o sırada başka maske seçilir ya da geri alınırsa parmak kalkana kadar bir şey yapmaz. Lens düzeltmeli fotoğrafta çizgiler ve elips,
  motorun maskeyi eğdiği gibi eğri çizilir.
- **Klavye ve TalkBack:** ok tuşları şekli ya da fırçanın artı işaretini taşır; kenarda gidecek yer kalmayınca sonraki düğmeye geçer.
  Durum bilgisi yeri, gradyanın boyutunu ve açısını, fırçada çizgi sayısını söyler.
- **Gökyüzü / Konu:** motor hemen bulur, bekleme göstergesi yoktur. Fotoğrafta sürüklenecek bir şey olmadığı için yeni maskede doğrudan
  Ayarlar açılır. "Bulunamadı" bilgisi köprüden gelince bilgi mesajı (Bölüm 10) gösterilir.
- **Maskeyi yeniden adlandır** (EN "Rename mask", Şekil bölümünün altında): 1–100 karakterlik ad ister; boş ya da daha uzun adda "Tamam"
  pasiftir. Tek geri alma adımıdır. Uzun ad kartta kısaltılır, TalkBack tamamını okur.
- **Şekli sil** (EN "Delete shape"): birden çok şekilden seçili olanı siler, sıradaki seçilir. Sonraki şekil "Çıkar" ya da "Kesiştir" ise
  ilk şekilde düğme pasiftir ve altında nedeni yazar: maske, seçilmemiş alana dönüşürdü. Tek şekil kaldıysa düğme görünmez, onu "Maskeyi
  sil" maskesiyle birlikte siler.

### 4.8 Rötuş

- Mod çipleri: Leke sil, İyileştir, Klonla, Kırmızı göz (motorun `remove`, `heal`, `clone` modları ve `redeye.add`). İçerikle doldurma
  (`fill`) v1 listesinde olmadığı için gösterilmez.
- Leke sil / İyileştir / Klonla: Boyut, Yumuşaklık, Opaklık slider'ları. Seçili nokta yokken Boyut ve Yumuşaklık, 4.7'deki fırça gibi
  fotoğrafın ortasında halkayla görünür; nokta seçiliyken onun kendi halkası değişir. Lekeye dokunmak ya da üzerinden boyamak bir nokta ekler
  (`spot.add`). Slider'lar ve çip seçili noktayı değiştirir; seçim yokken sonraki noktanın ayarıdır. Seçili noktaya yeniden dokunmak,
  sistemin geri tuşu ya da "Seçimi bırak" seçimi bırakır. Motor boyutu uzun kenarın oranı olarak ister (0,001–0,25); slider 1–100'dür ve küçük
  boyutlara daha çok yer verir. Kaynak otomatik seçilir ve kesik çizgili bir halka ile okla gösterilir. Kaynak halkası sürüklenerek değiştirilebilir;
  "Yeni kaynak bul" düğmesi `spot.refreshSource` çağırır. Seçili nokta için Sil düğmesi. "Noktaları gizle" anahtarı sonucu temiz gösterir; açıkken
  tuval diğer sekmelerdeki gibi davranır (yakınlaştırma, kaydırma, uzun basınca önce).
- Kırmızı göz: göze dokunmak düzeltme ekler (göz bebeği otomatik bulunur). Seçiliyken Göz bebeği boyutu ve Koyulaştırma slider'ları
  ile Sil düğmesi. Köprüde güncelleme komutu olmadığı için slider düzeltmeyi silip yeniden ekler; bu yine tek geçmiş adımıdır.
- Klavye ve TalkBack için fotoğrafta bir artı işareti var: ok tuşları ya da "Sola taşı" gibi eylemler taşır, Enter noktayı ekler ya da seçer,
  Delete siler, "Sonraki noktayı seç" eylemi noktaları sırayla gezer ve artı işaretini seçilen noktaya götürür. Kenarda ok tuşu sonraki
  düğmeye geçer.
- Yardım satırı (modlar arasındaki fark): EN "Remove: blends the area away. Heal: matches texture and tone. Clone: copies the source
  exactly." / TR "Leke sil: alanı çevresiyle kaynaştırır. İyileştir: doku ve tonu eşler. Klonla: kaynağı olduğu gibi kopyalar."

### 4.9 Damga

Eski kameralardaki tarih damgası. Köprü sözleşmesi `docs/android.md` 6.11 A'da; damgayı motor çizer, ne yazacağını ve nasıl görüneceğini
uygulama saklar. İstek Mert'in (2026-12-27).

- **Anahtar:** EN "Date stamp" / TR "Tarih damgası", varsayılan kapalı. Kapalıyken panelde yalnızca anahtar ve bir satır açıklama var.
- **Yazı tipi:** Dijital saat (`SEGMENT`, varsayılan), Terminal, Piksel.
- **Metin:** çekim tarihinden hazır biçimler, çipin üstünde tarihin kendisi yazar: 26.12.2026 (varsayılan), 26 12 2026, 26.12.2026 14:31;
  Terminal ve Piksel'de ayrıca 26/12/2026 ve 26 ARALIK 2026. Metin değil biçim saklanır: ay adı uygulamanın o anki dilindedir. Dijital
  saate geçince harfli biçimin yerine 26.12.2026 çizilir, öteki yazı tipine dönünce seçim geri gelir.
- **Kendi yazım:** pencerede yazılır, en çok 40 karakter. Kutuya Terminal ve Piksel'in ortak karakterleri girer (Türkçe harflerin hepsi,
  emoji değil); Dijital saatte de böyledir, yoksa kutu bozuk sanılır (karar, Mert, 2026-12-28). Dijital saat yalnızca rakam, boşluk, nokta,
  iki nokta ve tire çizer. Başka bir karakter varsa kutunun altında uyarı ve "Terminal ile yaz" düğmesi çıkar, "Tamam" kapanır. Düğme yazıyı
  korur ve pencereyi açık bırakır; yazı tipi "Tamam"a basınca değişir, "İptal" her şeyi eskisi gibi bırakır. Harfli bir yazı varken panelden
  Dijital saat seçilirse yazı silinmez: damga çizilmez ve panelde nedeni yazar.
- **Çekim tarihi yoksa** uygulama tarih uydurmaz: EN "This photo doesn't say when it was taken." / TR "Bu fotoğrafta çekim tarihi yok."
  Altındaki "Bugünün tarihi" düğmesi o günü ve saati bu fotoğrafın damga tarihi yapar; biçimler onunla çalışır.
- **Renk:** `#FF8A2A` (varsayılan), `#FFD23F`, `#FF4D3D`, `#7CFF6B`, `#6CC8FF`, `#FFFFFF`, adlarıyla; "Kendi rengim" Ton, Doygunluk ve
  Parlaklık slider'larını açar.
- **Boyut:** rakam yüksekliği, fotoğrafın kısa kenarının yüzdesi: 1–15, varsayılan 4. **Köşe:** dört köşe, varsayılan sağ alt.
- **Neyin saklandığı** (karar, Mert, 2026-12-27): damgası açılan her fotoğraf kendi yazısını ve görünümünü saklar, sonradan başka fotoğrafta
  seçilen görünüm onu değiştirmez. Son seçilen yazı tipi, biçim, renk, boyut ve köşe, damgası ilk kez açılan fotoğrafta hazır gelir;
  "Kendi yazım" taşınmaz. Fotoğraf uygulamadan silinince kaydı da silinir.
- **Düzenleme sayılmaz:** geçmişte adımı yoktur, Geri al ve "Tümünü sıfırla" ona dokunmaz, "Ayarları kopyala" onu taşımaz ve kütüphanedeki
  küçük resimde görünmez.
- Önizlemede, yakınlaştırınca, galeriye kaydedilen ve paylaşılan dosyada aynıdır. Önce/sonra'nın "önce"sinde ve fotoğrafın tamamını gösteren
  Kırp sekmesinde çizilmez; köşe, kırpılmış fotoğrafın köşesidir.

## 5. Dışa aktarma sayfası

Düzenle'deki "Dışa aktar" düğmesiyle açılan modal alt sayfa. Değerler her açılışta Ayarlar'daki varsayılanlardan başlar.

| Alan | Seçenekler | Varsayılan |
|---|---|---|
| Biçim | JPEG / PNG / WebP (segmentli düğme); WebP'nin altında EN "Lossless" / TR "Kayıpsız" yazar | JPEG |
| Boyut (uzun kenar) | Tam boyut (ör. "6000 × 4000 px") / Büyük 4096 / Orta 2048 / Küçük 1080 / Özel | Tam boyut |
| Kalite | 1–100 slider; yalnızca JPEG'de görünür. PNG ve WebP kayıpsızdır (motor WebP'yi yalnızca kayıpsız yazar: `encode_webp_lossless`) | 90 |
| Konum bilgisini kaldır | Anahtar (`remove_location`) | **Açık** |
| Kamera bilgisini kaldır | Anahtar; marka, model, lens ve çekim ayarları (`MetadataPolicy::AllExceptCamera`) | Kapalı |
| Hiç meta veri ekleme | Anahtar (`MetadataPolicy::None`); açıksa üstteki iki anahtar işaretli ve pasif görünür | Kapalı |

- **Tarih damgası** açıksa başlığın altında bir satır yazar: EN "The date stamp is on: “26.12.2026” will be written on the photo." /
  TR "Tarih damgası açık: fotoğrafın üstüne “26.12.2026” yazılacak." Meta veri seçenekleri damgayı etkilemez.
- **Bellek sınırı:** sayfa her açıldığında arka planda `maxExportLongEdge` çağrılır (`docs/android.md` 6.2). `null` ise her boyut
  sığar. Bir değer dönerse ondan büyük boyutlar pasif olur ve altlarında neden yazar: EN "Too large for this phone's memory" /
  TR "Bu telefonun belleği için çok büyük". Tam boyut sığmıyorsa sığan en büyük boyut seçili gelir; hazır boyutların hiçbiri
  sığmıyorsa Özel, bu değerle seçili gelir. Değer gelene kadar Galeriye kaydet ve Paylaş pasiftir. Değer 0 ise bütün boyutlar
  pasiftir ve Bölüm 10'daki "bellek hiçbir boyuta yetmiyor" metni yazar.
- Fotoğraftan küçük olmayan hazır boyutlar listede görünmez: fotoğraf büyütülmez, tam boyutla aynı dosya çıkardı.
- Özel boyut: sayı alanı; 256 px ile üst sınır arası. Üst sınır orijinal uzun kenar, `maxExportLongEdge` bir değer verdiyse o değerdir.
  Büyük değer kabul edilmez, alanın altında sınır yazar.
- Düğmeler: **Galeriye kaydet** (ana düğme) ve **Paylaş**.
- İlerleme: düğmelerin yerine yüzde değil, **aşama** gösterilir: belirsiz ilerleme göstergesi, yanında o anki aşamanın adı ve İptal.
  Motorun bildirdiği iki aşama (`ExportStage`): EN "Rendering" / TR "İşleniyor" (`RENDERING`: fotoğraf açılır, ayarlar tam çözünürlükte
  uygulanır ve dosya kodlanır; motor bunları tek çağrıda yapar) ve EN "Saving" / TR "Kaydediliyor" (`SAVING`). Paylaşımda son adım
  Kotlin'in kendi adımıdır: EN "Preparing to share" / TR "Paylaşıma hazırlanıyor". Aşama değişince TalkBack'e duyurulur. Tam
  çözünürlükte RAW dışa aktarma birkaç saniye sürebilir.
- Dışa aktarma sürerken sayfayı aşağı çekmek ya da dışına dokunmak bir şey yapmaz; geri tuşu ve İptal iptal eder. Ekran dönünce
  dışa aktarma ve seçimler sürer. Fotoğraftan çıkılırsa dışa aktarma iptal olur.
- İptal: sayfa hemen kapanır ve dosya yazılmaz, ama motor başlamış render'ı durduramaz (`docs/android.md` 6.2). Eski iş bitene kadar
  yeni dışa aktarma kapalıdır: sayfa yeniden açılırsa düğmeler pasif görünür ve altında EN "Finishing the cancelled export…" /
  TR "İptal edilen dışa aktarma bitiriliyor…" yazar; iş bitince düğmeler kendiliğinden açılır.
- Galeriye kaydet: MediaStore, `Pictures/ColorCanyy`, dosya adı `<orijinal ad>_colorcanyy.<uzantı>`; aynı ad varsa sistem numaralandırır.
  Bitince sayfa kapanır, snackbar: EN "Saved to gallery" / TR "Galeriye kaydedildi", eylem "Göster" (galeride açar).
- API 26–28: ilk kayıtta `WRITE_EXTERNAL_STORAGE` istenmeden önce kısa bir açıklama gösterilir: EN "To save photos to your gallery,
  this Android version asks for storage access. ColorCanyy uses it only for that." / TR "Bu Android sürümü, fotoğrafları galeriye
  kaydetmek için depolama izni istiyor. ColorCanyy bu izni yalnızca bunun için kullanır."; reddedilirse Bölüm 10'daki mesaj.
- Paylaş: dosya paylaşım önbellek klasörüne yazılır, FileProvider URI'si ile sistem paylaş menüsü açılır. Android paylaşımın
  bittiğini bildirmez; geçici dosya bir sonraki paylaşımdan önce, uygulama açılışında (kütüphane açılırken) ve fotoğraf
  uygulamadan silinince silinir.

## 6. Ayarlar

| Bölüm | Ayar | Seçenekler | Varsayılan |
|---|---|---|---|
| Görünüş | Tema | Sistem / Açık / Koyu | Koyu |
| | Vurgu rengi | 6 renk (Bölüm 8.2), adıyla ve seçili olanda onay ikonuyla | Kehribar |
| | Dinamik renk (Android 12+) | Anahtar; açıkken vurgu rengi seçimi pasif ve altında neden yazılı | Kapalı |
| Düzenleme | Araç paneli yüksekliği | Kompakt / Standart / Geniş | Standart |
| | Dokunsal geri bildirim | Anahtar | Açık |
| Dışa aktarma | Biçim, boyut, kalite, konum bilgisini kaldır, kamera bilgisini kaldır | Bölüm 5 ile aynı | Bölüm 5 ile aynı |
| Dil | Uygulama dili | Sistem / English / Türkçe | Sistem |
| Hakkında | Gizlilik notu, sürüm, motor sürümü (`engine_version()`), gizlilik politikası ve kaynak kod bağlantıları | | |
| | Açık kaynak lisansları | Lisanslar ekranına gider | |

- Karar (2026-12-24): seçenekler segmentli düğme yerine çiptir; büyük yazıda alt satıra geçerler, kelime bölünmez. Dinamik renk yalnızca
  vurguyu duvar kâğıdından alır, griler bizim paletimizde kalır. Dışa aktarma varsayılanlarında Özel boyut yoktur, çünkü fotoğrafa
  bağlıdır; seçilen boyut fotoğraftan büyükse sayfa Tam boyutla açılır. Dokunsal geri bildirim kapalıyken uygulama hiç titreşmez.
- Uygulama dili `androidx.appcompat` iledir (karar: Mert ve Enes, 2026-12-26). "English" ve "Türkçe" her dilde böyle yazılır, "Sistem"
  uygulamanın dilinde. Android 13 ve üstünde telefonun kendi ayarındaki uygulama diliyle aynı ayardır, biri değişince öteki de değişir;
  daha eskisinde seçimi AppCompat saklar. Dil değişince ekran yeniden kurulur: Ayarlar açık kalır, Geri kullanıcıyı olduğu yere götürür,
  açık fotoğraf ve geri al adımları durur. Telefonun dili İngilizce ya da Türkçe değilse Sistem İngilizce gösterir.
- Kaynak kod bağlantıları: `github.com/canyy06/colorcanyy` ve `github.com/storytold/lightcraft`. Bağlantıyı açacak uygulama yoksa:
  EN "No app on this phone can open the link." / TR "Bu telefonda bağlantıyı açabilecek bir uygulama yok."
- Gizlilik notu: EN "ColorCanyy doesn't send your photos anywhere. It has no internet permission." /
  TR "ColorCanyy fotoğraflarını hiçbir yere göndermez. İnternet izni yok." "Telefondan çıkmaz" denmez: kullanıcı bir fotoğrafı
  paylaşınca doğru olmaz (karar, 2026-12-25).
- Gizlilik politikası satırı: EN "Privacy policy" / TR "Gizlilik politikası". Kaynak kod bağlantıları gibi tarayıcıda, uygulamanın
  dilindeki metni açar: `docs/privacy-policy.md` ya da `docs/gizlilik-politikasi.md`, GitHub'daki `android` dalından.
- Kaynak notu, düz metin: "Based on LightCraft by the ArtCraft team" ve repo bağlantısı (`COLORCANYY.md` Bölüm 5 madde 3). Bağlantı
  sistem tarayıcısında açılır; uygulamanın kendisi internete çıkmaz. ArtCraft logosu kullanılmaz.

## 7. Lisanslar

- Arama alanı ve bölümler: Uygulama (ColorCanyy, LightCraft), Rust kütüphaneleri (`cargo-about`), Android kütüphaneleri
  (AboutLibraries), Yazı tipleri (uygulamaya gömülü bir font varsa).
- Her satır: bileşen adı, sürüm, lisans adı. Dokununca lisans metni ekranı; metin seçilebilir.
- Özel satırlar (`COLORCANYY.md` Bölüm 2 ve 5):
  - JNA: "Apache-2.0 (dual-licensed LGPL-2.1-or-later or Apache-2.0; used under Apache-2.0)".
  - `uniffi` ve `uniffi_*`: MPL-2.0 ve kaynak bağlantısı.
  - `jpeg-encoder`: "This software is based in part on the work of the Independent JPEG Group."
- Bütün metinler uygulamanın içindedir; ağ gerekmez.
- Karar (2026-12-25): arama, bileşen ve lisans adında geçen harflere bakar, büyük küçük harf ayırmaz; yeni arama listeyi başa alır.
  Bölüm başlıkları EN "App", "Rust libraries", "Android libraries", "Fonts" / TR "Uygulama", "Rust kütüphaneleri", "Android
  kütüphaneleri", "Yazı tipleri". Bir bölümde sonuç yoksa başlığı da görünmez.
- Lisans metni ekranında sürüm, lisans adı, varsa özel not ve kaynak kod bağlantısı, altında lisansın kendi metni vardır. Lisans metinleri
  ve özel notlar her dilde İngilizce kalır. Ekran okuyucu metni paragraf paragraf okur.
- Crate'in birden çok lisansı varsa uygulamanın kullandığı yazar ("MIT OR Apache-2.0" yerine "Apache-2.0").
- JNA'nın içindeki `libffi`, motora gömülü Inter ve damganın üç yazı tipi kendi satırlarıyla görünür.

## 8. Görsel dil

### 8.1 Koyu füme palet

Kontrast oranları WCAG 2 formülüyle hesaplandı (2026-12-19). Metin için en az 4.5:1, kontrol sınırları için en az 3:1. Her satırda,
o temanın yüzeyleri (Tuval, Arka plan, Yüzey, Panel, Sayfa) arasında rengin en zor okunduğu yüzeydeki değer yazılıdır.

**Koyu tema (varsayılan):**

| Rol | Renk | Kullanım | En kötü kontrast |
|---|---|---|---|
| Tuval | `#0F1012` | Düzenle'de fotoğrafın arkası | |
| Arka plan | `#16181B` | Ekran arka planı | |
| Yüzey | `#1D2024` | Üst çubuk, kartlar | |
| Panel | `#23272C` | Araç paneli, sekme çubuğu | |
| Sayfa | `#2B3036` | Alt sayfalar, pencereler | |
| Ayraç | `#3A4047` | Yalnızca süs çizgileri | |
| Ray | `#7A828B` | Slider'ın boş rayı, seçilmemiş çip kenarı | 3.42 |
| Ana metin | `#E8EAED` | | 11.04 |
| İkincil metin | `#A9B0B8` | Açıklamalar, birimler | 6.07 |
| Hata | `#FF8F85` | | 6.03 |

**Açık tema** (Kütüphane, Ayarlar, Lisanslar; Düzenle koyu kalır):

| Rol | Renk | En kötü kontrast |
|---|---|---|
| Arka plan | `#F5F6F8` | |
| Yüzey / Sayfa | `#FFFFFF` | |
| Panel | `#ECEEF1` | |
| Ray | `#7B838C` | 3.30 |
| Ana metin | `#1A1C20` | 14.68 |
| İkincil metin | `#4B525A` | 6.81 |
| Hata | `#B3261E` | 5.62 |

Material 3 rol eşlemesi: `primary` = vurgu, `onPrimary` = vurgu üstü metin, `background` / `surface` / `surfaceContainer` /
`surfaceContainerHigh` = Arka plan / Yüzey / Panel / Sayfa, `outline` = Ray, `outlineVariant` = Ayraç, `onSurface` = Ana metin,
`onSurfaceVariant` = İkincil metin, `error` = Hata.

### 8.2 Vurgu renkleri

| Ad EN / TR | Koyu tema | Koyu: üstü metin | Kontrast (metin olarak / üstü metin) | Açık tema | Kontrast (metin olarak / beyaz üstü metin) |
|---|---|---|---|---|---|
| Amber / Kehribar (varsayılan) | `#F2B441` | `#1F1500` | 7.21 / 9.76 | `#8F5E00` | 4.79 / 5.57 |
| Teal / Turkuaz | `#3CC8B4` | `#00201C` | 6.41 / 8.27 | `#00796B` | 4.58 / 5.32 |
| Coral / Mercan | `#FF8A70` | `#2B0B03` | 5.78 / 7.92 | `#B4401F` | 4.89 / 5.69 |
| Lavender / Lavanta | `#B59CFF` | `#1D1040` | 5.80 / 7.63 | `#6B4FD0` | 4.94 / 5.75 |
| Sky / Gök | `#6CB6FF` | `#00213F` | 6.19 / 7.58 | `#1B64B3` | 5.13 / 5.97 |
| Leaf / Yaprak | `#8CCB6E` | `#0F2205` | 6.89 / 8.70 | `#357020` | 5.18 / 6.02 |

Vurgu az kullanılır: seçili sekme, slider'ın dolu rayı ve tutamağı, ana düğmeler, seçili preset çerçevesi, odak halkası. Fotoğrafın
etrafında renkli çerçeve olmaz. Tuval üstü katmanlar (kırpma çerçevesi, tutamaklar, gradyan çizgileri) beyazdır ve ince bir gölgeyle
her fotoğrafta seçilir. Maske katmanı vurgudan bağımsız olarak yarı saydam kırmızıdır.

### 8.3 Tipografi

Sistem yazı tipi, Material 3 ölçeği:

| Stil | Boyut / satır | Kalınlık | Kullanım |
|---|---|---|---|
| titleLarge | 22 / 28sp | Normal | Ekran başlıkları |
| titleMedium | 16 / 24sp | Orta | Alt sayfa başlıkları, bölüm başlıkları |
| bodyLarge | 16 / 24sp | Normal | Ayar satırları, pencere metni |
| bodyMedium | 14 / 20sp | Normal | Açıklamalar, boş durum metni |
| labelLarge | 14 / 20sp | Orta | Düğmeler, slider etiketi ve değeri (değer tabular rakamlarla) |
| labelMedium | 12 / 16sp | Orta | Araç sekmesi etiketleri, çipler |
| labelSmall | 11 / 16sp | Orta | Preset adları, rozetler |

Sistemdeki yazı boyutu %200'e kadar desteklenir: slider satırı uzar, etiket ve değer gerekirse iki satıra iner; metin kesilmez.
Soru pencerelerinde soru ile açıklama birlikte kayar, düğmeler yan ekranda da hep görünür.

### 8.4 Boşluklar ve boyutlar

- 4dp ızgara. Boşluk ölçüleri: 4, 8, 12, 16, 24, 32dp. Ekran kenar boşluğu 16dp, panel içi 16dp yatay, satırlar arası 8dp.
- Dokunma alanı en az 48 × 48dp; görünen öğe küçük olsa da.
- Köşe yuvarlaklığı: 8dp (çipler, küçük resimler), 12dp (kartlar), 16dp (alt sayfaların üst köşeleri), tam yuvarlak (FAB, hap düğmeler).
- Yükselti gölge yerine yüzey tonuyla verilir (Yüzey → Panel → Sayfa).
- Sabit ölçüler: üst çubuk 56dp, araç sekmesi çubuğu 64dp, slider satırı 64dp, preset küçük resmi 72dp (Kompakt: 64dp),
  kırpma tutamağı 24dp görünür / 48dp dokunma.

### 8.5 İkonlar, hareket, titreşim

- İkonlar: Material Symbols, Outlined, 24dp. Yalnızca kullanılanlar vektör olarak eklenir ve her biri `assets/ATTRIBUTION.md`'ye yazılır.
  Uygulama ikonu kendi tasarımımızdır: papağan, sol yarısı kenar çizgisi, sağ yarısı renkli. Ön katman yüzeyin tamamını bilerek
  doldurur; ana ekran katmanları kaydırınca da ortadaki çizgi papağanla hizalı kalır.
- Hareket: 150–250ms, standart Material easing. Sistemde animasyonlar kapalıysa geçişler anında olur.
- Titreşim: çift dokunmayla sıfırlama, varsayılandan geçiş, slider'ın ucu; preset uygulama; henüz olmayan: kaydetme başarısı. Ayarlar'dan kapatılabilir.

## 9. Boş durumlar ve yükleme

| Yer | EN | TR | Eylem |
|---|---|---|---|
| Kütüphane boş | "No photos yet. Add some from your gallery; they stay on this phone." | "Henüz fotoğraf yok. Galerinden ekle; fotoğrafların bu telefonda kalır." | Fotoğraf ekle |
| Favoriler boş | "No favorites yet. Select photos and tap the heart to add them here." | "Henüz favori yok. Fotoğrafları seçip kalbe dokununca burada görünürler." | |
| Son düzenlenenler boş | "Photos you edit will show up here." | "Düzenlediğin fotoğraflar burada görünecek." | |
| Albümler boş | "No albums yet." | "Henüz albüm yok." | Yeni albüm |
| Albüm boş | "This album is empty." | "Bu albüm boş." | Fotoğraf ekle |
| Kendi presetlerim boş | "Save your current settings as a preset to reuse them." | "Şu anki ayarlarını preset olarak kaydet, sonra tekrar kullan." | Preset oluştur |
| Favori preset yok | "Long-press a preset to add it to favorites." | "Bir presete uzun basarak favorilere ekle." | |
| Maske yok | "No masks yet. Add one to adjust part of the photo." | "Henüz maske yok. Fotoğrafın bir bölümünü ayarlamak için ekle." | + |
| Rötuş noktası yok | "Tap a spot on the photo to fix it." | "Düzeltmek için fotoğrafta bir noktaya dokun." | |
| Geçmiş boş | "No edits yet." | "Henüz düzenleme yok." | |
| Lisans aramasında sonuç yok | "No matches." | "Eşleşme yok." | |

Yükleme:

- Fotoğraf açılırken küçük resim hemen bulanık bir yer tutucu olarak görünür; tam önizleme gelene kadar ortada belirsiz ilerleme
  göstergesi. RAW 1 saniyeden uzun sürerse altında EN "Opening RAW file…" / TR "RAW dosyası açılıyor…".
- Önizleme yenilenmesi 300ms'den uzun sürerse tuvalin üstünde ince bir ilerleme çizgisi çıkar; daha kısa işlerde gösterge yoktur.
  Slider sürüklenirken çizgi çıkmaz: her taslakta yanıp sönerdi. Parmak kalkınca istenen tam önizlemede çıkar.
- Preset küçük resimleri: nötr yer tutucu ve hafif nabız.
- Dışa aktarma: sayfada aşama adı ve İptal; yüzde gösterilmez (Bölüm 5).
- Uzun işlerde (içe aktarma, dışa aktarma, gökyüzü/konu) TalkBack'e canlı bölge ile başlangıç ve bitiş duyurulur.

## 10. Hata mesajları

Kurallar: kullanıcıya motorun metni, dosya yolu ya da "LightCraft" adı gösterilmez. Kotlin, `EditorException` türüne göre kendi metnini
seçer (`docs/android.md` Bölüm 6). Açmayı engelleyen hatalar pencereyle, geçici olanlar snackbar ile gösterilir.

| Durum | EN | TR | Gösterim / eylem |
|---|---|---|---|
| `Unsupported` | "This file type isn't supported." | "Bu dosya türü desteklenmiyor." | Pencere |
| `Unsupported` (HEIC/HEIF; MIME türünden anlaşılır) | "HEIC photos can't be opened in this version. Save the photo as JPEG and try again." | "HEIC fotoğraflar bu sürümde açılamıyor. Fotoğrafı JPEG olarak kaydedip tekrar dene." | Pencere |
| `TooLarge` | "This photo is too large to open on this phone." | "Bu fotoğraf bu telefonda açılamayacak kadar büyük." | Pencere |
| `Corrupt` | "This file is damaged or can't be read." | "Bu dosya bozuk ya da okunamıyor." | Pencere |
| `OutOfMemory` (açarken, önizlemede) | "Not enough memory. Close other apps and try again." | "Bellek yetmedi. Diğer uygulamaları kapatıp tekrar dene." | Pencere, "Tekrar dene" |
| `LibraryInUse` (açılışta `Editor.open`) | "Your library is busy. Try again in a moment." | "Kütüphanen şu anda meşgul. Birazdan tekrar dene." | Kütüphane yerine tam ekran, "Tekrar dene" |
| İçe aktarma: `StorageFull` | "Not enough storage to add photos. Free up some space and try again." | "Fotoğraf eklemek için yeterli yer yok. Biraz yer açıp tekrar dene." | Pencere; kalan dosyalar eklenmez. Önbelleğe kopyalarken yer biterse de aynı |
| Çoklu ekleme: bir kısmı eklenemedi | "3 photos added, 1 couldn't be added." | "3 fotoğraf eklendi, 1 fotoğraf eklenemedi." | Snackbar, "Ayrıntılar" (dosya adı ve yukarıdaki nedenlerden biri) |
| Çoklu ekleme: zaten kütüphanede | "3 photos added, 2 were already in your library." | "3 fotoğraf eklendi, 2 fotoğraf zaten kütüphanendeydi." | Snackbar; hepsi zaten varsa "These photos are already in your library." / "Bu fotoğraflar zaten kütüphanende." |
| Albüme çoklu ekleme: zaten albümde | "3 photos added, 2 were already in this album." | "3 fotoğraf eklendi, 2 fotoğraf zaten bu albümdeydi." | Snackbar; hepsi zaten varsa "These photos are already in this album." / "Bu fotoğraflar zaten bu albümde." Kütüphanede olup albümde olmayan, eklenen sayılır |
| Çoklu ekleme: üçü birlikte | "3 photos added, 2 were already in your library, 1 couldn't be added." | "3 fotoğraf eklendi, 2 fotoğraf zaten kütüphanendeydi, 1 fotoğraf eklenemedi." | Snackbar, "Ayrıntılar" |
| Çoklu ekleme: hiçbiri yeni değil, bir kısmı eklenemedi | "No new photos added, 2 were already in your library, 1 couldn't be added." | "Yeni fotoğraf eklenmedi, 2 fotoğraf zaten kütüphanendeydi, 1 fotoğraf eklenemedi." | Snackbar, "Ayrıntılar"; zaten olan yoksa o parça düşer |
| Ekleme: `spotsAndMasksLeftOut` | "1 photo added. 1 photo had too many retouched spots and masks, so it was added without them. The original file hasn't changed." | "1 fotoğraf eklendi. 1 fotoğrafta çok fazla rötuş ve maske vardı, bu yüzden onlar olmadan eklendi. Orijinal dosya değişmedi." | Snackbar, sonuç cümlesinden sonra. Birden çok fotoğraf eklendiyse "Ayrıntılar" hangileri olduğunu gösterir |
| Dışa aktarma: `OutOfMemory` | "Not enough memory to export at this size. Choose a smaller size." | "Bu boyutta dışa aktarmak için bellek yetmedi. Daha küçük bir boyut seç." | Sayfada satır içi; boyut seçimine odaklanır |
| Dışa aktarma: `TooLarge` (WebP'nin kenarı en çok 16383 piksel) | "The photo is too large for this file type. Choose a smaller size or JPEG." | "Fotoğraf bu dosya türü için çok büyük. Daha küçük bir boyut ya da JPEG seç." | Sayfada satır içi; boyut seçimine odaklanır |
| `NotSaved` | "Your last change couldn't be saved." | "Son değişikliğin kaydedilemedi." | Snackbar, "Tekrar dene" |
| `InvalidRequest`, `Internal` | "Something went wrong. Please try again." | "Bir şeyler ters gitti. Lütfen tekrar dene." | Snackbar |
| Dışa aktarma: yer yok (`StorageFull`) | "Not enough storage to save the photo." | "Fotoğrafı kaydetmek için yeterli yer yok." | Sayfada satır içi |
| Dışa aktarma: bellek hiçbir boyuta yetmiyor | "This phone doesn't have enough memory to export this photo." | "Bu telefonun belleği bu fotoğrafı dışa aktarmaya yetmiyor." | Sayfada satır içi, düğmeler pasif |
| Dışa aktarma: izin reddedildi (API 26–28) | "ColorCanyy needs storage access to save to your gallery. You can still share the photo." | "Galeriye kaydetmek için depolama izni gerekiyor. Fotoğrafı yine de paylaşabilirsin." | Sayfada satır içi, "Paylaş" |
| Dışa aktarma: başka hata | "The photo couldn't be exported." | "Fotoğraf dışa aktarılamadı." | Sayfada satır içi, "Tekrar dene" |
| Silme `NotSaved` verdi ya da `Internal` verdi ama fotoğraf listeden çıktı (disk ilk kez dolunca böyle olur) | "The photo was removed, but that couldn't be saved. It may be back when you open ColorCanyy again." | "Fotoğraf kaldırıldı ama bu kaydedilemedi. ColorCanyy'yi yeniden açtığında geri gelebilir." | Kütüphane'de snackbar |
| Preset içe aktarma: eklendi | "3 presets imported." | "3 preset içe aktarıldı." | Snackbar |
| Preset içe aktarma: hepsi zaten vardı | "These presets are already in your list." | "Bu presetler zaten listende." | Snackbar |
| Preset içe aktarma: karışık | "3 presets imported, 1 was already in your list, 1 file couldn't be imported." | "3 preset içe aktarıldı, 1 tanesi zaten listende, 1 dosya içe aktarılamadı." | Snackbar, "Ayrıntılar" (dosya adı ve aşağıdaki nedenlerden biri). Yeni preset yoksa "No presets imported" / "Preset içe aktarılmadı" ile başlar |
| Preset içe aktarma: bir kısmı desteklenmiyor | "1 of them needs something ColorCanyy doesn't have. The rest of it works." | "1 tanesi ColorCanyy'de olmayan bir şey de istiyor. Gerisi çalışır." | Sonuç cümlesinin ardından; hangisi olduğu "Ayrıntılar"da |
| Preset içe aktarma: `Unsupported` | "This file can't be used as a preset. Choose a preset file that ends in .lcpreset or .xmp." | "Bu dosya preset olarak kullanılamaz. .lcpreset ya da .xmp ile biten bir preset dosyası seç." | Pencere |
| Preset içe aktarma: `TooLarge` | "This file is too large for a preset." | "Bu dosya bir preset için çok büyük." | Pencere |
| Preset içe aktarma: `Corrupt` | "This preset file is damaged or can't be read." | "Bu preset dosyası bozuk ya da okunamıyor." | Pencere |
| Preset içe aktarma: `StorageFull` | "Not enough storage to import presets. Free up some space and try again." | "Preset içe aktarmak için yeterli yer yok. Biraz yer açıp tekrar dene." | Pencere |
| Preset içe aktarma: dosyaya ulaşılamıyor | "The file couldn't be opened." | "Dosya açılamadı." | Snackbar |
| Preset uygulanırken `Corrupt` | "This preset is damaged and can't be used." | "Bu preset bozuk, kullanılamıyor." | Snackbar; fotoğraf değişmez |
| Damga: Dijital saat yazıyı yazamıyor | "Digital clock can't write this text. Change the text or choose another font." | "Dijital saat bu yazıyı yazamaz. Yazıyı değiştir ya da başka bir yazı tipi seç." | Panelde satır içi, "Yazıyı değiştir" |
| Damga: "Kendi yazım" penceresinde Dijital saatin yazamadığı karakter | "Digital clock can't write this" | "Dijital saat bunu yazamaz" | Kutunun altında, "Terminal ile yaz" / "Write with Terminal" |
| Gökyüzü / konu bulunamadı | "No sky found in this photo." / "No subject found in this photo." | "Bu fotoğrafta gökyüzü bulunamadı." / "Bu fotoğrafta konu bulunamadı." | Snackbar |
| Dışarıdan desteklenmeyen içerik | "ColorCanyy can only open photos." | "ColorCanyy yalnızca fotoğraf açabilir." | Kütüphane'de snackbar |
| Kaynak dosyaya artık ulaşılamıyor | "The photo couldn't be copied from the gallery." | "Fotoğraf galeriden kopyalanamadı." | Snackbar |

Sayılar ve çoğullar `plurals` kaynağıyla yazılır.

## 11. Erişilebilirlik

- Her kontrolün TalkBack adı görünen etiketiyle başlar; ikon düğmelerin adı vardır (ör. "Geri al").
- Durum değişiklikleri canlı bölgeyle duyurulur: sıfırlama, preset uygulama, kaydetme, hata.
- Renk tek işaret değildir: seçili öğelerde çerçeve, onay ikonu ya da alt çizgi; karıştırıcı bantlarında ad; rozetlerde ikon.
- Kontrast: Bölüm 8'deki bütün metin ve kontrol renkleri sınırları geçer. Fotoğraf üstü katmanlarda gölge kullanılır.
- Uzun basma ve çift dokunma gibi hareketlerin her birinin düğmeli bir karşılığı vardır: "Seç" düğmesi, Önce/Sonra düğmesi, çift dokunmayla
  sıfırlamanın TalkBack özel eylemi ("Sıfırla").
- Klavye ve D-pad (Chromebook, klavyeli tablet): odak sırası üst çubuk → tuval → panel → sekmeler; odak halkası vurgu renginde.

## 12. Açık konular (uygulama sırasında karar verilecek)

| Konu | Ne gerekiyor | Kim / ne zaman |
|---|---|---|
| Parlaklık eşlemesi | **Karar verildi.** Parlaklık, Eğri'deki Açıklar ile Koyular'ın ortalamasıdır ve ikisini aynı miktarda kaydırır; ayrıca saklanmaz. **Çakışma:** aralarındaki fark Eğri'de yapıldığı gibi kalır; Eğri'de biri oynayınca Parlaklık da değişir. Uca gelen değer orada bekler, diğeri devam eder; aynı sürüklemede geri dönünce fark geri gelir, parmak kalktıktan sonra gelmez. Sıfırlama ortalamayı sıfıra getirir, farkı silmez. Bir sürükleme tek geri alma adımıdır | Mert ve Enes, 2026-12-24 |
| Preset Miktarı | Çözüldü (2026-12-25): `applyPreset` presetten önceki ayarların üstüne uygular; dokunma ve Miktar değişiklikleri tek geri alma adımıdır | Kapandı |
| Uygulama içi dil seçimi | **Karar verildi** (Mert ve Enes, 2026-12-26): `androidx.appcompat` (Apache-2.0), çünkü Android 13 altında gerekiyor. Seçenekler Sistem / English / Türkçe, varsayılan Sistem. Yazıldı (`mert/dil-secimi`), davranışı Bölüm 6'da | Mert |
| Geçmiş kayıt adları | Karar (2026-12-24): uygulama her düzenlemeyi kendi etiketiyle kaydeder; etikette kontrol kimlikleri yazar, ekranda onların çevirisi ve altında araç ile bölüm görünür ("Miktar", "Efektler · Gren"). Motorun kendi etiketlerinden yalnızca başlangıç, yapıştırma ve tümünü sıfırlama çevrilir. Tanınmayan ya da eski sürümde yapılmış adım "Düzenleme / Edit" yazar | Faz 3 |
| Kopyalanan ayarlar | Karar (2026-12-24): listede yalnızca araçları hazır olan gruplar var. Kırpma, rötuş ve kırmızı göz dışında hepsi seçili gelir: bunlar her fotoğrafa uymaz. Maskeler de bu yüzden seçili gelmez. Kopya motorun belleğinde durur: başka fotoğrafa yapıştırılabilir, uygulama kapanınca kaybolur | Faz 6 |
| Parlaklık ve kopyalama | Karar (2026-12-24): Parlaklık eğride saklandığı için yalnızca "Eğri ve Parlaklık" grubuyla kopyalanır; Işık grubu tek başına onu taşımaz. Ayırmak için motorun eğriyi parça parça kopyalaması gerekir | Uygulandı, Mert değiştirebilir |
| Açılış ekranı | Çözüldü (2026-12-24): Android 12 ve üstünde uygulama seçilen temanın renginde açılır. Daha eski sürümler açılışta seçimi bilmediği için orada her temada koyu açılır | Kapandı |
| Açık tema, Android 8.0 | Kod okununca sorun çıkmadı: sistem düğmelerini koyu çizme isteği API 26'dan beri var ve kullandığımız kütüphane API 26-29'da aynı yolu izliyor. Bu yol Android 9'da testle denendi, API 26 cihazda denenmedi | Kapandı |
| Kırpılmamış önizleme | Çerçeve artık `develop.get` ile motordan okunuyor. Kırpılmamış önizleme için komut yok: uygulama kırpmayı tek etkileşim içinde kaldırıp geri koyarak alıyor, geçmişte iz kalmıyor. Seçilen oranı motor saklamadığı için oran geçmişteki adım adında yazar | Köprü (Enes) |
| Material ölçüleri | Üst çubuk 64 dp ve sayfa köşesi 28 dp, Material'ın varsayılanları; Bölüm 3.1 ve 8.4'te 56 dp ve 16 dp yazıyor. Biri diğerine uydurulacak | Mert |
| Lens düzeltmeli fotoğrafta maske, rötuş ve damlalığın yeri | Çözüldü (2026-12-25): yerler köprünün `toPhoto` / `toScreen` yanıtından gelir. Parmak ve çizim köprüyü bekleyemediği için uygulama yanıtları 49×49 noktalık bir tabloda tutar; düzeltme yoksa kendi hesabı motorla aynıdır (testli). Düzeltmenin yer vermediği köşedeki nokta çizilmez; fotoğrafın dışına taşan fırça, motorun yanıtlarının tuttuğu sınırda durur. Kalan sınır motorda: kenara yakın kırmızı göz | Bitti |
| Gökyüzü / Konu maskesi | Gömülü maske (DNG matte) yoksa motor basit bir sezgisele düşüyor: Konu kabaca ortadaki oval, Gökyüzü üstteki parlak alan. Araç `mert/faz6-maske` dalında var (2026-12-24). "Bulunamadı" sonucu vermediği için Bölüm 10'daki o mesaj çıkmaz. Gerçek fotoğraflarla denenip v1'de kalıp kalmayacağına karar verilecek | Faz 6, Mert ve Enes |
| İkinci preset | Karar (Mert ve Enes, 2026-12-24): ilkinin yerine geçer. Aradan başka bir düzenleme geçtiyse o ayarların üstüne uygulanır | Kapandı |
| Gezinme iskeleti | Faz 1 iskeletindeki üç hedefli gezinme bu belgedeki yapıya (Kütüphane ana ekran) çevrilecek | Faz 1 sonrası, Mert; Enes'e haber verilir |
| Küçük resim önbelleği | Preset resimleri yalnızca bellekte, en çok 8 MB (2026-12-25). Ağır bir presetin resmi saniyeler sürebildiği için diske yazmak düşünülebilir; önce gerçek telefonda ölçülecek | Faz 8, Mert ve Enes |
