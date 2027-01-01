package de.nullhundert.app

import androidx.annotation.StringRes
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONObject

/** Was sich durch einen Umbau ändern kann. Leere Werte sind null. */
data class Specs(
    val kw: Double? = null,
    val nm: Double? = null,
    val rpm: Double? = null,
    val kg: Double? = null,
    /** Stirnfläche in m² */
    val area: Double? = null,
    val cw: Double? = null,
    val tyre: String = "",
    val note: String = "",
)

data class Car(
    val id: String,
    val make: String = "",
    val model: String = "",
    val color: Int = Garage.COLORS.first(),
    /** Dateiname, siehe Photos */
    val photo: String? = null,
    val year: Int? = null,
    val ccm: Int = 0,
    /** B Benzin, D Diesel, E Elektro, G Gas, H Hybrid, W Wasserstoff */
    val fuel: String? = null,
    /** F Front, R Heck, A Allrad */
    val drive: String? = null,
    /** Einzelne Motoren bei Hybriden */
    val engineKw: Double? = null,
    val electricKw: Double? = null,
    /** cm */
    val width: Double? = null,
    val height: Double? = null,
    /** 0–100 laut Hersteller */
    val zero: Double? = null,
    val stock: Specs = Specs(),
    /** Abweichungen von der Serie */
    val mod: Specs? = null,
) {
    val name get() = listOf(make, model).filter { it.isNotEmpty() }.joinToString(" ")

    /** Werte, mit denen das Auto gerade fährt: Serie, darüber die Abweichungen. */
    val current: Specs
        get() = Specs(
            mod?.kw ?: stock.kw, mod?.nm ?: stock.nm, mod?.rpm ?: stock.rpm, mod?.kg ?: stock.kg,
            mod?.area ?: stock.area ?: Garage.frontalArea(width, height), mod?.cw ?: stock.cw,
            mod?.tyre?.ifEmpty { null } ?: stock.tyre, mod?.note.orEmpty()
        )

    /** Leistung, Gewicht und Leistungsgewicht in einer Zeile, nur was bekannt ist. */
    val specText: String
        get() = current.run {
            listOfNotNull(
                kw?.let { Garage.powerText(it) }, nm?.let { "${it.roundToInt()} Nm" }, kg?.let { "${it.roundToInt()} kg" },
                if (kw != null && kg != null) "${Garage.decimal(kg / if (Units.kw) kw else Garage.toPs(kw), 1)} kg/${Units.powerName}" else null
            ).joinToString(" · ") { it.replace(' ', '\u00A0') } // Zahl und Einheit bleiben in einer Zeile
        }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("make", make).put("model", model).put("color", color)
        .put("photo", photo).put("year", year).put("ccm", ccm).put("fuel", fuel).put("drive", drive)
        .put("engineKw", engineKw).put("electricKw", electricKw).put("width", width).put("height", height)
        .put("zero", zero).put("stock", stock.toJson()).put("mod", mod?.toJson())

    companion object {
        fun parse(o: JSONObject) = Car(
            o.getString("id"), o.optString("make"), o.optString("model"), o.optInt("color", Garage.COLORS.first()), o.text("photo"),
            o.number("year")?.toInt(), o.optInt("ccm"), o.text("fuel"), o.text("drive"), o.number("engineKw"),
            o.number("electricKw"), o.number("width"), o.number("height"), o.number("zero"),
            o.optJSONObject("stock")?.let(::specs) ?: Specs(), o.optJSONObject("mod")?.let(::specs)
        )

        private fun specs(o: JSONObject) = Specs(
            o.number("kw"), o.number("nm"), o.number("rpm"), o.number("kg"), o.number("area"), o.number("cw"),
            o.optString("tyre"), o.optString("note")
        )

        private fun Specs.toJson() = JSONObject().put("kw", kw).put("nm", nm).put("rpm", rpm).put("kg", kg)
            .put("area", area).put("cw", cw).put("tyre", tyre).put("note", note)
    }
}

fun JSONObject.number(key: String): Double? = if (isNull(key)) null else getDouble(key)
fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)

object Garage {

    private const val PS_PER_KW = 1.35962

    /** So viel von Breite mal Höhe nimmt ein Pkw von vorn üblicherweise ein. */
    private const val FILL = 0.84

