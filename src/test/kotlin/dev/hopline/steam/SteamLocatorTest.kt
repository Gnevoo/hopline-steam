package dev.hopline.steam

import com.sun.jna.Platform
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import dev.hopline.steam.jna.SteamLocator
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Windows calls behind "is Steam running", which SteamLocator otherwise turns into a quiet "no". */
class SteamLocatorTest {
    @Test
    fun `sees whether a process is alive`() {
        assumeTrue(Platform.isWindows())
        val self = ManagementFactory.getRuntimeMXBean().name.substringBefore('@').toInt()
        assertTrue(SteamLocator.windowsProcessAlive(self))
        assertFalse(SteamLocator.windowsProcessAlive(0x7FFFFFFC))
    }

    @Test
    fun `reads the registry`() {
        assumeTrue(Platform.isWindows())
        val key = "SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion"
        assertTrue(Advapi32Util.registryValueExists(WinReg.HKEY_LOCAL_MACHINE, key, "ProductName"))
        assertTrue(Advapi32Util.registryGetStringValue(WinReg.HKEY_LOCAL_MACHINE, key, "ProductName").startsWith("Windows"))
        assertTrue(Advapi32Util.registryGetIntValue(WinReg.HKEY_LOCAL_MACHINE, key, "CurrentMajorVersionNumber") >= 6)
    }

    @Test
    fun `looks for Steam without failing`() {
        SteamLocator.candidates()
        SteamLocator.steamRunning()
    }
}
