package com.hhst.youtubelite.shorts.data

import com.hhst.youtubelite.shorts.domain.ShortItem

/**
 * Tells YouTube what you don't want more of, so its recommendations change on every device. False
 * when YouTube offers no such choice for this Short (signed out, or a Short it didn't recommend).
 */
interface ShortsFeedback {
    suspend fun notInterested(item: ShortItem): Boolean
    suspend fun dontRecommend(item: ShortItem): Boolean
}
