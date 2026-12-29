import app.laz.core.*
import app.laz.data.*
import kotlinx.coroutines.*
import java.io.File
fun conns(): Int { val me = ProcessHandle.current().pid(); return ProcessBuilder("sh", "-c", "ss -tnp state established | grep -E ':(7003|7004|7002) ' | grep -c pid=$me,").start().inputStream.bufferedReader().readText().trim().toInt() }
fun main() = runBlocking { Core.load(File("/home/user/laz/app/assets"), "/var/tmp/tc/host/liblaz.so"); val sv = Sub.parse(File("/var/tmp/w/test/links.txt").readText(), emptyMap(), "g").servers.subList(1, 4); val st = Settings()
    repeat(5) { k -> val many = (0 until 90).map { sv[it % 3].copy(id = "$k-$it") }; var ok = 0; Core.ping(PingRequest(many.map { PingItem(it.id, Config.ping(it, st, null)) }, st.pingUrl, "", 4000, 32)).collect { l -> ok += l.count { it.t == "ok" } }; delay(1200); println("заход ${k + 1}: живых $ok из 90, открытых соединений осталось ${conns()}, память ${File("/proc/self/statm").readText().split(' ')[1].toLong() * 4 / 1024} МБ") }; System.exit(0) }
