package dev.az100eq.core

/**
 * Starting curves for music genres. Picking one stores it in [SLOT] (the earbuds hold only three custom sounds), so
 * it plays like any favourite. Small moves (±1–4.5 dB) on a few bands, all four sample rates (≤ 9 bands, so the
 * 96 kHz filters play right on LDAC 96 kHz), master set so the loudest point is −1 dB. Not yet tuned by listening.
 */
enum class Genre(val label: String, val about: String, val bands: List<Band>) {
    ROCK("Rock", "Punchy drums and bright guitars", listOf(
        ls(80, 3.0), pk(400, -1.5, 1.0), pk(2500, 1.5, 1.0), hs(8000, 2.5))),
    POP("Pop", "Clear vocals with a lift at both ends", listOf(
        ls(100, 2.0), pk(300, -1.0, 1.0), pk(3000, 2.0, 1.2), hs(10000, 1.5))),
    JAZZ("Jazz", "Warm and smooth", listOf(
        ls(120, 2.0), pk(500, 1.0, 0.9), pk(3500, -1.0, 1.0), hs(10000, 1.5))),
    CLASSICAL("Classical", "Natural and spacious", listOf(
        ls(100, 1.0), pk(2500, -0.5, 0.8), hs(10000, 2.0))),
    HOUSE("House", "Driving kick, crisp hats", listOf(
        pk(55, 4.0, 0.9), pk(300, -1.5, 1.0), pk(2500, 1.0, 1.0), hs(10000, 2.0))),
    HIP_HOP("Hip-hop", "Heavy low end, clear vocals", listOf(
        pk(55, 4.0, 0.9), ls(150, 1.5), pk(400, -1.5, 1.0), pk(3000, 1.5, 1.0), hs(10000, 1.0))),
    R_AND_B("R&B", "Smooth bass, silky vocals", listOf(
        ls(80, 3.0), pk(250, -1.0, 1.0), pk(2500, 1.5, 1.2), pk(6500, -1.0, 2.0), hs(12000, 1.0))),
    // much 80s pop was mastered bright and thin: a little warmth, softer upper mids
    EIGHTIES("80s", "Warm body, softer edges", listOf(
        ls(100, 1.5), pk(3000, -1.5, 1.0), hs(10000, 1.0))),
    ACOUSTIC("Acoustic", "Rich, natural instruments", listOf(
        ls(120, 1.0), pk(250, 1.0, 1.0), pk(2500, 1.5, 1.2), hs(10000, 1.0))),
    // vocal-centred music (not "Vocal": that's a Technics sound): less boom, a clear lift where voices sit
    BALLADS("Ballads", "Warm, close-up vocals", listOf(
        ls(100, -1.0), pk(250, -1.5, 1.0), pk(1500, 1.0, 1.0), pk(3000, 2.5, 1.2), hs(10000, 1.0))),
    // radio streams are heavily compressed and often edgy: tame the harsh band and sibilance
    RADIO("Radio", "Easier on compressed streams", listOf(
        ls(150, 1.0), pk(3500, -1.5, 1.0), pk(7000, -1.5, 2.0), hs(12000, -1.0))),
    PODCAST("Podcast", "Clear speech, less boom", listOf(
        ls(120, -3.0), pk(300, -1.0, 1.0), pk(2500, 3.0, 1.0), hs(10000, -1.0)));

    /** The preset stored in the earbuds, named genre_<name> so a save can be recognised as a genre. */
    val preset: Preset by lazy {
        val peak = Coef.magnitudeDb(bands, 0.0, freqs = Coef.logGrid(400)).max()
        Preset("genre_" + name.lowercase(), Fit.round1(-1.0 - peak).coerceIn(-20.0, 0.0), bands, Rates.ORDER,
            "AZ100 EQ genre: $label")
    }

    companion object {
        /** The custom slot genres go into. */
        const val SLOT = 3

        /** Most bands a genre can have: with all four rates, more than 9 at 96 kHz played wrong (Rates.riskyHigh). */
        const val MAX_BANDS = Rates.HIGH_SAFE_BANDS

        fun ofPresetName(name: String) = entries.firstOrNull { it.preset.name == name }
    }
}

private fun pk(f: Int, g: Double, q: Double) = Band(BandType.PEAK, f.toDouble(), g, q)
private fun ls(f: Int, g: Double) = Band(BandType.LOW_SHELF, f.toDouble(), g, 0.7)
private fun hs(f: Int, g: Double) = Band(BandType.HIGH_SHELF, f.toDouble(), g, 0.7)
