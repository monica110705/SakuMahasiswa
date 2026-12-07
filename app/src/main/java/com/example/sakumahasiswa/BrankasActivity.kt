package com.example.sakumahasiswa

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.sakumahasiswa.databinding.ActivityBrankasBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

class BrankasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBrankasBinding
    private lateinit var auth: FirebaseAuth
    private val daftarTransaksi = mutableListOf<Transaksi>()
    private var saldoBrankas = 0L

    // Suku bunga simulasi 4.5% per tahun
    private val sukuBungaTahunan = 0.045

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrankasBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val uid = auth.currentUser?.uid
        if (uid == null) {
            finish()
            return
        }

        muatData(uid)
        perbaruiTampilan()

        binding.btnKembaliBrankas.setOnClickListener { finish() }

        // Tombol Preset Nominal Cepat
        binding.btnPreset50.setOnClickListener { tambahPresetNominal(50000L) }
        binding.btnPreset100.setOnClickListener { tambahPresetNominal(100000L) }
        binding.btnPreset250.setOnClickListener { tambahPresetNominal(250000L) }

        // Tombol Cairkan Simulasi Bunga Bulanan ke Saldo Brankas
        binding.btnKlaimBunga.setOnClickListener {
            if (saldoBrankas <= 0L) {
                Toast.makeText(this, "Isi saldo Brankas dulu untuk mendapat bunga!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val bungaBulanan = hitungBungaBulanan().coerceAtLeast(1L)
            saldoBrankas += bungaBulanan

            val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
            daftarTransaksi.add(
                0,
                Transaksi(
                    keterangan = "Bunga Brankas (4,5% p.a.)",
                    nominal = bungaBulanan,
                    tipe = "PEMASUKAN",
                    kategori = "Tabungan / Wishlist",
                    tanggal = tanggal
                )
            )
            simpanData(uid)
            perbaruiTampilan()
            Toast.makeText(
                this,
                "Bunga ${formatRupiah(bungaBulanan)} berhasil ditambahkan ke Brankas!",
                Toast.LENGTH_LONG
            ).show()
        }

        // Tombol Simpan ke Brankas
        binding.btnSimpanKeBrankas.setOnClickListener {
            val nominal = binding.etNominalBrankas.text.toString().trim().toLongOrNull() ?: 0L
            val saldoDompet = hitungSaldoDompet()

            if (nominal <= 0) {
                Toast.makeText(this, "Masukkan nominal yang valid!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (nominal > saldoDompet) {
                Toast.makeText(this, "Saldo dompet utama tidak mencukupi!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            saldoBrankas += nominal
            val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
            daftarTransaksi.add(
                0,
                Transaksi(
                    keterangan = "Simpan ke Brankas Saku",
                    nominal = nominal,
                    tipe = "PENGELUARAN",
                    kategori = "Tabungan / Wishlist",
                    tanggal = tanggal
                )
            )
            simpanData(uid)
            binding.etNominalBrankas.setText("")
            perbaruiTampilan()
            Toast.makeText(this, "${formatRupiah(nominal)} berhasil diamankan ke Brankas!", Toast.LENGTH_SHORT).show()
        }

        // Tombol Tarik ke Dompet
        binding.btnTarikDariBrankas.setOnClickListener {
            val nominal = binding.etNominalBrankas.text.toString().trim().toLongOrNull() ?: 0L

            if (nominal <= 0) {
                Toast.makeText(this, "Masukkan nominal yang valid!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (nominal > saldoBrankas) {
                Toast.makeText(this, "Nominal melebihi saldo di Brankas!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            saldoBrankas -= nominal
            val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
            daftarTransaksi.add(
                0,
                Transaksi(
                    keterangan = "Tarik dari Brankas Saku",
                    nominal = nominal,
                    tipe = "PEMASUKAN",
                    kategori = "Tabungan / Wishlist",
                    tanggal = tanggal
                )
            )
            simpanData(uid)
            binding.etNominalBrankas.setText("")
            perbaruiTampilan()
            Toast.makeText(this, "${formatRupiah(nominal)} dikembalikan ke Dompet Utama!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hitungBungaBulanan(): Long {
        if (saldoBrankas <= 0L) return 0L
        return ((saldoBrankas.toDouble() * sukuBungaTahunan) / 12.0).roundToLong()
    }

    private fun tambahPresetNominal(tambahan: Long) {
        val saatIni = binding.etNominalBrankas.text.toString().trim().toLongOrNull() ?: 0L
        binding.etNominalBrankas.setText((saatIni + tambahan).toString())
    }

    private fun hitungSaldoDompet(): Long {
        var masuk = 0L
        var keluar = 0L
        for (item in daftarTransaksi) {
            if (item.tipe == "PEMASUKAN") masuk += item.nominal else keluar += item.nominal
        }
        return masuk - keluar
    }

    private fun perbaruiTampilan() {
        binding.tvSaldoBrankasUtama.text = formatRupiah(saldoBrankas)
        binding.tvSaldoDompetTersedia.text = formatRupiah(hitungSaldoDompet())

        val estimasiBulanan = hitungBungaBulanan()
        binding.tvEstimasiBunga.text = "+ ${formatRupiah(estimasiBulanan)} / bulan"

        // Filter khusus riwayat Brankas
        val riwayatBrankas = daftarTransaksi.filter {
            it.keterangan.contains("Brankas", ignoreCase = true)
        }

        binding.tvBrankasKosong.visibility = if (riwayatBrankas.isEmpty()) View.VISIBLE else View.GONE
        binding.containerRiwayatBrankas.removeAllViews()

        val inflater = LayoutInflater.from(this)
        for (item in riwayatBrankas) {
            val cardView = inflater.inflate(R.layout.item_transaksi, binding.containerRiwayatBrankas, false)
            val tvKategori = cardView.findViewById<TextView>(R.id.tvItemKategori)
            val tvKeterangan = cardView.findViewById<TextView>(R.id.tvItemKeterangan)
            val tvTanggal = cardView.findViewById<TextView>(R.id.tvItemTanggal)
            val tvNominal = cardView.findViewById<TextView>(R.id.tvItemNominal)

            tvKategori.text = if (item.keterangan.startsWith("Bunga")) "Bunga Tabungan" else "Brankas Saku"
            tvKeterangan.text = item.keterangan
            tvTanggal.text = item.tanggal

            if (item.keterangan.startsWith("Simpan") || item.keterangan.startsWith("Bunga")) {
                tvNominal.text = "+ ${formatRupiah(item.nominal)}"
                tvNominal.setTextColor(Color.parseColor("#059669"))
            } else {
                tvNominal.text = "- ${formatRupiah(item.nominal)}"
                tvNominal.setTextColor(Color.parseColor("#D97706"))
            }

            binding.containerRiwayatBrankas.addView(cardView)
        }
    }

    private fun muatData(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        saldoBrankas = prefs.getLong("brankas_$uid", 0L)

        val json = prefs.getString("transaksi_$uid", null) ?: return
        val type = object : TypeToken<MutableList<Transaksi>>() {}.type
        val data: MutableList<Transaksi> = Gson().fromJson(json, type)
        daftarTransaksi.clear()
        daftarTransaksi.addAll(data)
    }

    private fun simpanData(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putLong("brankas_$uid", saldoBrankas)
            .putString("transaksi_$uid", Gson().toJson(daftarTransaksi))
            .apply()
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}