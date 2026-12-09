package dev.nivsetu

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.ArrayDeque

interface Transport { fun update(s: PadState); fun close() }

// UI posts state; a single worker owns IO. Digital transitions are queued; analog state coalesces.
class StatePump(private val send: (PadState) -> Unit, private val error: (String) -> Unit,
                periodMs: Long = 4, private val idleEvery: Int = 12) {
    private val lock = Any()
    private val latest = AtomicReference(PadState.NEUTRAL)
    private val edges = ArrayDeque<PadState>()
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val queued = AtomicBoolean(false)
    @Volatile private var closed = false
    private var lastSent = PadState.NEUTRAL
    private var idle = idleEvery
    init { worker.scheduleWithFixedDelay({ tick() },0,periodMs,TimeUnit.MILLISECONDS) }
    fun update(s: PadState) {
        if (closed) return
        val edge = synchronized(lock) {
            val old = latest.getAndSet(s)
            val changed = s.edgesDiffer(old)
            if (changed) { if (edges.size >= 128) edges.clear(); edges.addLast(s) }
            changed
        }
        if (edge && queued.compareAndSet(false,true)) {
            try { worker.execute { queued.set(false); tick() } } catch (_: java.util.concurrent.RejectedExecutionException) { queued.set(false) }
        }
    }
    private fun tick() {
        if (closed) return
        try {
            val batch = synchronized(lock) { val b = edges.toList(); edges.clear(); b to latest.get() }
            for (s in batch.first) { send(s); lastSent = s }
            val current = batch.second
            if (current != lastSent || current != PadState.NEUTRAL || ++idle >= idleEvery) {
                send(current); lastSent = current; idle = 0
            }
        } catch (e: Exception) { error(e.message ?: "Transport error") }
    }
    fun close(after: () -> Unit = {}) {
        if (closed) return
        closed = true
        worker.execute { try { repeat(3) { send(PadState.NEUTRAL) } } catch (_: Exception) {} finally { after() } }
        worker.shutdown()
    }
}

class UdpTransport(host: String, key: ByteArray, private val status: (String) -> Unit) : Transport {
    private val socket = DatagramSocket()
    private val session = SecureRandom().nextLong()
    private val mac = Protocol.mac(key)
    private var seq = 0
    private var lastEcho = 0L
    private var lastStatus = 0L
    private val sent = LongArray(256)
    private val ids = IntArray(256)
    private val echo = ByteArray(48)
    private val echoPacket = DatagramPacket(echo,echo.size)
    private val pump: StatePump
    init {
        // Construct on a background thread (Activity does this).
        try { socket.connect(InetAddress.getByName(host),Protocol.PORT); socket.soTimeout = 1 }
        catch(e: Exception) { socket.close(); throw e }
        pump = StatePump(::send, { status("UDP: $it") })
    }
    private fun send(s: PadState) {
        val n = ++seq; val bytes = Protocol.encode(s,session,n,mac); val i = n and 255
        ids[i] = n; sent[i] = System.nanoTime(); socket.send(DatagramPacket(bytes,bytes.size))
        // Echo is the identical authenticated state packet; verify session/tag and match outstanding ID.
        var rtt = -1.0
        for (attempt in 0 until 8) {
            try {
                echoPacket.length = echo.size; socket.receive(echoPacket)
                if (echoPacket.length == Protocol.SIZE) {
                    val b = java.nio.ByteBuffer.wrap(echo).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    if (b.getInt(0)==0x3156494e && b.getLong(4)==session) {
                        mac.update(echo,0,32); val tag = mac.doFinal().copyOf(16)
                        if (java.security.MessageDigest.isEqual(tag,echo.copyOfRange(32,48))) {
                            val e = b.getInt(12); val j=e and 255
                            if (ids[j]==e && sent[j]!=0L) { rtt=(System.nanoTime()-sent[j])/1e6; sent[j]=0; lastEcho=System.nanoTime() }
                        }
                    }
                }
            } catch (_: java.net.SocketTimeoutException) { break }
        }
        val now=System.nanoTime()
        if (now-lastStatus>500_000_000L) {
            lastStatus=now
            status(if(lastEcho==0L || now-lastEcho>1_000_000_000L) "UDP · waiting for receiver" else if(rtt>=0) "UDP · %.1f ms RTT".format(rtt) else "UDP · connected")
        }
    }
    override fun update(s: PadState) = pump.update(s)
    override fun close() = pump.close { socket.close() }
}
