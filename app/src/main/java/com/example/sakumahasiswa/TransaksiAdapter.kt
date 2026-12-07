package com.example.sakumahasiswa

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.NumberFormat
import java.util.Locale

class TransaksiAdapter(
    private var daftarTampil: List<Transaksi>,
    private var saldoDisembunyikan: Boolean,
    private val onItemClick: (Transaksi) -> Unit
) : RecyclerView.Adapter<TransaksiAdapter.TransaksiViewHolder>() {

    class TransaksiViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvKategori: TextView = itemView.findViewById(R.id.tvItemKategori)
        val tvKeterangan: TextView = itemView.findViewById(R.id.tvItemKeterangan)
        val tvTanggal: TextView = itemView.findViewById(R.id.tvItemTanggal)
        val tvNominal: TextView = itemView.findViewById(R.id.tvItemNominal)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TransaksiViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_transaksi, parent, false)
        return TransaksiViewHolder(view)
    }

    override fun onBindViewHolder(holder: TransaksiViewHolder, position: Int) {
        val item = daftarTampil[position]
        val kategoriItem = if (item.kategori.isNullOrBlank()) "Umum" else item.kategori

        holder.tvKategori.text = kategoriItem
        holder.tvKeterangan.text = item.keterangan
        holder.tvTanggal.text = item.tanggal

        if (item.tipe == "PEMASUKAN") {
            holder.tvNominal.text = if (saldoDisembunyikan) "+ Rp••••" else "+ ${formatRupiah(item.nominal)}"
            holder.tvNominal.setTextColor(Color.parseColor("#059669"))
        } else {
            holder.tvNominal.text = if (saldoDisembunyikan) "- Rp••••" else "- ${formatRupiah(item.nominal)}"
            holder.tvNominal.setTextColor(Color.parseColor("#DC2626"))
        }

        holder.itemView.setOnClickListener {
            onItemClick(item)
        }
    }

    override fun getItemCount(): Int = daftarTampil.size

    fun perbaruiData(dataBaru: List<Transaksi>, sembunyiSaldo: Boolean) {
        this.daftarTampil = dataBaru
        this.saldoDisembunyikan = sembunyiSaldo
        notifyDataSetChanged()
    }

    private fun formatRupiah(angka: Long): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(angka).replace(",00", "")
    }
}