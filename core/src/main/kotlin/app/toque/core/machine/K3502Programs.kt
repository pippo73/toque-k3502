package app.toque.core.machine

import app.toque.core.i18n.tr
import app.toque.core.i18n.trKey
import app.toque.core.protocol.Direction
import app.toque.core.protocol.K3502
import app.toque.core.protocol.Mcc

/**
 * The 18 basic functions of the K3502's stock app (com.kitchenidea.k31 0.3.39), read from its recipe
 * database (recipeType 4) and its SimpleRecipeUtils. The base has no programs of its own: the stock app
 * runs them as steps of speed, temperature, power and time, which Toque runs as one manual job.
 *
 * Speeds are Toque's (stock byte - 1). Values the stock app allows but Toque's safety rules do not
 * (speed above 3 while heating, blending hot soup) are adapted and marked "Toque:".
 */
object K3502Programs {

    enum class StepKind {
        /** Timed step. */
        RUN,
        /** Heats until the water boils, like the stock BoilMonitor: 100 °C, or above 90 °C and steady for 60 s. */
        BOIL,
        /** Heats until the measured temperature reaches [Step.targetC]. */
        HEAT_UNTIL,
        /** Stirs without heat until the measured temperature falls to [Step.targetC]; if it does not, the job stops. */
        COOL_UNTIL,
    }

    data class Step(
        val kind: StepKind,
        val speed: Int,
        /** 0: no heat. */
        val celsius: Int,
        /** Heating intensity 0..10 (the stock "power"). */
        val power: Int,
        val seconds: Int = 0,
        val targetC: Int = 0,
    )

    /** What the stock app lets the user change on a single-step program; null ranges are fixed. */
    data class Adjust(
        val minSeconds: Int, val maxSeconds: Int,
        val speeds: IntRange? = null,
        /** First value 0 means "no heat" is allowed too (Knead: 0 or 37 °C). */
        val celsius: IntRange? = null,
        val powers: IntRange? = null,
    )

    data class Program(
        /** recipeNumber in the stock app. */
        val number: Int,
        private val nameFr: String,
        private val textFr: String,
        val steps: List<Step>,
        val adjust: Adjust? = null,
    ) {
        val name: String get() = tr(nameFr)
        val text: String get() = tr(textFr)
        val single: Boolean get() = steps.size == 1 && steps[0].kind == StepKind.RUN
        /** Seconds of the timed steps, the waits for a temperature left out. */
        val timedSeconds: Int get() = steps.filter { it.kind == StepKind.RUN }.sumOf { it.seconds }
        val waits: Boolean get() = steps.any { it.kind != StepKind.RUN }
    }

    /** Longest wait for a temperature before going on (boil, heat) or giving up (cool). */
    const val MAX_WAIT_MS = 45 * 60_000L

    /** Toque: Soup blends below the hot-blend threshold instead of the stock 89 °C. */
    const val SOUP_BLEND_C = Limits.HOT_BLEND_C - 1

    private fun run(speed: Int, celsius: Int, power: Int, seconds: Int) = Step(StepKind.RUN, speed, celsius, power, seconds)

