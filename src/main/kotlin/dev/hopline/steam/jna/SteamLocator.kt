package dev.hopline.steam.jna

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.ptr.IntByReference
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Finds the Steam client library the player already has installed and says whether Steam is
 * running. Nothing here loads Steam code. `Native.loadLibrary` instead of `Native.load`: the JNA of
 * Minecraft 1.12.2 and 1.16.5 (4.4.0) only has the first, and newer ones keep it.
 */
internal object SteamLocator {
    private const val STEAM_KEY = "Software\\Valve\\Steam"
    private const val ACTIVE_PROCESS_KEY = "Software\\Valve\\Steam\\ActiveProcess"

    /** The client library's path, or null when Steam is not installed where we look. */
    fun clientLibrary(): Path? = candidates().firstOrNull { Files.isRegularFile(it) }

    /** Where the client library may be, most likely first. */
    fun candidates(): List<Path> {
        val home = System.getProperty("user.home") ?: ""
        return when {
            Platform.isWindows() -> buildList {
                regString(ACTIVE_PROCESS_KEY, "SteamClientDll64")?.let { add(Paths.get(it)) }
                regString(STEAM_KEY, "SteamPath")?.let { add(Paths.get(it, "steamclient64.dll")) }
                add(Paths.get("C:\\Program Files (x86)\\Steam\\steamclient64.dll"))
            }
            Platform.isMac() -> listOf(
                Paths.get(home, "Library/Application Support/Steam/Steam.AppBundle/Steam/Contents/MacOS/steamclient.dylib"),
            )
            else -> listOf(
                Paths.get(home, ".steam/sdk64/steamclient.so"),
                Paths.get(home, ".steam/steam/linux64/steamclient.so"),
                Paths.get(home, ".local/share/Steam/linux64/steamclient.so"),
                Paths.get(home, ".var/app/com.valvesoftware.Steam/.local/share/Steam/linux64/steamclient.so"),
            )
        }
    }

    /**
     * Whether a Steam client process is running. Windows: the pid Steam writes to the registry is
     * alive; Linux: `~/.steam/steam.pid` names a live process; macOS: assumed (a failed connect says
     * otherwise).
     */
    fun steamRunning(): Boolean = try {
        when {
            Platform.isWindows() -> {
                val pid = runCatching {
                    Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, ACTIVE_PROCESS_KEY, "pid")
                }.getOrDefault(0)
                pid != 0 && windowsProcessAlive(pid)
            }
            Platform.isLinux() -> {
                val pidFile = File(System.getProperty("user.home"), ".steam/steam.pid")
                val pid = pidFile.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull()
                pid != null && File("/proc/$pid").isDirectory
            }
            else -> true
        }
    } catch (_: Throwable) {
        false
    }

    private fun regString(key: String, value: String): String? = try {
        if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, value)) {
            Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, key, value)?.takeIf { it.isNotBlank() }
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }

    private interface Kernel32Env : Library {
        fun SetEnvironmentVariableW(name: CharArray, value: CharArray): Boolean
        fun SetDllDirectoryW(path: CharArray?): Boolean
    }

    private interface Kernel32Process : Library {
        fun OpenProcess(access: Int, inherit: Boolean, pid: Int): Pointer?
        fun GetExitCodeProcess(process: Pointer, exitCode: IntByReference): Boolean
        fun CloseHandle(handle: Pointer): Boolean
    }

    private const val PROCESS_QUERY_LIMITED_INFORMATION = 0x1000
    private const val STILL_ACTIVE = 259

    /** What `ProcessHandle` does, which Java 8 lacks. */
    internal fun windowsProcessAlive(pid: Int): Boolean {
        val k32 = Native.loadLibrary("kernel32", Kernel32Process::class.java)
        val process = k32.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) ?: return false
        try {
            val exitCode = IntByReference()
            return k32.GetExitCodeProcess(process, exitCode) && exitCode.value == STILL_ACTIVE
        } finally {
            k32.CloseHandle(process)
        }
    }

    private interface LibcEnv : Library {
        fun setenv(name: String, value: String, overwrite: Int): Int
    }

    private fun wide(s: String): CharArray = (s + '\u0000').toCharArray()

    /**
     * What `SteamAPI_Init` does before it connects: the client library reads the app id from the
     * process environment. Java's own environment is a copy, so this writes the native one.
     */
    fun setAppIdEnvironment(appId: Int) {
        val id = appId.toString()
        if (Platform.isWindows()) {
            val k32 = Native.loadLibrary("kernel32", Kernel32Env::class.java)
            k32.SetEnvironmentVariableW(wide("SteamAppId"), wide(id))
            k32.SetEnvironmentVariableW(wide("SteamGameId"), wide(id))
        } else {
            val libc = Native.loadLibrary("c", LibcEnv::class.java)
            libc.setenv("SteamAppId", id, 1)
            libc.setenv("SteamGameId", id, 1)
        }
    }

    /** Windows: the client library loads its own DLLs (tier0, vstdlib) from Steam's folder. */
    fun addLibraryFolder(dir: Path) {
        if (!Platform.isWindows()) return
        runCatching { Native.loadLibrary("kernel32", Kernel32Env::class.java).SetDllDirectoryW(wide(dir.toString())) }
    }

    private interface WinMM : Library {
        fun timeBeginPeriod(period: Int): Int
        fun timeEndPeriod(period: Int): Int
    }

    /**
     * Windows: 1 ms timer resolution on (true) or back to the default (false). By default a park of
     * 0.5 ms sleeps a whole 15.6 ms tick, and every idle wake-up of a bridge thread costs that much
     * latency. Calls must be paired.
     */
    fun highResolutionTimer(on: Boolean) {
        if (!Platform.isWindows()) return
        runCatching {
            val winmm = Native.loadLibrary("winmm", WinMM::class.java)
            if (on) winmm.timeBeginPeriod(1) else winmm.timeEndPeriod(1)
        }
    }

    /** Puts the default DLL search order back once the client library is loaded. */
    fun resetLibraryFolder() {
        if (!Platform.isWindows()) return
        runCatching { Native.loadLibrary("kernel32", Kernel32Env::class.java).SetDllDirectoryW(null) }
    }
}
