# SKILL: Optical Liquid Glass UI Architecture & Design System

Gunakan panduan *skill* ini saat merancang, membangun, atau mengonversi antarmuka pengguna (UI) agar memiliki estetika **Liquid Glass** (kaca cair optik berbasis pembiasan Snell, kilau Fresnel, dispersi kromatik, dan fisika pegas) tanpa mengorbankan keterbacaan teks maupun performa GPU.

---

## 1. Prinsip Arsitektur Inti (Dual-Layer Separation)

Antarmuka *Liquid Glass* wajib dipisahkan menjadi dua lapisan (*layer*) yang independen agar distorsi optik hanya terjadi pada wadah kaca, sementara tipografi dan ikon di dalamnya tetap tajam:

1. **Lapisan Optik / Latar Kaca (`z-index: 0–1`):**
   - Menangkap tekstur latar belakang (*viewfinder* kamera, kanvas dinamis, atau konten halaman) dan memprosesnya melalui *Fragment Shader* (WebGL2 / OpenGL ES / AGSL) atau *backdrop-filter* sebagai *fallback*.
   - Menghitung pembiasan cahaya hanya di area tepi (*bevel/meniscus*), membiarkan bagian tengah (*interior*) tetap jernih agar teks mudah dibaca.
2. **Lapisan Konten Tajam (`z-index: 2+`):**
   - Teks, ikon vektor, *input*, dan indikator diletakkan di dalam kontainer terpisah di atas permukaan kaca tanpa terkena distorsi *shader* (kecuali efek *parallax* mikro saat disentuh/diarahkan kursor).

---

## 2. Token Desain & Variabel CSS Wajib

Gunakan sistem variabel terpusat berikut agar tema gelap (*Obsidian*), terang (*Daylight Pearl*), dan warna aksen dapat berubah secara konsisten:

```css
:root {
  /* Latar & Chrome */
  --bg-root: #000000;
  --chrome-bg: #0C0C0F;
  --chrome-elev: #141418;
  --chrome-hover: #1B1B21;

  /* Garis & Tepi Kaca */
  --border-subtle: rgba(255, 255, 255, 0.08);
  --border-strong: rgba(255, 255, 255, 0.16);
  --thumb-rim: rgba(255, 255, 255, 0.58);

  /* Teks di Atas Kaca */
  --glass-ink: #FFFFFF;
  --glass-ink-dim: rgba(255, 255, 255, 0.64);
  --glass-ink-faint: rgba(255, 255, 255, 0.36);

  /* Aksen & Kontrol */
  --user-accent: #C82B52; /* Dapat diganti sesuai tema aplikasi, mis. #FFD60A untuk kamera */
  --accent-soft: rgba(200, 43, 82, 0.14);

  /* Tipografi */
  --font-sans: "Plus Jakarta Sans", "Inter", -apple-system, BlinkMacSystemFont, sans-serif;
  --font-mono: "JetBrains Mono", ui-monospace, SFMono-Regular, monospace;
}
```

### Tiga Archetype Permukaan Kaca (`u_type`)
Setiap elemen UI harus diklasifikasikan ke dalam salah satu dari 3 tipe material berikut:
- **Tipe `0` — Prism Lens (Wadah Utama / Dock / Card / Cluster):** Lengkungan tepi halus (`pow(1.0 - edgeDist, 1.35)`), bagian tengah rata tanpa pembesaran (*zoom* `1.0x`), fokus pada kejernihan konten di dalamnya.
- **Tipe `1` — Hydro Drop (Tombol Pil / Orb / Slider Thumb / Active Bubble):** Tetesan cairan cembung dengan efek pembesaran lensa (`lensZoom: 1.06–1.36x`), meniskus ganda (*outer & inner meniscus*), busur kaustik (*caustic arc*), dan riak gelombang (*ripple*) saat ditekan.
- **Tipe `2` — Velvet Crystal (Tombol Aksi Sekunder / Aksen Mewah):** Permukaan kaca dengan pinggiran *chamfer* ganda (*outer bevel* + *chamfer ridge*) dan sapuan kilau (*glint sweep*) yang bergerak mengikuti sudut kemiringan (*tilt*).

