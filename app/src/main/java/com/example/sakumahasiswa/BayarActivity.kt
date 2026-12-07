package com.example.sakumahasiswa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.sakumahasiswa.databinding.ActivityBayarBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BayarActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBayarBinding
    private lateinit var auth: FirebaseAuth
    private val daftarTransaksi = mutableListOf<Transaksi>()
    private var modeAktif = "QRIS"

    private var merchantTerbaca = ""
    private var nominalTerbaca = 0L

    private val daftarBank = listOf(
        "BCA (Bank Central Asia)",
        "Mandiri",
        "BRI (Bank Rakyat Indonesia)",
        "BNI",
        "SeaBank",
        "DANA / GoPay / OVO"
    )

    private val kameraQrLauncher = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap != null) {
            binding.ivPreviewQris.setImageBitmap(bitmap)
            prosesScanGambarQr(InputImage.fromBitmap(bitmap, 0))
        }
    }

    private val galeriQrLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val stream = contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(stream)
                stream?.close()
                if (bitmap != null) {
                    binding.ivPreviewQris.setImageBitmap(bitmap)
                    prosesScanGambarQr(InputImage.fromBitmap(bitmap, 0))
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Gagal membaca gambar QR", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBayarBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val uid = auth.currentUser?.uid
        if (uid == null) {
            finish()
            return
        }

        binding.spinnerBankTujuan.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            daftarBank
        )

        muatDataTransaksi(uid)
        perbaruiTampilanSaldo()

        binding.btnKembaliBayar.setOnClickListener { finish() }

        binding.tabModeQris.setOnClickListener {
            modeAktif = "QRIS"
            binding.tabModeQris.setBackgroundColor(Color.parseColor("#4338CA"))
            binding.tabModeQris.setTextColor(Color.WHITE)
            binding.tabModeTransfer.setBackgroundColor(Color.TRANSPARENT)
            binding.tabModeTransfer.setTextColor(Color.parseColor("#374151"))

            binding.panelQris.visibility = View.VISIBLE
            binding.panelTransfer.visibility = View.GONE
            binding.btnEksekusiBayar.text = "✅ Bayar QRIS Sekarang"
        }

        binding.tabModeTransfer.setOnClickListener {
            modeAktif = "TRANSFER"
            binding.tabModeTransfer.setBackgroundColor(Color.parseColor("#4338CA"))
            binding.tabModeTransfer.setTextColor(Color.WHITE)
            binding.tabModeQris.setBackgroundColor(Color.TRANSPARENT)
            binding.tabModeQris.setTextColor(Color.parseColor("#374151"))

            binding.panelQris.visibility = View.GONE
            binding.panelTransfer.visibility = View.VISIBLE
            binding.btnEksekusiBayar.text = "💸 Kirim Transfer Sekarang"
        }

        binding.btnBukaKameraQris.setOnClickListener {
            kameraQrLauncher.launch(null)
        }

        binding.btnPilihFotoQris.setOnClickListener {
            galeriQrLauncher.launch("image/*")
        }

        binding.btnEksekusiBayar.setOnClickListener {
            if (modeAktif == "QRIS") {
                prosesBayarQris(uid)
            } else {
                prosesTransferBank(uid)
            }
        }
    }

    private fun prosesScanGambarQr(image: InputImage) {
        binding.tvStatusScanQris.text = "🔍 Memindai QR Code..."
        val scanner = BarcodeScanning.getClient()

        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                val rawValue = barcodes.firstOrNull()?.rawValue
                if (rawValue.isNullOrBlank()) {
                    binding.tvStatusScanQris.text = "❌ QR Code tidak terdeteksi pada gambar"
                    binding.tvStatusScanQris.setTextColor(Color.parseColor("#FCA5A5"))
                    return@addOnSuccessListener
                }

                val hasilParse = parseDataQris(rawValue)
                merchantTerbaca = hasilParse.first
                nominalTerbaca = hasilParse.second

                binding.tvStatusScanQris.text = "✅ QRIS Berhasil Dipindai"
                binding.tvStatusScanQris.setTextColor(Color.parseColor("#6EE7B7"))
                binding.tvHasilMerchantQris.text = merchantTerbaca
                binding.tvHasilKategoriQris.text = "Kategori: Makan & Minum"

                if (nominalTerbaca > 0L) {
                    binding.tvHasilNominalQris.text = formatRupiah(nominalTerbaca)
                } else {
                    binding.tvHasilNominalQris.text = "QRIS Statis (Input Nominal)"
                    mintaInputNominalQrisStatis()
                }
            }
            .addOnFailureListener {
                binding.tvStatusScanQris.text = "❌ Gagal memproses pemindaian QR"
            }
    }

    private fun parseDataQris(raw: String): Pair<String, Long> {
        if (raw.startsWith("000201")) {
            val tlv = parseEmvTlv(raw)
            val namaMerchant = tlv["59"]?.trim().takeIf { !it.isNullOrEmpty() } ?: "Merchant QRIS"
            val nominalStr = tlv["54"]?.substringBefore(".")?.filter { it.isDigit() }
            val nominal = nominalStr?.toLongOrNull() ?: 0L
            return Pair(namaMerchant, nominal)
        }

        if (raw.contains("|")) {
            val bagian = raw.split("|")
            val nama = bagian[0].trim().ifEmpty { "Merchant QRIS" }
            val nominal = bagian.getOrNull(1)?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
            return Pair(nama, nominal)
        }

        return Pair(raw.take(35), 0L)
    }

    private fun parseEmvTlv(payload: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var i = 0
        while (i + 4 <= payload.length) {
            val tag = payload.substring(i, i + 2)
            val len = payload.substring(i + 2, i + 4).toIntOrNull() ?: break
            if (i + 4 + len > payload.length) break
            val value = payload.substring(i + 4, i + 4 + len)
            map[tag] = value
            i += 4 + len
        }
        return map
    }

    private fun mintaInputNominalQrisStatis() {
        val etNominal = EditText(this).apply {
            hint = "Masukkan nominal bayar (misal: 15000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this)
            .setTitle("QRIS Statis: $merchantTerbaca")
            .setMessage("QRIS ini belum mencantumkan nominal. Masukkan jumlah pembayaran:")
            .setView(etNominal)
            .setPositiveButton("OK") { _, _ ->
                val nom = etNominal.text.toString().trim().toLongOrNull() ?: 0L
                if (nom > 0L) {
                    nominalTerbaca = nom
                    binding.tvHasilNominalQris.text = formatRupiah(nominalTerbaca)
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun prosesBayarQris(uid: String) {
        val saldo = hitungSaldoDompet()
        if (merchantTerbaca.isEmpty() || nominalTerbaca <= 0L) {
            Toast.makeText(this, "Silakan scan kamera atau pilih gambar QRIS terlebih dahulu!", Toast.LENGTH_SHORT).show()
            return
        }
        if (nominalTerbaca > saldo) {
            Toast.makeText(this, "Saldo dompet tidak cukup!", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Konfirmasi Pembayaran QRIS")
            .setMessage("Bayar ${formatRupiah(nominalTerbaca)} ke $merchantTerbaca?")
            .setPositiveButton("Bayar") { _, _ ->
                val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
                daftarTransaksi.add(
                    0,
                    Transaksi(
                        keterangan = "Bayar QRIS - $merchantTerbaca",
                        nominal = nominalTerbaca,
                        tipe = "PENGELUARAN",
                        kategori = "Makan & Minum",
                        tanggal = tanggal
                    )
                )
                simpanDataTransaksi(uid)
                Toast.makeText(this, "Pembayaran QRIS ${formatRupiah(nominalTerbaca)} berhasil!", Toast.LENGTH_LONG).show()
                finish()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun prosesTransferBank(uid: String) {
        val saldo = hitungSaldoDompet()
        val bank = binding.spinnerBankTujuan.selectedItem.toString().substringBefore(" (")
        val noRek = binding.etNomorRekening.text.toString().trim()
        val penerima = binding.etNamaPenerima.text.toString().trim()
        val nominal = binding.etNominalTransfer.text.toString().trim().toLongOrNull() ?: 0L

        if (noRek.isEmpty() || penerima.isEmpty()) {
            Toast.makeText(this, "Nomor rekening dan nama penerima wajib diisi!", Toast.LENGTH_SHORT).show()
            return
        }
        if (nominal < 10000L) {
            Toast.makeText(this, "Minimal transfer adalah Rp10.000!", Toast.LENGTH_SHORT).show()
            return
        }
        if (nominal > saldo) {
            Toast.makeText(this, "Saldo dompet tidak cukup!", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Konfirmasi Transfer")
            .setMessage("Kirim ${formatRupiah(nominal)} ke $penerima ($bank - $noRek)?")
            .setPositiveButton("Kirim") { _, _ ->
                val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
                daftarTransaksi.add(
                    0,
                    Transaksi(
                        keterangan = "Transfer $bank - $penerima",
                        nominal = nominal,
                        tipe = "PENGELUARAN",
                        kategori = "Hiburan & Lainnya",
                        tanggal = tanggal
                    )
                )
                simpanDataTransaksi(uid)
                Toast.makeText(this, "Transfer ${formatRupiah(nominal)} berhasil dikirim!", Toast.LENGTH_LONG).show()
                finish()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun hitungSaldoDompet(): Long {
        var masuk = 0L
        var keluar = 0L
        for (item in daftarTransaksi) {
            if (item.tipe == "PEMASUKAN") masuk += item.nominal else keluar += item.nominal
        }
        return masuk - keluar
    }

    private fun perbaruiTampilanSaldo() {
        binding.tvSaldoTersediaBayar.text = formatRupiah(hitungSaldoDompet())
    }

    private fun muatDataTransaksi(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val json = prefs.getString("transaksi_$uid", null) ?: return
        val type = object : TypeToken<MutableList<Transaksi>>() {}.type
        val data: MutableList<Transaksi> = Gson().fromJson(json, type)
        daftarTransaksi.clear()
        daftarTransaksi.addAll(data)
    }

    private fun simpanDataTransaksi(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        prefs.edit().putString("transaksi_$uid", Gson().toJson(daftarTransaksi)).apply()
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}