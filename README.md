# Lala Wash Kasir - Proyek Android (APK)

Ini proyek aplikasi Android (native) untuk Lala Wash - hasil "bungkus" dari
`index.html` supaya bisa terhubung ke printer thermal Bluetooth Classic/SPP
(Zjiang, Xprinter, dll - yang TIDAK bisa dijangkau versi web/PWA biasa).

## Cara memakainya (tidak perlu ngoding sama sekali)

### 1. Buat repo baru di GitHub
1. Login ke github.com (buat akun dulu kalau belum punya - gratis).
2. Klik tombol **+** di pojok kanan atas > **New repository**.
3. Isi nama repo, misal `lalawash-kasir`.
4. Pilih **Private** (supaya kode ini tidak bisa dilihat orang lain).
5. **JANGAN** centang "Add a README file" (biar tidak bentrok dgn folder ini).
6. Klik **Create repository**.

### 2. Upload folder ini ke repo
1. Di halaman repo yang baru dibuat, klik **uploading an existing file**
   (atau **Add file > Upload files**).
2. Buka folder hasil ekstrak zip ini di komputer Anda, **seleksi SEMUA isi
   di dalamnya** (folder `.github` dan `android`, serta file `README.md`
   ini) - JANGAN upload folder pembungkusnya, upload ISI-nya.
3. Drag & drop semua itu ke halaman GitHub tadi.
4. Tunggu sampai selesai ter-upload (untuk repo Private, "Include the .github
   folder" biasanya otomatis ikut - kalau muncul peringatan soal folder
   tersembunyi, pastikan tetap dicentang/diikutkan).
5. Scroll ke bawah, klik **Commit changes**.

### 3. Tunggu robotnya bekerja
1. Klik tab **Actions** di bagian atas halaman repo.
2. Akan muncul proses berjalan bernama "Build APK Lala Wash Kasir" (mulai
   otomatis begitu Anda selesai upload). Klik untuk melihat progresnya.
3. Tunggu sampai selesai (biasanya 3-8 menit, tandanya centang hijau).

### 4. Download file APK-nya
1. Masih di halaman proses yang sama (yang sudah selesai/centang hijau),
   scroll ke bawah sampai bagian **Artifacts**.
2. Klik **lalawash-kasir-apk** untuk mengunduhnya (berupa file .zip berisi
   1 file `app-debug.apk` di dalamnya).
3. Ekstrak, ambil file `app-debug.apk`, kirim ke 5 HP kasir (lewat
   WhatsApp/Telegram/Google Drive/kabel data, bebas).
4. Di tiap HP: buka file itu untuk instal. Kalau muncul peringatan
   "sumber tidak dikenal", izinkan saja (aplikasi ini bukan dari Play
   Store karena memang untuk pemakaian sendiri, bukan untuk disebar
   publik).

### Setelah ada revisi aplikasi
Kalau nanti ada perbaikan/fitur baru pada `index.html`, saya akan
kirimkan folder `android` yang sudah diperbarui - Anda tinggal upload
ulang (timpa) folder `android` itu ke repo yang sama, robotnya otomatis
build ulang, lalu ambil APK barunya dari tab Actions seperti di atas.

## Tentang koneksi printer

Aplikasi ini punya "jembatan" khusus (`LwBluetoothSerialPlugin.java`) yang
bicara LANGSUNG ke Bluetooth Classic/SPP printer, persis seperti aplikasi
kasir native pada umumnya (1010dry, dst). Alurnya:

1. **Pasangkan (pairing) printer dulu** lewat menu Bluetooth bawaan Android
   di HP (Pengaturan > Bluetooth > cari & pasangkan printernya) - SEKALI
   saja per printer/HP.
2. Buka aplikasi Lala Wash Kasir > login > akan otomatis muncul layar
   "Hubungkan Printer" berisi daftar printer yang sudah dipasangkan tadi >
   ketuk printernya.
3. Selanjutnya aplikasi akan otomatis coba sambung ke printer yang sama
   setiap kali dibuka.

Kalau printer belum dipasangkan sama sekali, tombol "CARI PERANGKAT BARU"
di aplikasi akan membuka layar Pengaturan Bluetooth Android untuk
memasangkannya.
