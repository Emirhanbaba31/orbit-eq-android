package com.orbiteq.app.ui.sand

/**
 * Everything one picture of the sand needs. [SandStage] fills it and [SandRenderer] reads it, both on the render thread,
 * so one instance is reused for ever.
 */
internal class SandFrame {

    // ---- simulation

    /** Seconds since the last picture, 0.001 to 0.033. */
    var dt = 1f / 60f

    /** Seconds, starts over at 1000. */
    var time = 0f

    /** Places the grains leave and go to: 0 plate, 1 glass of the equalizer, 2 fox, 3 headphones. */
    var from = 0
    var to = 0

    /** Seconds since [to] was chosen. Each grain leaves in its own time within the first 0.42 s. */
    var since = 99f

    /** Steps of 1/60 s to simulate before this picture, for a still picture or one that has to be complete at once. */
    var settle = 0

    /** How hard the plate shakes, 0 to 1.25. */
    var energy = 0f
    var beat = 0f

    /** 0..1 while the song has broken loose: the mask rises out of the plate and grains jump. */
    var hype = 0f

    /** A push that throws the sand up, 1 when another profile is chosen, dies away. */
    var jolt = 0f

    /** Four standing waves of the plate: m, n, strength. The first two share the first sign, the others the second. */
    val waves = FloatArray(12)
    val signs = FloatArray(2)

    /** Height of the sand behind the glass at 36 places from left to right, in world units. */
    val surface = FloatArray(36)

    /** Music at 12 places from bass to treble, 0..1. */
    val levels = FloatArray(12)

    /** Finger in the sand behind the glass: x, y in world units and 1 while it touches. */
    val finger = FloatArray(3)

    /** Rotation and size of the headphones, 3x3, column by column. */
    val turn = FloatArray(9)

    /** Turn of the mask over the plate, how far it is lifted, unused. */
    val face = FloatArray(3)

    /** Three rows of a 3x4 matrix for each of the 22 bones: rest position to world. */
    val bones = FloatArray(22 * 12)

    /** 12 points along each of the 9 tails. */
    val tails = FloatArray(9 * 12 * 3)

    /** The two records: centre, half axis x, half axis y. */
    val records = FloatArray(2 * 9)
    val spin = FloatArray(2)

    // ---- picture

    /** Column by column. */
    val viewProjection = FloatArray(16)
    val eye = FloatArray(3)
    val light = FloatArray(3)

    /** Nine colours from left to right, red green blue 0..1. */
    val palette = FloatArray(9 * 3)

    /** Nine colours for a song that has broken loose; [heat] is how much of them is seen within [reach]. */
    val wild = FloatArray(9 * 3)
    var heat = 0f

    /** 0..1, how far the new colours have run out from the middle. */
    var reach = 1f

    /** Size of a grain one unit in front of the eye, as a part of the height of the picture. */
    var grain = 0f

    /** 0 while the engine is off, 1 while it is on. */
    var power = 1f
    var exposure = 1f

    /** 0..1, how much of the metal plate is there. */
    var plate = 1f

    /** Shake and phase of the metal itself. */
    var plateEnergy = 0f
    var platePhase = 0f

    /** Takes over everything but the fox, the length of the step and [settle]. */
    fun copyScene(other: SandFrame) {
        time = other.time
        from = other.from
        to = other.to
        since = other.since
        energy = other.energy
        beat = other.beat
        hype = other.hype
        jolt = other.jolt
        heat = other.heat
        reach = other.reach
        grain = other.grain
        power = other.power
        exposure = other.exposure
        plate = other.plate
        plateEnergy = other.plateEnergy
        platePhase = other.platePhase
        other.waves.copyInto(waves)
        other.signs.copyInto(signs)
        other.surface.copyInto(surface)
        other.levels.copyInto(levels)
        other.finger.copyInto(finger)
        other.turn.copyInto(turn)
        other.face.copyInto(face)
        other.viewProjection.copyInto(viewProjection)
        other.eye.copyInto(eye)
        other.light.copyInto(light)
        other.palette.copyInto(palette)
        other.wild.copyInto(wild)
    }

    companion object {
        /** All grains there are. A slower phone shows only the first ones, which are a fair sample of every shape. */
        const val GRAINS = 96_000
    }
}
