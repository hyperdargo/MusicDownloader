package com.hyperdargo.musicdownloader.player

/**
 * Session extras the service uses to tell the UI about a skipped track. MediaController
 * does not forward Player.Listener.onPlayerError, so the service publishes the reason here.
 */
internal object PlayerExtras {
    const val ERROR_SEQ = "com.hyperdargo.musicdownloader.error_seq"
    const val ERROR_TITLE = "com.hyperdargo.musicdownloader.error_title"
    const val ERROR_SKIPPED = "com.hyperdargo.musicdownloader.error_skipped"
}
