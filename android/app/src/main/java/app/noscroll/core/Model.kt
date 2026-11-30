package app.noscroll.core

/** Ce qu'on bloque dans une application. */
enum class Mode {
    OFF,

    /** Flux de vidéos bloqué ; une vidéo reçue en message reste lisible, sans passer à la suivante. */
    SCROLL,

    /** Flux bloqué, et vidéos reçues en message aussi. */
    SCROLL_AND_MESSAGES,
}

enum class TargetApp(val packages: Set<String>, val hasMessages: Boolean) {
    INSTAGRAM(setOf("com.instagram.android"), hasMessages = true),
    TIKTOK(setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), hasMessages = true),

    /** Pas de messagerie dans YouTube. */
    YOUTUBE(setOf("com.google.android.youtube"), hasMessages = false);

    companion object {
        fun of(packageName: CharSequence?): TargetApp? =
            packageName?.toString()?.let { p -> entries.firstOrNull { p in it.packages } }
    }
}

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/** Copie minimale d'un élément affiché. Aucun texte n'est lu. */
class UiNode(
    val id: String? = null,
    val cls: String = "",
    val box: Box,
    val visible: Boolean = true,
    val scrollable: Boolean = false,
    val editable: Boolean = false,
    val children: List<UiNode> = emptyList(),
) {
    /** Parcours des éléments visibles. */
    fun walk(): Sequence<UiNode> = sequence {
        if (visible) {
            yield(this@UiNode)
            for (c in children) yieldAll(c.walk())
        }
    }
}

sealed interface Screen {
    /** Lecteur vertical de vidéos courtes ; [box] est la zone à couvrir. */
    data class Viewer(val box: Box) : Screen
    data object Conversation : Screen
    data object Other : Screen
}
