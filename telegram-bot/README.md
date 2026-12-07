# 🤖 Bot Telegram via GitHub Actions (tanpa server)

Notifikasi Telegram untuk repo GitHub ini yang jalan **100% di GitHub
Actions** — tidak perlu VPS, komputer, atau Termux yang menyala terus.
Setiap ada event, GitHub menjalankan workflow lalu mengirim pesan ke
Telegram kamu:

```text
push / release / PR / issue / workflow gagal
        │
        ▼
.github/workflows/telegram-notify.yml
        │
        ▼
telegram-bot/gh_actions_notify.py
        │
        ▼
   Telegram kamu 📱
```

Event yang dilaporkan:

- 📝 **Push commit baru** ke branch `main`
- 🚀 **Release baru** (termasuk link download aset, mis. APK)
- 🔀 **Pull request baru** yang dibuka/dibuka ulang
- 🐛 **Issue baru**
- ❌ **Workflow gagal** (Build APK / PR Checks / Sync Data) —
  khusus Build APK, yang berhasil juga dilaporkan karena artefaknya siap diunduh

## Cara mengaktifkan (sekali saja)

### 1. Buat bot & ambil token

Chat [@BotFather](https://t.me/BotFather) → kirim `/newbot` → ikuti
petunjuknya → **salin token bot** (bentuknya `123456789:AAxxxx...`).
Token ini rahasia.

### 2. Chat bot kamu & ambil chat ID

Kirim pesan apa saja ke bot baru kamu (mis. "halo") — bot ini memang tidak
akan membalas, karena tidak ada server yang siaga. Ini tetap perlu supaya
bot boleh mengirim pesan ke kamu.

Lalu ambil chat ID di browser:

```text
https://api.telegram.org/bot<TOKEN>/getUpdates
```

Ganti `<TOKEN>` dengan token botmu, cari `"chat": {"id": 123456789, ...}` —
angka itulah chat ID kamu (chat grup biasanya negatif, mis. `-100123456789`).

> ⚠️ URL di atas berisi token rahasia. Jangan dibagikan ke siapa pun,
> dan tutup tabnya setelah selesai.

### 3. Push perubahan ini ke GitHub

Workflow hanya aktif setelah file `.github/workflows/telegram-notify.yml`
ada di GitHub (di branch default).

### 4. Isi secrets repo

Di GitHub → repo ini → **Settings → Secrets and variables → Actions →
New repository secret**, buat dua secret:

| Secret | Isi |
|---|---|
| `TELEGRAM_BOT_TOKEN` | Token bot dari langkah 1 |
| `TELEGRAM_CHAT_ID` | Chat ID dari langkah 2 (beberapa chat: pisah koma) |

### 5. Tes

Buka tab **Actions → Telegram Notify → Run workflow**. Kalau berhasil,
kamu menerima pesan 🧪 “Pesan tes dari GitHub Actions”. Setelah itu
semua event di atas otomatis terkirim tanpa kamu lakukan apa-apa.

## Catatan

- Sebelum secrets diisi, workflow hanya mencetak peringatan dan tetap
  berstatus sukses — tidak akan merah.
- **Tidak ada perintah bot** (`/watch`, `/status`, dll.) di versi ini:
  GitHub Actions hanya jalan saat ada event, tidak mendengarkan Telegram.
  Repo yang dipantau mengikuti pemicu di file workflow — ubah di sana
  kalau ingin menambah/mengurangi event.
- Biaya: repo publik gratis menit GitHub Actions; repo privat mendapat
  jatah gratis 2.000 menit/bulan. Satu run notifikasi hanya beberapa detik.

## Keamanan

- Token bot hanya boleh ada di **GitHub Secrets** — jangan pernah ditulis
  di file kode, README, atau chat.
- Kalau token terlanjur tersebar: ganti lewat [@BotFather](https://t.me/BotFather)
  → `/revoke`, lalu perbarui secret `TELEGRAM_BOT_TOKEN`.

## Troubleshooting

| Gejala | Penyebab & solusi |
|---|---|
| Workflow “Telegram Notify” tidak muncul di tab Actions | Perubahan belum di-push ke GitHub, atau file workflow tidak ada di branch default |
| Run workflow tes gagal / tidak ada pesan masuk | Cek nama secret persis `TELEGRAM_BOT_TOKEN` & `TELEGRAM_CHAT_ID`, token belum di-revoke, dan kamu sudah chat bot-nya minimal sekali (langkah 2) |
| Pesan hanya masuk sebagian | `TELEGRAM_CHAT_ID` berisi beberapa ID — pastikan semua chat itu sudah pernah chat bot-nya |
| Tidak ada notifikasi padahal ada push | Push harus ke branch `main`; cek juga tab Actions apakah run “Telegram Notify” ikut terpicu dan log-nya |

## Struktur

```text
.github/workflows/telegram-notify.yml   # Pemicu otomatis (push/release/PR/issue/workflow)
telegram-bot/
├── gh_actions_notify.py    # Skrip yang dijalankan Actions: susun & kirim pesan
├── bot.py                  # Formatter pesan + client Telegram (dipakai gh_actions_notify.py)
└── test_bot.py             # Tes unit tanpa jaringan: python3 -m unittest test_bot -v
```
