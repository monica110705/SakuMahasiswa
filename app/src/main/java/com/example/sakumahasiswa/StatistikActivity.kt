package com.example.sakumahasiswa

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.sakumahasiswa.databinding.ActivityStatistikBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.NumberFormat
import java.util.Locale

class StatistikActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatistikBinding
    private lateinit var auth: FirebaseAuth
    private val daftarTransaksi = mutableListOf<Transaksi>()
    private var modeTipe = "PENGELUARAN" // "PENGELUARAN" atau "PEMASUKAN"

    private val paletWarna = listOf(
        Color.parseColor("#4F46E5"), // Indigo
        Color.parseColor("#10B981"), // Emerald
        Color.parseColor("#F59E0B"), // Amber
        Color.parseColor("#EC4899"), // Pink
        Color.parseColor("#06B6D4"), // Cyan
        Color.parseColor("#8B5CF6"), // Violet
        Color.parseColor("#EF4444"), // Red
        Color.parseColor("#64748B")  // Slate
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatistikBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val uid = auth.currentUser?.uid
        if (uid == null) {
            finish()
            return
        }

        muatDataTransaksi(uid)
        perbaruiGrafik()

        binding.btnKembaliStatistik.setOnClickListener { finish() }

        binding.tabStatKeluar.setOnClickListener {
            modeTipe = "PENGELUARAN"
            ubahTabTampilan()
            perbaruiGrafik()
        }

        binding.tabStatMasuk.setOnClickListener {
            modeTipe = "PEMASUKAN"
            ubahTabTampilan()
            perbaruiGrafik()
        }
    }

    private fun ubahTabTampilan() {
        if (modeTipe == "PENGELUARAN") {
            binding.tabStatKeluar.setBackgroundColor(Color.parseColor("#4338CA"))
            binding.tabStatKeluar.setTextColor(Color.WHITE)
            binding.tabStatMasuk.setBackgroundColor(Color.TRANSPARENT)
            binding.tabStatMasuk.setTextColor(Color.parseColor("#374151"))
            binding.tvJudulGrafik.text = "Distribusi Pengeluaran per Kategori"
        } else {
            binding.tabStatMasuk.setBackgroundColor(Color.parseColor("#059669"))
            binding.tabStatMasuk.setTextColor(Color.WHITE)
            binding.tabStatKeluar.setBackgroundColor(Color.TRANSPARENT)
            binding.tabStatKeluar.setTextColor(Color.parseColor("#374151"))
            binding.tvJudulGrafik.text = "Sumber Pemasukan per Kategori"
        }
    }

    private fun perbaruiGrafik() {
        val totalPerKategori = mutableMapOf<String, Long>()
        var totalKeseluruhan = 0L

        for (item in daftarTransaksi) {
            if (item.tipe == modeTipe) {
                val kat = if (item.kategori.isNullOrBlank()) "Umum" else item.kategori
                totalPerKategori[kat] = (totalPerKategori[kat] ?: 0L) + item.nominal
                totalKeseluruhan += item.nominal
            }
        }

        val sortedList = totalPerKategori.toList().sortedByDescending { it.second }
        val slices = sortedList.mapIndexed { index, pair ->
            ChartSlice(
                label = pair.first,
                nilai = pair.second,
                warna = paletWarna[index % paletWarna.size]
            )
        }

        val labelTengah = if (modeTipe == "PENGELUARAN") "Total Keluar" else "Total Masuk"
        binding.donutChartView.setData(slices, labelTengah, formatRupiah(totalKeseluruhan))

        if (sortedList.isEmpty()) {
            binding.tvInsightKeuangan.text = "Belum ada transaksi tercatat pada tab ini."
            binding.tvStatistikKosong.visibility = View.VISIBLE
            binding.containerLegendaStatistik.removeAllViews()
            return
        }

        binding.tvStatistikKosong.visibility = View.GONE
        val terbesar = sortedList.first()
        val persenTerbesar = ((terbesar.second.toDouble() / totalKeseluruhan.toDouble()) * 100).toInt()

        binding.tvInsightKeuangan.text = if (modeTipe == "PENGELUARAN") {
            "💡 Pengeluaran terbesar: ${terbesar.first} ($persenTerbesar% dari total)"
        } else {
            "💡 Sumber dana utama: ${terbesar.first} ($persenTerbesar% dari total)"
        }

        // Bangun daftar legenda + progress bar per kategori secara dinamis
        binding.containerLegendaStatistik.removeAllViews()
        for (slice in slices) {
            val persen = ((slice.nilai.toDouble() / totalKeseluruhan.toDouble()) * 100).toInt()

            val itemLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 12, 0, 16)
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val dotWarna = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(24, 24).apply {
                    marginEnd = 16
                }
                setBackgroundColor(slice.warna)
            }

            val tvNamaKat = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = slice.label
                setTextColor(Color.parseColor("#111827"))
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val tvNominalDanPersen = TextView(this).apply {
                text = "${formatRupiah(slice.nilai)} ($persen%)"
                setTextColor(Color.parseColor("#374151"))
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            topRow.addView(dotWarna)
            topRow.addView(tvNamaKat)
            topRow.addView(tvNominalDanPersen)

            val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    16
                ).apply {
                    topMargin = 10
                }
                max = 100
                progress = persen.coerceAtLeast(2)
                progressTintList = ColorStateList.valueOf(slice.warna)
            }

            itemLayout.addView(topRow)
            itemLayout.addView(progressBar)
            binding.containerLegendaStatistik.addView(itemLayout)
        }
    }

    private fun muatDataTransaksi(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val json = prefs.getString("transaksi_$uid", null) ?: return
        val type = object : TypeToken<MutableList<Transaksi>>() {}.type
        val data: MutableList<Transaksi> = Gson().fromJson(json, type)
        daftarTransaksi.clear()
        daftarTransaksi.addAll(data)
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}