# POSECARE Android — UI/UX Total Overhaul Design ("Studio Gerak Kontras Tinggi")

**Tanggal:** 2026-12-25  
**Target Aplikasi:** `id.posecare.app` (POSECARE — prototipe PKM-KC rehabilitasi stroke subakut, Android minSdk 24 / targetSdk 34)

---

## 1. Intent & Why
Tampilan awal POSECARE terasa mentah dan tidak profesional: memakai emoji sebagai ikon, layout bertumpuk yang sempit, dialog kaku untuk persetujuan dan setelan, HUD kamera yang menabrak elemen lain, ringkasan sesi berupa teks polos tanpa struktur, dan riwayat yang tidak interaktif.

Perombakan total ini bertujuan menjadikan POSECARE tampak dan terasa seperti aplikasi rehabilitasi klinis modern yang **berani, tajam, ramah pasien stroke & pendamping, serta memukau saat demo/penjurian PKM-KC** — tanpa mengorbankan performa offline di HP RAM ≥ 3 GB.

## 2. Goals, Non-Goals, & Anti-Goals
**Goals:**
- Menerapkan sistem desain **Opsi B — Studio Gerak Kontras Tinggi** secara konsisten di seluruh aplikasi (7 layar/tampilan).
- Mengganti seluruh emoji struktural (`👋`, `📏`, `📐`, `💡`, `👤`, `🎉`, `✓`, `⚠`, `▶`, `❚❚`, `■`) dengan satu keluarga **Android Vector Drawables** yang konsisten (stroke 2dp, rounded caps/joins).
- Memastikan aksesibilitas pasien stroke: kontras teks ≥ 4.5:1 di permukaan gelap maupun terang, target sentuh tombol utama ≥ 52–56dp, angka *tabular* (`tnum`) agar skor/sudut tidak bergetar, dan tidak hanya mengandalkan warna untuk menyampaikan status.
- Memperbaiki celah UX kritis yang langsung terasa saat dipakai:
  - Pilihan sisi tubuh (**Otomatis / Kiri / Kanan**) untuk latihan satu sisi (U3, L2) di layar Penempatan HP.
  - Sinkronisasi animasi pose acuan (`ReferenceView`) saat Jeda/Lanjut agar tetap selaras dengan penilai (`Scorer`).
  - Tombol balik kamera & bisukan suara langsung di HUD latihan, konfirmasi keluar aman jika repetisi > 0, dan kunci orientasi potret selama sesi agar sesi tidak ter-reset saat HP miring.
  - Penghalusan sudut sendi (EMA ringan + histeresis) agar getaran kamera tidak memicu repetisi palsu, serta mencegah error model tertimpa fase `CHECK`.
  - Riwayat interaktif: filter per latihan, grafik tren **7 sesi terakhir** (mengikuti filter aktif), ketuk sesi untuk membuka ulang `SummaryActivity` khusus sesi tersebut, dan tombol **Bagikan laporan** lewat Android Share Sheet (format ringkas mudah dibaca fisioterapis + opsi salin JSON).
  - Penanganan *safe-area* (`WindowInsets`) agar konten tidak tertutup status bar atau gestur navigasi.

**Non-Goals:**
- Tidak mengubah rumus penilaian klinis proposal Bab 2.3 (`θ = arccos[...]`, `s = max(0, 1 − |θ − θacuan| / τ) × 100%`, pembobotan batang tubuh `0.6`).
- Tidak menambah backend cloud / sinkronisasi server (aplikasi tetap 100% offline di HP).
- Tidak migrasi ke Jetpack Compose (tetap memakai Android Views + Material 3 + custom Canvas views agar build cepat, APK ringan, dan kompatibel penuh dengan CameraX & Gradle yang ada).
- Tidak menambah gerakan baru di luar program U9, U3, L2.

**Anti-Goals:**
- Tidak ada emoji sebagai ikon UI di layar mana pun.
- Tidak ada teks mentah panjang tanpa hierarki atau daftar `\n` untuk metrik.
- Tidak ada elemen HUD kamera yang menabrak atau menutupi area tubuh utama.
- Tidak ada penurunan performa frame rate MediaPipe pada HP RAM 3 GB (bitmap kamera harus dikelola bersih tanpa kebocoran memori).

