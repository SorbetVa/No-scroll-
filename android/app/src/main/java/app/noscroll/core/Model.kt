package app.noscroll.core

/** Réglages d'une application. */
data class Rules(
    val blocked: Boolean,
    /** La première vidéo ouverte reste visible, sans pouvoir passer à la suivante. */
    val allowFirst: Boolean = false,
    /** Une vidéo reçue en message reste visible, sans pouvoir passer à la suivante. */
    val allowReceived: Boolean = false,
)

enum class TargetApp(val packages: Set<String>, val hasMessages: Boolean) {
    INSTAGRAM(setOf("com.instagram.android"), hasMessages = true),
    TIKTOK(setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), hasMessages = true),
    YOUTUBE(setOf("com.google.android.youtube"), hasMessages = false),

    /** Les messages de Facebook sont dans Messenger, une autre application. */
    FACEBOOK(setOf("com.facebook.katana"), hasMessages = false);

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
    /** Hauteur réelle, y compris la partie hors de l'écran. */
    val fullHeight: Int = box.height,
    val visible: Boolean = true,
    val scrollable: Boolean = false,
    val editable: Boolean = false,
    val clickable: Boolean = false,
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

/** Écran à analyser. [byId] est rapide, [tree] recopie tout l'écran : à éviter quand on peut. */
interface ScreenView {
    val box: Box
    fun byId(id: String): List<UiNode>
    val tree: UiNode

    /** Chercher un panneau (commentaires) ouvert par-dessus le lecteur, quitte à utiliser [tree]. */
    val deep: Boolean get() = false
}

sealed interface Screen {
    /** Lecteur vertical de vidéos courtes ; [box] est la zone à couvrir. [sheet] : commentaires ouverts par-dessus. */
    data class Viewer(val box: Box, val sheet: Boolean = false, val home: Boolean = false) : Screen
    data object Conversation : Screen
    data object Other : Screen
}

sealed interface Action {
    data object Nothing : Action

    /** Couvrir entièrement la vidéo. */
    data class Veil(val box: Box, val home: Boolean = false) : Action

    /** Laisser voir la vidéo mais intercepter les glissements. */
    data class Shield(val box: Box) : Action
}
