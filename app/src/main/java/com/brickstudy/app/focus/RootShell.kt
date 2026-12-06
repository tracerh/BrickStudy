package com.brickstudy.app.focus

import java.util.concurrent.TimeUnit

/** 通过 su 执行命令。Magisk / KernelSU / APatch 都兼容。所有方法都要在后台线程调用。 */
object RootShell {
    data class Result(val code: Int, val out: String) {
        val ok: Boolean get() = code == 0
    }

    @Volatile private var cachedRoot: Boolean? = null

    fun isRooted(force: Boolean = false): Boolean {
        if (!force) cachedRoot?.let { return it }
        val r = run("id -u", timeoutSec = 12)
        val ok = r.ok && r.out.lineSequence().any { it.trim() == "0" }
        cachedRoot = if (ok) true else null
        return ok
    }

    /** 在同一个 su 会话里依次执行多条命令；返回最后一条命令的退出码和全部输出 */
    fun run(vararg commands: String, timeoutSec: Long = 60): Result = run(commands.toList(), timeoutSec)

    fun run(commands: List<String>, timeoutSec: Long = 60): Result {
        return try {
            val p = ProcessBuilder("su").redirectErrorStream(true).start()
            val sb = StringBuilder()
            val reader = Thread {
                runCatching {
                    p.inputStream.bufferedReader().forEachLine { sb.appendLine(it) }
                }
            }.apply { isDaemon = true; start() }
            p.outputStream.bufferedWriter().use { w ->
                commands.forEach { w.write(it); w.write("\n") }
                w.write("exit\n")
                w.flush()
            }
            val finished = p.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                p.destroy()
                return Result(-1, "timeout\n$sb")
            }
            reader.join(1500)
            Result(p.exitValue(), sb.toString())
        } catch (e: Exception) {
            Result(-1, e.message ?: e.javaClass.simpleName)
        }
    }

    /** 给 shell 参数加单引号 */
    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
