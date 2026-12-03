@echo off
setlocal EnableExtensions
title Optimasi Android TV - Loyola TV
cd /d "%~dp0"

set "PKG=id.sch.loyola.tvlauncher"
set "APK=%~dp0LoyolaTV.apk"
set "LAUNCHERS=com.google.android.tvlauncher com.google.android.apps.tv.launcherx com.google.android.leanbacklauncher"

rem ---- cari adb -------------------------------------------------------------
if exist "%~dp0platform-tools\adb.exe" set "PATH=%~dp0platform-tools;%PATH%"
where adb >nul 2>&1
if errorlevel 1 (
  echo [!] adb tidak ditemukan.
  echo     Unduh "SDK Platform-Tools for Windows" dari developer.android.com,
  echo     ekstrak, lalu taruh folder platform-tools di samping skrip ini.
  pause
  exit /b 1
)

rem ---- sambungkan ke TV ------------------------------------------------------
:connect
echo.
set "IP="
set /p "IP=IP address TV, contoh 192.168.10.50 : "
if "%IP%"=="" goto connect
set "DEV=%IP%:5555"
adb connect %DEV%
adb -s %DEV% get-state >nul 2>&1
if errorlevel 1 (
  echo.
  echo [!] Belum terhubung / belum diizinkan.
  echo     - Pastikan Developer options dan USB/Network debugging aktif di TV.
  echo     - Lihat layar TV, pilih "Always allow" lalu OK, kemudian coba lagi.
  pause
  goto connect
)

rem ---- menu ------------------------------------------------------------------
:menu
cls
echo ==========================================================
echo   OPTIMASI ANDROID TV   -   perangkat: %DEV%
echo ==========================================================
echo   1. Percepat animasi 0.5x           [disarankan]
echo   2. Matikan animasi sepenuhnya      [paling cepat]
echo   3. Install / update Loyola TV
echo   4. Jadikan Loyola TV launcher utama
echo   5. Bersihkan cache semua aplikasi
echo   6. Hentikan semua aplikasi latar belakang
echo   7. Lihat pemakaian RAM
echo   8. Nonaktifkan launcher bawaan     [opsional, lihat README]
echo   9. Kembalikan semua ke bawaan pabrik
echo   A. PAKET REKOMENDASI  (1 + 3 + 4 + 5 + 6)
echo   G. Ganti TV
echo   0. Keluar
echo ----------------------------------------------------------
set "c="
set /p "c=Pilih: "
if "%c%"=="1" (call :anim 0.5 & goto done)
if "%c%"=="2" (call :anim 0 & goto done)
if "%c%"=="3" (call :install & goto done)
if "%c%"=="4" (call :sethome & goto done)
if "%c%"=="5" (call :cache & goto done)
if "%c%"=="6" (call :killbg & goto done)
if "%c%"=="7" (call :ram & goto done)
if "%c%"=="8" (call :disable & goto done)
if "%c%"=="9" (call :restore & goto done)
if /i "%c%"=="A" (call :recommended & goto done)
if /i "%c%"=="G" goto connect
if "%c%"=="0" goto end
goto menu

:done
echo.
pause
goto menu

rem ---- subrutin --------------------------------------------------------------
:anim
adb -s %DEV% shell settings put global window_animation_scale %1
adb -s %DEV% shell settings put global transition_animation_scale %1
adb -s %DEV% shell settings put global animator_duration_scale %1
echo [OK] Skala animasi diatur ke %1
exit /b

:install
if not exist "%APK%" (
  echo [!] LoyolaTV.apk tidak ada di folder skrip ini.
  echo     Salin hasil build app-release.apk ke sini lalu ganti namanya jadi LoyolaTV.apk
  exit /b
)
echo Memasang Loyola TV...
adb -s %DEV% install -r "%APK%"
exit /b

:sethome
adb -s %DEV% shell pm path %PKG% | find "package:" >nul
if errorlevel 1 (
  echo [!] Loyola TV belum terpasang. Jalankan menu 3 dulu.
  exit /b
)
adb -s %DEV% shell cmd package set-home-activity %PKG%/.MainActivity
echo [i] Tekan tombol HOME di remote untuk mencoba.
echo     Jika muncul pilihan launcher, pilih "Loyola TV" lalu "Selalu".
echo     Di Google TV tombol HOME kadang tetap ke launcher bawaan: pakai menu 8.
exit /b

:cache
adb -s %DEV% shell pm trim-caches 999G
echo [OK] Cache aplikasi dibersihkan.
exit /b

:killbg
adb -s %DEV% shell am kill-all
echo [OK] Aplikasi latar belakang dihentikan.
exit /b

:ram
adb -s %DEV% shell "dumpsys meminfo | grep -E 'Total RAM|Free RAM|Used RAM'"
echo.
echo --- Aplikasi paling boros RAM ---
adb -s %DEV% shell "dumpsys meminfo | grep -A 15 'Total PSS by process'"
exit /b

:disable
adb -s %DEV% shell pm path %PKG% | find "package:" >nul
if errorlevel 1 (
  echo [!] Pasang Loyola TV dulu - menu 3. Tanpa launcher pengganti TV tidak punya layar Home.
  exit /b
)
echo PERINGATAN:
echo  - Rekomendasi/konten di beranda bawaan akan hilang.
echo  - Bisa dikembalikan kapan saja lewat menu 9.
set "yn="
set /p "yn=Lanjutkan? y/n : "
if /i not "%yn%"=="y" exit /b
call :sethome
for %%P in (%LAUNCHERS%) do (
  adb -s %DEV% shell pm disable-user --user 0 %%P >nul 2>&1 && echo [OK] dinonaktifkan: %%P
)
echo Selesai. Tekan HOME di remote.
exit /b

:restore
for %%P in (%LAUNCHERS%) do (
  adb -s %DEV% shell pm enable %%P >nul 2>&1 && echo [OK] diaktifkan kembali: %%P
)
call :anim 1
echo [OK] Launcher bawaan dan animasi normal dikembalikan.
echo     Untuk melepas Loyola TV: Pengaturan - Aplikasi - Loyola TV - Uninstall.
exit /b

:recommended
call :anim 0.5
call :install
call :sethome
call :cache
call :killbg
echo.
echo [OK] Paket rekomendasi selesai. Disarankan restart TV sekali.
set "rb="
set /p "rb=Restart TV sekarang? y/n : "
if /i "%rb%"=="y" adb -s %DEV% reboot
exit /b

:end
adb disconnect %DEV% >nul 2>&1
endlocal