    val ALL: List<Program> = listOf(
        // Toque: speed 3 instead of 4 (heated).
        Program(0, trKey("Lavage du bol"), trKey("Eau chaude et une goutte de liquide vaisselle : brasse à 70 °C."),
            listOf(run(3, 70, 7, 300)), Adjust(60, 900)),
        Program(1, trKey("Frappé"), trKey("Fruits, glace, lait : mixe à vitesse 10, sans chauffe."),
            listOf(run(10, 0, 0, 30)), Adjust(30, 120)),
        // Toque: speed 3 instead of 6 (heated), so the stock speed range 5-8 is not offered.
        Program(2, trKey("Fraîcheur"), trKey("Redonne du croquant aux légumes et au pain dans l'eau tiède, à 50 °C."),
            listOf(run(3, 50, 5, 300)), Adjust(60, 300, powers = 1..10)),
        // Toque: blends once the soup is below the hot-blend threshold, not at 89 °C.
        Program(3, trKey("Velouté"), trKey("Porte à ébullition, cuit 20 min à 110 °C, laisse tiédir en remuant puis mixe."),
            listOf(
                Step(StepKind.BOIL, 0, 100, 10),
                run(0, 110, 4, 1200),
                Step(StepKind.COOL_UNTIL, 3, 0, 0, targetC = SOUP_BLEND_C),
                run(6, 0, 0, 5), run(7, 0, 0, 5), run(8, 0, 0, 5), run(9, 0, 0, 5), run(10, 0, 0, 60),
            )),
        Program(4, trKey("Hachage"), trKey("Viande, légumes, fruits secs : hache à vitesse 5 à 7."),
            listOf(run(5, 0, 0, 60)), Adjust(60, 300, speeds = 5..7)),
        Program(5, trKey("Faire revenir"), trKey("Oignons, ail, légumes dans un peu d'huile : 120 °C en remuant doucement."),
            listOf(run(1, 120, 10, 300)), Adjust(60, 1800, speeds = 1..2)),
        Program(6, trKey("Remuer"), trKey("Sauces et crèmes : chauffe en remuant, de 90 à 120 °C."),
            listOf(run(2, 100, 10, 1800)), Adjust(300, 3600, speeds = 0..3, celsius = 90..120)),
        Program(7, trKey("Pétrissage"), trKey("Pâtes à pain et à pizza à vitesse 3, à froid ou à 37 °C pour la levée."),
            listOf(run(3, 0, 0, 360)), Adjust(180, 1200, celsius = 0..37)),
        Program(8, trKey("Cuisson vapeur"), trKey("Au moins 500 g d'eau dans le bol et le panier vapeur : 120 °C, lame immobile."),
            listOf(run(0, 120, 10, 1200)), Adjust(900, 3600)),
        Program(9, trKey("Ragoût"), trKey("Porte à ébullition, puis mijote 3 h à 95 °C sans remuer."),
            listOf(Step(StepKind.BOIL, 0, 100, 10), run(0, 100, 10, 300), run(0, 95, 2, 10800))),
        Program(10, trKey("Maintien au chaud"), trKey("Garde le plat à 80 °C sans remuer, jusqu'à 12 h."),
            listOf(run(0, 80, 2, 3600)), Adjust(3600, 43200)),
        Program(11, trKey("Réchauffer"), trKey("Réchauffe un plat sans remuer, de 60 à 95 °C."),
            listOf(run(0, 95, 5, 1800)), Adjust(60, 3600, celsius = 60..95)),
        Program(12, trKey("Faire bouillir"), trKey("Chauffe l'eau jusqu'à ébullition, puis s'arrête."),
            listOf(Step(StepKind.BOIL, 0, 100, 10))),
        Program(13, trKey("Yaourt maison"), trKey("Lait et ferments : brasse 30 min à 37 °C, puis garde 37 °C pendant 8 h."),
            listOf(run(1, 37, 2, 1800), run(0, 37, 1, 28800))),
        Program(14, trKey("Risotto"), trKey("Chauffe jusqu'à 90 °C en remuant, puis cuit 18 min à 96 °C."),
            listOf(Step(StepKind.HEAT_UNTIL, 1, 100, 6, targetC = 90), run(1, 96, 4, 1080))),
        Program(15, trKey("Porridge"), trKey("Flocons d'avoine et lait : 90 °C en remuant doucement."),
            listOf(run(2, 90, 10, 720)), Adjust(600, 1800, speeds = 1..2)),
        Program(16, trKey("Bouillie de riz"), trKey("Riz et beaucoup d'eau : 6 min 30 à 120 °C, puis 40 min à 98 °C."),
            listOf(run(1, 120, 10, 390), run(1, 98, 5, 2400))),
        Program(18, trKey("Soupe express"), trKey("Mixe les légumes crus, les chauffe, puis cuit 30 min à 100 °C."),
            listOf(run(10, 0, 0, 30), run(0, 120, 10, 120), run(2, 100, 10, 1800))),
    )

    fun byNumber(n: Int): Program? = ALL.firstOrNull { it.number == n }

    /** Temperatures [Adjust.celsius] allows, in order: a leading 0 then the robot's range. */
    fun celsiusChoices(r: IntRange): List<Int> =
        if (r.first == 0) listOf(0) + (K3502.MIN_CELSIUS..r.last).toList()
        else (maxOf(r.first, K3502.MIN_CELSIUS)..r.last).toList()

    private fun setting(speed: Int, celsius: Int, power: Int): Setting {
        val level = if (celsius > 0) Mcc.levelAtMost(celsius) else 0
        return Setting(
            Programs.manualOperation(speed, level), speed, level, Direction.CLOCKWISE,
            programCelsius = if (celsius > 0) celsius else null,
            heatIntensity = if (celsius > 0) power else null,
        )
    }

    /**
     * The job for [p]. On a single-step program [seconds], [speed], [celsius] and [power] replace the
     * stock values (the screen keeps them inside [Program.adjust]); they are ignored otherwise.
     */
    fun job(p: Program, seconds: Int? = null, speed: Int? = null, celsius: Int? = null, power: Int? = null): JobSpec {
        val steps = if (p.single) {
            val s = p.steps[0]
            listOf(s.copy(seconds = seconds ?: s.seconds, speed = speed ?: s.speed, celsius = celsius ?: s.celsius,
                power = power ?: s.power))
        } else p.steps
        val phases = steps.map { s ->
            val set = setting(s.speed, s.celsius, s.power)
            when (s.kind) {
                StepKind.RUN -> Phase(set, s.seconds * 1000L)
                StepKind.BOIL -> Phase(set, MAX_WAIT_MS, untilBoil = true)
                StepKind.HEAT_UNTIL -> Phase(set, MAX_WAIT_MS, untilMeasuredC = s.targetC)
                StepKind.COOL_UNTIL -> Phase(set, MAX_WAIT_MS, untilBelowC = s.targetC)
            }
        }
        return JobSpec(
            kind = JobKind.MANUAL,
            label = p.name,
            phases = phases,
            totalMs = phases.sumOf { it.durationMs },
            cyclic = false,
            robotProgram = true,
        )
    }
}
