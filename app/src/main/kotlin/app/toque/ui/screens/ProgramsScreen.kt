package app.toque.ui.screens

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.toque.core.i18n.tr
import app.toque.core.machine.JobKind
import app.toque.core.machine.JobSpec
import app.toque.core.machine.K3502Programs
import app.toque.core.machine.Limits
import app.toque.core.machine.Programs
import app.toque.core.machine.Snapshot
import app.toque.core.protocol.SmartProgram
import app.toque.core.robot.Feature
import app.toque.core.robot.RobotProfiles
import app.toque.ui.HoldButton
import app.toque.ui.Icon
import app.toque.ui.MainActivity
import app.toque.ui.Screen
import app.toque.ui.Ui

/**
 * Programmes automatiques : pétrir, vapeur, rissoler (ceux de l'appli d'origine), nettoyage (+ Turbo).
 * Seulement ceux du robot choisi : le Smart a en plus ses propres programmes (mixer, sous-vide…).
 * [openOnCleaning] : ouvert sur le nettoyage (fin de recette) ; le programme part comme d'habitude, par « Démarrer » ou la molette.
 */
class ProgramsScreen(a: MainActivity, openOnCleaning: Boolean = false) : Screen(a) {
    override val title = tr("Programmes")

    private class Prog(
        val feature: Feature, val icon: Icon.Kind, val name: String, val text: String,
        var seconds: Int, val min: Int, val max: Int, val step: Int,
        /** Température réglable (programmes du Smart à température exacte) : valeur, bornes ; 0 sinon. */
        var celsius: Int = 0, val minC: Int = 0, val maxC: Int = 0,
        /** K3502: one of the stock app's basic functions; its adjustable values come from the lists below. */
        val k3502: K3502Programs.Program? = null,
        /** K3502: temperatures (°C, 0 = no heat), speeds and intensities to choose from; null: fixed. */
        val tempChoices: List<Int>? = null,
        var speed: Int = 0, val speedChoices: List<Int>? = null,
        var power: Int = 0, val powerChoices: List<Int>? = null,
        val make: (Long, Int) -> JobSpec,
    ) {
        lateinit var value: TextView
        lateinit var unit: TextView
        var temp: TextView? = null
        var speedText: TextView? = null
        var powerText: TextView? = null
        lateinit var card: LinearLayout
        lateinit var start: View
        lateinit var minusIcon: Icon
        lateinit var plusIcon: Icon
    }

    private fun smart(f: Feature, icon: Icon.Kind, text: String, p: SmartProgram, default: Int, step: Int,
                      make: (Long, Int) -> JobSpec = { ms, c -> Programs.smartProgram(p, ms, f.label, celsius = c.takeIf { it > 0 }) }) =
        Prog(f, icon, f.label, text, default, p.minS, p.maxS, step,
            celsius = if (p.minCelsius < p.maxCelsius) p.celsius else 0, minC = p.minCelsius, maxC = p.maxCelsius, make = make)