## 3. Constraints
- Android SDK: `minSdk = 24`, `compileSdk = 34`, `targetSdk = 34`, Kotlin + Material Components `1.12.0`, ConstraintLayout `2.1.4`, CameraX `1.3.4`, MediaPipe `0.10.14`.
- 100% offline pada runtime (tidak boleh bergantung pada internet saat dibuka pasien).
- Kompatibel dengan data `SharedPreferences` (`posecare`) yang sudah tersimpan sebelumnya (backward-compatible JSON parsing).
- File baru atau perubahan Gradle seminimal mungkin; jika tipografi kustom (Plus Jakarta Sans / fallback sistem sans-serif clean) dipakai, harus bekerja mulus offline tanpa gagal build.

## 4. Approaches Considered
1. **Opsi A — "Klinik Tenang"** (Nordic Light Canvas `#F3F7F7`, Deep Clinical Teal `#0A6C67`, kartu putih di seluruh layar).
   - *Trade-off:* Sangat kalem dan aman, tetapi kurang dramatis saat demo presentasi PKM-KC.
2. **Opsi B — "Studio Gerak Kontras Tinggi"** *(Dipilih pengguna)* (Hero gelap kontras tinggi `#0F172A`, Clinical Cobalt `#1D4ED8`, Vital Mint `#0D9488`, Vivid Coral `#EA580C`, permukaan terang `#F6F8FB`).
   - *Trade-off:* Kontras visual jauh lebih kuat, modern, dan mencolok untuk demo juri sambil tetap sangat terbaca di permukaan konten terang untuk pasien stroke.
3. **Migrasi ke Jetpack Compose** *(Ditolak)* — memperlambat build, menambah ukuran dependensi besar, dan tidak perlu untuk mencapai kualitas visual setara pada 7 layar ini.

## 5. Design System Tokens ("Studio Gerak Kontras Tinggi")

### Color Palette
| Token | Hex | Peran |
|---|---|---|
| `hero_slate` | `#0F172A` | Latar hero gelap (Beranda, Penempatan HP, Ringkasan, Onboarding header, Camera dock) |
| `hero_slate_elevated` | `#1E293B` | Permukaan kartu/pill di atas hero gelap |
| `surface_canvas` | `#F6F8FB` | Latar utama konten terang |
| `surface_card` | `#FFFFFF` | Kartu konten terang |
| `border_subtle` | `#E2E8F0` | Garis tepi 1dp kartu & divider |
| `primary_cobalt` | `#1D4ED8` | Tombol aksi utama (CTA), tab aktif, segmen aktif, ikon metrik |
| `primary_cobalt_soft` | `#DBEAFE` | Latar ikon/pill aktif di permukaan terang |
| `vital_mint` | `#0D9488` | Progres positif, busur skor tinggi (≥80%), status selesai, garis skeleton |
| `vital_mint_bright` | `#2DD4BF` | Aksen mint terang di atas permukaan gelap (`hero_slate` & HUD kamera) |
| `vital_mint_soft` | `#CCFBF1` | Latar badge selesai / status positif |
| `vivid_coral` | `#EA580C` | Penanda sendi aktif, skor rendah (<60%), peringatan gerakan |
| `amber_warn` | `#D97706` | Skor sedang (60–79%) |
| `danger_red` | `#DC2626` | Tombol Berhenti / Hapus |
| `ink_primary` | `#0F172A` | Teks utama di permukaan terang (kontras > 15:1) |
| `ink_muted` | `#475569` | Teks sekunder di permukaan terang (kontras > 7:1) |
| `hud_scrim` | `#D90F172A` | Panel kaca gelap transparan di atas kamera |

### Typography & Spacing
- **Font:** Clean geometric sans-serif (`sans-serif` / `sans-serif-medium` + `fontFeatureSettings="tnum"` untuk seluruh angka skor, repetisi, sudut, dan timer; jika file TTF Plus Jakarta Sans dibundel di `res/font/`, dipakai di seluruh tema sebagai default).
- **Skala:** Display skor `36–44sp Bold`, Hero headline `24–26sp Bold`, Section title `16sp Bold`, Card title `15sp SemiBold`, Body `14sp Regular` (line-height 1.45), Caption/Badge `11.5–12sp SemiBold`. Tidak memakai ALL-CAPS untuk label panjang.
- **Spacing & Radius:** Ritme `4 / 8 / 12 / 16 / 20 / 24dp`. Hero bottom corners `28dp`, kartu `18–20dp`, tombol utama `14–16dp` (tinggi min `54dp`), chip/pill `999dp`.

