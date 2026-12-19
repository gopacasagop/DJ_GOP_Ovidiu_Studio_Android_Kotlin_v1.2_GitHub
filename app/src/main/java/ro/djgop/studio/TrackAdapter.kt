package ro.djgop.studio

import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class TrackAdapter(
    private val onFav: (TrackItem) -> Unit,
    private val onCue: (TrackItem) -> Unit,
    private val onQueue: (TrackItem) -> Unit,
    private val onP1: (TrackItem) -> Unit,
    private val onP2: (TrackItem) -> Unit,
    private val onDelete: (TrackItem) -> Unit,
    private val isJingleMode: Boolean = false
) : RecyclerView.Adapter<TrackAdapter.VH>() {

    var items: List<TrackItem> = emptyList()
    var p1Uri: String = ""
    var p2Uri: String = ""
    var cueUri: String = ""
    var queueSet: Map<String, Int> = emptyMap()

    class VH(
        val root: LinearLayout,
        val txtFav: TextView,
        val txtIdx: TextView,
        val txtTitle: TextView,
        val btnCue: TextView,
        val btnQueue: TextView,
        val btnP1: TextView,
        val btnP2: TextView,
        val btnDel: TextView
    ) : RecyclerView.ViewHolder(root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
            setPadding(dp(6), dp(2), dp(6), dp(2))
        }

        fun chip(text: String, colorHex: String, wDp: Int): TextView = TextView(ctx).apply {
            this.text = text
            textSize = 11f
            setTextColor(Color.parseColor(colorHex))
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn)
            layoutParams = LinearLayout.LayoutParams(dp(wDp), dp(30)).apply { marginStart = dp(3) }
        }

        val txtFav = TextView(ctx).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#FBBF24"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(32))
            visibility = if (isJingleMode) View.GONE else View.VISIBLE
        }
        val txtIdx = TextView(ctx).apply {
            textSize = 10f
            setTextColor(Color.parseColor("#64748B"))
            layoutParams = LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val txtTitle = TextView(ctx).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#F1F5F9"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) }
        }
        val btnCue = chip("🎧", "#FCD34D", 32).apply { visibility = if (isJingleMode) View.GONE else View.VISIBLE }
        val btnQueue = chip("⏭+", "#FDE68A", 34)
        val btnP1 = chip(if (isJingleMode) "⚡" else "P1", if (isJingleMode) "#FBBF24" else "#22D3EE", 34)
        val btnP2 = chip("P2", "#FB923C", 34).apply { visibility = if (isJingleMode) View.GONE else View.VISIBLE }
        val btnDel = chip("✕", "#FDA4AF", 30)

        root.addView(txtFav); root.addView(txtIdx); root.addView(txtTitle)
        root.addView(btnCue); root.addView(btnQueue); root.addView(btnP1); root.addView(btnP2); root.addView(btnDel)
        return VH(root, txtFav, txtIdx, txtTitle, btnCue, btnQueue, btnP1, btnP2, btnDel)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = items[position]
        h.txtFav.text = if (item.isFavorite) "★" else "☆"
        h.txtIdx.text = if (isJingleMode) "J${position + 1}" else String.format("%02d", position + 1)
        h.txtTitle.text = item.title
        h.btnCue.text = if (item.uri == cueUri && cueUri.isNotEmpty()) "⏹" else "🎧"
        val qPos = queueSet[item.uri]
        h.btnQueue.text = if (qPos != null) "#${qPos + 1}" else "⏭+"

        val bg = when {
            item.uri == cueUri && cueUri.isNotEmpty() -> Color.parseColor("#AA382B10")
            item.uri == p1Uri && p1Uri.isNotEmpty() -> Color.parseColor("#AA123042")
            item.uri == p2Uri && p2Uri.isNotEmpty() -> Color.parseColor("#AA3B2114")
            position % 2 == 0 -> Color.parseColor("#330F172A")
            else -> Color.TRANSPARENT
        }
        h.root.setBackgroundColor(bg)

        h.txtFav.setOnClickListener { onFav(item) }
        h.btnCue.setOnClickListener { onCue(item) }
        h.btnQueue.setOnClickListener { onQueue(item) }
        h.btnP1.setOnClickListener { onP1(item) }
        h.btnP2.setOnClickListener { onP2(item) }
        h.btnDel.setOnClickListener { onDelete(item) }
        h.txtTitle.setOnClickListener { onP1(item) }
    }
}
