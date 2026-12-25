package io.github.beyondwin.fixthis.cli

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeInitialDeviceTest {
    @Test
    fun androidSerialSeedsTheBridgeOnlyWhenSpecified() {
        fun initial(value: String) = BridgeClient(adb = Adb.fromEnvironment("adb", mapOf("ANDROID_SERIAL" to value))).selectedDeviceSerial()
        assertEquals("phone", initial(" phone "))
        assertEquals(null, initial("  "))
        assertEquals(null, BridgeClient(adb = Adb.fromEnvironment("adb", emptyMap())).selectedDeviceSerial())
    }

    @Test
    fun selectedPhoneSurvivesAnEmulatorJoiningAndCanBeChangedExplicitly() {
        val launches = mutableListOf<List<String>>()
        val runner = AdbCommandRunner { command ->
            if (command.contains("devices")) {
                AdbResult(0, "List of devices attached\nphone\tdevice\nemulator-5554\tdevice\n", "")
            } else {
                launches.add(command)
                AdbResult(0, "", "")
            }
        }
        val client = BridgeClient(adb = Adb("adb", runner, selectedSerial = "phone"))
        client.launchApp("com.example.app")
        client.selectDevice("emulator-5554")
        client.launchApp("com.example.app")
        client.disconnectDevice()
        assertThrows(NoDeviceException::class.java) { client.launchApp("com.example.app") }
        assertEquals(listOf("phone", "emulator-5554"), launches.map { it[2] })
        assertTrue(launches.all { it[1] == "-s" })
    }
}
