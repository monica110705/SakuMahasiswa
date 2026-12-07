package com.example.sakumahasiswa

import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

class TransaksiNotificationListener : NotificationListenerService() {

    // Daftar package aplikasi Bank & E-Wallet populer di Indonesia
    private val paketBankDanEwallet = setOf(
        "com.bca",                          // BCA Mobile
        "com.bca.mybca.omni.android",       // myBCA
        "id.bmri.livin",                    // Livin' by Mandiri
        "id.co.bri.brimo",                  // BRImo
        "src.com.bni",                      // BNI Mobile
        "id.co.bankbsi.superapp",           // BYOND by BSI
        "id.co.seabank.seabankid",          // SeaBank
        "com.gojek.app",                    // GoPay / Gojek
        "id.dana",                          // DANA
        "ovo.id",                           // OVO
        "com.shopee.id"                     // ShopeePay
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val packageName = sbn?.packageName ?: return
        if (packageName !in paketBankDanEwallet) return

        val extras = sbn.notification?.extras ?: return
        val judul = extras.getCharSequence("android.title")?.toString() ?: ""
        val isiPesan = extras.getCharSequence("android.text")?.toString() ?: ""
        val teksGabungan = "$judul $isiPesan".trim()

        if (teksGabungan.isEmpty()) return

        // Deteksi apakah notifikasi berisi transaksi pengeluaran atau pemasukan
        val teksKecil = teksGabungan.lowercase(Locale("id", "ID"))
        val adalahPengeluaran = listOf(
            "pembayaran", "berhasil dibayar", "transfer ke", "qris", "debit", "keluar", "bayar"
        ).any { teksKecil.contains(it) }

        val adalahPemasukan = listOf(
            "dana masuk", "transfer masuk", "top up berhasil", "menerima", "kredit", "diterima"
        ).any { teksKecil.contains(it) }

        if (!adalahPengeluaran && !adalahPemasukan) return

        // Ekstrak nominal Rupiah dari teks (misal: Rp25.000, Rp 25.000, IDR 25,000)
        val nominal = ekstrakNominalRupiah(teksGabungan)
        if (nominal <= 0) return

        val tipe = if (adalahPemasukan && !adalahPengeluaran) "PEMASUKAN" else "PENGELUARAN"
        val namaSumber = ambilNamaAplikasi(packageName)
        val kategori = if (tipe == "PEMASUKAN") "Uang Saku / Kiriman" else tebakKategoriOtomatis(teksKecil)
        val keterangan = "[$namaSumber] ${isiPesan.take(45)}"

        simpanTransaksiOtomatis(keterangan, nominal, tipe, kategori)
    }

    private fun ekstrakNominalRupiah(teks: String): Long {
        val pattern = Pattern.compile("(?:rp|idr)\\.?\\s*([0-9.,]+)", Pattern.CASE_INSENSITIVE)
        val matcher = pattern.matcher(teks)
        if (matcher.find()) {
            val angkaMentah = matcher.group(1) ?: return 0L
            // Hapus pemisah ribuan (. atau ,) dan abaikan desimal ,00 di akhir
            val bersih = angkaMentah
                .replace(",00", "")
                .replace(".00", "")
                .replace(".", "")
                .replace(",", "")
            return bersih.toLongOrNull() ?: 0L
        }
        return 0L
    }

    private fun tebakKategoriOtomatis(teks: String): String {
        return when {
            listOf("makan", "kopi", "cafe", "resto", "warung", "mie", "ayam", "gofood", "grabfood", "shopeefood").any { teks.contains(it) } -> "Makan & Minum"
            listOf("goride", "gocar", "grab", "spbu", "pertamina", "parkir", "tiket", "kereta").any { teks.contains(it) } -> "Transportasi"
            listOf("listrik", "pln", "pulsa", "kuota", "kos", "wifi", "air").any { teks.contains(it) } -> "Kos & Tagihan"
            listOf("gramedia", "fotokopi", "print", "kampus", "buku").any { teks.contains(it) } -> "Keperluan Kuliah"
            else -> "Hiburan & Lainnya"
        }
    }

    private fun ambilNamaAplikasi(pkg: String): String {
        return when {
            pkg.contains("bca") -> "BCA"
            pkg.contains("bmri") -> "Mandiri"
            pkg.contains("bri") -> "BRI"
            pkg.contains("bni") -> "BNI"
            pkg.contains("bsi") -> "BSI"
            pkg.contains("seabank") -> "SeaBank"
            pkg.contains("gojek") -> "GoPay"
            pkg.contains("dana") -> "DANA"
            pkg.contains("ovo") -> "OVO"
            pkg.contains("shopee") -> "ShopeePay"
            else -> "Bank/E-Wallet"
        }
    }

    private fun simpanTransaksiOtomatis(keterangan: String, nominal: Long, tipe: String, kategori: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val jsonLama = prefs.getString("transaksi_$uid", null)
        val type = object : TypeToken<MutableList<Transaksi>>() {}.type
        val listTransaksi: MutableList<Transaksi> = if (jsonLama != null) {
            Gson().fromJson(jsonLama, type)
        } else {
            mutableListOf()
        }

        // Cegah duplikasi jika notifikasi yang sama muncul berulang dalam waktu berdekatan
        val transaksiTerakhir = listTransaksi.firstOrNull()
        if (transaksiTerakhir != null &&
            transaksiTerakhir.keterangan == keterangan &&
            transaksiTerakhir.nominal == nominal
        ) {
            return
        }

        val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
        listTransaksi.add(0, Transaksi(keterangan, nominal, tipe, kategori, tanggal))
        prefs.edit().putString("transaksi_$uid", Gson().toJson(listTransaksi)).apply()
    }
}