    private val all = listOf(
        Prog(Feature.KNEAD, Icon.Kind.KNEAD, JobKind.KNEAD.label, tr("Pâtes à pain, pizza, brioche. Alterne sens inverse et normal à vitesse 4."),
            45, 30, 120, 5) { ms, _ -> Programs.knead(ms) },
        Prog(Feature.STEAM, Icon.Kind.STEAM, JobKind.STEAM.label, tr("Mettez au moins 500 g d'eau dans le bol. 120 °C, la lame reste immobile."),
            1200, 300, 3600, 60) { ms, _ -> Programs.steam(ms) },
        Prog(Feature.TOAST, Icon.Kind.FLAME, JobKind.TOAST.label, tr("Dorer oignons, lardons, viandes à 130 °C, avec un brassage doux en sens inverse."),
            420, 180, 840, 30) { ms, _ -> Programs.toast(ms) },
        Prog(Feature.YOGURT, Icon.Kind.TIMER, Feature.YOGURT.label,
            tr("Lait tiède ensemencé, couvercle fermé. Garde %d °C sans remuer : la lame reste immobile.", Programs.YOGURT_C),
            8 * 3600, 6 * 3600, Limits.MAX_MS_FERMENT.toInt() / 1000, 15 * 60) { ms, _ -> Programs.yogurt(ms) },
        Prog(Feature.CLEANING, Icon.Kind.DROP, tr("Nettoyage"), tr("1 L d'eau chaude et une goutte de liquide vaisselle. La vitesse monte de 4 à 10."),
            90, 60, 180, 15) { ms, _ -> Programs.clean(ms) },
        // Programmes du Monsieur Cuisine Smart, avec les trames de son appli d'origine.
        smart(Feature.MIXER, Icon.Kind.SPEED, tr("Purées, soupes mixées, compotes. Vitesse 8, sans chauffe."), SmartProgram.MIXER, 30, 10),
        smart(Feature.SMOOTHIE, Icon.Kind.DROP, tr("Fruits et glace pilée. Vitesse 10, sans chauffe."), SmartProgram.SMOOTHIE, 60, 10),
        smart(Feature.EGGS, Icon.Kind.TIMER, tr("Œufs dans le panier vapeur, eau dans le bol. La durée fait la cuisson."), SmartProgram.EGGS, 8 * 60, 60),
        smart(Feature.SOUS_VIDE, Icon.Kind.THERMO, tr("Bain d'eau à température précise, sachets fermés. Brassage doux."), SmartProgram.SOUS_VIDE, 3600, 15 * 60),
        smart(Feature.SLOW_COOK, Icon.Kind.POT, tr("Cuisson lente : brasse 30 s toutes les 2 min 30 pendant 10 min, puis sans remuer."),
            SmartProgram.MIJOTER_BRASSE, 2 * 3600, 15 * 60) { ms, c -> Programs.smartMijoter(ms, Feature.SLOW_COOK.label, c.takeIf { it > 0 }) },
        smart(Feature.FERMENT, Icon.Kind.TIMER, tr("Yaourts, pâtes levées : brasse 5 min, puis garde la température."),
            SmartProgram.FERMENTER_BRASSE, 8 * 3600, 30 * 60) { ms, c -> Programs.smartFermenter(ms, Feature.FERMENT.label, c.takeIf { it > 0 }) },
        smart(Feature.RICE, Icon.Kind.POT, tr("Riz à 100 °C en remuant doucement en sens inverse."), SmartProgram.RICE, 30 * 60, 60),
        smart(Feature.KETTLE, Icon.Kind.THERMO, tr("Chauffe l'eau à 100 °C en remuant doucement."), SmartProgram.KETTLE, 10 * 60, 60),
        Prog(Feature.PREWASH, Icon.Kind.DROP, Feature.PREWASH.label, tr("Rinçage rapide du bol à l'eau : 1 min 30 à 37 °C."),
            90, 90, 90, 1) { _, _ -> Programs.smartPrelavage(Feature.PREWASH.label) },
        Prog(Feature.LONG_CLEAN, Icon.Kind.DROP, Feature.LONG_CLEAN.label, tr("Nettoyage de l'appli d'origine : chauffe l'eau à 40 °C, puis brasse fort."),
            app.toque.core.protocol.NETTOYAGE_MAX_S, app.toque.core.protocol.NETTOYAGE_MAX_S, app.toque.core.protocol.NETTOYAGE_MAX_S, 1) { _, _ ->
            Programs.smartNettoyageLong(Feature.LONG_CLEAN.label)
        },
    )
    /** K3502: the 18 basic functions of the stock app, with what it lets the user change. */
    private fun k3502(): List<Prog> = K3502Programs.ALL.map { k ->
        val st = k.steps[0]
        val adj = k.adjust
        val icon = when {
            k.steps.any { it.kind == K3502Programs.StepKind.BOIL } -> Icon.Kind.POT
            st.celsius == 0 && st.speed >= 5 -> Icon.Kind.SPEED
            st.speed == 0 && st.celsius >= 100 -> Icon.Kind.STEAM
            st.celsius > 0 -> Icon.Kind.THERMO
            else -> Icon.Kind.KNEAD
        }
        val span = adj?.let { it.maxSeconds - it.minSeconds } ?: 0
        Prog(Feature.MANUAL, icon, k.name, k.text,
            if (adj != null) st.seconds else k.timedSeconds, adj?.minSeconds ?: k.timedSeconds, adj?.maxSeconds ?: k.timedSeconds,
            when { span <= 300 -> 10; span <= 3600 -> 60; else -> 900 },
            celsius = st.celsius, make = { _, _ -> K3502Programs.job(k) }, k3502 = k,
            tempChoices = adj?.celsius?.let { K3502Programs.celsiusChoices(it) },
            speed = st.speed, speedChoices = adj?.speeds?.toList(),
            power = st.power, powerChoices = adj?.powers?.toList())
    }

