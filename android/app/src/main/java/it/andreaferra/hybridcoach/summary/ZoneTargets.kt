package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Obiettivi per fascia di intensità, come il Load Focus di Garmin: non si riparte ogni lunedì,
 * è il carico delle ultime 4 settimane (finestra mobile) in ogni fascia contro un range ottimale.
 *
 * 1. Base dei range = carico delle 4 settimane nel Load Focus (bici, corsa… e palestra; non le camminate), come Garmin;
 *    senza carico nel periodo = forma (CTL) × 28 × [1,0 – 1,2]
 *    (1,0 mantiene la forma, 1,2 la fa crescere senza strappi). Più sei allenato, più alto l'obiettivo, come Garmin.
 * 2. Range di ogni fascia = quel carico × la sua quota ottimale (bassa 25-55%, alta 45-75%, anaerobica 2-30%, tarate su Garmin).
 * 3. Il carico di ogni uscita va tutto nella fascia del suo beneficio principale ([bandLoads]); quanto manca tiene conto
 *    che aggiungendo carico cresce anche il totale ([missingLoads]) e si traduce anche in tempo con il carico per ora
 *    della fascia (50 / 80 / 120 punti all'ora).
 * Funzioni pure: testate in ZoneTargetsTest. Costanti in CoachConfig.ZoneTargets.
 */

/** [benefit]: il nome del beneficio principale come in Garmin Connect. */
enum class ZoneBand(val label: String, val benefit: String) {
    LOW("Aerobica bassa", "Base"), HIGH("Aerobica alta", "Tempo/Soglia"), ANAEROBIC("Anaerobica", "Anaerobico/VO2max")
}

/** Zone per il beneficio aerobico (bassa/alta): quelle di FC, come Garmin; altrimenti quelle della fonte. */
val ActivityItem.benefitZones: IntensitySplit? get() = hrZones ?: zones

/**
 * Beneficio principale dell'uscita (solo sport aerobici), come Garmin: l'anaerobico dai **watt** (la FC non vede le
 * ripetute brevi; anche Garmin usa FC e potenza per l'effetto anaerobico), bassa/alta dalla **FC**.
 */
val ActivityItem.benefit: ZoneBand? get() = when {
    benefitBand != null -> benefitBand
    kind == ActivityKind.STRENGTH -> strengthBenefit(sessionRpe ?: rpe?.toDouble())
    kind.endurance -> primaryBand(benefitZones, powerZones ?: benefitZones)
    else -> null
}

/** Palestra come Garmin: Base, anaerobica se la seduta è dura (RPE ≥ 7). */
fun strengthBenefit(rpe: Double?): ZoneBand =
    if (rpe != null && rpe >= CoachConfig.TrainingStatus.BENEFIT_STRENGTH_ANAEROBIC_RPE) ZoneBand.ANAEROBIC else ZoneBand.LOW

/**
 * Beneficio di un'uscita aerobica tarato su Garmin: anaerobico dai watt (o dalla FC se manca la potenza);
 * poi alto se la FC media è almeno l'85,5% della FC di soglia (o, senza soglia, l'80% della massima);
 * senza FC media, dal tempo in Z3+ ([primaryBand]).
 */
fun enduranceBenefit(a: ActivityItem, maxHr: Int?, thresholdHr: Int? = null): ZoneBand {
    val c = CoachConfig.TrainingStatus
    val zonesForAna = a.powerZones ?: a.benefitZones
    if (primaryBand(null, zonesForAna) == ZoneBand.ANAEROBIC) return ZoneBand.ANAEROBIC
    if (a.avgHr != null && thresholdHr != null && thresholdHr > 0) {
        return if (a.avgHr >= c.BENEFIT_HIGH_LTHR_PCT * thresholdHr) ZoneBand.HIGH else ZoneBand.LOW
    }
    if (a.avgHr != null && maxHr != null && maxHr > 0) {
        return if (a.avgHr >= c.BENEFIT_HIGH_HR_PCT * maxHr) ZoneBand.HIGH else ZoneBand.LOW
    }
    return primaryBand(a.benefitZones, null)
}

/** Attività che entrano nel Load Focus, come Garmin: sport aerobici e palestra, non le camminate (rilevate in automatico). */
val ActivityItem.inLoadFocus: Boolean get() =
    kind != ActivityKind.WALK && (kind.endurance || kind == ActivityKind.STRENGTH)

/**
 * Attività per il Load Focus più la palestra registrata **solo** nell'app (o la parte che l'orologio non conta), così il
 * totale di forza è lo stesso di [dailyLoads]: per ogni giorno il valore più alto tra sedute e palestra dell'app, mai la
 * somma. Serve solo ai calcoli per fascia: queste righe non sono attività da mostrare.
 */
fun withAppGymForFocus(activities: List<ActivityItem>, gym: List<GymEntry>): List<ActivityItem> {
    val strengthByDay = activities.filter { it.kind == ActivityKind.STRENGTH }.groupBy { it.date }
    return activities + gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }.mapNotNull { (date, entries) ->
        val info = gymDayInfo(entries) ?: return@mapNotNull null
        val sessions = strengthByDay[date].orEmpty()
        val rest = (info.load - sessions.sumOf(::activityLoad)).roundToInt()
        if (rest <= 0) return@mapNotNull null
        ActivityItem(
            source = ActivitySource.MANUAL, kind = ActivityKind.STRENGTH, date = date, start = null,
            title = "Palestra (app)", durationSec = info.durationMin * 60, load = rest,
            // Se c'è già una seduta è la stessa vista due volte: stessa fascia, non si divide
            benefitBand = sessions.maxByOrNull { it.durationSec ?: 0 }?.benefit ?: strengthBenefit(info.rpe),
        )
    }
}

