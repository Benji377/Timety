package io.github.benji377.timety.ui.components.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tap handling of [NeoPickerField] (issue #299) and item state in [DraggableReorderColumn]. */
@RunWith(AndroidJUnit4::class)
class PickerAndReorderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun pickerField_takesTapsItself_andTrailingButtonStaysSeparate() {
        var picks = 0
        var clears = 0
        compose.setContent {
            NeoPickerField(
                value = "1 Dec",
                label = "Due",
                onClick = { picks++ },
                // Narrow, like half a row: a tap in the middle must still open the picker.
                modifier = Modifier.width(160.dp).testTag("field"),
                trailingIcon = { IconButton(onClick = { clears++ }, Modifier.testTag("clear")) { Text("x") } },
            )
        }
        compose.onNodeWithTag("field").performClick()
        compose.onNodeWithTag("clear").performClick()
        compose.onNodeWithText("1 Dec").performClick()
        compose.runOnIdle {
            assertEquals(2, picks)
            assertEquals(1, clears)
        }
    }

    @Test
    fun reorderColumn_keepsItemStateWhenReorderModeToggles() {
        var reorder by mutableStateOf(false)
        compose.setContent {
            DraggableReorderColumn(items = listOf("a"), key = { it }, isReorderEnabled = reorder, onOrderChanged = {}) { item, _ ->
                var taps by remember { mutableIntStateOf(0) }
                BasicText("$taps", Modifier.testTag(item).clickable { taps++ })
            }
        }
        compose.onNodeWithTag("a").performClick()
        compose.runOnIdle { reorder = true }
        compose.onNodeWithTag("a").assertTextEquals("1")
    }
}
