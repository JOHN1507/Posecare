# POSECARE — Aplikasi Android (prototipe PKM-KC)

Pendamping latihan rehabilitasi stroke fase subakut. Kamera HP mendeteksi titik sendi tubuh dengan **MediaPipe Pose Landmarker**, lalu aplikasi menghitung sudut sendi, **skor kemiripan gerak**, **repetisi**, dan memberi **aba-aba suara Bahasa Indonesia**. Semua proses berjalan di HP. Video tidak disimpan maupun diunggah.

## Isi aplikasi

| Layar | Fungsi |
|---|---|
| Persetujuan (pertama kali dibuka) | 3 syarat keselamatan: izin fisioterapis/dokter, ada pendamping, setuju skor disimpan |
| Beranda | Program latihan U9, U3, L2, status hari ini, jumlah sesi, skor rata-rata 7 hari |
| Letakkan HP | Panduan jarak ± 2 m, arah HP (depan/samping), pilihan kamera depan/belakang |
| Latihan | Kamera + kerangka tubuh, sudut sendi, skor %, repetisi, pose acuan bergerak, aba-aba, Jeda/Berhenti |
| Ringkasan | Skor rata-rata, repetisi, durasi, jangkauan gerak, simetri kiri–kanan, skor tiap repetisi |
| Riwayat | Daftar sesi + tombol salin data (JSON) untuk dikirim ke fisioterapis |
| Setelan | Nama pasien, toleransi τ, target repetisi, aba-aba suara |

Rumus penilaian sama dengan proposal (Bab 2.3):
θ = arccos[(u·v)/(|u||v|)], s = max(0, 1 − |θ − θacuan| / τ) × 100%, skor = Σ w·s / Σ w.

## Cara build APK

**Yang dibutuhkan:** Android Studio versi terbaru (Koala atau lebih baru) dan koneksi internet saat build pertama.

1. Ekstrak zip, lalu di Android Studio pilih **File → Open** dan pilih folder `POSECARE-Android`.
2. Tunggu **Gradle Sync** selesai. Pertama kali bisa 5–15 menit karena Android Studio mengunduh Gradle 8.7, Android Gradle Plugin, CameraX, dan MediaPipe.
   - Kalau diminta memasang **Android SDK 34**, klik *Install*.
3. Saat build pertama, model `pose_landmarker_lite.task` (±5,5 MB) otomatis diunduh ke `app/src/main/assets/`.
   - Kalau unduhan otomatis gagal, unduh manual dari
     https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
     lalu taruh di `app/src/main/assets/pose_landmarker_lite.task`.
4. **Coba di HP:** aktifkan *Developer options → USB debugging* di HP Android, sambungkan dengan kabel, lalu klik tombol ▶ **Run**.
5. **Buat file APK:** menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**. Hasilnya ada di
   `app/build/outputs/apk/debug/app-debug.apk`. File ini bisa dikirim ke HP lain dan dipasang (izinkan "instal dari sumber tidak dikenal").

Lewat terminal: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).

## Catatan

- Minimal Android 7.0 (API 24). Disarankan HP dengan RAM ≥ 3 GB.
- Aplikasi mencoba GPU dulu, lalu otomatis pindah ke CPU kalau GPU tidak didukung.
- Aba-aba suara memakai mesin TTS bawaan HP. Kalau tidak bersuara, pasang data suara Bahasa Indonesia di *Setelan HP → Text-to-speech*.
- Untuk latihan satu sisi (U3, L2), aplikasi otomatis memilih sisi tubuh yang paling jelas terlihat kamera.
- Ini prototipe untuk keperluan PKM-KC. Belum ada sinkronisasi ke dasbor fisioterapis (data bisa disalin dari layar Riwayat).
- POSECARE adalah alat bantu latihan non-diagnostik di bawah arahan fisioterapis.

## Struktur kode

```
app/src/main/java/id/posecare/app/
  Exercises.kt        definisi latihan, rumus sudut, mesin skor & repetisi, figur pose acuan
  PoseHelper.kt       pembungkus MediaPipe Pose Landmarker (LIVE_STREAM)
  ExerciseActivity.kt kamera CameraX, alur cek posisi → hitung mundur → latihan, aba-aba TTS
  Views.kt            OverlayView (kerangka di atas kamera), ReferenceView (pose acuan), BarsView
  MainActivity.kt     beranda, persetujuan, setelan
  SetupActivity.kt    panduan penempatan HP
  SummaryActivity.kt  ringkasan sesi
  HistoryActivity.kt  riwayat + salin data
  Store.kt            penyimpanan lokal (SharedPreferences)
```
