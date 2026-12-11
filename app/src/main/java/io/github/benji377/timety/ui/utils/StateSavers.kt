package io.github.benji377.timety.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Saves a [Color] as its ARGB int, for `rememberSaveable` form state that holds a color. */
val ColorSaver: Saver<Color, Int> = Saver(save = { it.toArgb() }, restore = { Color(it) })

/**
 * What an editor keys its form state on: [latest] while viewing, and the value from when editing
 * began while editing. Stored updates, or the item loading again after a recreation, then never
 * overwrite the user's input.
 */
@Composable
fun <T> rememberFormSource(latest: T, isEditing: Boolean): T {
    val atEditStart = remember(isEditing) { latest }
    return if (isEditing) atEditStart else latest
}

/**
 * The editor inputs [latest] has a value for, as [inputsWithValue] reads them. While editing it is
 * the set from when editing began, saved across a recreation: the item loads again after one, and
 * some inputs (a checklist) save as they change, so the stored item no longer tells which inputs
 * had a value. Empty for a new item.
 */
@Composable
fun <T : Any, I : Enum<I>> rememberInputsWithValue(
    latest: T?,
    isEditing: Boolean,
    inputsWithValue: (T) -> Set<I>,
): Set<I> {
    val current = latest?.let(inputsWithValue)
    var atEditStart by rememberSaveable(isEditing, stateSaver = enumSetSaver()) { mutableStateOf(current) }
    // After a recreation the item is still loading on the first frame; take it once it's there.
    LaunchedEffect(isEditing, current == null) {
        if (isEditing && atEditStart == null && current != null) atEditStart = current
    }
    return if (isEditing) atEditStart ?: current.orEmpty() else current.orEmpty()
}

/** Saves a set of enums as a list, which a Bundle holds; the state itself stays a read-only set. */
private fun <I : Enum<I>> enumSetSaver(): Saver<Set<I>?, ArrayList<I>> =
    Saver(save = { it?.toCollection(ArrayList()) }, restore = { it.toSet() })
