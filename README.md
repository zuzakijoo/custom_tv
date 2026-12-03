# Loyola TV: launcher ringan untuk Android TV

Launcher pengganti beranda bawaan Android TV / Google TV. Isinya cuma satu layar:
**jam + tanggal + sisa RAM, kartu cuaca, menu cepat, dan daftar aplikasi.**

![Pratinjau](preview.png)

## Kenapa TV jadi lebih cepat

| Penyebab TV lambat | Yang dilakukan paket ini |
|---|---|
| Beranda bawaan memutar preview video, memuat rekomendasi & iklan, dan jalan terus di latar belakang | Diganti launcher statis tanpa wallpaper, tanpa library tambahan, tidak bekerja sama sekali saat aplikasi lain dibuka, APK sangat kecil |
| Animasi sistem membuat setiap perpindahan layar terasa lambat | Skrip ADB mempercepat animasi ke 0.5x atau mematikannya |
| Aplikasi menumpuk di RAM | Tombol **Bersihkan RAM** di dashboard + menu ADB "hentikan aplikasi latar belakang" |
| Cache penuh, penyimpanan sesak | Menu ADB "bersihkan cache semua aplikasi" |

Catatan jujur: TV dengan RAM 1 GB tetap terbatas. Kenaikan terbesar datang dari
**mengganti launcher + mengatur animasi**. Tombol *Bersihkan RAM* di dalam aplikasi
dibatasi oleh Android 14 ke atas, jadi untuk TV Android 14 pakai menu 6 di skrip.

## Fitur dashboard

- **Jam & tanggal** dalam bahasa Indonesia, plus info RAM tersedia.
- **Cuaca** dari Open-Meteo (gratis, tanpa API key): suhu, kondisi, terasa seperti,
  kelembapan, angin, dan prakiraan 3 hari. Diperbarui tiap 30 menit dan
  tetap tampil (data terakhir) saat internet putus. Lokasi default **Semarang**.
- **Menu cepat:** Bersihkan RAM · Pengaturan · Jaringan · Kelola Aplikasi ·
  Penyimpanan · Lokasi Cuaca · Muat Ulang.
- **Daftar aplikasi** otomatis (aplikasi TV pakai banner), urut abjad, langsung
  ter-update saat ada aplikasi dipasang/dihapus.

### Tombol remote

| Tombol | Fungsi |
|---|---|
| OK | Buka aplikasi / jalankan menu |
| Tahan OK di aplikasi | Opsi: Buka · Info aplikasi (paksa berhenti, hapus cache) · Copot |
| OK di kartu cuaca | Perbarui cuaca sekarang |
| Tahan OK di kartu cuaca | Ganti lokasi (ketik nama kota) |
| BACK / HOME | Kembali ke atas |

## 1. Build APK (sekali saja, di PC)

1. Pasang **Android Studio** (versi terbaru).
2. *File → Open* → pilih folder `LoyolaTV` ini. Tunggu proses *Gradle sync* selesai
   (pertama kali butuh internet, beberapa menit).
3. Buka panel *Build Variants* (kiri bawah) → ubah `app` menjadi **release**.
4. *Build → Build App Bundle(s) / APK(s) → Build APK(s)*.
5. Hasil: `app/build/outputs/apk/release/app-release.apk`.
   Salin ke folder `tools/` dan ganti namanya menjadi **`LoyolaTV.apk`**.

> APK release ditandatangani dengan kunci debug agar langsung bisa dipasang.
> Cukup untuk pemakaian internal sekolah; tidak untuk diunggah ke Play Store.

### Alternatif: build otomatis di GitHub (tanpa Android Studio)

1. Buat repository baru (boleh *Private*) di github.com.
2. *Add file → Upload files* → seret **isi** folder `LoyolaTV` (termasuk folder
   `.github`) → *Commit changes*.
3. Buka tab **Actions** → tunggu "Build APK" berstatus hijau (±3–5 menit).
4. Klik build tersebut → bagian **Artifacts** → unduh `LoyolaTV-apk`
   (berisi `LoyolaTV.apk`, sudah siap pasang).

## 2. Siapkan TV

1. Di TV: *Settings → Device Preferences → About* → klik **Build** 7 kali
   sampai muncul "You are now a developer".
2. *Settings → Device Preferences → Developer options* → aktifkan
   **USB debugging** (dan **Network/ADB debugging** jika ada).
3. Catat IP TV di *Settings → Network*.

## 3. Jalankan skrip optimasi (Windows)

1. Unduh **SDK Platform-Tools for Windows** dari developer.android.com, ekstrak,
   taruh folder `platform-tools` di dalam folder `tools/` (samping `optimasi-tv.bat`).
2. Klik dua kali `tools/optimasi-tv.bat`, masukkan IP TV.
3. Saat pertama kali, di layar TV muncul "Allow USB debugging?" → centang
   *Always allow* → OK.
4. Pilih **A (paket rekomendasi)**: animasi 0.5x, pasang Loyola TV, jadikan
   launcher utama, bersihkan cache, hentikan aplikasi latar, lalu restart.

Menu **8 (nonaktifkan launcher bawaan)** hanya perlu jika tombol HOME tetap
membuka beranda bawaan (umum di Google TV). Semua bisa dikembalikan dengan **menu 9**.

### Tanpa ADB (lewat flashdisk)

Salin `LoyolaTV.apk` ke flashdisk → buka dengan file manager di TV (izinkan
"Install unknown apps") → pasang → tekan HOME → pilih **Loyola TV** → *Selalu*.

## Perintah ADB manual (Linux/macOS atau satu-satu)

```bash
adb connect 192.168.x.x:5555
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put global animator_duration_scale 0.5
adb install -r LoyolaTV.apk
adb shell cmd package set-home-activity id.sch.loyola.tvlauncher/.MainActivity
adb shell pm trim-caches 999G
adb shell am kill-all
# opsional (Google TV):
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
# kembalikan:
adb shell pm enable com.google.android.apps.tv.launcherx
```

TV merek tertentu (Xiaomi PatchWall, Sony, Philips, TCL) memakai launcher
sendiri. Cari nama paketnya dengan `adb shell pm list packages | findstr launcher`
lalu tambahkan ke variabel `LAUNCHERS` di `optimasi-tv.bat` jika ingin dinonaktifkan.

## Mengubah tampilan

| Yang diubah | File |
|---|---|
| Lokasi cuaca default | `WeatherClient.java` → `DEFAULT_CITY`, `DEFAULT_LAT`, `DEFAULT_LON` |
| Jumlah kolom aplikasi | `MainActivity.java` → `COLUMNS` (default 6) |
| Isi menu cepat | `MainActivity.java` → `buildMenu()` |
| Warna | `res/values/colors.xml` |
| Nama aplikasi | `res/values/strings.xml` |

## Struktur

```
LoyolaTV/
├─ app/src/main/
│  ├─ AndroidManifest.xml          launcher HOME + LEANBACK
│  ├─ java/.../MainActivity.java   dashboard, menu, daftar aplikasi
│  ├─ java/.../WeatherClient.java  cuaca Open-Meteo + cache
│  └─ res/                         layout, warna, ikon & banner
├─ tools/optimasi-tv.bat           skrip optimasi via ADB
└─ README.md
```

Minimal Android 5.0 (API 21), target Android 14 (API 34).
