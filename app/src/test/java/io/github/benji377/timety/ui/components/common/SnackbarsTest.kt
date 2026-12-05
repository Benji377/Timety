package io.github.benji377.timety.ui.components.common

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An Undo outlives the row, dialog or list item that offered it. */
@RunWith(AndroidJUnit4::class)
class SnackbarsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun anUndoOfferedByARowThatLeaves_stillUndoes() {
        var showRow by mutableStateOf(true)
        var undone = false
        compose.setContent {
            val snackbars = rememberSnackbars()
            CompositionLocalProvider(LocalSnackbars provides snackbars) {
                Column {
                    if (showRow) {
                        val rowSnackbars = LocalSnackbars.current
                        Button(onClick = { rowSnackbars.offerUndo("Done", "Undo") { undone = true } }) {
                            Text("Check")
                        }
                    }
                    SnackbarHost(snackbars.hostState)
                }
            }
        }

        compose.onNodeWithText("Check").performClick()
        showRow = false
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()

        assertTrue(undone)
    }
}
