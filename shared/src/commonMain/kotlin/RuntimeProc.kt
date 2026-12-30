package droidmony

/** Parses /proc/<pid>/cmdline for both guest ("msh") and app-spawned (".../libmsh.so") runtime processes. */
object RuntimeProc {
    fun isRuntimeArgv0(arg0: String): Boolean =
        arg0 == "msh" || arg0 == "libmsh.so" || arg0.endsWith("/libmsh.so")

    fun isRuntime(cmdline: String): Boolean {
        val end = cmdline.indexOf('\u0000')
        return end > 0 && isRuntimeArgv0(cmdline.substring(0, end))
    }

    /** Reads the NUL-delimited token at [index], trimming trailing NULs to match Java String.split("\0") semantics. */
    private fun argAt(cmdline: String, index: Int): String? {
        var len = cmdline.length
        while (len > 0 && cmdline[len - 1] == '\u0000') len--
        if (len == 0) return null
        var start = 0
        var cur = 0
        while (cur < index) {
            val sep = cmdline.indexOf('\u0000', start)
            if (sep < 0 || sep >= len) return null
            start = sep + 1
            cur++
        }
        val sep = cmdline.indexOf('\u0000', start)
        val end = if (sep < 0 || sep > len) len else sep
        return cmdline.substring(start, end)
    }

    /** Guest programs (excluding "-d" helper and "-b" binder dump) carry at least [argv0, root, program, guestArgv0]. */
    fun isGuest(cmdline: String): Boolean {
        val arg0 = argAt(cmdline, 0) ?: return false
        if (!isRuntimeArgv0(arg0)) return false
        val arg1 = argAt(cmdline, 1) ?: return false
        if (arg1.isEmpty() || arg1 == "-d" || arg1 == "-b") return false
        val arg2 = argAt(cmdline, 2) ?: return false
        val arg3 = argAt(cmdline, 3) ?: return false
        return arg2.isNotEmpty() && arg3.isNotEmpty()
    }

    /** Strips any combination of runtime prefixes (T<digits>:, +, !, 1) before the absolute root path without Regex. */
    private fun stripRootPrefixes(arg: String): String {
        var i = 0
        val n = arg.length
        while (i < n && arg[i] != '/') {
            when (arg[i]) {
                '+', '!', '1' -> i++
                'T' -> {
                    var j = i + 1
                    while (j < n && arg[j] in '0'..'9') j++
                    if (j > i + 1 && j < n && arg[j] == ':') i = j + 1 else break
                }
                else -> break
            }
        }
        return arg.substring(i)
    }

    /** Returns the container id from a NUL-separated /proc/<pid>/cmdline, or null if unrelated or invalid. */
    fun containerId(cmdline: String): String? {
        if (!isRuntime(cmdline)) return null
        val arg1 = argAt(cmdline, 1) ?: return null
        val raw = if (arg1 == "-d" || arg1 == "-b") argAt(cmdline, 2) ?: return null else arg1
        val path = stripRootPrefixes(raw)
        if (!path.startsWith("/") || !path.endsWith("/root")) return null
        val withoutRoot = path.substring(0, path.length - 5)
        val slash = withoutRoot.lastIndexOf('/')
        if (slash < 0 || slash + 1 >= withoutRoot.length) return null
        val id = withoutRoot.substring(slash + 1)
        return id.takeIf { Fleet.valid(it) }
    }
}