## 6. Screen-by-Screen Architecture

### 6.1 Onboarding Keselamatan (`ConsentActivity` — baru, menggantikan AlertDialog)
- Muncul otomatis saat pertama kali dibuka (`!store.consent`), tidak bisa dilewati tanpa mencentang 3 komitmen.
- Hero atas gelap (`#0F172A`) dengan mark logo POSECARE + judul "Keselamatan sebelum mulai" + ringkasan privasi 100% offline.
- 3 kartu ceklis besar yang bisa diketuk di seluruh area kartu (ikon vektor + judul singkat + penjelasan + indikator centang aktif bergaya Vital Mint).
- Bar progres kecil (`0/3` → `3/3`) dan tombol CTA Cobalt "Mulai gunakan POSECARE" (disabled jelas sampai semua tercentang) + tombol teks "Keluar".

### 6.2 Shell Utama dengan Bottom Navigation (`MainActivity` + 3 tampilan tab)
Menggunakan `BottomNavigationView` Material 3 dengan 3 tab (`Beranda`, `Riwayat`, `Setelan`), menggantikan `HistoryActivity` terpisah (atau tetap mempertahankan `HistoryActivity` sebagai wrapper kompatibel bila dibuka via intent) dan menggantikan `dialog_settings.xml` yang sempit:
- **Tab 1 — Beranda:**
  - Hero gelap (`#0F172A`) melengkung di bawah: logo POSECARE + sapaan ("Halo, [Nama]" / "Selamat datang"), cincin progres harian (`ArcGaugeView` mini: `x/3 Target Hari Ini` — hanya menghitung sesi selesai penuh `!stopped`; sesi dihentikan lebih awal ditandai pill amber `Sebagian`), pill `Skor 7 hari: XX%`, dan tombol CTA Cobalt lebar penuh `Lanjut: [Nama Latihan Berikutnya]` (atau `Ulangi latihan` jika 3/3 selesai).
  - Daftar **Program Latihan** (`U9`, `U3`, `L2`) berupa kartu putih dengan garis tepi lembut (`1dp #E2E8F0`, atau `1.8dp #1D4ED8` untuk latihan berikutnya), thumbnail `ReferenceView` di kotak membulat, badge kode (`U9`/`U3`/`L2`), tag posisi & arah kamera (tanpa deretan titik `·` berlebihan), dan pill status (`Selesai` dalam Vital Mint / `Berikutnya` dalam Cobalt / chevron).
  - Strip catatan klinis non-diagnostik rapi di bawah daftar.
- **Tab 2 — Riwayat:**
  - Header gelap ringkas menampilkan total sesi & rata-rata keseluruhan.
  - **Grafik Tren Skor 7 Sesi Terakhir (`TrendChartView` — baru)** dengan garis/area Vital Mint & titik data (plot berurutan 7 sesi terakhir dari filter yang aktif, sehingga langsung informatif bahkan saat demo beberapa sesi di hari yang sama).
  - **Filter Chips** (`Semua`, `U9`, `U3`, `L2`) — memfilter daftar sesi dan grafik tren; statistik header dan aksi ekspor/hapus tetap mencakup seluruh riwayat tersimpan agar laporan fisioterapis utuh (untuk berbagi satu sesi saja tersedia di layar Ringkasan).
  - Kartu sesi yang dapat diketuk (menampilkan badge kode, nama latihan, tanggal/jam, repetisi, pill skor berwarna, chevron) → membuka `SummaryActivity` dengan `sessionIndex` sesi tersebut!
  - Empty state rapi berikon vektor + tombol CTA langsung ke latihan pertama.
  - Aksi bawah: tombol utama **Bagikan laporan fisioterapis** (membuka Android `ACTION_SEND` Share Sheet berisi ringkasan teks klinis seluruh sesi yang mudah dibaca) + tombol sekunder **Salin JSON** + menu **Hapus semua riwayat** dengan konfirmasi aman.
