package dev.hopline.steam

import kotlin.math.max
import kotlin.math.min

/**
 * Keeps one connection's fixed Steam send rate from overrunning a slow uplink. Steam does no
 * bandwidth estimation (the rate is whatever SendRateMin/Max say), so too high a rate on a slow link
 * just loses packets and retransmits. Fed every few seconds with the connection's real-time status:
 *
 * - loss: either side's quality below [MIN_QUALITY] (more than 3% of packets lost), or
 * - backlog: the reliable queue grew twice in a row while Steam sent below 80% of the rate (the link
 *   cannot carry what we ask; a queue that grows while sending at full rate is only a burst)
 *
 * lowers the rate by 30%, down to [floor]; a clean interval raises it by 10%, up to [cap].
 */
internal class SendRateGuard(private val cap: Int, floor: Int = DEFAULT_FLOOR) {
    private val floor = min(floor, cap)

    /** The rate in bytes per second to use now. */
    var rate: Int = cap
        private set

    private var lastQueued = -1
    private var growing = 0

    /** Why the last change happened, for the log. */
    var lastReason: String = ""
        private set

    /**
     * Takes one status sample; returns the new rate when it changed, else null. Quality is 0..1, or
     * negative when Steam has not measured it yet (ignored).
     */
    fun update(qualityLocal: Float, qualityRemote: Float, queuedBytes: Int, outBytesPerSec: Float): Int? {
        val lossy = qualityLocal in 0f..MIN_QUALITY || qualityRemote in 0f..MIN_QUALITY
        growing = if (lastQueued >= 0 && queuedBytes > lastQueued && queuedBytes > MIN_BACKLOG_BYTES) growing + 1 else 0
        lastQueued = queuedBytes
        val linkBound = growing >= 2 && outBytesPerSec < rate * 0.8f
        val next = when {
            lossy -> {
                lastReason = "packet loss (quality %.0f%%/%.0f%%)".format(qualityLocal * 100, qualityRemote * 100)
                max(floor, (rate * 0.7).toInt())
            }
            linkBound -> {
                lastReason = "queue growing at %.0f KB/s".format(outBytesPerSec / 1024)
                growing = 0
                max(floor, (rate * 0.7).toInt())
            }
            else -> {
                lastReason = "clean"
                min(cap, max(rate + 1, (rate * 1.1).toInt()))
            }
        }
        if (next == rate) return null
        rate = next
        return next
    }

    companion object {
        const val DEFAULT_FLOOR = 256 * 1024
        const val MIN_QUALITY = 0.97f
        const val MIN_BACKLOG_BYTES = 64 * 1024
    }
}