---

## 3. Tata Cara Implementasi (DO's)

### A. Geometri & Shader Optik
1. **Gunakan Signed Distance Field (SDF) untuk Normal Tepi:**
   - Hitung jarak piksel ke tepi menggunakan `sdRoundedBox` untuk batas bentuk (*alpha mask*), lalu gunakan `sdSmoothBox` (`smax`) untuk menghitung gradien permukaan normal (`vec3 N`). Ini mencegah artefak garis patah di sudut lengkungan.
2. **Terapkan Pembiasan Snell & Dispersi Kromatik di Area Bevel:**
   - Gunakan fungsi `refract(-V, N, 1.0 / ior)` dengan nilai `IOR` antara `1.33` (air/Hydro) hingga `2.40` (berlian/Obsidian).
   - Pisahkan sampel tekstur untuk saluran warna **R**, **G**, dan **B** (`ior - disp`, `ior`, `ior + disp`) khusus di zona tepi (`edgeDist < 0.82`) untuk menghasilkan efek prisma pelangi alami.
3. **Tambahkan Rim Hairline Berarah Cahaya:**
   - Gambar garis tepi tipis (`smoothstep(0.09, 0.0, abs(edgeDist - 0.045))`) yang intensitasnya dipengaruhi oleh arah cahaya (`dot(N.xy, normalize(L1.xy))`), sehingga sisi yang menghadap cahaya tampak berkilau tajam.
4. **Sediakan Fallback CSS & Mode Daya:**
   - Selalu sediakan kelas fallback (`backdrop-filter: blur(20px) saturate(160%)` + `box-shadow: inset 0 1px 0 rgba(255,255,255,0.28)`) jika GPU/WebGL tidak tersedia atau pengguna mengaktifkan mode hemat daya.

### B. Fisika Pegas & Interaksi Taktil
1. **Gunakan Simulasi Pegas Teredam (*Damped Spring Physics*):**
   - Untuk indikator aktif pada navigasi (*floating bubble*) atau perpindahan kontrol, hindari transisi linear kaku. Gunakan persamaan percepatan pegas:
     $$a = (x_{\text{target}} - x) \cdot k - v \cdot c$$
     dengan nilai default `stiffness (k) = 340` dan `damping (c) = 26`.
2. **Terapkan Velocity Stretch (Deformasi Kecepatan):**
   - Saat *bubble* digeser dengan cepat, panjangkan sumbu horizontal (`stretchX = 1 + clamp(abs(vx) * 0.00038, 0, 0.28)`) dan pipihkan sumbu vertikal secara proporsional (`stretchY = 1 / sqrt(stretchX)`) agar mempertahankan volume layaknya tetesan air.
3. **Gunakan Dual-Layer Masking pada Navigasi:**
   - Lapisan teks dasar menggunakan CSS `mask-image` untuk melubangi area yang tertutup *bubble*, sementara lapisan teks di dalam *bubble* diperbesar (`scale(1.08–1.20)`) sehingga menciptakan ilusi optik bahwa teks benar-benar membesar saat dilewati lensa kaca.
4. **Gunakan Angka Tabular (`tabular-nums`):**
   - Semua angka yang berubah secara dinamis (persentase slider, ISO, shutter speed, timer) wajib memakai font monospace atau `font-variant-numeric: tabular-nums` agar tata letak tidak bergetar saat nilai berubah.

### C. Manajemen Performa (Zero-Idle Scheduler)
1. **Hentikan Loop Render Saat Diam (*Auto-Sleep*):**
   - Matikan `requestAnimationFrame` secara otomatis setelah ~200 ms tidak ada interaksi pengguna, animasi pegas selesai, dan latar belakang statis. Penggunaan GPU saat diam harus **0%**.