- **Tab 3 — Setelan:**
  - Header gelap ringkas "Setelan".
  - Kartu **Profil Pasien**: `TextInputLayout` (OutlinedBox) untuk Nama Pasien (tersimpan otomatis / tombol Simpan dengan umpan balik SnackBar).
  - Kartu **Parameter Penilaian**: Material 3 `Slider` untuk toleransi `τ` (`15°–60°`) dengan lencana dinamis ("Ketat" ≤25°, "Standar" 26–40°, "Longgar" >40°), serta `MaterialButtonToggleGroup` untuk target repetisi (`5`, `10`, `15`).
  - Kartu **Panduan & Kamera**: `MaterialSwitch` aba-aba suara + tombol "Tes suara", `MaterialButtonToggleGroup` kamera bawaan (`Depan` / `Belakang`).
  - Kartu **Info & Keselamatan**: tombol tinjau ulang panduan keselamatan + versi aplikasi.

### 6.3 Panduan Penempatan HP (`SetupActivity`)
- Hero gelap (`#0F172A`) di atas: tombol kembali melingkar, judul `Penempatan HP` + subjudul `[Kode] · [Nama]`, panggung animasi `ReferenceView` **bergerak hidup** (mode gelap: tulang putih, sendi Vital Mint `#2DD4BF`, busur arah gerak) + pill arah kamera (`Depan · ± 2 m` / `Samping · ± 2 m`).
- Di permukaan `#F6F8FB`:
  - Grid 2×2 kartu persiapan berikon vektor Cobalt: `Jarak ± 2 m`, `Tripod tegak`, `Cahaya depan`, `Satu orang`.
  - Segmented toggle **Kamera** (`Depan` | `Belakang`).
  - Segmented toggle **Sisi Tubuh** (`Otomatis` | `Kiri` | `Kanan`) — tampil khusus untuk latihan satu sisi (`U3`, `L2`) dan disimpan ke `Store` / diteruskan ke `ExerciseActivity`.
- Tombol sticky bawah Cobalt: **Mulai kalibrasi kamera**.

### 6.4 Layar Latihan Kamera (`ExerciseActivity`)
- Orientasi dikunci potret (`portrait`) saat sesi berjalan (mencegah reset sesi saat HP miring), dengan `WindowInsets` top/bottom agar tidak tertutup status bar / gesture bar.
- **Top HUD bar** (transparan di atas gradient scrim atas): tombol tutup melingkar (memunculkan dialog konfirmasi jika `reps > 0`), pill `[Kode] · [Sisi/Kedua Sisi]`, tombol balik kamera melingkar, tombol bisukan/nyalakan suara melingkar.
- **Telemetry bar** tepat di bawah top bar (tidak menabrak apa pun): kiri `X / N Repetisi` + progress bar Cobalt-ke-Mint; kanan badge skor live berwarna semantik + kata status (`86% · Bagus` / `68% · Cukup` / `45% · Perbaiki`).
- **Skeletal Overlay (`OverlayView`)**: garis tulang halus berwarna Vital Mint terang `#2DD4BF`, titik sendi putih berbingkai mint, sendi target aktif disorot lingkaran halo Vivid Coral `#EA580C`, dan label sudut `62°` dalam pill gelap tajam yang otomatis dijaga tetap di dalam batas layar.
- **PiP Pose Acuan (`ReferenceView`)**: kartu membulat di kanan bawah di atas spanduk aba-aba, menampilkan animasi yang **tersinkronisasi penuh dengan jam sesi** (tidak melompat saat Jeda/Lanjut) + teks fase gerak dinamis ("Angkat" / "Turunkan", "Tekuk" / "Luruskan").
- **Spanduk Aba-aba**: berlabuh rapi di bawah tepat di atas dock kontrol, dengan ikon vektor status (centang hijau / peringatan coral / suara biru) + teks 1–2 baris jelas.
- **Overlay Kalibrasi & Hitung Mundur**: tampilan gelap elegan dengan cincin kemajuan deteksi sendi (`4/6 sendi terdeteksi`) + suara panduan awal, dilanjutkan angka hitung mundur besar (`3 · 2 · 1`). Error muat model langsung berhenti di fase error (tidak tertimpa `CHECK`).
- **Dock Bawah (`#0F172A`)**: 2 tombol besar (≥ 54dp) dengan umpan balik haptik: **Jeda / Lanjut** (putih kontras tinggi) dan **Berhenti** (merah `#DC2626`).