    /** Farben für Profilbilder, alle mit gut lesbarem Weiß darauf. */
    val COLORS = listOf(0xFF0060DF, 0xFFC4281C, 0xFF1B7A35, 0xFF8A4FC7, 0xFFB35A00, 0xFF48484C).map { it.toInt() }

    val DRIVES = listOf("F" to R.string.drive_front, "R" to R.string.drive_rear, "A" to R.string.drive_all)

    val FUELS = mapOf(
        "B" to R.string.fuel_petrol, "D" to R.string.fuel_diesel, "E" to R.string.fuel_electric,
        "G" to R.string.fuel_gas, "H" to R.string.fuel_hybrid, "W" to R.string.fuel_hydrogen
    )

    fun toPs(kw: Double) = kw * PS_PER_KW
    fun fromPs(ps: Double) = ps / PS_PER_KW

    fun frontalArea(width: Double?, height: Double?) =
        if (width == null || height == null) null else width * height * FILL / 10_000

    fun decimal(value: Double, digits: Int): String = String.format(Language.locale, "%.${digits}f", value)

    fun powerText(kw: Double) = listOf("${toPs(kw).roundToInt()} PS", "${kw.roundToInt()} kW").let { if (Units.kw) it.reversed() else it }.let { (first, second) -> "$first ($second)" }

    /** Zahl für ein Eingabefeld, ohne überflüssige Nullen. */
    fun plain(value: Double?): String {
        if (value == null) return ""
        val digits = String.format(Locale.ROOT, "%.3f", value).trimEnd('0').substringAfter('.').length
        return decimal(value, digits)
    }

    /** null bei leerem Feld, NaN bei unlesbarer Eingabe. */
    fun parse(text: String): Double? {
        val clean = text.trim().replace(',', '.')
        return when {
            clean.isEmpty() -> null
            NUMBER.matches(clean) -> clean.toDouble()
            else -> Double.NaN
        }
    }

    /** Reifengröße wie 225/45 R17 einheitlich geschrieben, null bei unlesbarer Eingabe. */
    fun tyre(text: String): String? =
        TYRE.find(text.trim())?.destructured?.let { (width, side, rim) -> "$width/$side R$rim" }

    private val NUMBER = Regex("""\d+(\.\d+)?""")
    private val TYRE = Regex("""^(\d{3})\s*/\s*(\d{2})\s*[-/ ]?\s*(?:Z?R)?\s*(\d{2})\b""", RegexOption.IGNORE_CASE)
}

/** Werte eines Autos als Eingabe. exactKw merkt sich die ungerundete Leistung, damit 450 PS auch 450 PS bleiben. */
data class SpecsForm(
    val kw: String = "", val ps: String = "", val exactKw: Double? = null,
    val nm: String = "", val rpm: String = "", val kg: String = "",
    val area: String = "", val cw: String = "", val tyre: String = "", val note: String = "",
) {
    constructor(s: Specs) : this(
        whole(s.kw), whole(s.kw?.let(Garage::toPs)), s.kw, Garage.plain(s.nm), Garage.plain(s.rpm), Garage.plain(s.kg),
        Garage.plain(s.area), Garage.plain(s.cw), s.tyre, s.note
    )

    /** kW und PS gehören zusammen: Wer das eine ändert, ändert das andere mit. */
    fun withKw(text: String): SpecsForm {
        val value = Garage.parse(text)?.takeIf { !it.isNaN() }
        return copy(kw = text, ps = whole(value?.let(Garage::toPs)), exactKw = value)
    }

    fun withPs(text: String): SpecsForm {
        val value = Garage.parse(text)?.takeIf { !it.isNaN() }?.let(Garage::fromPs)
        return copy(ps = text, kw = whole(value), exactKw = value)
    }

    fun read(): Specs {
        val power = if (kw.isBlank() && ps.isBlank()) null else exactKw ?: Double.NaN
        return Specs(
            check(power, R.string.power, 3.0, 3000.0),
            check(Garage.parse(nm), R.string.torque, 10.0, 20_000.0),
            check(Garage.parse(rpm), R.string.rated_rpm, 500.0, 25_000.0),
            check(Garage.parse(kg), R.string.weight, 100.0, 10_000.0),
            check(Garage.parse(area), R.string.frontal_area, 0.3, 12.0),
            check(Garage.parse(cw), R.string.drag, 0.1, 1.5),
            if (tyre.isBlank()) "" else Garage.tyre(tyre) ?: throw InvalidValue(R.string.tyres),
            note.trim()
        )
    }

    companion object {
        private fun whole(value: Double?) = value?.roundToInt()?.toString().orEmpty()
    }
}