2. **Batasi Pixel Ratio (`DPR`) & Adaptive Scaling:**
   - Batasi resolusi kanvas shader maksimal `1.75x` (atau `1.25x` pada perangkat menengah), dan turunkan skala DPR secara otomatis jika durasi frame melambat di atas `26 ms`.

---

## 4. Larangan Keras (DON'Ts)

1. **DILARANG Mendistorsi Area Tengah Kartu atau Teks:**
   - Jangan menerapkan pembiasan kuat atau `lensZoom > 1.0` pada seluruh permukaan kartu informasi atau teks panjang. Pembiasan hanya boleh aktif di zona *bevel* tepi (`edgeDist < 1.0`) atau pada tombol kecil/kapsul interaktif.
2. **DILARANG Menggunakan Warna Latar Solid/Pekat pada Elemen Kaca:**
   - Hindari penggunaan warna latar solid (seperti `#1E1E24` tanpa transparansi) pada komponen utama. Kaca harus membiarkan warna dan gerakan di belakangnya terlihat melalui refraksi atau *veil* tipis (`cardVeil <= 0.26`).
3. **DILARANG Merender Blur Multi-Pass Berat pada Perangkat Menengah:**
   - Jangan menjalankan *9-tap Gaussian blur* pada setiap piksel jika mode performa berada di *Eco/Budget*. Gunakan *4-tap rotated box sample* (`sampleBg`) dan lewati pengambilan sampel tekstur terpisah untuk RGB di area tengah yang datar.
4. **DILARANG Menumpuk Terlalu Banyak Lapisan Kaca Bertingkat:**
   - Maksimal 2 tingkat tumpukan kaca (misalnya: *Dock* dasar sebagai layer `0` dan *Bubble* lensa aktif sebagai layer `3`). Menumpuk 3 atau lebih permukaan refraktif secara bertindih akan merusak kontras dan membuat teks tidak terbaca.
5. **DILARANG Membiarkan Kontras Teks Rendah di Atas Latar Terang:**
   - Saat latar belakang berubah terang (*Daylight Mode*), sistem wajib beralih ke tinta gelap (`#0E0E12`) dan menambahkan *edge shading* halus (`-0.075`) pada tepi kaca agar batas kapsul tetap terlihat jelas di atas latar putih.
6. **DILARANG Menggunakan Border 1px Solid Kaku Tanpa Cahaya:**
   - Jangan menggambar garis tepi seragam seperti kotak *wireframe* biasa. Garis tepi kaca harus berupa *hairline specular rim* yang lebih terang di sisi datangnya cahaya dan memudar di sisi bayangan.
7. **DILARANG Melakukan Query Layout DOM di Setiap Frame:**
   - Jangan memanggil `getBoundingClientRect()` terus-menerus pada elemen statis di dalam loop 60fps. Cache koordinat elemen dan perbarui hanya saat terjadi *resize*, *scroll*, atau saat elemen tersebut berstatus `movingUntil > now`.

---

## 5. Checklist Verifikasi Kualitas UI

Sebelum menyatakan komponen UI selesai, pastikan seluruh kriteria berikut terpenuhi:
- [ ] **Keterbacaan:** Teks di atas kaca memiliki rasio kontras tinggi baik di atas latar hitam pekat maupun putih terang.
- [ ] **Kejelasan Tepi:** Setiap tombol kapsul, *orb*, dan *slider thumb* memiliki *rim highlight* yang memisahkannya dari latar belakang.
- [ ] **Responsivitas Taktil:** Menekan atau menggeser kontrol memicu respons instan (riple, skala pegas, atau pergeseran cahaya) dalam `< 16 ms`.
- [ ] **Efisiensi Daya:** Ketika pengguna berhenti menyentuh layar selama 1 detik (pada latar statis), *render loop* berhenti sepenuhnya (`isSleeping = true`).