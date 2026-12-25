package com.exosynk.planr.data

/** What backups made before the redesign still carry. Goes with the database change. */
data class ProgressStats(
    val xp: Int = 0,
    val offGridCompleted: Int = 0,
    val offGridMinutes: Int = 0,
    val longestOffGridMinutes: Int = 0,
    val scheduledOffGridCompleted: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val focusBlocks: Int = 0,
    val focusMinutes: Int = 0,
    val resists: Int = 0,
    val remindersCompleted: Int = 0,
    val wakeUpsNoSnooze: Int = 0,
)

data class ProgressState(val stats: ProgressStats = ProgressStats(), val unlocked: Map<String, Long> = emptyMap())

enum class Achievement {
    FIRST_OFFGRID, STREAK_5, STREAK_20, MARATHON, BEDTIME, FIRST_FOCUS, FOCUS_10H, FOCUS_50H,
    RESIST_10, RESIST_100, TASKS_25, EARLY_BIRD, LEVEL_5, LEVEL_10,
}

enum class UnlockChallenge { TYPING, COOLDOWN, MATH }
