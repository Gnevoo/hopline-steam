package dev.hopline.steam

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertNotNull

/**
 * Latency and throughput of the Steam path, host and guest in one process (Steam P2P to our own
 * account). The "server" sends [BULK_BYTES] in 16 KiB frames, like a join's chunk burst, and echoes
 * the guest's 8-byte pings in between; the guest measures how long pings wait behind the burst.
 * Runs only with HOPLINE_STEAM_BENCH=1 and Steam running. Numbers go to stdout.
 */
class SteamBenchTest {
    private companion object {
        val BULK_BYTES = (System.getenv("HOPLINE_STEAM_BENCH_BULK_MB")?.toIntOrNull() ?: 8) * 1024 * 1024 + FRAME_MIN
        const val FRAME_MIN = 16 * 1024
        const val FRAME = 16 * 1024
        const val TYPE_BULK = 0
        const val TYPE_PONG = 1
        const val IDLE_PINGS = 200
    }

    @Test
    fun `steam path latency under a chunk burst`() {
        if (System.getenv("HOPLINE_STEAM_BENCH") != "1") return
        // "rateKB:bufferKB[:on|off];..." — each run opens Steam afresh with those settings.
        val configs = (System.getenv("HOPLINE_STEAM_BENCH_CONFIGS") ?: "2048:1024").split(';').filter { it.isNotBlank() }
        for (cfg in configs) {
            val (rate, buf, timer) = (cfg.split(':') + "on").take(3)
            System.setProperty("hopline.steam.rate", rate)
            System.setProperty("hopline.steam.sendBufferKb", buf)
            System.setProperty("hopline.steam.timer", timer)
            println("BENCH config rate=${SteamService.sendRateBytes() / 1024} KB/s buffer=$buf KB timer1ms=$timer")
            runOnce()
            Thread.sleep(3_000) // the pipe closes 1.5 s after the last user
        }
    }

    private fun runOnce() {
        ServerSocket(0, 4, LOOPBACK_V4).use { lan ->
            thread(isDaemon = true) { runCatching { lan.accept().use(::serve) } }
            if (System.getenv("HOPLINE_STEAM_BENCH_DIRECT") == "1") {
                Socket(LOOPBACK_V4, lan.localPort).use(::measure)
                return
            }
            val host = assertNotNull(SteamTransportProvider.startHosting(lan.localPort))
            run {
                val d = LongArray(100) { val t = System.nanoTime(); java.util.concurrent.locks.LockSupport.parkNanos(500_000); System.nanoTime() - t }.sorted()
                println("BENCH park(0.5ms) in this JVM: p50=%.2f ms p95=%.2f ms".format(d[50] / 1e6, d[95] / 1e6))
            }
            try {
                val tunnel = assertNotNull(SteamTransportProvider.connect(host.addresses().single(), 20_000) { false })
                tunnel.use { Socket(LOOPBACK_V4, tunnel.localPort).use(::measure) }
            } finally {
                host.close()
            }
        }
    }

    /** Server side: bulk frames and pong frames on one ordered stream. */
    private fun serve(s: Socket) {
        s.tcpNoDelay = true
        val out = DataOutputStream(s.getOutputStream().buffered(64 * 1024))
        val lock = Any()
        val input = DataInputStream(s.getInputStream())
        input.readByte() // the guest says "go"
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val t = input.readLong()
                    synchronized(lock) { out.writeByte(TYPE_PONG); out.writeInt(8); out.writeLong(t); out.flush() }
                }
            }
        }
        val payload = ByteArray(FRAME)
        var sent = 0
        while (sent < BULK_BYTES) {
            synchronized(lock) { out.writeByte(TYPE_BULK); out.writeInt(FRAME); out.write(payload); out.flush() }
            sent += FRAME
        }
        Thread.sleep(60_000)
    }

    private fun measure(s: Socket) {
        s.tcpNoDelay = true
        s.soTimeout = 60_000
        val out = DataOutputStream(s.getOutputStream())
        val input = DataInputStream(s.getInputStream())
        val burstRtts = mutableListOf<Double>()
        val idleRtts = mutableListOf<Double>()
        val bulkDone = java.util.concurrent.atomic.AtomicBoolean(false)
        out.writeByte(1); out.flush()
        val start = System.nanoTime()
        val pinger = thread(isDaemon = true) {
            runCatching {
                while (!bulkDone.get()) {
                    synchronized(out) { out.writeLong(System.nanoTime()); out.flush() }
                    Thread.sleep(20)
                }
            }
        }
        var bulk = 0L
        var bulkEnd = 0L
        var idleSent = 0
        val idleStamps = HashSet<Long>()
        fun sendIdle() { val t = System.nanoTime(); idleStamps += t; out.writeLong(t); out.flush(); idleSent++ }
        val buf = ByteArray(FRAME)
        while (idleRtts.size < IDLE_PINGS) {
            val type = input.readByte().toInt()
            val len = input.readInt()
            if (type == TYPE_BULK) {
                input.readFully(buf, 0, len)
                bulk += len
                if (bulk >= BULK_BYTES && bulkEnd == 0L) {
                    bulkEnd = System.nanoTime()
                    bulkDone.set(true)
                    pinger.join()
                    sendIdle()
                }
            } else {
                val stamp = input.readLong()
                val rtt = (System.nanoTime() - stamp) / 1e6
                if (!idleStamps.remove(stamp)) {
                    burstRtts += rtt // a ping sent during the burst, even if its pong arrives after it
                } else {
                    idleRtts += rtt
                    if (idleSent < IDLE_PINGS) { Thread.sleep(20); sendIdle() }
                }
            }
        }
        val secs = (bulkEnd - start) / 1e9
        fun stats(l: List<Double>): String {
            if (l.isEmpty()) return "n=0"
            val s = l.sorted()
            return "n=%d p50=%.1f ms p95=%.1f ms max=%.1f ms".format(s.size, s[s.size / 2], s[(s.size * 95) / 100], s.last())
        }
        println("BENCH burst: %.1f MB in %.2f s = %.2f MB/s".format(BULK_BYTES / 1048576.0, secs, BULK_BYTES / 1048576.0 / secs))
        println("BENCH ping during burst: ${stats(burstRtts)}")
        println("BENCH ping idle: ${stats(idleRtts)}")
    }
}