@Serializable
data class BandTarget(
    val band: ZoneBand,
    /** Carico in questa fascia nelle ultime 4 settimane e range ottimale. */
    val load: Int,
    val minLoad: Int,
    val maxLoad: Int,
    /** Punti da aggiungere in questa fascia per arrivare alla quota minima ([missingLoads]); 0 = non manca nulla. */
    val missingLoad: Int = (minLoad - load).coerceAtLeast(0),
) {
    /** Quanto manca al minimo, in tempo di allenamento in questa fascia. */
    val missingSec get() = (missingLoad / loadPerHour(band) * 3600).roundToInt()
    val over get() = load > maxLoad
    /** Raggiunto: dentro il range, o oltre solo per l'aerobica bassa (fondo in più non è un problema). */
    val reached get() = missingLoad == 0 && (!over || band == ZoneBand.LOW)
}

@Serializable
data class ZoneTargets(
    val bands: List<BandTarget>,
    /** Forma aerobica usata (CTL) e carico aerobico consigliato e fatto nelle ultime 4 settimane. */
    val ctl: Int,
    val totalMin: Int,
    val totalMax: Int,
    val total: Int,
    val message: String,
)

/** Carico per ora di una fascia (CoachConfig.ZoneTargets). */
fun loadPerHour(band: ZoneBand): Double = with(CoachConfig.ZoneTargets) {
    when (band) {
        ZoneBand.LOW -> LOAD_PER_HOUR_LOW
        ZoneBand.HIGH -> LOAD_PER_HOUR_HIGH
        ZoneBand.ANAEROBIC -> LOAD_PER_HOUR_ANAEROBIC
    }
}

/**
 * Beneficio principale di un'uscita, come Garmin (che lo decide dalla FC: si usano le zone FC, [benefitZones]):
 * anaerobica se almeno 3 minuti e il 10% del tempo sopra soglia,
 * aerobica alta se almeno il 25% del tempo in Z3 o più, altrimenti aerobica bassa (anche senza zone).
 */
fun primaryBand(zones: IntensitySplit?, anaerobicZones: IntensitySplit? = zones): ZoneBand = with(CoachConfig.TrainingStatus) {
    val p = anaerobicZones?.takeIf { it.totalSec > 0 }
    if (p != null && p.anaerobicSec >= BENEFIT_ANAEROBIC_MIN_SEC && p.anaerobicSec >= BENEFIT_ANAEROBIC_SHARE * p.totalSec) {
        return ZoneBand.ANAEROBIC
    }
    val z = zones?.takeIf { it.totalSec > 0 } ?: return ZoneBand.LOW
    if (z.highSec + z.anaerobicSec >= BENEFIT_HIGH_SHARE * z.totalSec) ZoneBand.HIGH else ZoneBand.LOW
}

/**
 * Carico di un'attività per fascia: come il Load Focus di Garmin, **tutto** nella fascia del suo beneficio
 * principale ([primaryBand]); dividerlo per minuti dava al tuo aerobico alto il 21% contro il 39% di Garmin.
 */
fun bandLoads(load: Double, zones: IntensitySplit?): Triple<Double, Double, Double> = bandLoads(load, primaryBand(zones))

fun bandLoads(load: Double, band: ZoneBand): Triple<Double, Double, Double> = when (band) {
    ZoneBand.LOW -> Triple(load, 0.0, 0.0)
    ZoneBand.HIGH -> Triple(0.0, load, 0.0)
    ZoneBand.ANAEROBIC -> Triple(0.0, 0.0, load)
}

/**
 * Quanti punti aggiungere in ogni fascia sotto la quota minima [minShares] per arrivarci. Il carico aggiunto fa crescere
 * anche il totale, quindi non basta "minimo − fatto": con 600 punti di cui 200 di alta (minimo 45%) ne servono 127, non 70
 * (270 su 670 è ancora il 40%). Le fasce che mancano si risolvono insieme: totale finale = carico delle altre / (1 − quote).
 */
