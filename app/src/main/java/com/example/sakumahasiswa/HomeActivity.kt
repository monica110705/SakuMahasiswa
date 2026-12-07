package com.example.sakumahasiswa

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Base64
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sakumahasiswa.databinding.ActivityHomeBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Transaksi(
    val keterangan: String,
    val nominal: Long,
    val tipe: String,
    val kategori: String? = "Umum",
    val tanggal: String
)

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var transaksiAdapter: TransaksiAdapter
    private val daftarTransaksi = mutableListOf<Transaksi>()

    private var filterAktif = "SEMUA"
    private var kategoriFilterAktif = "Semua Kategori"
    private var kataKunciCari = ""
    private var batasAnggaran = 0L
    private var saldoBrankas = 0L
    private var saldoDisembunyikan = false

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

    // Pemilih gambar QRIS dari galeri HP
    private val pilihQrGaleriLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val uid = auth.currentUser?.uid ?: return@registerForActivityResult
        if (uri != null) {
            tampilkanDialogKonfirmasiQris(uid, "Merchant QRIS (Scan Galeri)")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val currentUser = auth.currentUser

        if (currentUser == null) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        binding.tvTanggalHariIni.text = SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date())

        // Inisialisasi RecyclerView & Adapter
        transaksiAdapter = TransaksiAdapter(emptyList(), false) { transaksiDiklik ->
            val posisiAsli = daftarTransaksi.indexOf(transaksiDiklik)
            if (posisiAsli >= 0) {
                val intent = Intent(this, DetailTransaksiActivity::class.java)
                intent.putExtra("POSISI_INDEX", posisiAsli)
                startActivity(intent)
            }
        }
        binding.rvTransaksi.layoutManager = LinearLayoutManager(this)
        binding.rvTransaksi.adapter = transaksiAdapter

        // Konfigurasi BottomNavigationView
        binding.bottomNavHome.selectedItemId = R.id.nav_beranda
        binding.bottomNavHome.setOnItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_beranda -> true
                R.id.nav_statistik -> {
                    startActivity(Intent(this, StatistikActivity::class.java))
                    true
                }
                R.id.nav_brankas -> {
                    startActivity(Intent(this, BrankasActivity::class.java))
                    true
                }
                R.id.nav_profil -> {
                    startActivity(Intent(this, ProfilActivity::class.java))
                    true
                }
                else -> false
            }
        }

        perbaruiHeaderProfil(currentUser.uid, currentUser.email ?: "mahasiswa@kampus.ac.id")
        muatPreferensiPrivasi(currentUser.uid)
        muatDataTransaksi(currentUser.uid)
        muatBatasAnggaran(currentUser.uid)
        muatSaldoBrankas(currentUser.uid)
        siapkanPencarianDanFilterKategori(currentUser.uid)
        perbaruiTampilanDashboard(currentUser.uid)

        // Ketuk Avatar atau Nama untuk Membuka Halaman Profil
        binding.containerAvatar.setOnClickListener {
            startActivity(Intent(this, ProfilActivity::class.java))
        }
        binding.tvSapaan.setOnClickListener {
            startActivity(Intent(this, ProfilActivity::class.java))
        }

        // Tombol Ikon Mata Sembunyikan / Tampilkan Saldo
        binding.btnToggleSaldo.setOnClickListener {
            saldoDisembunyikan = !saldoDisembunyikan
            val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("hide_saldo_${currentUser.uid}", saldoDisembunyikan).apply()
            perbaruiTampilanDashboard(currentUser.uid)
        }

        // 3 Tombol Dompet Digital
        binding.btnTopUpDompet.setOnClickListener {
            tampilkanDialogTopUp(currentUser.uid)
        }

        binding.btnBayarQris.setOnClickListener {
            startActivity(Intent(this, BayarActivity::class.java))
        }

        binding.btnBrankasSaku.setOnClickListener {
            startActivity(Intent(this, BrankasActivity::class.java))
        }

        // Kartu Aksi Cepat
        binding.btnTambahTransaksi.setOnClickListener {
            tampilkanDialogTambahTransaksi(currentUser.uid)
        }

        binding.btnBukaWishlist.setOnClickListener {
            startActivity(Intent(this, WishlistActivity::class.java))
        }

        binding.btnRingkasanKategori.setOnClickListener {
            startActivity(Intent(this, StatistikActivity::class.java))
        }

        // Tombol Scan QRIS Standar
        binding.btnScanQris.setOnClickListener {
            tampilkanOpsiScanQris(currentUser.uid)
        }

        // Tombol Atur Batas Anggaran
        binding.btnAturBudget.setOnClickListener {
            tampilkanDialogBudget(currentUser.uid)
        }

        // Tombol Filter Riwayat
        binding.btnFilterSemua.setOnClickListener { ubahFilter(currentUser.uid, "SEMUA") }
        binding.btnFilterMasuk.setOnClickListener { ubahFilter(currentUser.uid, "PEMASUKAN") }
        binding.btnFilterKeluar.setOnClickListener { ubahFilter(currentUser.uid, "PENGELUARAN") }

        // Tombol Logout
        binding.btnLogout.setOnClickListener {
            auth.signOut()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        val user = auth.currentUser ?: return
        binding.bottomNavHome.selectedItemId = R.id.nav_beranda
        perbaruiHeaderProfil(user.uid, user.email ?: "mahasiswa@kampus.ac.id")
        muatDataTransaksi(user.uid)
        muatSaldoBrankas(user.uid)
        perbaruiTampilanDashboard(user.uid)
    }

    private fun tampilkanOpsiScanQris(uid: String) {
        val pilihan = arrayOf(
            "🖼️ Pilih Gambar QRIS dari Galeri",
            "⌨️ Input Kode / Nama Merchant QRIS Manual"
        )
        AlertDialog.Builder(this)
            .setTitle("📷 Pembayaran QRIS")
            .setItems(pilihan) { _, which ->
                if (which == 0) {
                    pilihQrGaleriLauncher.launch("image/*")
                } else {
                    tampilkanDialogKonfirmasiQris(uid, "")
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun tampilkanDialogKonfirmasiQris(uid: String, defaultMerchant: String) {
        val saldoSaatIni = hitungTotalSaldo()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val etMerchant = EditText(this).apply {
            hint = "Nama Toko / Kantin / Merchant QRIS"
            if (defaultMerchant.isNotEmpty()) setText(defaultMerchant)
        }

        val spinnerKategori = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@HomeActivity,
                android.R.layout.simple_spinner_dropdown_item,
                daftarKategori
            )
        }

        val etNominal = EditText(this).apply {
            hint = "Nominal Bayar (Saldo: ${formatRupiah(saldoSaatIni)})"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }

        layout.addView(etMerchant)
        layout.addView(spinnerKategori)
        layout.addView(etNominal)

        AlertDialog.Builder(this)
            .setTitle("Konfirmasi Pembayaran QRIS")
            .setView(layout)
            .setPositiveButton("Bayar Sekarang") { _, _ ->
                val merchant = etMerchant.text.toString().trim()
                val nominal = etNominal.text.toString().trim().toLongOrNull() ?: 0L
                val kategoriTerpilih = spinnerKategori.selectedItem.toString()

                if (merchant.isEmpty() || nominal <= 0L) {
                    Toast.makeText(this, "Nama merchant dan nominal wajib diisi!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (nominal > saldoSaatIni) {
                    Toast.makeText(this, "Saldo dompet tidak mencukupi!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
                daftarTransaksi.add(
                    0,
                    Transaksi(
                        keterangan = "Bayar QRIS - $merchant",
                        nominal = nominal,
                        tipe = "PENGELUARAN",
                        kategori = kategoriTerpilih,
                        tanggal = tanggal
                    )
                )
                simpanDataTransaksi(uid)
                perbaruiTampilanDashboard(uid)
                Toast.makeText(this, "Pembayaran QRIS ${formatRupiah(nominal)} berhasil!", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun hitungTotalSaldo(): Long {
        var masuk = 0L
        var keluar = 0L
        for (item in daftarTransaksi) {
            if (item.tipe == "PEMASUKAN") masuk += item.nominal else keluar += item.nominal
        }
        return masuk - keluar
    }

    private fun perbaruiHeaderProfil(uid: String, email: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val namaDefault = email.substringBefore("@").replaceFirstChar { it.uppercase() }
        val namaTersimpan = prefs.getString("profil_nama_$uid", namaDefault) ?: namaDefault

        binding.tvSapaan.text = "Halo, $namaTersimpan! ›"
        binding.tvUserEmail.text = email
        binding.tvAvatarInisial.text = namaTersimpan.take(1).uppercase()

        val encodedBase64 = prefs.getString("foto_profil_$uid", null)
        if (!encodedBase64.isNullOrEmpty()) {
            try {
                val bytes = Base64.decode(encodedBase64, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) {
                    binding.ivFotoProfil.setImageBitmap(bitmap)
                    binding.ivFotoProfil.visibility = View.VISIBLE
                    binding.tvAvatarInisial.visibility = View.GONE
                    return
                }
            } catch (_: Exception) {
            }
        }
        binding.ivFotoProfil.visibility = View.GONE
        binding.tvAvatarInisial.visibility = View.VISIBLE
    }

    private fun muatPreferensiPrivasi(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        saldoDisembunyikan = prefs.getBoolean("hide_saldo_$uid", false)
    }

    private fun tampilkanDialogTopUp(uid: String) {
        val metodeTopUp = arrayOf(
            "BCA Virtual Account (88010-0812-3456)",
            "Mandiri Virtual Account (89508-0812-3456)",
            "BRI Virtual Account (88810-0812-3456)",
            "Alfamart / Indomaret (Kode: SKM-8812)"
        )

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val spinnerMetode = Spinner(this).apply {
            adapter = ArrayAdapter(this@HomeActivity, android.R.layout.simple_spinner_dropdown_item, metodeTopUp)
        }

        val etNominal = EditText(this).apply {
            hint = "Nominal Top Up (misal: 200000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }

        layout.addView(spinnerMetode)
        layout.addView(etNominal)

        AlertDialog.Builder(this)
            .setTitle("➕ Top Up Dompet SakuMahasiswa")
            .setMessage("Pilih jalur pengisian saldo dan masukkan nominal yang ditransfer:")
            .setView(layout)
            .setPositiveButton("Konfirmasi Top Up") { _, _ ->
                val nominal = etNominal.text.toString().trim().toLongOrNull() ?: 0L
                if (nominal <= 0) {
                    Toast.makeText(this, "Masukkan nominal Top Up yang valid!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val sumber = spinnerMetode.selectedItem.toString().substringBefore(" (")
                val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())

                daftarTransaksi.add(
                    0,
                    Transaksi(
                        keterangan = "Top Up via $sumber",
                        nominal = nominal,
                        tipe = "PEMASUKAN",
                        kategori = "Uang Saku / Kiriman",
                        tanggal = tanggal
                    )
                )
                simpanDataTransaksi(uid)
                perbaruiTampilanDashboard(uid)
                Toast.makeText(this, "Top Up ${formatRupiah(nominal)} berhasil masuk ke dompet!", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun siapkanPencarianDanFilterKategori(uid: String) {
        val opsiKategori = listOf("Semua Kategori") + daftarKategori
        val adapterSpinner = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            opsiKategori
        )
        binding.spinnerFilterKategori.adapter = adapterSpinner
        binding.spinnerFilterKategori.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                kategoriFilterAktif = opsiKategori[position]
                perbaruiTampilanDashboard(uid)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.etCariTransaksi.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                kataKunciCari = s?.toString()?.trim() ?: ""
                binding.btnResetPencarian.visibility = if (kataKunciCari.isNotEmpty()) View.VISIBLE else View.GONE
                perbaruiTampilanDashboard(uid)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnResetPencarian.setOnClickListener {
            binding.etCariTransaksi.setText("")
        }
    }

    private fun ubahFilter(uid: String, filterBaru: String) {
        filterAktif = filterBaru

        val warnaAktifBg = Color.parseColor("#4338CA")
        val warnaAktifText = Color.WHITE
        val warnaNonAktifBg = Color.parseColor("#E5E7EB")
        val warnaNonAktifText = Color.parseColor("#374151")

        binding.btnFilterSemua.setBackgroundColor(if (filterBaru == "SEMUA") warnaAktifBg else warnaNonAktifBg)
        binding.btnFilterSemua.setTextColor(if (filterBaru == "SEMUA") warnaAktifText else warnaNonAktifText)

        binding.btnFilterMasuk.setBackgroundColor(if (filterBaru == "PEMASUKAN") warnaAktifBg else warnaNonAktifBg)
        binding.btnFilterMasuk.setTextColor(if (filterBaru == "PEMASUKAN") warnaAktifText else warnaNonAktifText)

        binding.btnFilterKeluar.setBackgroundColor(if (filterBaru == "PENGELUARAN") warnaAktifBg else warnaNonAktifBg)
        binding.btnFilterKeluar.setTextColor(if (filterBaru == "PENGELUARAN") warnaAktifText else warnaNonAktifText)

        perbaruiTampilanDashboard(uid)
    }

    private fun tampilkanDialogBudget(uid: String) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val etBudget = EditText(this).apply {
            hint = "Maksimal pengeluaran bulan ini (misal: 800000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            if (batasAnggaran > 0) setText(batasAnggaran.toString())
        }
        layout.addView(etBudget)

        AlertDialog.Builder(this)
            .setTitle("Atur Batas Anggaran Bulanan")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val nominal = etBudget.text.toString().trim().toLongOrNull() ?: 0L
                batasAnggaran = nominal
                val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
                prefs.edit().putLong("budget_$uid", batasAnggaran).apply()
                perbaruiTampilanDashboard(uid)
                Toast.makeText(this, "Target anggaran diperbarui!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun tampilkanDialogTambahTransaksi(uid: String) {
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
            isChecked = true
        }
        val rbPengeluaran = RadioButton(this).apply {
            text = "Pengeluaran (-)"
            id = 2
        }
        radioGroup.addView(rbPemasukan)
        radioGroup.addView(rbPengeluaran)

        val spinnerKategori = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@HomeActivity,
                android.R.layout.simple_spinner_dropdown_item,
                daftarKategori
            )
        }

        val etKeterangan = EditText(this).apply {
            hint = "Keterangan (misal: Uang Saku / Makan Siang)"
        }
        val etNominal = EditText(this).apply {
            hint = "Nominal (angka saja, misal: 50000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }

        layout.addView(radioGroup)
        layout.addView(spinnerKategori)
        layout.addView(etKeterangan)
        layout.addView(etNominal)

        AlertDialog.Builder(this)
            .setTitle("Catat Transaksi Baru")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val ket = etKeterangan.text.toString().trim()
                val nominalStr = etNominal.text.toString().trim()
                val kategoriTerpilih = spinnerKategori.selectedItem.toString()

                if (ket.isEmpty() || nominalStr.isEmpty()) {
                    Toast.makeText(this, "Keterangan dan nominal wajib diisi!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val nominal = nominalStr.toLongOrNull() ?: 0L
                if (nominal <= 0) {
                    Toast.makeText(this, "Nominal harus lebih dari 0!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val tipe = if (rbPemasukan.isChecked) "PEMASUKAN" else "PENGELUARAN"
                val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())

                daftarTransaksi.add(0, Transaksi(ket, nominal, tipe, kategoriTerpilih, tanggal))
                simpanDataTransaksi(uid)
                perbaruiTampilanDashboard(uid)
                Toast.makeText(this, "Berhasil disimpan!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun perbaruiTampilanDashboard(uid: String) {
        var totalPemasukan = 0L
        var totalPengeluaran = 0L

        for (item in daftarTransaksi) {
            if (item.tipe == "PEMASUKAN") {
                totalPemasukan += item.nominal
            } else {
                totalPengeluaran += item.nominal
            }
        }

        val totalSaldo = totalPemasukan - totalPengeluaran

        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val jsonWishlist = prefs.getString("wishlist_$uid", null)
        var totalWishlist = 0L
        if (jsonWishlist != null) {
            val type = object : TypeToken<MutableList<WishlistItem>>() {}.type
            val listWish: MutableList<WishlistItem> = Gson().fromJson(jsonWishlist, type)
            for (w in listWish) totalWishlist += w.terkumpul
        }

        if (saldoDisembunyikan) {
            binding.btnToggleSaldo.setImageResource(R.drawable.ic_eye_off)
            binding.tvTotalSaldo.text = "Rp••••••"
            binding.tvTotalPemasukan.text = "+ Rp••••"
            binding.tvTotalPengeluaran.text = "- Rp••••"
            binding.tvSaldoBrankas.text = "Rp••••"
            binding.tvRingkasanWishlist.text = "Rp••••"
        } else {
            binding.btnToggleSaldo.setImageResource(R.drawable.ic_eye_open)
            binding.tvTotalSaldo.text = formatRupiah(totalSaldo)
            binding.tvTotalPemasukan.text = "+ ${formatRupiah(totalPemasukan)}"
            binding.tvTotalPengeluaran.text = "- ${formatRupiah(totalPengeluaran)}"
            binding.tvSaldoBrankas.text = formatRupiah(saldoBrankas)
            binding.tvRingkasanWishlist.text = formatRupiah(totalWishlist)
        }

        if (batasAnggaran > 0) {
            val persen = ((totalPengeluaran.toDouble() / batasAnggaran.toDouble()) * 100).toInt()
            binding.pbBudget.progress = persen.coerceAtMost(100)

            val warnaBar = when {
                persen >= 100 -> Color.parseColor("#DC2626")
                persen >= 80 -> Color.parseColor("#D97706")
                else -> Color.parseColor("#10B981")
            }
            binding.pbBudget.progressTintList = ColorStateList.valueOf(warnaBar)
            binding.tvInfoBudget.text = if (saldoDisembunyikan) {
                "Terpakai: Rp•••• / Rp•••• ($persen%)"
            } else {
                "Terpakai: ${formatRupiah(totalPengeluaran)} / ${formatRupiah(batasAnggaran)} ($persen%)"
            }
        } else {
            binding.pbBudget.progress = 0
            binding.tvInfoBudget.text = if (saldoDisembunyikan) {
                "Terpakai: Rp•••• / Belum diatur"
            } else {
                "Terpakai: ${formatRupiah(totalPengeluaran)} / Belum diatur"
            }
        }

        val hasilFilter = daftarTransaksi.filter { item ->
            val cocokTipe = filterAktif == "SEMUA" || item.tipe == filterAktif
            val kategoriItem = if (item.kategori.isNullOrBlank()) "Umum" else item.kategori
            val cocokKategori = kategoriFilterAktif == "Semua Kategori" || kategoriItem == kategoriFilterAktif
            val cocokCari = kataKunciCari.isEmpty() ||
                    item.keterangan.contains(kataKunciCari, ignoreCase = true) ||
                    kategoriItem.contains(kataKunciCari, ignoreCase = true)

            cocokTipe && cocokKategori && cocokCari
        }

        transaksiAdapter.perbaruiData(hasilFilter, saldoDisembunyikan)
        binding.tvRiwayatKosong.visibility = if (hasilFilter.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun simpanDataTransaksi(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val json = Gson().toJson(daftarTransaksi)
        prefs.edit().putString("transaksi_$uid", json).apply()
    }

    private fun muatDataTransaksi(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val json = prefs.getString("transaksi_$uid", null) ?: return
        val type = object : TypeToken<MutableList<Transaksi>>() {}.type
        val dataTersimpan: MutableList<Transaksi> = Gson().fromJson(json, type)
        daftarTransaksi.clear()
        daftarTransaksi.addAll(dataTersimpan)
    }

    private fun muatBatasAnggaran(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        batasAnggaran = prefs.getLong("budget_$uid", 0L)
    }

    private fun muatSaldoBrankas(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        saldoBrankas = prefs.getLong("brankas_$uid", 0L)
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}