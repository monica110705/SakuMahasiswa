package com.example.sakumahasiswa

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.sakumahasiswa.databinding.ActivityDetailTransaksiBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

class DetailTransaksiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetailTransaksiBinding
    private lateinit var auth: FirebaseAuth
    private val daftarTransaksi = mutableListOf<Transaksi>()
    private var posisiIndex = -1

    private val daftarKategori = listOf(
        "Makan & Minum",
        "Transportasi",
        "Kos & Tagihan",
        "Keperluan Kuliah",
        "Uang Saku / Kiriman",
        "Beasiswa / Kerja Part-time",
        "Tabungan / Wishlist",
        "Hiburan & Lainnya"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailTransaksiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val uid = auth.currentUser?.uid
        if (uid == null) {
            finish()
            return
        }

        posisiIndex = intent.getIntExtra("POSISI_INDEX", -1)
        muatDataTransaksi(uid)

        if (posisiIndex !in daftarTransaksi.indices) {
            Toast.makeText(this, "Data transaksi tidak ditemukan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        tampilkanDetail(daftarTransaksi[posisiIndex])

        binding.btnKembaliDetail.setOnClickListener { finish() }

        binding.btnEditDariDetail.setOnClickListener {
            tampilkanDialogEdit(uid)
        }

        binding.btnHapusDariDetail.setOnClickListener {
            val target = daftarTransaksi[posisiIndex]
            AlertDialog.Builder(this)
                .setTitle("Konfirmasi Hapus")
                .setMessage("Yakin ingin menghapus transaksi \"${target.keterangan}\"?")
                .setPositiveButton("Hapus") { _, _ ->
                    daftarTransaksi.removeAt(posisiIndex)
                    simpanDataTransaksi(uid)
                    Toast.makeText(this, "Transaksi berhasil dihapus", Toast.LENGTH_SHORT).show()
                    finish()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun tampilkanDetail(item: Transaksi) {
        binding.tvKeteranganDetail.text = item.keterangan
        binding.tvKategoriDetail.text = if (item.kategori.isNullOrBlank()) "Umum" else item.kategori
        binding.tvTanggalDetail.text = item.tanggal
        binding.tvRefDetail.text = "SKM-${abs(item.hashCode()).toString().take(8)}"

        if (item.tipe == "PEMASUKAN") {
            binding.tvNominalDetail.text = "+ ${formatRupiah(item.nominal)}"
            binding.tvNominalDetail.setTextColor(Color.parseColor("#059669"))
            binding.tvTipeDetail.text = "PEMASUKAN (DANA MASUK)"
            binding.tvBadgeStatusDetail.text = "✅ DANA MASUK BERHASIL"
        } else {
            binding.tvNominalDetail.text = "- ${formatRupiah(item.nominal)}"
            binding.tvNominalDetail.setTextColor(Color.parseColor("#DC2626"))
            binding.tvTipeDetail.text = "PENGELUARAN (DANA KELUAR)"
            binding.tvBadgeStatusDetail.text = "✅ PEMBAYARAN BERHASIL"
        }
    }

    private fun tampilkanDialogEdit(uid: String) {
        val transaksiEdit = daftarTransaksi[posisiIndex]
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val radioGroup = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val rbPemasukan = RadioButton(this).apply {
            text = "Pemasukan (+)"
            id = 1
            isChecked = transaksiEdit.tipe == "PEMASUKAN"
        }
        val rbPengeluaran = RadioButton(this).apply {
            text = "Pengeluaran (-)"
            id = 2
            isChecked = transaksiEdit.tipe == "PENGELUARAN"
        }
        radioGroup.addView(rbPemasukan)
        radioGroup.addView(rbPengeluaran)

        val spinnerKategori = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@DetailTransaksiActivity,
                android.R.layout.simple_spinner_dropdown_item,
                daftarKategori
            )
            val idx = daftarKategori.indexOf(transaksiEdit.kategori)
            if (idx >= 0) setSelection(idx)
        }

        val etKeterangan = EditText(this).apply {
            hint = "Keterangan"
            setText(transaksiEdit.keterangan)
        }

        val etNominal = EditText(this).apply {
            hint = "Nominal"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(transaksiEdit.nominal.toString())
        }

        layout.addView(radioGroup)
        layout.addView(spinnerKategori)
        layout.addView(etKeterangan)
        layout.addView(etNominal)

        AlertDialog.Builder(this)
            .setTitle("Edit Transaksi")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val ket = etKeterangan.text.toString().trim()
                val nominal = etNominal.text.toString().trim().toLongOrNull() ?: 0L
                val kategoriBaru = spinnerKategori.selectedItem.toString()

                if (ket.isEmpty() || nominal <= 0L) {
                    Toast.makeText(this, "Keterangan dan nominal harus valid!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val tipeBaru = if (rbPemasukan.isChecked) "PEMASUKAN" else "PENGELUARAN"
                val terupdate = Transaksi(ket, nominal, tipeBaru, kategoriBaru, transaksiEdit.tanggal)
                daftarTransaksi[posisiIndex] = terupdate
                simpanDataTransaksi(uid)
                tampilkanDetail(terupdate)
                Toast.makeText(this, "Perubahan berhasil disimpan!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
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