package com.silverajat.lifttracker.data

/**
 * Where you are: "sg" (Singapore) or "home" (Indonesia, Settings > At home in Indonesia). Each gym keeps its own
 * lift history: last time's weights, the BEST column, lift charts and records use the current gym's sessions only
 * (the machines differ). Rep counting still learns from every set.
 */
object Place {
    const val SG = "sg"
    const val HOME = "home"
    @Volatile var gym: String = SG
}