/** Ein Feld lässt sich nicht lesen oder liegt außerhalb des Möglichen. modified heißt: bei den Abweichungen. */
class InvalidValue(@param:StringRes val label: Int, val modified: Boolean = false) : Exception()

private fun check(value: Double?, @StringRes label: Int, min: Double, max: Double): Double? {
    if (value != null && !(value >= min && value <= max)) throw InvalidValue(label)
    return value
}

/** Eingaben für ein Auto. car liefert alles, was sich nicht eintippen lässt. */
data class CarForm(
    val car: Car, val isNew: Boolean,
    val make: String = car.make, val model: String = car.model,
    val year: String = car.year?.toString().orEmpty(),
    val width: String = Garage.plain(car.width), val height: String = Garage.plain(car.height),
    val zero: String = Garage.plain(car.zero), val drive: String? = car.drive,
    val color: Int = car.color, val photo: String? = car.photo,
    val stock: SpecsForm = SpecsForm(car.stock),
    val tuned: Boolean = car.mod != null, val mod: SpecsForm = SpecsForm(car.mod ?: Specs()),
    /** Angaben für die Leistungsschätzung aufgeklappt */
    val more: Boolean = false,
    val error: InvalidValue? = null, val nameless: Boolean = false,
) {
    /** Geschätzte Stirnfläche zu den eingetippten Maßen, als Vorschlag im leeren Feld. */
    val suggestedArea: String
        get() = Garage.frontalArea(Garage.parse(width), Garage.parse(height))?.takeIf { !it.isNaN() }
            ?.let { Garage.decimal(it, 2) }.orEmpty()

    /** Wirft InvalidValue. */
    fun read(): Car {
        val specs = if (!tuned) null else try {
            mod.read().takeIf { it != Specs() }
        } catch (e: InvalidValue) {
            throw InvalidValue(e.label, modified = true)
        }
        return car.copy(
            make = make.trim(), model = model.trim(), color = color, photo = photo, drive = drive,
            year = check(Garage.parse(year), R.string.year, 1885.0, 2100.0)?.toInt(),
            width = check(Garage.parse(width), R.string.width, 100.0, 300.0),
            height = check(Garage.parse(height), R.string.height, 80.0, 400.0),
            zero = check(Garage.parse(zero), R.string.maker_zero, 1.0, 60.0),
            stock = stock.read(), mod = specs
        )
    }
}

/** Beladung eines Laufs. tank ist die Füllung von 0 bis 1, Leeres ist null. */
data class Load(val people: Int = 1, val extra: Double = 0.0, val tank: Double? = null, val temperature: Double? = null) {

    fun toJson(): JSONObject =
        JSONObject().put("people", people).put("extra", extra).put("tank", tank).put("temperature", temperature)

    companion object {
        fun parse(o: JSONObject) = Load(o.getInt("people"), o.getDouble("extra"), o.number("tank"), o.number("temperature"))
    }
}

/** time gehört zum Lauf, measured ist die Temperatur vom Wetterdienst. */
data class LoadForm(
    val time: Long, val measured: Double?, val people: Int, val tank: Double?,
    val extra: String, val temperature: String, val error: InvalidValue? = null,
) {
    constructor(time: Long, measured: Double?, load: Load) : this(
        time, measured, load.people, load.tank, if (load.extra > 0) Garage.plain(load.extra) else "", Garage.plain(load.temperature)
    )

    /** Wirft InvalidValue. */
    fun read(): Load {
        val degrees = temperature.trim().replace('−', '-')
        val size = Garage.parse(degrees.removePrefix("-"))
        return Load(
            people, check(Garage.parse(extra), R.string.luggage, 0.0, 2000.0) ?: 0.0, tank,
            check(if (degrees.startsWith("-")) size?.times(-1) else size, R.string.outside_temperature, -40.0, 60.0)
        )
    }
}
