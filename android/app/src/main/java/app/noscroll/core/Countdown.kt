package app.noscroll.core

/** Instant présent. [elapsed] compte depuis le démarrage : changer l'heure du téléphone ne l'affecte pas. */
data class Now(val wall: Long, val elapsed: Long, val boot: Int)

/** Compte à rebours qui résiste au changement d'heure et survit à un redémarrage. */
data class Countdown(val endWall: Long, val endElapsed: Long, val boot: Int, val duration: Long) {
    fun remaining(now: Now): Long {
        val left = if (now.boot == boot) endElapsed - now.elapsed else endWall - now.wall
        return left.coerceIn(0, duration)
    }

    /** À enregistrer après un redémarrage, pour s'appuyer de nouveau sur [Now.elapsed]. */
    fun anchored(now: Now): Countdown = if (now.boot == boot) this else start(remaining(now), now).copy(duration = duration)

    companion object {
        fun start(duration: Long, now: Now) =
            Countdown(now.wall + duration, now.elapsed + duration, now.boot, duration)
    }
}
