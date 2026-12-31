// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.shared.fit

import app.fittrack.plugin.ActivityType

/** A sport as FIT numbers it: the sport, and which kind of it. */
internal data class Sport(val type: ActivityType, val name: String, val treadmill: Boolean = false) {
    companion object {
        private fun other(name: String) = Sport(ActivityType.OTHER, name)

        /** Names are in English; the app translates them when it shows them. */
        fun of(sport: Int, sub: Int): Sport = when (sport) {
            1 -> when (sub) {
                1 -> Sport(ActivityType.RUNNING, "Treadmill run", treadmill = true)
                45, 58 -> Sport(ActivityType.RUNNING, "Indoor run", treadmill = true)
                3 -> Sport(ActivityType.RUNNING, "Trail run")
                else -> Sport(ActivityType.RUNNING, "Run")
            }
            2 -> when (sub) {
                5 -> Sport(ActivityType.CYCLING_INDOOR, "Spinning")
                6, 58, 88 -> Sport(ActivityType.CYCLING_INDOOR, "Indoor cycling")
                else -> Sport(ActivityType.CYCLING, "Cycling")
            }
            4 -> when (sub) {
                14 -> other("Rowing machine")
                15 -> other("Elliptical")
                20 -> Sport(ActivityType.STRENGTH, "Strength training")
                43 -> other("Yoga")
                44 -> other("Pilates")
                else -> other("Workout")
            }
            5 -> Sport(ActivityType.SWIMMING, if (sub == 18) "Open water swim" else "Pool swim")
            6 -> other("Basketball")
            7 -> other("Soccer")
            8 -> other(if (sub == 97) "Table tennis" else "Tennis")
            10 -> when (sub) {
                20 -> Sport(ActivityType.STRENGTH, "Strength training")
                43 -> other("Yoga")
                else -> other("Workout")
            }
            11 -> Sport(ActivityType.WALKING, if (sub == 27) "Indoor walk" else "Walk")
            15 -> other(if (sub == 14) "Rowing machine" else "Rowing")
            16, 17 -> Sport(ActivityType.HIKING, "Hike")
            21 -> Sport(ActivityType.CYCLING, "Cycling")
            47 -> other("Boxing")
            62 -> other("HIIT")
            64 -> other(if (sub == 95) "Badminton" else "Workout")
            75 -> other("Volleyball")
            83 -> other("Dance")
            84 -> other("Jump rope")
            else -> other("Workout")
        }
    }
}
