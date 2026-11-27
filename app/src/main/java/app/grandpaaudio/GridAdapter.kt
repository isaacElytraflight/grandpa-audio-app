package app.grandpaaudio

import android.view.ViewGroup
import android.widget.Button
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** One big button in a grid. [wide] items take a whole row (used for actions). */
data class GridItem(
    val text: String,
    val spoken: String = text,
    val wide: Boolean = false,
    val selected: Boolean = false,
    val solid: Boolean = false,
    val onClick: () -> Unit,
)

class GridAdapter(private val items: List<GridItem>) : RecyclerView.Adapter<GridAdapter.Holder>() {
    class Holder(val button: Button) : RecyclerView.ViewHolder(button)

    override fun getItemViewType(position: Int) = if (items[position].solid) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val style = if (viewType == 1) R.style.HugeButton else R.style.BigButton
        val b = Button(android.view.ContextThemeWrapper(parent.context, style), null, 0)
        val res = parent.resources
        b.minHeight = res.getDimensionPixelSize(R.dimen.tap_min)
        b.minimumHeight = b.minHeight
        b.setBackgroundResource(if (viewType == 1) R.drawable.btn_solid else R.drawable.btn_outline)
        b.setTextColor(res.getColor(if (viewType == 1) R.color.black else R.color.white, null))
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, res.getDimension(R.dimen.text_button))
        b.setTypeface(b.typeface, android.graphics.Typeface.BOLD)
        b.isAllCaps = false
        b.stateListAnimator = null
        val pad = (12 * res.displayMetrics.density).toInt()
        b.setPadding(pad, pad, pad, pad)
        val gap = res.getDimensionPixelSize(R.dimen.gap)
        b.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(gap, gap, gap, gap) }
        return Holder(b)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.button.text = item.text
        holder.button.contentDescription = item.spoken
        holder.button.isSelected = item.selected
        holder.button.setOnClickListener { item.onClick() }
    }

    override fun getItemCount() = items.size

    fun spanLookup(spans: Int) = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int) = if (items[position].wide) spans else 1
    }
}
