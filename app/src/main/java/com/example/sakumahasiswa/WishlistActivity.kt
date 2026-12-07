package com.example.sakumahasiswa

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.sakumahasiswa.databinding.ActivityWishlistBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WishlistItem(
    val nama: String,
    val targetNominal: Long,
    var terkumpul: Long
)

class WishlistActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWishlistBinding
    private lateinit var auth: FirebaseAuth
    private val daftarWishlist = mutableListOf<WishlistItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWishlistBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val uid = auth.currentUser?.uid
        if (uid == null) {
            finish()
            return
        }

        muatDataWishlist(uid)
        perbaruiTampilanWishlist(uid)

        binding.btnKembali.setOnClickListener { finish() }

        binding.btnTambahWishlist.setOnClickListener {
            tampilkanDialogWishlist(uid, null)
        }
    }

    private fun tampilkanDialogWishlist(uid: String, itemEdit: WishlistItem?) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val etNama = EditText(this).apply {
            hint = "Nama Target (misal: Beli SSD / Dana Darurat)"
            setText(itemEdit?.nama ?: "")
        }
        val etTarget = EditText(this).apply {
            hint = "Target Nominal (angka saja, misal: 500000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(itemEdit?.targetNominal?.toString() ?: "")
        }

        layout.addView(etNama)
        layout.addView(etTarget)

        val judul = if (itemEdit == null) "Buat Target Tabungan Baru" else "Edit Target Tabungan"

        AlertDialog.Builder(this)
            .setTitle(judul)
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val nama = etNama.text.toString().trim()
                val target = etTarget.text.toString().trim().toLongOrNull() ?: 0L

                if (nama.isEmpty() || target <= 0) {
                    Toast.makeText(this, "Nama dan nominal target wajib diisi!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                if (itemEdit == null) {
                    daftarWishlist.add(0, WishlistItem(nama, target, 0L))
                } else {
                    val idx = daftarWishlist.indexOf(itemEdit)
                    if (idx >= 0) {
                        daftarWishlist[idx] = WishlistItem(nama, target, itemEdit.terkumpul)
                    }
                }

                simpanDataWishlist(uid)
                perbaruiTampilanWishlist(uid)
                Toast.makeText(this, "Target disimpan!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun tampilkanDialogNabung(uid: String, target: WishlistItem) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val etNominal = EditText(this).apply {
            hint = "Nominal ditabung sekarang (misal: 50000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(etNominal)

        AlertDialog.Builder(this)
            .setTitle("Nabung untuk: ${target.nama}")
            .setMessage("Dana akan masuk ke target ini dan otomatis tercatat sebagai pengeluaran tabungan di dashboard utama.")
            .setView(layout)
            .setPositiveButton("Simpan Tabungan") { _, _ ->
                val tambah = etNominal.text.toString().trim().toLongOrNull() ?: 0L
                if (tambah <= 0) {
                    Toast.makeText(this, "Masukkan nominal lebih dari 0!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                target.terkumpul += tambah
                simpanDataWishlist(uid)
                catatKeTransaksiUtama(uid, target.nama, tambah)
                perbaruiTampilanWishlist(uid)
                Toast.makeText(this, "Berhasil menabung ${formatRupiah(tambah)}!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun catatKeTransaksiUtama(uid: String, namaTarget: String, nominal: Long) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val jsonLama = prefs.getString("transaksi_$uid", null)
        val type = object : TypeToken<MutableList<Transaksi>>() {}.type
        val listTransaksi: MutableList<Transaksi> = if (jsonLama != null) {
            Gson().fromJson(jsonLama, type)
        } else {
            mutableListOf()
        }

        val tanggal = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
        listTransaksi.add(
            0,
            Transaksi(
                keterangan = "Nabung Target: $namaTarget",
                nominal = nominal,
                tipe = "PENGELUARAN",
                kategori = "Tabungan / Wishlist",
                tanggal = tanggal
            )
        )
        prefs.edit().putString("transaksi_$uid", Gson().toJson(listTransaksi)).apply()
    }

    private fun konfirmasiHapusWishlist(uid: String, target: WishlistItem) {
        AlertDialog.Builder(this)
            .setTitle("Hapus Target Tabungan")
            .setMessage("Yakin ingin menghapus target \"${target.nama}\"?")
            .setPositiveButton("Hapus") { _, _ ->
                daftarWishlist.remove(target)
                simpanDataWishlist(uid)
                perbaruiTampilanWishlist(uid)
                Toast.makeText(this, "Target dihapus", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun tampilkanMenuKonteksKartu(anchorView: View, uid: String, item: WishlistItem) {
        val popup = PopupMenu(this, anchorView)
        popup.menu.add(0, 1, 0, "✏️ Edit Target")
        popup.menu.add(0, 2, 1, "🗑️ Hapus Target")

        popup.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                1 -> {
                    tampilkanDialogWishlist(uid, item)
                    true
                }
                2 -> {
                    konfirmasiHapusWishlist(uid, item)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun perbaruiTampilanWishlist(uid: String) {
        var totalTerkumpul = 0L
        for (item in daftarWishlist) {
            totalTerkumpul += item.terkumpul
        }

        binding.tvTotalTerkumpul.text = formatRupiah(totalTerkumpul)
        binding.tvJumlahTarget.text = "${daftarWishlist.size} Target Aktif"
        binding.tvKosongWishlist.visibility = if (daftarWishlist.isEmpty()) View.VISIBLE else View.GONE

        binding.containerWishlist.removeAllViews()
        val inflater = LayoutInflater.from(this)

        for (item in daftarWishlist) {
            val view = inflater.inflate(R.layout.item_wishlist, binding.containerWishlist, false)
            val tvNama = view.findViewById<TextView>(R.id.tvNamaWishlist)
            val tvProgresNominal = view.findViewById<TextView>(R.id.tvProgresNominal)
            val tvPersen = view.findViewById<TextView>(R.id.tvPersenWishlist)
            val pbWishlist = view.findViewById<ProgressBar>(R.id.pbWishlist)
            val tvSisa = view.findViewById<TextView>(R.id.tvSisaTarget)
            val btnNabung = view.findViewById<TextView>(R.id.btnTambahTabungan)

            tvNama.text = item.nama
            tvProgresNominal.text = "${formatRupiah(item.terkumpul)} / ${formatRupiah(item.targetNominal)}"

            val persen = ((item.terkumpul.toDouble() / item.targetNominal.toDouble()) * 100).toInt()
            tvPersen.text = "$persen%"
            pbWishlist.progress = persen.coerceAtMost(100)

            val sisa = item.targetNominal - item.terkumpul
            if (sisa <= 0) {
                tvSisa.text = "Tercapai! 🎉"
                tvSisa.setTextColor(Color.parseColor("#059669"))
                pbWishlist.progressTintList = ColorStateList.valueOf(Color.parseColor("#10B981"))
            } else {
                tvSisa.text = "Kurang: ${formatRupiah(sisa)}"
                tvSisa.setTextColor(Color.parseColor("#6B7280"))
                pbWishlist.progressTintList = ColorStateList.valueOf(Color.parseColor("#4F46E5"))
            }

            btnNabung.setOnClickListener {
                tampilkanDialogNabung(uid, item)
            }

            // Tekan lama (atau klik-tahan di emulator) memunculkan menu pop-up Edit / Hapus
            view.setOnLongClickListener {
                tampilkanMenuKonteksKartu(view, uid, item)
                true
            }

            binding.containerWishlist.addView(view)
        }
    }

    private fun simpanDataWishlist(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        prefs.edit().putString("wishlist_$uid", Gson().toJson(daftarWishlist)).apply()
    }

    private fun muatDataWishlist(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val json = prefs.getString("wishlist_$uid", null) ?: return
        val type = object : TypeToken<MutableList<WishlistItem>>() {}.type
        val data: MutableList<WishlistItem> = Gson().fromJson(json, type)
        daftarWishlist.clear()
        daftarWishlist.addAll(data)
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}