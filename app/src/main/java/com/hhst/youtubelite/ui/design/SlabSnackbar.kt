package com.hhst.youtubelite.ui.design

import androidx.compose.foundation.border
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * A snackbar (a note with an action, such as Undo) as the same slab as every other note:
 * near-black, squared 12 dp corners, a hairline edge, the action in the accent.
 */
@Composable
fun SlabSnackbar(data: SnackbarData) {
    Snackbar(
        data,
        modifier = Modifier.border(1.dp, SlabEdge, DesignTokens.SlabShape),
        shape = DesignTokens.SlabShape,
        containerColor = SlabFill,
        contentColor = Color.White,
        actionColor = DesignTokens.Accent,
        dismissActionContentColor = Color.White,
    )
}

private val SlabFill = Color(0xF217191B)
private val SlabEdge = Color(0x1FFFFFFF)
