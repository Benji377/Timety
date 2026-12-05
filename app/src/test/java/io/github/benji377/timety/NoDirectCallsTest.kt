package io.github.benji377.timety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Scans the app's sources for calls that tests can't control. Coroutines must run on the
 * container's [io.github.benji377.timety.di.AppDispatchers], and the time must come from a
 * [java.time.Clock] (the container's, or `LocalClock` in a screen), so a test can swap in its own.
 * The tests read the time from the test clock too, so a run never depends on the hour or day.
 */
class NoDirectCallsTest {
    private val sources = File("src/main/java")

    // The tests' own code, which must use the test's clock too.
    private val testSources = listOf(File("src/test/java"), File("src/sharedTest/java"))

    @Test
    fun dispatchers_comeFromTheContainer() {
        assertEquals(emptyList<String>(), offenders(setOf("AppDispatchers.kt")) { "Dispatchers." in it })
    }

    @Test
    fun theTime_comesFromAClock() {
        assertEquals(
            emptyList<String>(),
            offenders(setOf("DeviceClock.kt"), isOffending = ::readsTheTime),
        )
    }

    @Test
    fun theTestsTime_comesFromTheTestClock() {
        assertEquals(
            emptyList<String>(),
            // The container's clock starts at the real time, and this file names the calls it bans.
            testSources.flatMap { offenders(setOf("TestAppContainer.kt", "NoDirectCallsTest.kt"), it, ::readsTheTime) },
        )
    }

    private fun readsTheTime(line: String): Boolean =
        "currentTimeMillis()" in line || NOW_CALL.findAll(line).any { "clock" !in it.groupValues[1].lowercase() }

    /** The lines matching [isOffending], as "path:line", in every file under [root] not named in [allowed]. */
    private fun offenders(allowed: Set<String>, root: File = sources, isOffending: (String) -> Boolean): List<String> {
        assertTrue("run from the app module: ${root.absolutePath}", root.isDirectory)
        return root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in allowed }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> !line.trimStart().startsWith("//") && isOffending(line) }
                    .map { (index, _) -> "${file.relativeTo(root)}:${index + 1}" }
            }
            .toList()
    }

    private companion object {
        /** A `.now(...)` call and its argument, which must name a clock. */
        val NOW_CALL = Regex("""\.now\(([^()]*(?:\([^()]*\))?[^()]*)\)""")
    }
}
