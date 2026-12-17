package dev.shio.emulator

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WindowsTest {
    private fun program(name: String) = File("src/main/assets/$name.exe").readBytes()

    @Test fun arithmeticRunsInPeCallback() {
        val calc = WinSession(program("Calc"))
        assertEquals("Shio Calculator", calc.dialog!!.title)
        for ((id, result) in listOf(201 to "15", 202 to "9", 203 to "36", 204 to "4")) {
            calc.command(id)
            assertEquals(result, calc.control(103).text)
        }
        calc.control(101).text = "-21"
        calc.control(102).text = "2"
        calc.command(204)
        assertEquals("-10", calc.control(103).text)
        calc.command(2)
        assertNull(calc.dialog)
        assertEquals(0, calc.exit)
    }

    @Test fun invalidNumbersAndOverflow() {
        val calc = WinSession(program("Calc"))
        for ((a, b, id) in listOf(Triple("20","0",204), Triple("a","2",201),
            Triple("2147483647","1",201), Triple("-2147483648","-1",204),
            Triple("999999","999999",203))) {
            calc.control(101).text = a
            calc.control(102).text = b
            calc.command(id)
            assertEquals("Invalid input or overflow", calc.control(103).text)
            assertTrue(calc.beep)
        }
    }

    @Test fun notesCountsUtf16AndWindowsNewlines() {
        val notes = WinSession(program("Notes"))
        assertTrue(notes.control(101).multiline)
        notes.control(101).text = "ไทย\n🌙"
        notes.command(201)
        assertEquals("7", notes.control(103).text)
        notes.command(2)
        assertEquals(0, notes.exit)
    }

    @Test fun executableDeterminesOperation() {
        val bytes = program("Calc")
        val add = bytes.indices.first { bytes[it].toInt() == 1 && bytes[it + 1] == 0xc8.toByte()
            && bytes[it + 2] == 0x70.toByte() }
        bytes[add] = 0x29 // replace ADD by SUB without changing the button
        val calc = WinSession(bytes)
        calc.command(201)
        assertEquals("9", calc.control(103).text)
    }

    @Test fun rejectUnknownImportsAndBoundLoops() {
        val bytes = program("Calc")
        val offset = bytes.toString(Charsets.ISO_8859_1).indexOf("GetDlgItemInt")
        bytes[offset] = 88
        assertTrue(runCatching { WinSession(bytes) }.isFailure)
        val bad = program("Notes")
        val b = ByteBuffer.wrap(bad).order(ByteOrder.LITTLE_ENDIAN)
        val opt = b.getInt(60) + 24
        val code = b.getInt(opt + b.getShort(opt - 4) + 20)
        bad[code] = 0xeb.toByte()
        bad[code + 1] = 0xfe.toByte()
        assertEquals("Instruction limit", runCatching { WinSession(bad) }.exceptionOrNull()?.message)
        b.putInt(opt + 56, Int.MAX_VALUE)
        assertTrue(runCatching { WinSession(bad) }.isFailure)
    }
}
