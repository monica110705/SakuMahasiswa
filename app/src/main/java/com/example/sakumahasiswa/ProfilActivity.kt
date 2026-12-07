package com.example.sakumahasiswa

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.sakumahasiswa.databinding.ActivityProfilBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.util.Locale

class ProfilActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfilBinding
    private lateinit var auth: FirebaseAuth

    private val pilihFotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val uid = auth.currentUser?.uid ?: return@registerForActivityResult
        if (uri != null) {
            prosesDanSimpanFotoProfil(uid, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfilBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        val user = auth.currentUser
        if (user == null) {
            finish()
            return
        }

        val uid = user.uid
        val email = user.email ?: "mahasiswa@kampus.ac.id"
        val namaDefault = email.substringBefore("@").replaceFirstChar { it.uppercase() }

        muatIdentitasProfil(uid, email, namaDefault)
        muatFotoProfil(uid)
        muatRingkasanAset(uid)

        binding.btnKembaliProfil.setOnClickListener { finish() }

        binding.containerAvatarProfil.setOnClickListener { tampilkanOpsiFoto(uid) }
        binding.btnGantiFotoProfil.setOnClickListener { tampilkanOpsiFoto(uid) }

        binding.btnTampilkanQrSaya.setOnClickListener {
            val nama = binding.etProfilNama.text.toString().trim().ifEmpty { namaDefault }
            val noHp = binding.etProfilNoHp.text.toString().trim().ifEmpty { "0812-3456-7890" }
            val kampus = binding.etProfilKampus.text.toString().trim().ifEmpty { "Mahasiswa Indonesia" }

            val infoQr = """
                ▣ ▤ ▥ ▦ ▣ ▤ ▥
                ▤ ▦ ▣ QRIS ▣ ▦ ▤
                ▣ ▤ ▥ ▦ ▣ ▤ ▥

                Nama Akun: $nama
                ID Dompet / No. HP: $noHp
                Kampus: $kampus
                NMID: ID1026${uid.take(6).uppercase()}

                Tunjukkan kode ini untuk menerima transfer sesama SakuMahasiswa atau QRIS Nasional.
            """.trimIndent()

            AlertDialog.Builder(this)
                .setTitle("📲 Kode QR Penerima Dana")
                .setMessage(infoQr)
                .setPositiveButton("Tutup", null)
                .show()
        }

        binding.btnSimpanProfil.setOnClickListener {
            val namaBaru = binding.etProfilNama.text.toString().trim()
            val noHpBaru = binding.etProfilNoHp.text.toString().trim()
            val nimBaru = binding.etProfilNim.text.toString().trim()
            val kampusBaru = binding.etProfilKampus.text.toString().trim()

            if (namaBaru.isEmpty()) {
                Toast.makeText(this, "Nama lengkap tidak boleh kosong!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("profil_nama_$uid", namaBaru)
                .putString("profil_nohp_$uid", noHpBaru)
                .putString("profil_nim_$uid", nimBaru)
                .putString("profil_kampus_$uid", kampusBaru)
                .apply()

            binding.tvNamaLengkapProfil.text = namaBaru
            binding.tvInisialProfil.text = namaBaru.take(1).uppercase()
            binding.tvNomorHpProfil.text = if (noHpBaru.isNotEmpty()) noHpBaru else "Belum diisi"

            Toast.makeText(this, "Identitas profil berhasil diperbarui!", Toast.LENGTH_SHORT).show()
        }

        binding.btnKeluarDariProfil.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Keluar Akun")
                .setMessage("Yakin ingin keluar dari akun SakuMahasiswa?")
                .setPositiveButton("Keluar") { _, _ ->
                    auth.signOut()
                    val intent = Intent(this, MainActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun muatIdentitasProfil(uid: String, email: String, namaDefault: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val nama = prefs.getString("profil_nama_$uid", namaDefault) ?: namaDefault
        val noHp = prefs.getString("profil_nohp_$uid", "0812-3456-7890") ?: "0812-3456-7890"
        val nim = prefs.getString("profil_nim_$uid", "") ?: ""
        val kampus = prefs.getString("profil_kampus_$uid", "") ?: ""

        binding.tvNamaLengkapProfil.text = nama
        binding.tvInisialProfil.text = nama.take(1).uppercase()
        binding.tvNomorHpProfil.text = if (noHp.isNotEmpty()) noHp else "Belum diisi"
        binding.tvEmailProfil.text = email

        binding.etProfilNama.setText(nama)
        binding.etProfilNoHp.setText(noHp)
        binding.etProfilNim.setText(nim)
        binding.etProfilKampus.setText(kampus)
    }

    private fun muatRingkasanAset(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val saldoBrankas = prefs.getLong("brankas_$uid", 0L)
        binding.tvRingkasanBrankasProfil.text = formatRupiah(saldoBrankas)

        val json = prefs.getString("transaksi_$uid", null)
        var masuk = 0L
        var keluar = 0L
        if (json != null) {
            val type = object : TypeToken<MutableList<Transaksi>>() {}.type
            val list: MutableList<Transaksi> = Gson().fromJson(json, type)
            for (t in list) {
                if (t.tipe == "PEMASUKAN") masuk += t.nominal else keluar += t.nominal
            }
        }
        binding.tvRingkasanSaldoProfil.text = formatRupiah(masuk - keluar)
    }

    private fun tampilkanOpsiFoto(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val sudahAdaFoto = !prefs.getString("foto_profil_$uid", null).isNullOrEmpty()

        val opsi = if (sudahAdaFoto) {
            arrayOf("Pilih Foto Baru dari Galeri", "Hapus Foto (Gunakan Inisial)")
        } else {
            arrayOf("Pilih Foto Profil dari Galeri")
        }

        AlertDialog.Builder(this)
            .setTitle("Foto Profil Mahasiswa")
            .setItems(opsi) { _, which ->
                if (which == 0) {
                    pilihFotoLauncher.launch("image/*")
                } else {
                    prefs.edit().remove("foto_profil_$uid").apply()
                    binding.ivFotoProfilBesar.visibility = View.GONE
                    binding.tvInisialProfil.visibility = View.VISIBLE
                    Toast.makeText(this, "Foto profil dihapus", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun prosesDanSimpanFotoProfil(uid: String, uri: Uri) {
        try {
            val inputStream = contentResolver.openInputStream(uri)
            val bitmapAsli = BitmapFactory.decodeStream(inputStream)
            inputStream?.close() ?: return

            val sisi = minOf(bitmapAsli.width, bitmapAsli.height)
            val xOffset = (bitmapAsli.width - sisi) / 2
            val yOffset = (bitmapAsli.height - sisi) / 2
            val bitmapPersegi = Bitmap.createBitmap(bitmapAsli, xOffset, yOffset, sisi, sisi)
            val bitmapKecil = Bitmap.createScaledBitmap(bitmapPersegi, 220, 220, true)
            val bitmapBulat = ubahKeLingkaran(bitmapKecil)

            val baos = ByteArrayOutputStream()
            bitmapBulat.compress(Bitmap.CompressFormat.PNG, 100, baos)
            val encodedBase64 = Base64.encodeToString(baos.toByteArray(), Base64.DEFAULT)

            val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
            prefs.edit().putString("foto_profil_$uid", encodedBase64).apply()

            binding.ivFotoProfilBesar.setImageBitmap(bitmapBulat)
            binding.ivFotoProfilBesar.visibility = View.VISIBLE
            binding.tvInisialProfil.visibility = View.GONE
            Toast.makeText(this, "Foto profil berhasil diperbarui!", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Gagal memuat gambar.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun muatFotoProfil(uid: String) {
        val prefs = getSharedPreferences("SakuMahasiswaPrefs", Context.MODE_PRIVATE)
        val encodedBase64 = prefs.getString("foto_profil_$uid", null)
        if (!encodedBase64.isNullOrEmpty()) {
            try {
                val bytes = Base64.decode(encodedBase64, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) {
                    binding.ivFotoProfilBesar.setImageBitmap(bitmap)
                    binding.ivFotoProfilBesar.visibility = View.VISIBLE
                    binding.tvInisialProfil.visibility = View.GONE
                    return
                }
            } catch (_: Exception) {
            }
        }
        binding.ivFotoProfilBesar.visibility = View.GONE
        binding.tvInisialProfil.visibility = View.VISIBLE
    }

    private fun ubahKeLingkaran(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, size, size)

        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bitmap, rect, rect, paint)
        return output
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}