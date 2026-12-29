package app.laz.core

/** JNI-мост к liblaz.so (Go: Xray-core + Hysteria 2). Все строки — байты UTF-8. */
object Native {
    @JvmStatic external fun init(dir: ByteArray)
    @JvmStatic external fun version(): ByteArray
    @JvmStatic external fun start(config: ByteArray, tunFd: Int): ByteArray
    @JvmStatic external fun stop()
    @JvmStatic external fun validate(config: ByteArray): ByteArray
    @JvmStatic external fun stats(): ByteArray
    @JvmStatic external fun logs(since: Long): ByteArray
    @JvmStatic external fun logLevel(level: Int)
    @JvmStatic external fun geoCodes(file: ByteArray): ByteArray
    @JvmStatic external fun pingOpen(request: ByteArray): Long
    @JvmStatic external fun pingNext(id: Long): ByteArray?
    @JvmStatic external fun pingClose(id: Long)
    @JvmStatic external fun fetch(request: ByteArray): ByteArray
}
