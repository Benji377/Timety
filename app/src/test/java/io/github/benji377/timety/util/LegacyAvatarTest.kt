package io.github.benji377.timety.util

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Kept while phones updating from 3.2 or older can still have the profile picture on disk. */
class LegacyAvatarTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun deletesOnlyTheAvatarDirectory_andIsFineWithoutOne() {
        File(folder.newFolder("profile"), "avatar_1.img").writeText("image")
        folder.newFile("other.txt")

        repeat(2) { deleteLegacyAvatar(folder.root) }

        assertEquals(listOf("other.txt"), folder.root.list()?.toList())
    }
}
