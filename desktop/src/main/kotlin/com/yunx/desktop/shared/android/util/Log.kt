/*
 * Minimal stand-in for android.util.Log so that the shared pure-JVM sources
 * (the magnet package) can be compiled without the Android SDK on desktop.
 */

package android.util

object Log {
    @JvmStatic
    fun v(tag: String?, msg: String?): Int = print('V', tag, msg, null)

    @JvmStatic
    fun d(tag: String?, msg: String?): Int = print('D', tag, msg, null)

    @JvmStatic
    fun i(tag: String?, msg: String?): Int = print('I', tag, msg, null)

    @JvmStatic
    fun w(tag: String?, msg: String?): Int = print('W', tag, msg, null)

    @JvmStatic
    fun w(tag: String?, msg: String?, tr: Throwable?): Int = print('W', tag, msg, tr)

    @JvmStatic
    fun e(tag: String?, msg: String?): Int = print('E', tag, msg, null)

    @JvmStatic
    fun e(tag: String?, msg: String?, tr: Throwable?): Int = print('E', tag, msg, tr)

    private fun print(level: Char, tag: String?, msg: String?, tr: Throwable?): Int {
        val line = "[$level] $tag: ${msg.orEmpty()}"
        if (tr != null) System.err.println("$line -> ${tr.message}") else System.err.println(line)
        return 0
    }
}