fun missingLoads(loads: List<Double>, minShares: List<Double>): List<Double> {
    val total = loads.sum()
    if (total <= 0) return loads.map { 0.0 }
    val missing = loads.indices.filter { loads[it] < minShares[it] * total - 1e-9 }
    val finalTotal = (total - missing.sumOf { loads[it] }) / (1 - missing.sumOf { minShares[it] })
    return loads.indices.map { if (it in missing) minShares[it] * finalTotal - loads[it] else 0.0 }
}

/**
 * Obiettivi delle ultime 4 settimane (finestra mobile fino a oggi). I range sono quote del carico fatto nel
 * Load Focus (come Garmin, che scala i range sul carico: 3-30/12 bassa 123-334, alta 265-477 su 634); senza
 * carico nel periodo si usa la forma ([aerobicCtl] × 28). Sotto la forma minima non si propone nulla.
 */
fun zoneTargets(activities: List<ActivityItem>, today: LocalDate, aerobicCtl: Double): ZoneTargets? {
    val c = CoachConfig.ZoneTargets
    val f = CoachConfig.TrainingStatus
    if (aerobicCtl < c.MIN_CTL) return null
    val from = today.minusDays(f.FOCUS_DAYS - 1)
    var low = 0.0; var high = 0.0; var ana = 0.0
    activities.filter { it.inLoadFocus && !it.date.isBefore(from) && !it.date.isAfter(today) }.forEach { a ->
        val (l, h, an) = bandLoads(activityLoad(a), a.benefit ?: ZoneBand.LOW)
        low += l; high += h; ana += an
    }
    val done = low + high + ana
    val totalMin = if (done > 0) done else aerobicCtl * f.FOCUS_DAYS * c.WEEK_LOAD_MIN_FACTOR
    val totalMax = if (done > 0) done else aerobicCtl * f.FOCUS_DAYS * c.WEEK_LOAD_MAX_FACTOR
    val missing = missingLoads(
        listOf(low, high, ana),
        listOf(f.FOCUS_LOW_RANGE.start, f.FOCUS_HIGH_RANGE.start, f.FOCUS_ANAEROBIC_RANGE.start),
    )
    fun target(band: ZoneBand, range: ClosedFloatingPointRange<Double>, load: Double): BandTarget {
        val minLoad = (totalMin * range.start).roundToInt()
        return BandTarget(
            band = band,
            load = load.roundToInt(),
            minLoad = minLoad,
            maxLoad = (totalMax * range.endInclusive).roundToInt(),
            // Senza carico nel periodo i range vengono dalla forma e non si spostano: manca l'intero minimo
            missingLoad = if (done > 0) ceil(missing[band.ordinal] - 1e-9).toInt() else minLoad,
        )
    }
    val bands = listOf(
        target(ZoneBand.LOW, f.FOCUS_LOW_RANGE, low),
        target(ZoneBand.HIGH, f.FOCUS_HIGH_RANGE, high),
        target(ZoneBand.ANAEROBIC, f.FOCUS_ANAEROBIC_RANGE, ana),
    )
    return ZoneTargets(
        bands = bands,
        ctl = aerobicCtl.roundToInt(),
        totalMin = totalMin.roundToInt(),
        totalMax = totalMax.roundToInt(),
        total = (low + high + ana).roundToInt(),
        message = targetsMessage(bands),
    )
}

/** Il consiglio: quali fasce mancano (con il tempo indicativo per recuperarle) e quali sono in eccesso. */
fun targetsMessage(bands: List<BandTarget>): String {
    val missing = bands.filter { it.missingLoad > 0 }
    val over = bands.filter { it.over && it.band != ZoneBand.LOW }
    val parts = mutableListOf<String>()
    if (missing.isEmpty() && over.isEmpty()) parts += "Allenamento equilibrato: tutte e tre le zone nel range"
    if (missing.isNotEmpty()) {
        parts += "Manca " + missing.joinToString(" e ") { it.band.label.lowercase() } + ": circa " +
            missing.joinToString(" e ") { "${formatDuration(it.missingSec)} in ${it.band.label.lowercase()}" } +
            " in più per arrivare al minimo consigliato (meno se sostituisci uscite di un'altra zona)"
    }
    over.forEach { parts += "${it.band.label} in eccesso: per qualche giorno meglio lavori più tranquilli" }
    return parts.joinToString(". ") + "."
}

fun formatDuration(sec: Int): String {
    val m = (sec + 30) / 60
    return when {
        m >= 60 && m % 60 == 0 -> "${m / 60} h"
        m >= 60 -> "${m / 60} h ${m % 60} min"
        else -> "$m min"
    }
}