    private val isK3502 = RobotProfiles.active === RobotProfiles.K3502_PROFILE

    // K3502: in alphabetical order of the names in the chosen language.
    private val progs = if (isK3502) k3502().sortedWith(compareBy(java.text.Collator.getInstance()) { it.name }) else all.filter { RobotProfiles.active.capabilities.has(it.feature) }.let { shown ->
        // Réglages › Cuisson › Programmes affichés (#130) ; le nettoyage reste là quand on l'ouvre pour lui.
        val hidden = a.prefs.hiddenPrograms
        val order = features(a.prefs.programOrder)
        shown.filter { it.feature.name !in hidden || (openOnCleaning && it.feature == Feature.CLEANING) }.ifEmpty { shown }
            .sortedBy { order.indexOf(it.feature) }
    }
    private val cleaning = progs.indexOfFirst { it.feature == Feature.CLEANING }
    private var selected = if (openOnCleaning && cleaning >= 0) cleaning else 0
    private var focusedIndex = selected
    private var editing = false
    private var lastStartMs = 0L
    private lateinit var turbo: HoldButton
    /** Rows of cards and their scroll view, when there are more than 4 programs. */
    private var scrollView: android.widget.ScrollView? = null
    private var rowsView: LinearLayout? = null
    /** The card shown enlarged ("pop"), so only a change of focus animates. */
    private var poppedIndex = -1

    companion object {
        /** Enlarged card ("pop") and the room kept for it above and below the rows. */
        private const val POP_SCALE = 1.10f
        private const val POP_ROOM = 24
        /** Programmes de l'écran, dans son ordre, pour le robot choisi (Réglages › Cuisson). */
        private val ORDER = listOf(
            Feature.KNEAD, Feature.STEAM, Feature.TOAST, Feature.YOGURT, Feature.CLEANING, Feature.MIXER,
            Feature.SMOOTHIE, Feature.EGGS, Feature.SOUS_VIDE, Feature.SLOW_COOK, Feature.FERMENT, Feature.RICE,
            Feature.KETTLE, Feature.PREWASH, Feature.LONG_CLEAN,
        )

        fun features(): List<Feature> = ORDER.filter { RobotProfiles.active.capabilities.has(it) }

        /**
         * Les programmes du robot dans l'ordre choisi (Réglages › Cuisson et balance) : d'abord ceux de [saved],
         * puis les autres (nouveaux, ou d'un autre robot) à la fin, dans l'ordre d'origine. Un nom inconnu est ignoré.
         */
        fun features(saved: List<String>): List<Feature> {
            val base = features()
            val chosen = saved.mapNotNull { n -> base.firstOrNull { it.name == n } }.distinct()
            return chosen + base.filter { it !in chosen }
        }
    }