### 6.5 Ringkasan Sesi (`SummaryActivity`)
- Menerima opsional `EXTRA_SESSION_INDEX` (default sesi terakhir) sehingga bisa dibuka baik setelah latihan maupun saat mengetuk item di tab Riwayat.
- Hero gelap (`#0F172A`) di atas: tombol kembali, judul `Ringkasan Sesi`, `ArcGaugeView` animasi menampilkan skor akhir (`86%`) dengan warna semantik (Mint ≥80%, Amber 60–79%, Coral <60%), badge status (**Latihan selesai** vs **Dihentikan lebih awal**), dan kalimat evaluasi.
- Grid 2×2 kartu metrik berikon Cobalt: **Repetisi** (`10/10`), **Durasi** (`1:18`), **Jangkauan Gerak** (`112°` atau `Kiri / Kanan`), dan **Simetri** (atau **Toleransi τ** untuk latihan satu sisi).
- Kartu **Skor Tiap Repetisi (`BarsView` ditingkatkan)**: batang membulat berwarna Cobalt/Mint/Coral, angka skor di atas tiap batang, label `R1..Rn` di bawah, dan garis putus-putus target `80%`.
- Kartu catatan klinis untuk pasien/fisioterapis.
- Tombol bawah (hanya tampil `Latihan Berikutnya` jika dibuka seusai latihan & masih ada latihan hari ini; jika dibuka dari Riwayat tampil tombol `Bagikan sesi ini` + `Tutup`).

## 7. Stability & Scoring Engine Enhancements (Supporting UX)
- **Bitmap safety (`PoseHelper.kt`)**: recycle bitmap sementara setelah konversi `MPImage` agar tidak memicu GC lag / OOM pada HP 3 GB RAM.
- **Angle smoothing (`Exercises.kt`)**: EMA ringan (`alpha = 0.45f`) diterapkan pada sinyal sudut sendi & condong tubuh sebelum penilaian dan pencatatan ROM (menghilangkan lonjakan 1-frame akibat noise kamera dengan lag < 30 ms pada 30 fps) + minimal 2 frame konsisten pada ambang naik/turun (`> 0.62f` / `< 0.25f`) untuk mencegah repetisi ganda, dengan rumus skor Bab 2.3 tetap utuh.
- **Explicit side lock & persistence (`Scorer`, `SessionResult`, `Store`)**:
  - `Store.preferredSide` disimpan secara global (`"AUTO"`, `"L"`, `"R"`) karena sisi tubuh yang terdampak stroke konsisten di latihan lengan (`U3`) maupun tungkai (`L2`).
  - `SessionResult` menambah field opsional `side: String? = null` (`"L"`, `"R"`, `"B"`), backward-compatible pada pembacaan JSON lama di `Store` (`optString("side")`), sehingga Ringkasan yang dibuka ulang dan laporan fisioterapis menampilkan label sisi (`Siku kanan`, `Lutut kiri`, dll.) secara akurat.
- **Unit tests**: tambahkan unit test JUnit4 di `app/src/test/java/id/posecare/app/` untuk memverifikasi `Exercises.angle`, `Scorer` (skor, repetisi, side lock, smoothing), dan `Store` (format laporan).

## 8. Builder Decisions Left Open (Defaults Chosen)
- **Font:** Jika tidak ada file TTF lokal, gunakan `sans-serif-medium` / `sans-serif` bawaan Android + `fontFeatureSettings="tnum"` dan spasi huruf yang disetel presisi agar build offline 100% bebas error tanpa perlu unduhan tambahan.
- **Logo aplikasi:** Perbarui `ic_fg.xml` dan warna latar ikon (`#0F172A` dengan mark Vital Mint `#2DD4BF`) agar ikon launcher konsisten dengan identitas Opsi B.
