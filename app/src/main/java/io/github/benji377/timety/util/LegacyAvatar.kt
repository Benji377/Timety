package io.github.benji377.timety.util

import java.io.File

/** Deletes the profile picture that versions up to 3.2 copied into [filesDir]; nothing reads it anymore. */
fun deleteLegacyAvatar(filesDir: File) {
    File(filesDir, "profile").deleteRecursively()
}
