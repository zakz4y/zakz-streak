# Zakz Streak · 0.9.0

[Unduh APK Android 0.9.0](https://github.com/zakz4y/zakz-streak/releases/download/v0.9.0/Zakz-Streak-0.9.0-debug.apk) · [Catatan rilis dan SHA-256](https://github.com/zakz4y/zakz-streak/releases/tag/v0.9.0)

## Batch 7 · Riwayat dan laporan pengiriman

Pasang **Zakz-Streak-0.9.0-debug.apk** di atas 0.8.0. Buka **Riwayat** di beranda atau di bagian atas **Antrean pesan**. Membuka riwayat dari antrean mempertahankan halaman Pesan di belakang panel. Laporan mulai dicatat untuk sesi yang dijalankan sejak 0.9.0. Log antrean lama tetap dapat dilihat melalui **Log status** selama antrean tersebut masih tersimpan.

- Pilih **Hari ini**, **7 hari**, **30 hari**, atau **Semua**. Ringkasan awal mencakup tujuh hari kalender termasuk hari ini, berdasarkan tanggal sesi dimulai menurut zona waktu HP.
- Buka satu sesi **Manual** atau **Terjadwal** untuk memeriksa penerima, waktu, dan alasan antrean berhenti. Cari @username, nama grup, atau status di kolom pencarian.
- **Terkirim** mencakup tanda kirim, pesan keluar yang terlihat di halaman, atau hasil yang kamu konfirmasi manual. Ini tidak menjamin pesan sudah diterima atau dibaca. **Dilewati** memisahkan kontak yang sudah terkirim sebelumnya agar tidak dihitung dua kali. **Tertunda** mencakup kontak yang masih menunggu dan yang berhenti sebelum klik kirim.
- Jika hasil **Perlu diperiksa**, cocokkan dulu dengan chat asli. Pilihan **Sudah terkirim** di antrean memperbarui penerima pada laporan terkait. Status akhir sesi tetap menunjukkan kondisi saat sesi berakhir. Percobaan ulang setelah sesi berakhir punya laporan sendiri.
- Hingga 100 sesi terakhir disimpan dalam basis data privat di perangkat. Laporan mencakup identitas penerima, waktu, jenis sesi, status dan alasan. Isi pesan serta foto tidak disalin. Ikon tempat sampah meminta konfirmasi sebelum menghapus laporan satu sesi atau periode terpilih. Sesi berjalan, antrean, jadwal, dan catatan pencegahan kirim ganda tetap tersimpan.

| Ringkasan periode | Rincian penerima |
| --- | --- |
| ![Riwayat dengan data tiruan](docs/riwayat-0.9.0.png) | ![Detail sesi tiruan](docs/detail-sesi-0.9.0.png) |

### Pengujian 0.9.0

Lulus 44 tes unit, 33 skenario Chromium offline, 56 tes Android dan Android Lint. Pengujian pada emulator Android 15 mencakup pemasangan di atas 0.8.0, hasil antrean manual dan terjadwal saat layar mati, konfirmasi manual, batas 100 laporan, serta penghapusan laporan tanpa kehilangan catatan kirim harian. Gambar di atas menggunakan akun dan grup tiruan. Pengujian tidak mengirim pesan ke akun TikTok sungguhan.

Untuk mengulang tes khusus riwayat, tambahkan argumen instrumentasi `-e historyFixture true` bersama `-e queueFixture true -e dailyFixture true` pada emulator uji kosong yang memiliki izin alarm dan notifikasi.

## Batch 6 · Jadwal harian

Pasang APK di atas versi 0.7.0. Jadwal awalnya **nonaktif**. Kamu bisa memakai kembali antrean tersimpan, termasuk antrean yang sudah selesai. Gunakan hanya untuk teman dan grup yang setuju menerima pesan harian.

1. Pilih penerima, susun pesan dan simpan antrean. Jika ada status **Perlu diperiksa**, periksa chat aslinya dulu. Hindari mencoba ulang pesan yang sudah terkirim.
2. Dari **Antrean pesan**, pilih **Buka Pesan TikTok → Lanjut** setelah halaman dimuat. Buka bagian **Jadwal harian → Ubah jam**. Jam awal 07.00 mengikuti zona waktu HP. Jika jamnya sudah lewat, jadwal pertama jatuh besok.
3. Ketuk **Cek akun & jadwalkan**. Izinkan notifikasi dan, jika diminta Android, akses **Alarm & pengingat**. Cocokkan @username pengirim, jumlah penerima dan pesan. Ketuk **Aktifkan jadwal** untuk menyetujui pengiriman setiap hari. Membuka chat dapat menandainya terbaca.
4. Lihat hitung mundur lalu tekan **Home**. Pertahankan halaman Pesan di aplikasi terkini. **Matikan jadwal** sebelum mengganti antrean. Saat pengiriman berlangsung, gunakan **Jeda**, **Lanjut**, atau **Stop**. Stop juga menjeda jadwal berikutnya.

### Jika jadwal dijeda

- Aplikasi memakai halaman Pesan yang disetujui. Menutup atau memuat ulang halaman, proses dihentikan sistem, perubahan jam atau zona waktu, serta alarm yang terlambat lebih dari 15 menit memerlukan aktivasi ulang. Jika proses hilang, status diperbarui saat alarm diterima atau aplikasi dibuka kembali. Setelah menyalakan ulang HP, buka Pesan dan aktifkan lagi.
- Aplikasi mencocokkan pengirim melalui profil navigasi atau data akun halaman TikTok. Jika profil tidak terbaca, akun berbeda, penerima berubah, muncul CAPTCHA, ada batas pengiriman, atau hasil tidak jelas, periksa akun dan chat terakhir. Pengiriman terjadwal tidak mencoba ulang sendiri.
- Jadwal melewati kontak yang tercatat terkirim hari itu di perangkat ini, termasuk dari antrean manual. Catatan menggunakan @username atau nama grup dan berlaku lintas akun pengirim di instalasi yang sama. Aplikasi menyimpan tanggal terakhir di penyimpanan privat dan membersihkan catatan lama saat menyimpan antrean. Untuk antrean 0.7.0, hasil tanpa tanggal yang bisa dipastikan dianggap terkirim hari ini. Pesan dari luar aplikasi tidak tercatat. Membuat dan menjalankan antrean baru secara manual masih bisa mengirim lagi.
- Aplikasi memasang satu [alarm Android](https://developer.android.com/develop/background-work/services/alarms/schedule) untuk waktu terdekat. Saat alarm berbunyi, layanan latar depan menjalankan antrean pada WebView yang sama. Hanya sesi yang selesai yang memasang alarm berikutnya. Notifikasi merangkum jumlah terkirim dan dilewati atau penyebab jeda. Fitur ini memerlukan sesi dan WebView yang tetap tersedia.

### Pengujian 0.8.0

39 tes unit, 33 skenario Chromium offline dan 53 tes Android lulus. Lint tidak menemukan masalah. APK dipasang di atas 0.7.0 pada emulator Android 15. Dalam uji alarm setelah Home dan layar mati, satu kontak tiruan menerima satu klik kirim, notifikasi muncul dan alarm hari berikutnya terpasang. Tes tambahan pada panel antrean memeriksa pembatalan, persetujuan dan penonaktifan jadwal tanpa mengirim pesan. WebView pengujian memblokir jaringan. Sesi TikTok langsung dan ketahanan semalaman di HyperOS belum diuji.

Untuk mengulang tes khusus jadwal dan kontrol notifikasi, gunakan emulator Android 15 kosong dengan izin notifikasi serta Alarm & pengingat aktif. Jalankan tes instrumentasi dengan argumen `-e dailyFixture true -e queueFixture true`. Tes memakai kontak tiruan, mematikan layar emulator sementara dan mengembalikannya setelah pengujian.

## Melanjutkan antrean di 0.7.0

Pasang APK langsung di atas 0.6.4. Pertahankan antrean yang sama agar penerima yang sudah tercatat **Terkirim** tetap dilewati. Jika sebelumnya aplikasi berhenti dengan pesan **Identitas chat tidak dapat dipastikan**, penerima tersebut kini berstatus **Belum dikirim**. Setelah memeriksa pilihan dan akun aktif, pilih **Coba lagi** untuk mengembalikannya ke daftar tunggu. Pengiriman baru dimulai setelah konfirmasi **Mulai antrean**.

- **Grup.** Pemindai dan antrean membaca blok profil yang sama. Pencocokan tujuan memerlukan nama yang sesuai dan penanda grup atau jumlah anggota di profil aktif. Nama saja dapat disimpan untuk ditinjau. Aplikasi tidak mengirim jika bukti grup belum cukup atau ada dua kandidat bernama sama di daftar yang dimuat.
- **Tampilan.** Mode desktop Pesan menggunakan bidang WebView 1280 × 1280 piksel fisik. Halaman diberi lebar 1280 piksel CSS dan WebView menyesuaikan skalanya. Zoom dan geser dua jari tetap bekerja pada bidang luar. Aplikasi memeriksa apakah baris daftar tertutup atau transparan dan meminta penggambaran ulang setelah klik kirim.
- **Diagnostik.** Buka **⋮ → Diagnostik DOM** di halaman Pesan yang sama. Bagian **Sampel antrean** merangkum pemeriksaan sejak antrean terakhir dimulai, termasuk jumlah sampel bermasalah setelah klik, tinggi tampilan minimum, pergeseran terbesar dan jumlah minimum baris yang dapat disentuh. Ringkasan ini hanya berisi angka dan hilang saat halaman dimuat ulang. Pemeriksaan elemen halaman tidak memastikan semua piksel tergambar.

### Pengujian 0.7.0

Seluruh 33 tes unit dan 32 skenario Chromium offline lulus. Dari 49 tes Android, 48 lulus pada putaran pertama. Tes notifikasi lulus saat diulang setelah enam kontak tiruan disiapkan kembali di emulator. Android Lint tidak menemukan masalah.

Pengujian memakai Android 15, WebView 124 dan layar efektif 1220 × 2712 pada 520 dpi. Tes memeriksa ukuran halaman, sentuhan, penguncian, serta piksel sidebar dan kolom pesan sebelum dan sesudah kontak berpindah urutan. Simulasi empat chat pribadi dan dua grup memeriksa satu kiriman tiruan per tujuan. Tidak ada pengiriman ke akun sungguhan. Tampilan TikTok pada POCO fisik dengan HyperOS belum diverifikasi untuk versi ini.

Untuk mengulang simulasi, jalankan `node tools/check-webview.cjs` setelah membangun APK. Skrip memerlukan Node.js, Playwright dengan Chromium dan `unzip`. Semua halaman pengujian memakai data fiktif dan akses jaringan diblokir.

## Pesan keluar dan posisi halaman di 0.6.4

Pasang **Zakz-Streak-0.6.4-debug.apk** langsung di atas 0.6.3. Pembaruan ini mempertahankan status antrean lama. Jika pesan yang berstatus **Perlu diperiksa** sudah terlihat di chat yang benar, pilih **Sudah terkirim** untuk menghindari duplikat.

- **Pesan pendek** seperti satu huruf kini bisa dikenali di tampilan desktop yang menempatkan teks dan avatar dalam satu baris lebar. Tanpa tanda kirim dari TikTok, aplikasi memerlukan empat pemeriksaan konsisten atas pesan keluar baru. **Terlihat di chat** hanya mengonfirmasi tampilan lokal.
- **Saat berpindah chat**, antrean menunggu riwayat stabil. Bila perlu, aplikasi menggulir panel kanan satu kali ke pesan terbaru. Jika tujuan atau isi terakhir berubah sebelum pengiriman, antrean dijeda. Diagnostik DOM kini menampilkan jumlah baris dan teks serta jarak ke pesan terbaru tanpa menyalin isi chat.
- **Saat tampilan dan gulir luar terkunci**, aplikasi mengoreksi pergeseran area yang terlihat meski posisi gulir halaman sudah nol. Zoom dan posisi gulir kedua panel dipertahankan saat koreksi. Aplikasi juga memeriksa ulang daftar chat jika bagian atasnya kosong hampir separuh.

### Pengujian 0.6.4

Seluruh 33 tes unit dan 16 skenario Chromium offline lulus. Android Lint tidak menemukan masalah. Untuk mengulang simulasi setelah membangun APK, jalankan `node tools/check-webview.cjs` dengan Node.js, Playwright, Chromium dan `unzip` tersedia. Pengujian menggunakan skrip dari APK dan halaman tiruan tanpa login.

Pada simulasi yang sama, 0.6.3 belum mengenali kiriman setelah 16 pemeriksaan. Versi 0.6.4 mengenalinya setelah empat pemeriksaan dengan satu klik. Pengukuran posisi halaman pada perangkat fisik dilakukan dengan versi 0.6.3. Paket uji Android 0.6.4 berhasil dibuat, tetapi belum dijalankan di perangkat. Pengiriman ke akun sungguhan tidak diuji.

## Antrean dan sidebar di 0.6.3

Pasang **Zakz-Streak-0.6.3-debug.apk** langsung di atas 0.6.2. Status antrean yang lama tetap tersimpan. Untuk pesan lama yang masih **Perlu diperiksa**, pastikan dulu chat dan penerimanya benar. Kalau pesan sudah terkirim, pilih **Sudah terkirim**. Pilih **Coba lagi** hanya jika pesan belum terkirim.

- **Antrean** memeriksa pesan keluar baru setelah satu kali klik. Jika penanda kirim eksplisit tidak tersedia, aplikasi mencocokkan penerima, teks, posisi pesan baru di riwayat, arah kiriman dan kolom yang sudah kosong. Pesan harus stabil selama empat pemeriksaan berturut-turut. Status **Terkirim · terlihat di chat** berarti aplikasi melihat kiriman di halaman. TikTok masih bisa melaporkan kegagalan belakangan. Status ini tidak menjamin pesan diterima atau dibaca.
- **Sidebar** tetap di posisi semula saat kontak sudah terlihat. Jika perlu, aplikasi menggulir maksimal 280 piksel CSS per langkah dengan jeda 350 ms, lalu mencari ulang kontak. Setelah berpindah, aplikasi menunggu daftar dan identitas chat stabil. Ukuran desktop tetap **1280 × 1280** dengan pengaturan zoom dan kunci yang sama.
- Jika daftar tampak kosong, aplikasi meminta halaman memperbarui baris di posisi yang sama. Jika masih bermasalah, jeda antrean dan buka **⋮ → Diagnostik DOM**. Perhatikan **Dimuat / di layar**, **Baris tidak tertutup**, dan **Ruang kosong atas**. Angka tersebut menunjukkan susunan elemen halaman. WebView masih bisa gagal menggambar elemen yang terdeteksi. Pilih **Salin laporan** sebelum mencoba **⋮ → Pulihkan tampilan**.

### Pengujian 0.6.3

Seluruh 33 tes unit dan 43 tes perangkat lulus di lingkungan uji. APK dipasang di atas 0.6.2 pada emulator Android 15 dengan enam kontak tiruan. Skrip dari APK juga lulus 110 pemeriksaan di Chromium offline, termasuk perubahan urutan kontak, pesan lama yang muncul kembali, dan penanda gagal yang terlambat. Pengujian menggunakan halaman lokal tanpa mengirim pesan sungguhan. Perilaku TikTok langsung di POCO dengan HyperOS belum diverifikasi.

## Perbaikan tombol kirim dan keyboard di 0.6.2

- Pencarian tombol mencakup label seperti “Send a message”, penanda kirim pada ikon, dan tombol di samping kotak pesan. Ikon dan tombol induknya dihitung satu kali. Aplikasi mengabaikan ikon tersembunyi dan tidak memilih sembarang ikon seperti emoji atau gambar.
- Jika tombol lambat muncul, aplikasi memeriksa ulang hingga 12 kali dengan jeda 200 milidetik. Antrean dijeda jika tombol tidak ditemukan, nonaktif, atau ada beberapa kandidat. Setiap keadaan punya keterangan sendiri. Aplikasi tidak menekan Enter atau mengirim ulang saat hasil pengiriman belum jelas.
- Di Pesan desktop, **Kunci** juga melindungi kolom pesan dan tombol kirim dari salah ketuk. Gunakan **Buka** sebelum mengetik manual. Daftar chat dan riwayat pesan tetap bisa digulir. Kunci tampilan tidak menjeda antrean yang sudah dikonfirmasi. Untuk itu gunakan **Jeda** atau **Stop**.
- Setelah keyboard ditutup, aplikasi memulihkan posisi halaman luar. Jika masih bergeser, gunakan **⋮ → Pulihkan tampilan**. Tindakan ini tidak memuat ulang TikTok, menghapus draf, atau mengubah zoom tersimpan.
- Untuk memeriksa tombol tanpa mengirim, pastikan antrean dijeda. Pilih **Buka**, ketik draf jika kolom masih kosong, tutup keyboard, lalu buka **⋮ → Diagnostik DOM**. Periksa **Tombol kirim**, **Kandidat / ikon**, **Penanda kirim**, **Tinggi terlihat**, dan **Gulir / offset Y**. Jika masalah berlanjut, gunakan **Salin laporan** dan bagikan teksnya tanpa menyertakan percakapan.

### Pengujian 0.6.2

Seluruh 33 tes unit dan 33 tes perangkat lulus. Pengujian mencakup pembaruan dari 0.6.1 di emulator Android 15, sentuhan langsung pada editor dan tombol kirim, keyboard Android, serta pemulihan tampilan 1280 × 1280 tanpa memuat ulang. Pengujian memakai halaman lokal dengan data tiruan dan akses jaringan WebView diblokir. TikTok langsung dan perangkat POCO dengan HyperOS belum diuji.

## Pesan desktop 1280 × 1280

Aktifkan **Mode desktop**, lalu pilih **Buka pesan**. Ukuran halaman Pesan tetap 1280 × 1280 piksel CSS saat diperbesar. Login dan mode ponsel tetap memakai ukuran biasa.

- **Pas** menampilkan seluruh halaman persegi. Di layar tegak ada ruang di atas dan bawah.
- **Isi** memperbesar sampai layar terisi, hingga 400%. Di HP tegak, geser dua jari ke kanan untuk melihat sidebar kiri atau ke kiri untuk melihat percakapan.
- Renggangkan dua jari untuk memperbesar dan rapatkan untuk memperkecil. Tombol **−** dan **+** juga tersedia. Geser satu jari untuk menggulir daftar chat atau riwayat pesan.
- **Kunci** menyimpan posisi dan zoom untuk sesi berikutnya. Pilih **Buka** untuk mengubahnya lagi. Saat ukuran layar berubah, posisi disesuaikan agar halaman tetap terjangkau.
- **⋮ → Kunci gulir halaman luar** terpisah dari kunci zoom. Opsi ini aktif saat pertama kali dipasang. Tinggi dan guliran sidebar mengikuti tata letak TikTok. Jika sidebar kosong, coba nonaktifkan opsi ini, lalu pilih **Pas** setelah membuka kunci tampilan.
- **⋮ → Diagnostik DOM** memeriksa ukuran halaman, sidebar, kolom pesan dan tombol kirim tanpa mengubah draf atau mengirim pesan. Jika tombol belum muncul, ketik draf lalu ulangi pemeriksaan. Laporan hanya berisi angka dan status.

### Pengujian 0.6.1

| Pas · 100% | Isi kemudian Kunci · 180% pada layar uji |
| --- | --- |
| ![Seluruh kotak dan kontrol zoom](docs/pas-0.6.1.png) | ![Kunci aktif, tampilan terpusat](docs/kunci-0.6.1.png) |

Pratinjau menggunakan halaman lokal dengan kontak dan draf tiruan di emulator Android 15. Seluruh 33 tes unit dan 27 tes perangkat lulus. Tes sentuhan memeriksa zoom 250%, geser dua jari, pencegahan ketukan tambahan, guliran sidebar satu jari saat terkunci, dan pemulihan ukuran saat beralih ke login. Tombol Isi, Kunci, Buka, dan Pas juga dicoba di emulator. Tampilan TikTok asli pada perangkat fisik belum diverifikasi.

## Antrean pesan langsung

Sejak 0.6.0, aplikasi mengganti forward dengan pengiriman per chat di WebView desktop. Mulai 0.8.0 sesi bisa dimulai secara manual atau lewat jadwal yang diaktifkan pengguna. Gunakan hanya untuk kontak yang setuju menerima pesan dan ikuti batas yang berlaku di TikTok.

1. Buka **Kelola penerima** dan pilih kontak. **Urutan pertama** bersifat opsional. Chat sumber lama otomatis berada di depan daftar. Periksa rencana lama sebelum mulai, terutama penerima yang masih menunggu konfirmasi.
2. Di **Antrean pesan**, ketik satu pesan atau aktifkan **Variasi bergiliran**. Dalam mode variasi, setiap baris unik menjadi satu pilihan. Pesan dibagikan sesuai urutan antrean dan tetap sama saat dicoba ulang.
3. Pilih ukuran batch 5–8 chat (awal 5) dan tambahan jeda 0, 15, 30 atau 60 detik. Jeda acak antarkontak 3–8 detik tetap berlaku di batas batch. Contohnya, dengan tambahan 15 detik, setelah kontak kelima aplikasi menunggu 18–23 detik sebelum memproses kontak keenam. Tidak ada jeda setelah penerima terakhir.
4. Ketuk **Simpan antrean**, lalu periksa setiap penerima dan teksnya. Buka **Pesan TikTok**, pastikan akun TikTok yang masuk benar, tunggu sidebar dimuat, lalu ketuk **Lanjut → Mulai antrean → Mulai kirim**. Izinkan notifikasi. Konfirmasi ini mengizinkan pengiriman sungguhan ke seluruh daftar yang masih menunggu. Membuka chat bisa menandainya sudah dibaca.
5. Tekan Home jika ingin berpindah aplikasi. Gunakan **Jeda/Lanjut** atau **Stop** melalui notifikasi atau panel **Kontrol**. Menjeda tidak menarik kembali pesan yang telanjur dikirim. Hindari menavigasi halaman atau mengganti akun saat antrean berjalan.
6. Jika antrean terhenti, buka **Log status**. Selesaikan verifikasi atau tunggu pembatasan berakhir. Periksa chat terakhir. Pilih **Sudah terkirim** bila sudah terkirim atau **Coba lagi** jika pesan belum terkirim. Konfirmasi lalu pilih **Mulai antrean** kembali. Membuat antrean baru mengganti log antrean aktif. Riwayat sesi tetap tersimpan. Antrean manual baru bisa mengirim ulang ke orang yang sama.

### Tampilan dengan data contoh

| Pengaturan pesan | Antrean setelah dibuka ulang | Panduan baterai |
| --- | --- | --- |
| ![Variasi dan ukuran batch](docs/pesan-0.6.0.png) | ![Pratinjau per penerima](docs/antrean-0.6.0.png) | ![Panduan HyperOS di emulator](docs/hyperos-0.6.0.png) |

### Status per kontak

| Status lokal | Arti dan transisi |
| --- | --- |
| `pending` | Menunggu giliran. Aplikasi memeriksa identitas, izin, draf dan tombol. |
| `not_sent` | **Belum dikirim**. Pemeriksaan berhenti sebelum klik kirim. Hanya bisa dikembalikan ke daftar tunggu. |
| `needs_retry` | **Perlu diperiksa**. Status pengaman yang disimpan tepat sebelum klik kirim. Bila proses terputus atau hasilnya belum jelas, periksa chat asli sebelum memilih tindakan. |
| `failed` | TikTok melaporkan kegagalan. Sama seperti `needs_retry`, status ini menghentikan antrean sampai pengguna memilih `pending` atau `sent` secara manual. |
| `sent` | Ada penanda terkirim, pesan keluar baru terdeteksi stabil di chat, atau pengguna mengonfirmasi secara manual. Lihat **Log status** untuk mengetahui alasannya. Tidak dikirim ulang dalam antrean yang sama. |

Satu antrean, teks, identitas penerima dan 300 peristiwa terakhir disimpan di penyimpanan privat aplikasi. Log mencatat waktu, tujuan dan status. Aplikasi tidak mengunggah log. Pengiriman manual tidak terikat ke akun TikTok yang sedang login. Jadwal harian memeriksa pengirim saat diaktifkan dan selama sesi. Jika pengirim atau pilihan berubah, periksa kembali sebelum melanjutkan.

### Android dan HyperOS

Buka **Antrean pesan → Pengaturan latar belakang · HyperOS** untuk melihat mode hemat daya, optimasi baterai Android, dan pembatasan latar belakang yang dilaporkan sistem. Di Xiaomi atau POCO, coba **Info aplikasi → Penghemat baterai → Tanpa batasan** dan kunci aplikasi di Recent Apps jika tersedia. Nama menu bergantung pada perangkat. Kunci Recent Apps tidak dapat dideteksi secara andal dari aplikasi. Pengaturan ini dapat menambah konsumsi baterai dan tidak menjamin proses tetap hidup. Lihat [fitur POCO X7 Pro](https://www.mi.com/global/support/faq/details/KA-522489/) dan [panduan kunci aplikasi Xiaomi](https://www.mi.com/global/support/faq/details/KA-524441/).

### Arsitektur

- [QueueService](app/src/main/java/com/zakz/streak/QueueService.kt) menjalankan satu sesi dari layar aktif atau dari [jadwal harian](app/src/main/java/com/zakz/streak/DailySchedule.kt) menggunakan [foreground service jenis specialUse](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use) dengan notifikasi. Tidak ada restart otomatis. [TikTokBrowser](app/src/main/java/com/zakz/streak/TikTokBrowser.kt) mempertahankan WebView yang sama selama sesi. Reload, HTTP 429 dari TikTok, halaman ditutup, atau renderer hilang menghentikan sesi. Jika proses dimatikan total, status terakhir yang sudah disimpan tetap berlaku.
- [viewport.js](app/src/main/assets/viewport.js) membatasi gulir luar di halaman Pesan tanpa mengubah tinggi elemen dalam. [MessageViewport](app/src/main/java/com/zakz/streak/MessageViewport.kt) mengukur WebView desktop sebagai persegi dan menangani gerakan dua jari. [ViewportControls](app/src/main/java/com/zakz/streak/ViewportControls.kt) menyediakan tombol Android di luar area web.
- [QueueRunner](app/src/main/java/com/zakz/streak/QueueRunner.kt) mengatur jeda dan penyimpanan [status](app/src/main/java/com/zakz/streak/Delivery.kt). [DeliveryBridge](app/src/main/java/com/zakz/streak/DeliveryBridge.kt) menjalankan [delivery.js](app/src/main/assets/delivery.js) untuk menemukan baris, memastikan header lewat [scan.js](app/src/main/assets/scan.js), mengisi editor yang kosong dan memeriksa hasil. Aplikasi membandingkan teks dengan elemen pesan baru di halaman. Hasil JavaScript yang dikembalikan ke antrean berupa kode status.
- [composer.js](app/src/main/assets/composer.js) memeriksa kontrol editor yang sama untuk pengiriman dan diagnostik. [receipt.js](app/src/main/assets/receipt.js) membandingkan elemen riwayat sebelum dan sesudah klik. Penanda pesan dan isi halaman tetap di WebView. Android menerima kode hasil. [viewport.js](app/src/main/assets/viewport.js) memisahkan penguncian sentuhan dari guliran luar.
- Nama tampilan hanya membantu menemukan chat pribadi. Pengiriman membutuhkan kecocokan @username di header. Grup perlu nama dan penanda grup. Nama grup ganda, label berubah, virtualisasi daftar, atau penanda kirim yang berbeda bisa memerlukan pemeriksaan langsung. Jika tujuan sulit ditemukan, buka chat yang benar secara manual sebelum mencoba lagi.

### Pengujian 0.6.0

32 tes unit dan 27 tes perangkat lulus. Pengujian Android 15 memakai emulator dengan kontak contoh dan halaman lokal yang memblokir jaringan WebView. Cakupannya termasuk penguncian halaman, pengguliran sidebar oleh skrip, status yang belum pasti, perubahan header, CAPTCHA, penolakan kirim, migrasi data dan kontrol notifikasi setelah Home. Tes khusus notifikasi menggunakan argumen `queueFixture=true`, izin notifikasi, antrean kosong dan enam kontak tiruan sesuai [DeliveryDeviceTest](app/src/androidTest/java/com/zakz/streak/DeliveryDeviceTest.kt). Jalankan hanya di emulator uji.

Belum ada pengujian kirim ke TikTok asli atau pengujian di POCO fisik. Tampilan halaman sebenarnya bisa berbeda. Jika perlu melaporkan masalah, bagikan versi aplikasi, tahap terakhir, dan keterangan status yang telah disamarkan tanpa identitas atau isi chat.

## Batch 4 · Kelola penerima

1. Buka **Kelola penerima**. Jika daftar kosong, buka Pesan dan ikuti langkah **Pindai teman** di bawah.
2. Cari nama, @username, atau nama grup. Centang kontak satu per satu atau gunakan **Pilih semua**. Saat pencarian atau filter aktif, **Pilih hasil** dan **Batal pilih** hanya berlaku untuk hasil di layar. Pilihan tersimpan otomatis.
3. Jika perlu, ketuk **Urutan pertama**. Bintang menandai penerima pertama dan otomatis hilang jika kontak itu tidak lagi dicentang.
4. Buka **Tinjau** untuk memeriksa daftar penerima dan urutannya. Periksa nama grup secara manual, terutama jika ada dua grup dengan nama sama.
5. Untuk mengecek ulang, pilih **Pindai ulang → ⋮ → Pindai teman**. Tinjau peringatan sebelum menyimpan. Memilih **Ganti seluruh daftar lokal** menghapus semua kontak yang tidak ada dalam hasil beserta pilihannya.

### Pratinjau dengan kontak contoh

| Pilihan dan sumber | Cari nama | Tinjau penerima |
| --- | --- | --- |
| ![Daftar penerima](docs/penerima-0.4.0.png) | ![Pencarian dua akun dengan nama sama](docs/pencarian-0.4.0.png) | ![Ringkasan pilihan](docs/tinjau-0.4.0.png) |

### Jika kontak tidak ditemukan

Pencocokan akun memakai @username. Perubahan nama tampilan tidak memindahkan pilihan ke akun lain. Pencocokan grup memakai nama yang disimpan. Perubahan username atau nama grup bisa menghasilkan kontak baru yang belum dicentang.

Setelah pemindaian inbox lengkap dalam batas yang dipilih disimpan, tab **Periksa** menampilkan kontak yang tidak terdeteksi. Ini hanya berlaku untuk chat yang dipindai. Kontak di luar batas itu mungkin masih ada di TikTok. Perbesar batas dan ulangi pemindaian. Kontak yang ditemukan lagi otomatis lepas dari tanda periksa. Pemindaian yang dihentikan, gagal, atau melewatkan identitas tidak menandai kontak lain sebagai hilang.

Data lokal dipakai bersama di perangkat. Pastikan akun TikTok yang aktif benar. Untuk menghapus daftar dan semua pilihan dari perangkat, pilih **Kelola penerima → ⋮ → Hapus semua kontak**. Tindakan ini tidak menghapus percakapan TikTok.

### Pengujian 0.4.0

Sebanyak 26 tes unit dan 17 tes perangkat lulus pada pengujian versi ini. Android Lint tidak menemukan error dan memberi tujuh saran pembaruan dependensi. Di emulator Android 15, pembaruan dari 0.3.5 mempertahankan daftar contoh. Pengujian antarmuka mencakup pemilihan massal, pencarian dua akun bernama sama, penetapan sumber, dan pembukaan ulang setelah proses dihentikan. Pengujian ini tidak memakai akun TikTok asli.

## Batch 3 · Pindai teman

1. Aktifkan **Mode desktop** dan pilih **Buka pesan**. Masuk terlebih dahulu jika diperlukan. Tunggu sampai daftar percakapan terlihat di kiri.
2. Pilih **⋮ → Pindai teman** di bilah atas Zakz Streak. Akhiri uji latar belakang terlebih dahulu jika masih berjalan.
3. Pilih **10**, **20**, **30**, **40** atau **50**. Angka awalnya 10. Untuk jumlah lain, isi kolom dengan angka **1–100**.
4. Ketuk **Pindai**. Di inbox, aplikasi membuka chat satu per satu mulai dari atas. **Chat yang dibuka bisa ditandai sudah dibaca.** Biarkan aplikasi tetap di layar. Ketuk **Berhenti** untuk meninjau hasil sementara.
5. Periksa @username akun dan nama yang berlabel **Grup**. **Simpan** menambahkan kontak baru dan memperbarui yang sudah ada. Centang **Ganti seluruh daftar lokal** hanya jika ingin membuang kontak lama yang tidak ada dalam pratinjau. Hasil kosong tidak dapat mengganti daftar.
6. Tutup WebView lewat **×**, lalu buka **Kelola penerima** untuk melihat hasilnya.

### Akun dan grup

Saat memindai Pesan, aplikasi menyimpan akun dengan @username dan grup dengan nama tampilannya. Label **Grup** muncul di bawah nama. Jika nama akun dan grup kebetulan sama, keduanya tetap terpisah.

- Dua grup dengan nama yang sama dihitung sekali. Kapitalisasi dan spasi berulang diabaikan untuk pencocokan. Grup yang berganti nama bisa muncul sebagai entri baru.
- Aplikasi menunggu setidaknya 800 ms setelah nama terlihat stabil tanpa @username. Bila username muncul lebih lambat, akun pribadi masih bisa salah dikenali sebagai grup. Periksa hasil sebelum menyimpan.
- Judul kosong, identitas yang bertentangan, atau halaman yang belum menampilkan header tidak langsung dicatat sebagai grup. Aturan ini hanya berlaku di Pesan. Daftar teman biasa tetap memerlukan username.

### Tampilan desktop untuk Pesan

Saat bilah atas bertuliskan **Desktop · Pesan**, WebView menyediakan lebar setidaknya 1.280 piksel CSS lalu menyesuaikan tampilan dengan lebar HP. Daftar chat di kiri dan percakapan di kanan mendapat ruang seperti di laptop. Pengaturan ini khusus untuk halaman Pesan dan tidak mengubah ukuran bilah aplikasi, dialog, atau halaman login.

Dalam posisi tegak tulisan akan kecil. Putar HP ke posisi mendatar atau perbesar bagian yang ingin dibaca dengan dua jari. Pilih **⋮ → Pas ke layar** untuk melihat kedua panel lagi tanpa memuat ulang. Matikan **Mode desktop** di halaman awal untuk menggunakan tampilan ponsel.

### Diagnostik DOM

Untuk memeriksa masalah “Header chat tidak terlihat” sebelum memindai banyak chat, pilih **⋮ → Diagnostik DOM** saat satu chat pribadi atau grup sudah terbuka di Pesan. Tombol yang sama muncul pada hasil kosong atau jika ada kontak yang dilewati. Menutup diagnostik akan mengembalikan pratinjau hasil.

Pemeriksaan berlangsung hingga sekitar 6 detik. Aplikasi hanya memeriksa halaman yang sedang aktif. Tidak ada klik, pengguliran, pengiriman pesan, atau penyimpanan kontak dalam mode ini. Membuka chat sendiri di TikTok tetap bisa mengubah status baca.

- **Username terdeteksi** berarti bagian identitas dapat dibaca pada chat aktif. Tutup dialog lalu coba **Pindai teman → 10**.
- **Grup terdeteksi** berarti ada nama tanpa @username di bagian atas chat. Periksa nama grup di pratinjau pemindaian.
- **Identitas belum terbaca** berarti bagian atas chat sudah terlihat, tetapi nama grup atau username belum bisa dipastikan.
- **Header tersembunyi**, **Header belum dikenali**, atau **Panel chat belum terdeteksi** berarti pemindai belum bisa memakai struktur halaman yang ada. Pilih **⋮ → Pas ke layar**, pastikan nama grup atau @username terlihat di bagian atas panel kanan, lalu ulangi diagnostik.
- **Blok profil belum pasti** berarti aplikasi menemukan bagian atas panel tetapi belum bisa memverifikasi identitas. **Penanda header tersaring** berarti ada elemen yang cocok dengan penanda header, tetapi posisinya berisiko memuat isi pesan atau kontrol.
- **Identitas belum pasti** berarti ada beberapa pilihan yang bertentangan. **Header sempat muncul** berarti header menghilang sebelum pemeriksaan selesai.

Pada 0.3.3, **Metode** menunjukkan bagaimana pemindai menemukan identitas. **Penanda header** menggunakan penanda elemen yang dikenal. **Blok profil** menggunakan susunan profil di atas panel jika tidak ada header yang dikenali. Jika metode ini berhasil, angka **Penanda / tersaring** bisa tetap 0 / 0. Angka pertama menunjukkan jumlah penanda sebelum penyaringan, angka kedua menunjukkan jumlah yang disisihkan. **Avatar / tautan** dan **ID / pasangan nama** menghitung blok yang memuat petunjuk tersebut saat pemeriksaan alternatif berjalan.

Pada 0.3.4, **Layar / halaman** menunjukkan lebar yang terlihat dan lebar tata letak dalam piksel CSS. Keduanya seharusnya sekitar 1280 pada HP setelah **Pas ke layar**. **Posisi X / lebar panel** mengukur posisi tepi kiri dan lebar panel percakapan, termasuk saat header belum dikenali. Panel yang muat di layar belum menjamin bahwa pemindai mengenali struktur header TikTok.

**Salin laporan** menyalin status dan angka ke papan klip perangkat bila ditekan. Laporan tidak memuat HTML, tautan, nama, username, foto, atau isi pesan. Aplikasi tidak mengirim laporan. Waktu awal dan akhir dihitung sejak tombol diagnostik digunakan. Posisi X dan lebar diukur dalam piksel CSS. Jumlah baris hanya mencakup elemen yang sedang dimuat oleh TikTok.

### Cara pemindai menemukan akun dan grup

Di 0.3.0, pemindai mencari tautan profil atau username di baris daftar. Saat TikTok hanya menampilkan nama di kiri, menurunkan batas pemindaian tidak membantu. Versi ini mengikuti [cara ekstensi TikTok Streak Manager membaca percakapan](https://github.com/zakz4y/TikTok-Streak-Manager/blob/889d7a848517ba2cd245517214055be6c13fed6f/content.js#L336-L387) dan [urutan pemindaiannya](https://github.com/zakz4y/TikTok-Streak-Manager/blob/889d7a848517ba2cd245517214055be6c13fed6f/content.js#L470-L545).

- WebView menunggu daftar siap tanpa memuat ulang halaman. Pemindai menggulir ke atas, mencari baris `dm-new-conversation-item` sesuai `data-index`, lalu menggulir lagi jika baris berikutnya belum dimuat.
- Setelah membuka chat, pemindai mencari header di beberapa panel dan memeriksa penanda khusus di sebelah panel. Header yang terlihat tetap bisa dipakai saat panel induk tidak punya ukuran sendiri. Elemen tersembunyi atau beberapa identitas yang bertentangan dilewati. Pemindai mengecek perubahan sekitar tiap 90 ms selama tiga detik pertama dan menunggu dua pembacaan username yang sama. Batas tunggu diperpanjang sampai sekitar 6,25 detik jika header belum siap. Pemindai berhenti setelah dua chat berturut-turut tanpa header yang bisa dipilih. Jika chat pertama sudah aktif tanpa penanda yang jelas, pemindai dapat memeriksanya lagi setelah pindah chat. Isi pesan dan cuplikan chat tidak dipakai untuk menentukan username.
- Jika nama kelas elemen berubah, pemindai memeriksa blok ringkas di bagian atas panel. Ia mencari avatar atau tautan bersama petunjuk identitas seperti nama dan @username pada baris terpisah. Saat foto belum muncul, judul yang ditandai sebagai nama di bagian atas panel juga bisa dikenali sebagai nama grup. Blok tepat di atas panel harus sejajar serta memiliki avatar dan tautan. Riwayat pesan, pratinjau chat, formulir, dan identitas yang bertentangan dilewati.
- Batas inbox berlaku untuk jumlah chat teratas. Grup ikut dihitung. Baris yang tidak bisa dipastikan dan kontak ganda dapat membuat jumlah hasil lebih sedikit.
- Di jendela daftar teman atau daftar lama yang memuat informasi profil, aplikasi tetap bisa membaca username langsung tanpa membuka percakapan. Di sana batas berlaku untuk akun unik.

### Jika hasil kosong

Jika daftar belum muncul, pastikan **Pesan** sudah dimuat di mode desktop. Coba **⋮ → Muat ulang**. Jika pemindai sudah berpindah chat tetapi hasilnya masih kosong, pilih **Diagnostik DOM → Salin laporan**. Cukup bagikan teks laporan untuk pemeriksaan lebih lanjut. Hindari mengirim tangkapan layar percakapan.

Hasil menunjukkan akun dari daftar yang sedang dibuka. Status saling mengikuti dan izin DM tidak diverifikasi. Tidak semua variasi situs dapat dikenali. Username yang berubah diperlakukan sebagai akun baru. Satu daftar lokal dipakai bersama jika pengguna berganti akun. Hapus atau ganti daftar sebelum beralih.

Room menyimpan username akun atau kunci lokal grup berdasarkan nama, nama tampilan bila terdeteksi, dan URL foto jika berasal dari domain TikTok yang didukung. Foto diambil dari alamat itu saat ditampilkan dan dapat masuk cache gambar. Jika foto kedaluwarsa atau tidak tersedia, aplikasi menampilkan inisial akun atau ikon grup. Menghapus data aplikasi di Android juga menghapus sesi login, daftar dan cache.

### Pengujian

Versi 0.3.5 lulus 21 tes unit. Lint melaporkan 0 error dan 7 saran pembaruan dependensi. APK memakai sertifikat debug yang sama dengan 0.3.4.

Pembaruan 0.3.4 ke 0.3.5 berhasil di emulator Android 15. Semua 16 tes perangkat dan 25 pemeriksaan struktur halaman di Chromium lulus. Cakupannya termasuk nama grup di samping avatar, judul tanpa foto, username yang muncul setelah 550 ms, identitas yang bertentangan, dan penyimpanan akun serta grup setelah database dibuka kembali. [Pratinjau daftar akun dan grup](docs/grup-0.3.5.png) memakai data contoh.

Perbandingan berikut memakai pemindai Kotlin tiap versi dengan pengganti antarmuka WebView di JVM. Chromium menjalankan JavaScript pemindai pada halaman lokal selebar 1.280 piksel CSS dengan 54 baris. Sepuluh chat teratas dibuka satu per satu. Header berubah 45 ms setelah klik. Setiap angka berasal dari satu kali pengukuran, termasuk waktu memulai proses JVM. Kecepatan di HP bergantung pada pemuatan TikTok.

| Isi 10 chat teratas | 0.3.4 | 0.3.5 |
| --- | --- | --- |
| 10 akun | 3,88 detik · 10 akun | 2,37 detik · 10 akun |
| 8 akun dan 2 grup | 15,78 detik · 8 akun | 3,86 detik · 8 akun dan 2 grup |

Uji emulator Android 15 pada 0.3.4 mencakup pemasangan di atas 0.3.3, 12 tes pemindai dan penyimpanan, serta tes WebView pada ukuran [750 × 1666](docs/pesan-uji-tegak-0.3.4.png) dan [1666 × 750](docs/pesan-uji-mendatar-0.3.4.png). Pada halaman contoh, daftar dan percakapan muat, username terbaca, sentuhan di sisi kanan tepat sasaran, dan tombol **Pas ke layar** mengembalikan lebar awal setelah zoom. Pratinjau memperlihatkan halaman uji lokal tanpa bilah aplikasi.

Pada uji offline 0.3.3 di Chromium, halaman tiruan berisi 30 baris, satu panel, lebar layar 375 px, halaman 565 px dan gulir horizontal 160 px. Tanpa penanda header yang dikenal, skrip 0.3.2 menghasilkan 0 kandidat. Skrip 0.3.3 menemukan satu blok profil dan mengidentifikasi 10 dari 10 chat tiruan dalam urutan yang benar. Seluruh 25 pemeriksaan struktur halaman dan 15 skenario regresi pemindai lulus.

Pengujian grup memakai percakapan tiruan. Deteksi grup pada akun TikTok setelah login belum diverifikasi. Jika kedua panel sudah terlihat tetapi jumlah kandidat header tetap nol, kirim teks **Diagnostik DOM** untuk memeriksa penyebabnya.

Tes perangkat menggunakan halaman lokal di WebView dengan pemuatan jaringan diblokir. Cakupannya meliputi daftar yang dimuat bertahap, dua akun dengan nama sama, pergantian chat, tombol Berhenti, header di lokasi alternatif, identitas ambigu, waktu muat 4,5 detik, dan pemeriksaan bahwa diagnostik tidak berpindah chat atau menyalin data akun.

Jalankan `./gradlew testDebugUnitTest lintDebug assembleDebug`. Dengan emulator terhubung, gunakan `./gradlew connectedDebugAndroidTest` untuk menguji daftar tiruan dalam WebView dan persistensi Room. Tes tidak memerlukan akun pengguna.

## Batch 2 · Uji latar belakang

Sejak versi 0.2.0, aplikasi mengukur respons JavaScript pada WebView TikTok yang sedang terbuka.

1. Pilih **Buka pesan**. Setelah halaman tampil, ketuk **▶** di kanan atas lalu **Start**. Di Android 13 ke atas, izinkan notifikasi untuk melihat kontrol saat berpindah aplikasi. Jika ditolak, kontrol tetap tersedia di panel.
2. Tekan Home dan buka aplikasi lain selama sekitar 20 detik. Matikan layar selama 15 detik, nyalakan lagi dan biarkan layar kunci terlihat sejenak. Kembali ke Zakz Streak melalui daftar aplikasi terbaru.
3. Periksa jumlah respons di tiap kondisi. Panel boleh ditutup tanpa menghentikan tes. Ketuk indikator lingkaran atau ▶ untuk membukanya lagi. Jeda tidak memperpanjang batas 90 detik. **Stop** mengakhiri tes. Menutup WebView, memuat ulang halaman utama, atau menghapus aplikasi dari daftar terbaru akan menghentikan tes.
4. Catat angka hasil sebelum memulai tes baru. Hasil hanya tersedia selama proses aplikasi masih hidup. Jangan membagikan isi chat atau kredensial.

### Cara membaca hasil

- Setiap dua detik, layanan meminta WebView menghitung `6 * 7` tanpa membaca isi halaman. Kolom kiri menghitung jawaban benar yang tiba sebelum akhir interval. Kolom kanan menghitung permintaan yang dikirim. Kondisi dicatat saat permintaan dibuat. Tanda **—** menunjukkan belum ada sampel.
- **Jadwal terlewat** menghitung interval yang tidak sempat dijalankan layanan, misalnya saat perangkat tidur. Jeda manual dikecualikan. Tidak ada pengulangan sekaligus setelah perangkat bangun.
- Baterai menunjukkan persentase seluruh perangkat di awal dan akhir. Tes singkat ini tidak bisa menentukan konsumsi energi aplikasi secara terpisah.
- Layanan foreground sementara berjalan atas tindakan pengguna. Tes tidak menahan CPU atau layar tetap aktif. Hasil menunjukkan kemampuan WebView merespons panggilan dari Android saat itu. Timer situs, pengiriman pesan, dan eksekusi harian tanpa interaksi perlu diuji terpisah.

### Pengujian pada emulator Android 15

Pembaruan dari 0.1.1 berhasil. Pemeriksaan memakai halaman login TikTok tanpa akun pada Android System WebView 124. Layanan dimulai dari [panel uji](docs/uji-webview.png). Kontrol Jeda, Lanjut, dan Stop di panel berhasil digunakan. Android menampilkan [notifikasi](docs/notifikasi-uji.png) dengan kontrol Jeda dan Stop.

Pada [uji yang dihentikan manual](docs/hasil-uji-manual.png), respons tepat waktu tercatat 8/8 saat aplikasi terbuka, 10/10 setelah Home dan pindah aplikasi, serta 4/4 saat layar mati. Tidak ada interval yang terlewat. Hasil emulator tidak menjamin perilaku di perangkat fisik atau dalam mode hemat daya jangka panjang.

Tombol [Jeda](docs/notifikasi-jeda.png) dan [Lanjut](docs/notifikasi-lanjut.png) di notifikasi juga berhasil diuji. Saat pengujian penuh, proses emulator berhenti sebelum 90 detik. Batas 45 pemeriksaan dan waktu 90 detik sudah diuji dalam tes unit. Jumlah respons saat layar kunci menyala, penghentian otomatis layanan, dan konsumsi daya pada HP belum terverifikasi.

Sembilan tes unit lulus. Android Lint melaporkan nol error dan tiga saran pembaruan dependensi.

## Perbaikan login 0.1.1

Instal APK 0.1.1 di atas versi 0.1.0. **Masuk ke TikTok** sekarang membuka halaman email atau username TikTok secara langsung. Halaman pemilihan metode masuk yang sebelumnya kosong masih tersedia lewat **⋮ → Semua cara masuk**.

Jika halaman belum menampilkan kontrol masuk setelah 12 detik, aplikasi menawarkan pilihan lain. Ketuk **⋮ → Beranda TikTok** lalu gunakan tombol login di situs. Kalau halaman kosong muncul setelah membuka pesan, gunakan **⋮ → Email atau username**. Pemeriksaan hanya melihat keberadaan dan ukuran elemen formulir. Aplikasi tidak membaca nilai kolom.

## Uji di HP

Gunakan Android 8 atau lebih baru dengan Android System WebView yang aktif dan diperbarui. Pakai akun yang memiliki akses ke fitur pesan TikTok.

1. Biarkan **Mode desktop** aktif dan pilih **Masuk ke TikTok**. Periksa domain pada bilah atas. Masuk hanya melalui halaman TikTok. Metode yang mengalihkan ke penyedia eksternal bisa terblokir.
2. Setelah login, ketuk ikon pesawat kertas di bilah atas. Pastikan halaman pesan bisa dibuka, nama percakapan terlihat, dan layar bisa digulir. Tidak perlu mengirim pesan.
3. Ketuk **×**, lalu **Buka pesan**. Pastikan tidak perlu login ulang jika sesi masih berlaku.
4. Tekan Home, tutup aplikasi dari daftar terbaru, lalu buka lagi. Ulangi **Buka pesan** untuk menguji sesi setelah proses berakhir. Jangan hapus data aplikasi selama tes ini.
5. Uji rotasi layar dan tombol kembali. Di halaman awal, matikan **Mode desktop** untuk membandingkan tampilan ponsel. Pastikan pilihan mode tersimpan setelah aplikasi dibuka ulang.
6. Untuk melaporkan masalah, cukup sertakan model HP, versi Android dan WebView, mode tampilan, langkah, serta teks kesalahan. Jangan kirim kata sandi, kode login, cookie, atau isi chat.

## Cara kerja

- Mode desktop meminta tampilan desktop melalui user agent dan pengaturan viewport. TikTok tetap menentukan tampilan dan fitur yang tersedia.
- WebView memakai JavaScript, DOM Storage, dan cookie pihak pertama. Saat layar web ditutup atau aplikasi berhenti tampil, aplikasi meminta WebView menyimpan cookie. TikTok menentukan masa berlaku sesi.
- Navigasi halaman utama dibatasi ke HTTPS di tiktok.com dan subdomainnya. Halaman dapat memuat aset pihak ketiga. Aplikasi tidak menyalin kredensial atau cookie ke penyimpanan sendiri.
- Untuk keluar, gunakan menu logout TikTok. Menghapus data aplikasi melalui pengaturan Android juga menghapus sesi dan preferensi lokal.

## Build

Gunakan JDK 17 atau 21, Android SDK Platform 35, Build Tools 34.0.0, dan Platform Tools. Atur ANDROID_HOME atau sdk.dir di local.properties. Gradle Wrapper disertakan.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

APK debug tersedia di `app/build/outputs/apk/debug/app-debug.apk`. Tes unit memeriksa validasi URL dan user agent. Login, tampilan inbox, dan pemulihan sesi harus diuji lagi dengan akun yang bersangkutan di perangkat.

## Uji APK 0.1.1

Pada emulator Android 15 dengan WebView 124, tombol masuk di [beranda](docs/beranda-0.1.1.png) membuka [formulir resmi TikTok](docs/login-0.1.1.png) di mode desktop. WebView sekarang memakai layar Android terpisah dengan bilah kontrol Compose. Tautan masuk dengan telepon bisa terpotong pada layar sempit. Coba putar layar jika diperlukan.

[Menu pilihan masuk](docs/menu-0.1.1.png) tetap bisa digunakan jika situs belum selesai dimuat. Lima tes unit lulus. Android Lint melaporkan nol error dan tiga saran pembaruan dependensi. Login dengan akun pribadi, akses pesan dan pemulihan sesi belum diuji.

## Catatan versi lama 0.1.0

- APK debug 0.1.0 berhasil dibangun dan tanda tangannya lolos verifikasi. Empat tes unit lulus. Android Lint melaporkan nol error dan tiga saran pembaruan dependensi.
- Emulator Android 8 menampilkan beranda dan menyimpan pilihan mode setelah aplikasi dihentikan. Sistem emulator tidak menyediakan WebView aktif sehingga aplikasi menampilkan petunjuk pemulihan.
- Emulator Android 15 memakai WebView 124. Pada layar 720 × 1440, [mode desktop](docs/desktop-android15.png) menampilkan header TikTok tanpa formulir login. Tombol pesan juga belum membuka inbox tanpa login. Dalam [mode ponsel](docs/ponsel-android15.png), server merespons HTTP 403.
- Belum ada akun yang digunakan. Login, pembukaan inbox dengan sesi aktif, dan pemulihan sesi sesudah proses ditutup masih perlu diverifikasi.
- Uji ulang di [layar 1280 × 880](docs/layar-lebar.png) juga belum menampilkan formulir masuk.
