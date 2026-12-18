package com.hhst.youtubelite.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R

/** YouTube's own members green, shared by every members-only mark on phone and TV. */
val MembersGreen = Color(0xFF2BA640)
/** Near-black text on the green reads better than white (about 6:1 against 3:1). */
val MembersInk = Color(0xFF0F0F0F)

/** The "★ Members" pill in the top-left corner of a members-only video's thumbnail. */
@Composable
fun MembersBadge(modifier: Modifier = Modifier, tv: Boolean = false) {
    AppText(stringResource(R.string.members_only_badge),
        modifier.padding(if (tv) 8.dp else 6.dp).background(MembersGreen, CircleShape)
            .padding(horizontal = if (tv) 8.dp else 7.dp, vertical = 1.dp),
        size = if (tv) 13 else 11, line = if (tv) 18 else 16, weight = FontWeight.Bold, color = MembersInk, maxLines = 1)
}

/** The green star that sits right before a members-only video's title in the player. */
@Composable
fun MembersStar(modifier: Modifier = Modifier, size: Int = 12) {
    AppText("★", modifier.background(MembersGreen, CircleShape).padding(horizontal = 6.dp),
        size = size, line = size + 6, weight = FontWeight.Bold, color = MembersInk, maxLines = 1)
}