    override fun build(): View {
        val root = Ui.vertical(c)
        root.setPadding(Ui.u(24), Ui.u(8), Ui.u(24), Ui.u(20))
        // 4 cartes par ligne. Jusqu'à 4 programmes, une ligne sur toute la hauteur ; au-delà (le Connect depuis
        // le yaourt, le Smart), des lignes qui défilent.
        val many = progs.size > 4
        val rows = Ui.vertical(c)
        var row = Ui.horizontal(c, Gravity.TOP)
        // La largeur d'une ligne (l'écran moins les marges), pour mesurer ses cartes avant l'affichage.
        val rowWidth = c.resources.displayMetrics.widthPixels - Ui.u(48)
        // Hauteur d'une ligne : celle de sa carte la plus haute, 400 au moins. Une carte grandit avec un réglage
        // de température (sous-vide, mijoter, fermenter), avec le bouton « Recette Lidl » du nettoyage, ou avec
        // un texte plus long dans une autre langue : à hauteur fixe, son bouton « Démarrer » était coupé.
        fun rowHeight(line: LinearLayout): Int {
            line.measure(View.MeasureSpec.makeMeasureSpec(rowWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            return maxOf(Ui.u(400), line.measuredHeight)
        }
        for ((i, p) in progs.withIndex()) {
            if (i > 0 && i % 4 == 0) {
                rows.addView(row, Ui.lp(Ui.MATCH, rowHeight(row), b = 16))
                row = Ui.horizontal(c, Gravity.TOP)
            }
            val card = Ui.vertical(c)
            card.setPadding(Ui.u(22), Ui.u(20), Ui.u(22), Ui.u(20))
            p.card = card
            val badge = FrameLayout(c)
            badge.background = Ui.round(Ui.ACCENT_DIM, 28f)
            badge.addView(Icon(c, p.icon, Ui.ACCENT_INK), Ui.flp(Ui.u(32), Ui.u(32), Gravity.CENTER))
            val head = Ui.horizontal(c, Gravity.CENTER_VERTICAL)
            head.addView(badge, LinearLayout.LayoutParams(Ui.u(56), Ui.u(56)))
            if (i == cleaning) rinseRecipe()?.let { r ->
                // La recette de rinçage du catalogue Lidl, quand elle est synchronisée : à droite de la pastille,
                // pour ne pas allonger la carte (sous le texte, elle poussait « Démarrer » hors de la carte).
                head.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f))
                // Sans icône : le nom doit tenir à côté de la pastille dans toutes les langues.
                head.addView(Ui.button(c, tr("Recette Lidl"), Ui.Style.GHOST, height = 44, textSize = 14f) {
                    a.app.recipes.get(r)?.let { a.push(RecipeScreen(a, it)) }
                }.apply { setPadding(Ui.u(14), 0, Ui.u(14), 0) }, Ui.lp(Ui.WRAP, Ui.WRAP, l = 8))
            }
            card.addView(head, Ui.lp())
            card.addView(Ui.ellipsize(Ui.text(c, p.name, 26f, Ui.TEXT, Ui.MEDIUM)), Ui.lp(t = 14))
            card.addView(Ui.text(c, p.text, 16f, Ui.TEXT2).apply { setLineSpacing(0f, 1.15f) }, Ui.lp(t = 6))
            card.addView(Ui.spacer(c, weight = 1f), LinearLayout.LayoutParams(1, 0, 1f))
            val dur = Ui.horizontal(c)
            val minusBtn = Ui.button(c, "", Ui.Style.SECONDARY, Icon.Kind.MINUS, height = 56) { selected = i; focusedIndex = i; editing = true; bump(p, -1) }
            p.minusIcon = minusBtn.getChildAt(0) as Icon
            dur.addView(minusBtn, Ui.lp(Ui.u(56), Ui.WRAP))
            // Le nombre en grand sur une ligne, l'unité en dessous : les cartes sont étroites à 4 par ligne.
            val gauge = Ui.vertical(c, Gravity.CENTER_HORIZONTAL)
            p.value = Ui.fitText(c, 38f, 24f, Ui.TEXT, Ui.LIGHT).apply { gravity = Gravity.CENTER }
            gauge.addView(p.value, Ui.lp(Ui.MATCH, Ui.u(45)))
            p.unit = Ui.text(c, "", 14f, Ui.TEXT2).apply { gravity = Gravity.CENTER }
            gauge.addView(p.unit, Ui.lp(Ui.MATCH, Ui.WRAP, t = 1))
            dur.addView(gauge, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            val plusBtn = Ui.button(c, "", Ui.Style.SECONDARY, Icon.Kind.PLUS, height = 56) { selected = i; focusedIndex = i; editing = true; bump(p, 1) }
            p.plusIcon = plusBtn.getChildAt(0) as Icon
            dur.addView(plusBtn, Ui.lp(Ui.u(56), Ui.WRAP))
            card.addView(dur, Ui.lp(t = 10))
            // A small row with − value +, for the temperature, the speed and the intensity.
            fun stepper(onBump: (Int) -> Unit): TextView {
                val t = Ui.horizontal(c, Gravity.CENTER_VERTICAL)
                t.addView(Ui.button(c, "", Ui.Style.SECONDARY, Icon.Kind.MINUS, height = 48) { selected = i; focusedIndex = i; editing = true; onBump(-1) }
                    .apply { setPadding(0, 0, 0, 0) }, Ui.lp(Ui.u(48), Ui.WRAP))
                val tv = Ui.text(c, "", 20f, Ui.TEXT).apply { gravity = Gravity.CENTER }
                t.addView(tv, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                t.addView(Ui.button(c, "", Ui.Style.SECONDARY, Icon.Kind.PLUS, height = 48) { selected = i; focusedIndex = i; editing = true; onBump(1) }
                    .apply { setPadding(0, 0, 0, 0) }, Ui.lp(Ui.u(48), Ui.WRAP))
                card.addView(t, Ui.lp(t = 8))
                return tv
            }
            // Température exacte (sous-vide, mijoter, fermenter), dans les bornes de l'appli d'origine.
            if (p.maxC > p.minC || (p.tempChoices?.size ?: 0) > 1) p.temp = stepper { bumpTemp(p, it) }
            if ((p.speedChoices?.size ?: 0) > 1) p.speedText = stepper { d -> p.speed = pick(p.speedChoices!!, p.speed, d); refresh() }
            if ((p.powerChoices?.size ?: 0) > 1) p.powerText = stepper { d -> p.power = pick(p.powerChoices!!, p.power, d); refresh() }
            p.start = Ui.button(c, tr("Démarrer"), Ui.Style.PRIMARY, Icon.Kind.PLAY, height = 66) {
                selected = i
                a.startJob(jobOf(p))
            }
            card.addView(p.start, Ui.lp(t = 14))
            card.isClickable = true
            card.setOnClickListener { selected = i; focusedIndex = i; editing = true; refresh() }
            row.addView(card, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (i % 4 != 3) rightMargin = Ui.u(16) })
        }
        // Dernière ligne incomplète : des places vides gardent la largeur des cartes.
        // Aussi avec 1 à 3 programmes (les autres masqués) : chaque carte garde le quart de la largeur (#132).
        if (progs.size % 4 != 0) for (k in progs.size % 4 until 4)
            row.addView(View(c), LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (k < 3) rightMargin = Ui.u(16) })
        if (many) {
            rows.addView(row, Ui.lp(Ui.MATCH, rowHeight(row)))
            // Room above and below for the enlarged card, which the scroll view would otherwise cut.
            // Below, also the room of the cooking bar, which covers the bottom of the screen: the last
            // row can still be scrolled above it.
            rows.setPadding(0, Ui.u(POP_ROOM), 0, Ui.u(POP_ROOM) + Ui.u(app.toque.ui.MachineBar.HEIGHT_BIG))
            rows.clipChildren = false
            for (k in 0 until rows.childCount) (rows.getChildAt(k) as? android.view.ViewGroup)?.clipChildren = false
            val scroll = Ui.scroll(c, rows)
            scroll.clipChildren = false
            scrollView = scroll
            rowsView = rows
            root.addView(scroll, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            // Ouvert sur un programme d'une ligne plus bas (le nettoyage, en fin de recette) : sa ligne est amenée
            // à l'écran. Sinon la molette lancerait un programme qu'on ne voit pas.
            if (selected >= 4) scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                    if (b <= t) return
                    v.removeOnLayoutChangeListener(this)
                    scroll.scrollTo(0, rows.getChildAt(selected / 4).top)
                }
            })
        } else {
            root.addView(row, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        }

        val bottom = Ui.horizontal(c)
        bottom.addView(Ui.text(c, tr("Turbo : impulsions à vitesse maximale, sans chauffe, 3 s maximum par appui."), 17f, Ui.TEXT2),
            LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        turbo = HoldButton(c, tr("Maintenir pour Turbo"), onDown = {
            a.turboDown(app.toque.core.machine.Accessory.BLADE)
        }, onUp = { a.machine.turboUp() })
        bottom.addView(turbo, Ui.lp(Ui.WRAP, Ui.u(64)))
        if (RobotProfiles.active.capabilities.has(Feature.TURBO)) root.addView(bottom, Ui.lp(t = 16))
        refresh()
        return root
    }

    private fun rinseRecipe(): String? =
        a.app.recipes.index.entries.firstOrNull { Programs.isRinseRecipe(it.title) }?.id

    private fun bump(p: Prog, dir: Int) {
        p.seconds = (p.seconds + dir * p.step).coerceIn(p.min, p.max)
        refresh()
    }

    private fun bumpTemp(p: Prog, dir: Int) {
        val choices = p.tempChoices
        p.celsius = if (choices != null) pick(choices, p.celsius, dir) else (p.celsius + dir).coerceIn(p.minC, p.maxC)
        refresh()
    }

    /** The value next to [current] in [choices], in the direction of [dir]. */
    private fun pick(choices: List<Int>, current: Int, dir: Int): Int {
        val i = choices.indexOf(current).let { if (it < 0) choices.indexOfFirst { v -> v >= current }.coerceAtLeast(0) else it }
        return choices[(i + dir).coerceIn(0, choices.size - 1)]
    }

    private fun jobOf(p: Prog): JobSpec {
        val k = p.k3502 ?: return p.make(p.seconds * 1000L, p.celsius)
        return if (k.single) K3502Programs.job(k, p.seconds, p.speed, p.celsius, p.power) else K3502Programs.job(k)
    }

    private fun refresh() {
        for ((i, p) in progs.withIndex()) {
            val s = p.seconds
            p.value.text = when {
                s < 60 -> s.toString()
                s >= 3600 -> String.format("%d:%02d", s / 3600, s / 60 % 60)
                s % 60 == 0 -> (s / 60).toString()
                else -> String.format("%d:%02d", s / 60, s % 60)
            }
            p.unit.text = if (s < 60) "s" else if (s >= 3600) "h" else "min"
            p.temp?.text = if (p.celsius > 0) "${p.celsius} °C" else tr("Sans chauffe")
            p.speedText?.text = tr("Vitesse %d", p.speed)
            p.powerText?.text = tr("Intensité %d", p.power)
            val isFocused = (i == focusedIndex)
            val isSelected = (i == selected)
            val isEditing = isSelected && editing
            val (strokeColor, strokeWidth) = when {
                isEditing -> Ui.ACCENT_INK to 2.5f
                isFocused -> Ui.TEXT3 to 2.5f
                isSelected -> Ui.ACCENT_INK to 1.5f
                else -> Ui.STROKE to 1f
            }
            p.card.background = Ui.round(if (isEditing) Ui.SURFACE2 else Ui.SURFACE, 26f, strokeColor, strokeWidth)
            p.value.setTextColor(if (isEditing) Ui.ACCENT_INK else Ui.TEXT)
            p.unit.setTextColor(if (isEditing) Ui.ACCENT_INK else Ui.TEXT2)
            val btnFg = if (isEditing) Ui.ACCENT_INK else Ui.TEXT
            p.minusIcon.color = btnFg
            p.plusIcon.color = btnFg
        }
        pop()
    }

    /**
     * The focused card grows a little ("pop") so its settings read better; the one before shrinks
     * back. Its row is brought on screen, so turning the knob goes through the cards in order.
     */
    private fun pop() {
        // K3502 only: its screen is small and the cards carry up to three settings.
        if (!isK3502 || focusedIndex == poppedIndex) return
        val previous = poppedIndex
        poppedIndex = focusedIndex
        progs.getOrNull(previous)?.card?.let { animatePop(it, 1f) }
        val card = progs.getOrNull(focusedIndex)?.card ?: return
        // Grows inwards at the edges, so it is never cut: the first row downwards, the last upwards,
        // the left column to the right and the right column to the left.
        val col = focusedIndex % 4
        val rowIndex = focusedIndex / 4
        val lastRow = (progs.size - 1) / 4
        card.post {
            card.pivotX = when (col) { 0 -> 0f; 3 -> card.width.toFloat(); else -> card.width / 2f }
            card.pivotY = when (rowIndex) { 0 -> 0f; lastRow -> card.height.toFloat(); else -> card.height / 2f }
            animatePop(card, POP_SCALE)
            val scroll = scrollView ?: return@post
            val row = rowsView?.getChildAt(rowIndex) ?: return@post
            // The cooking bar covers the bottom of the scroll view while a program runs.
            val covered = (a.machineBarSpace() - Ui.u(20)).coerceAtLeast(0)
            val grow = (row.height * (POP_SCALE - 1f)).toInt()
            val top = row.top - grow
            val bottom = row.bottom + grow - (scroll.height - covered)
            if (scroll.scrollY > top) scroll.smoothScrollTo(0, top)
            else if (scroll.scrollY < bottom) scroll.smoothScrollTo(0, minOf(top, bottom))
        }
    }

    private fun animatePop(v: View, scale: Float) {
        v.animate().cancel()
        v.translationZ = if (scale > 1f) Ui.uf(12f) else 0f
        // Rows are separate views and the next one is drawn later: the card's row is raised too,
        // or the row below covers the bottom of the enlarged card.
        (v.parent as? View)?.translationZ = if (scale > 1f) Ui.uf(12f) else 0f
        v.animate().scaleX(scale).scaleY(scale).setDuration(160)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).start()
    }

    override fun onSnapshot(s: Snapshot) {
        for (p in progs) Ui.setButtonEnabled(p.start, !s.busy)
        turbo.isEnabled = !s.busy || s.turboActive
        turbo.alpha = if (turbo.isEnabled) 1f else 0.35f
    }

    override fun onKnob(delta: Int): Boolean {
        if (editing) {
            bump(progs[selected], delta)
        } else {
            val next = (focusedIndex + delta).coerceIn(0, progs.size - 1)
            if (next != focusedIndex) {
                focusedIndex = next
                refresh()
            }
        }
        return true
    }

    private fun launchSelected() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastStartMs < 600L) return
        lastStartMs = now
        editing = false
        val p = progs[selected]
        a.startJob(jobOf(p))
        refresh()
    }

    override fun onKnobPress(): Boolean {
        val s = a.snapshot
        if (s.busy) {
            a.machine.pause { a.refusal(it) }
            editing = false
            refresh()
            return true
        }
        if (editing) {
            launchSelected()
        } else {
            selected = focusedIndex
            editing = true
            refresh()
        }
        return true
    }

    override val wantsKnobLongPress: Boolean get() = true

    override fun onKnobDoubleClick(): Boolean {
        if (!a.snapshot.busy) {
            selected = focusedIndex
            launchSelected()
            return true
        }
        return false
    }

    override fun onKnobLongPress(): Boolean {
        if (editing) {
            editing = false
            refresh()
            return true
        }
        a.back()
        return true
    }
}
