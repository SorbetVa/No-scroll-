package app.noscroll.fixture

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ListView
import android.widget.TextView

/** Reproduit la structure de trois écrans : home, thread (conversation) et reels. */
class FixtureActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    private fun show(intent: Intent) {
        val content = when (intent.getStringExtra("screen")) {
            "reels" -> pager()
            "thread" -> label("conversation").apply { id = R.id.message_list }
            else -> label("home")
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(content, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            addView(label("tabs").apply { id = R.id.tab_bar }, LayoutParams(LayoutParams.MATCH_PARENT, (56 * resources.displayMetrics.density).toInt()))
        })
    }

    private fun label(value: String) = TextView(this).apply { text = value }

    private fun pager() = ListView(this).apply {
        id = R.id.clips_viewer_view_pager
        adapter = object : BaseAdapter() {
            override fun getCount() = 20
            override fun getItem(position: Int): Any = position
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, old: View?, parent: ViewGroup): View =
                label("video $position").apply { minHeight = parent.height }
        }
    }
}
