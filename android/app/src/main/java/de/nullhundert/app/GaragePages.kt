package de.nullhundert.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.text.Normalizer
import kotlin.math.roundToInt

/** Rundes Profilbild: Foto oder Farbe, ohne Auto das Zeichen für „Gast“. */
@Composable
fun Avatar(car: Car?, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val photo = car?.photo
    val bitmap = remember(photo) { photo?.let { Photos.load(context, it) }?.asImageBitmap() }
    if (bitmap != null) {
        Image(bitmap, null, modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        Box(
            modifier.size(size).background(Color(car?.color ?: Garage.COLORS.first()), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(if (car == null) R.drawable.profile_guest else R.drawable.profile_car), null,
                Modifier.size(size * 0.6f), Color.White
            )
        }
    }
}

@Composable
private fun engineText(ccm: Int, fuel: String?) = listOfNotNull(
    if (ccm > 0) "${Garage.decimal(ccm / 1000.0, 1)} l" else null, Garage.FUELS[fuel]?.let { stringResource(it) }
).joinToString(" ")

/** Liste der Autos zum Bearbeiten. Welches gerade fährt, wählt man über das Profilbild. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GarageList(cars: List<Car>, onEdit: (Car) -> Unit, onAdd: () -> Unit) = Group {
    cars.forEachIndexed { i, car ->
        SegmentedListItem(
            onClick = { onEdit(car) },
            shapes = ListItemDefaults.segmentedShapes(i, cars.size + 1),
            colors = listColors(),
            leadingContent = { Avatar(car, 40.dp) },
            supportingContent = {
                Column {
                    Text(car.specText.ifEmpty { stringResource(R.string.car_empty) })
                    if (car.mod != null) {
                        Text(car.mod.note.ifEmpty { stringResource(R.string.car_modified) }, color = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
        ) { Text(car.name) }
    }
    SegmentedListItem(
        onClick = onAdd,
        shapes = ListItemDefaults.segmentedShapes(cars.size, cars.size + 1),
        colors = listColors(),
        leadingContent = { Icon(painterResource(R.drawable.add), null) }
    ) { Text(stringResource(R.string.car_add)) }
}

// --- Auswahl aus der Autoliste ---

/** Marke, Modell, Baujahr und Motor nacheinander. */
data class Picker(val make: CarList.Make? = null, val model: CarList.Model? = null, val year: Int? = null) {

    val title: Int
        get() = when {
            make == null -> R.string.make
            model == null -> R.string.model
            year == null -> R.string.year
            else -> R.string.engine
        }

    /** Was schon gewählt ist. */
    val chosen get() = listOfNotNull(make?.name, model?.name, year?.toString()).joinToString(" ")

    /** Ein Schritt zurück, null vor dem ersten. */
    fun back(): Picker? = when {
        make == null -> null
        model == null -> Picker()
        year == null -> Picker(make)
        else -> Picker(make, model)
    }
}

private class Option(val label: String, val detail: String? = null, val onClick: () -> Unit)

private val Ignored = Regex("[^\\p{L}\\p{N}]")
private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Ignored, "").lowercase()

/** onDone öffnet danach das Formular. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PickerPage(picker: Picker, padding: PaddingValues, onChange: (Picker) -> Unit, onDone: (Car) -> Unit) {
    val context = LocalContext.current
    val (make, model, year) = picker
    var makes by remember { mutableStateOf<List<CarList.Make>?>(null) }
    var models by remember(make) { mutableStateOf<List<CarList.Model>?>(null) }
    var failed by remember(make) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by remember(make) { mutableStateOf("") }

    LaunchedEffect(make, attempt) {
        failed = false
        try {
            if (make == null) makes = CarList.makes(context) else models = CarList.models(context, make)
        } catch (e: IOException) {
            failed = true
        }
    }

    val options: List<Option>? = when {
        make == null -> makes?.map { Option(it.name) { onChange(Picker(it)) } }
        model == null -> models?.map { Option(it.name) { onChange(Picker(make, it)) } }
        year == null -> model.variants.map { it.year }.distinct().map { chosen ->
            Option("$chosen") {
                val found = model.variants.filter { it.year == chosen }
                if (found.size == 1) onDone(found[0].toCar(make.name, model.name)) else onChange(Picker(make, model, chosen))
            }
        }
        else -> model.variants.filter { it.year == year }.map {
            val electric = if (it.electric > 0) " + ${it.electric.roundToInt()} kW" else ""
            Option(Garage.powerText(it.kw) + electric, "${engineText(it.ccm, it.fuel)} · ${it.kg.roundToInt()} kg") {
                onDone(it.toCar(make.name, model.name))
            }
        }
    }
    val wanted = plain(query)
    val shown = if (model != null || wanted.isEmpty()) options else options?.filter { wanted in plain(it.label) }

    LazyColumn(
        Modifier.fillMaxSize().consumeWindowInsets(padding).imePadding(),
        contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item("head") {
            Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (model == null) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.search)) },
                        singleLine = true, shape = CircleShape,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search)
                    )
                }
                SegmentedListItem(
                    onClick = { onDone(Car(System.currentTimeMillis().toString(), make?.name.orEmpty(), model?.name.orEmpty())) },
                    shapes = ListItemDefaults.segmentedShapes(0, 1), colors = listColors(),
                    trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
                ) { Text(stringResource(R.string.car_manual)) }
            }
        }
        if (failed) item("failed") {
            InfoCard {
                Text(stringResource(R.string.list_failed))
                TextButton({ attempt++ }) { Text(stringResource(R.string.retry)) }
            }
        } else if (shown == null) item("loading") {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularWavyProgressIndicator() }
        } else if (shown.isEmpty()) item("empty") {
            Soft(stringResource(R.string.list_nothing), Modifier.padding(horizontal = 4.dp))
        } else {
            itemsIndexed(shown) { i, option ->
                SegmentedListItem(
                    onClick = option.onClick,
                    shapes = ListItemDefaults.segmentedShapes(i, shown.size),
                    colors = listColors(),
                    supportingContent = option.detail?.let { { Text(it) } }
                ) { Text(option.label) }
            }
            if (year != null) item("source") {
                Soft(stringResource(R.string.list_source), Modifier.padding(start = 4.dp, top = 10.dp))
            }
        }
    }
}

// --- Formular ---

@Composable
internal fun Field(
    label: Int, value: String, modifier: Modifier = Modifier, unit: String? = null, numeric: Boolean = true, placeholder: String = "",
    keyboard: KeyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text, onChange: (String) -> Unit
) = OutlinedTextField(
    value, { onChange(it.take(if (numeric) 6 else 60)) }, modifier.fillMaxWidth(),
    label = { Text(stringResource(label) + unit?.let { " ($it)" }.orEmpty(), maxLines = 1) },
    placeholder = if (placeholder.isEmpty()) null else { { Text(placeholder, maxLines = 1) } },
    singleLine = true, shape = FieldShape,
    keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Next)
)

@Composable
internal fun Halves(content: @Composable (Modifier) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { content(Modifier.weight(1f)) }

/** Leistung in kW und PS nebeneinander, beide lassen sich eintippen. */
@Composable
private fun PowerFields(form: SpecsForm, stock: SpecsForm? = null, onChange: (SpecsForm) -> Unit) = Halves { half ->
    Field(R.string.power, form.kw, half, "kW", placeholder = stock?.kw.orEmpty()) { onChange(form.withKw(it)) }
    Field(R.string.power, form.ps, half, "PS", placeholder = stock?.ps.orEmpty()) { onChange(form.withPs(it)) }
}

/** Profilbild: Farbe oder Foto. */
@Composable
private fun Look(form: CarForm, onChange: (CarForm) -> Unit, onPhoto: () -> Unit) =
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Avatar(form.car.copy(color = form.color, photo = form.photo), 88.dp)
        Row {
            Garage.COLORS.forEachIndexed { i, color ->
                val on = form.photo == null && form.color == color
                val name = stringResource(R.string.color_name, "${i + 1}")
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .selectable(on, role = Role.RadioButton) { onChange(form.copy(color = color, photo = null)) }
                        .semantics { contentDescription = name }.padding(4.dp)
                        .border(2.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        .padding(5.dp).background(Color(color), CircleShape)
                )
            }
        }
        TextButton(onPhoto) { Text(stringResource(R.string.photo_choose)) }
    }

@Composable
private fun ErrorText(error: InvalidValue?, nameless: Boolean = false) {
    val text = when {
        nameless -> stringResource(R.string.car_nameless)
        error != null -> stringResource(if (error.modified) R.string.invalid_modified else R.string.invalid, stringResource(error.label))
        else -> return
    }
    Text(text, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Assertive }, MaterialTheme.colorScheme.error)
}

/** stored = was onClear löschen würde, null bei einem neuen Auto, ohne Daten oder während der Messung. */
@Composable
fun CarPage(form: CarForm, padding: PaddingValues, onEdit: (CarForm) -> Unit, stored: String?, onClear: () -> Unit, onPhoto: () -> Unit) = Page(padding, form = true) {
    val onChange = { next: CarForm -> onEdit(next.copy(error = null, nameless = false)) }
    val stock = form.stock
    val mod = form.mod
    val setStock = { next: SpecsForm -> onChange(form.copy(stock = next)) }
    val setMod = { next: SpecsForm -> onChange(form.copy(mod = next)) }
    ErrorText(form.error, form.nameless)
    Look(form, onChange, onPhoto)
    Field(R.string.make, form.make, numeric = false) { onChange(form.copy(make = it)) }
    Field(R.string.model, form.model, numeric = false) { onChange(form.copy(model = it)) }
    Field(R.string.year, form.year) { onChange(form.copy(year = it)) }
    engineText(form.car.ccm, form.car.fuel).let { if (it.isNotEmpty()) Soft(it, Modifier.padding(horizontal = 4.dp)) }

    Heading(stringResource(R.string.stock))
    PowerFields(stock, onChange = setStock)
    Halves { half ->
        Field(R.string.torque, stock.nm, half, "Nm") { setStock(stock.copy(nm = it)) }
        Field(R.string.weight, stock.kg, half, "kg") { setStock(stock.copy(kg = it)) }
    }
    Field(R.string.maker_zero, form.zero, unit = "s") { onChange(form.copy(zero = it)) }
    Soft(stringResource(R.string.weight_hint), Modifier.padding(horizontal = 4.dp))
    if (form.car.electricKw != null) {
        Soft(
            stringResource(
                R.string.hybrid_hint, "${form.car.engineKw?.roundToInt() ?: 0}", "${form.car.electricKw.roundToInt()}"
            ),
            Modifier.padding(horizontal = 4.dp)
        )
    }

    if (form.more) {
        Heading(stringResource(R.string.for_power))
        val drives = Garage.DRIVES.toMap()
        Choice<String?>(Garage.DRIVES.map { it.first }, form.drive, { onChange(form.copy(drive = if (it == form.drive) null else it)) }) {
            stringResource(drives.getValue(it.orEmpty()))
        }
        Halves { half ->
            Field(R.string.rated_rpm, stock.rpm, half, "1/min") { setStock(stock.copy(rpm = it)) }
            Field(R.string.tyres, stock.tyre, half, numeric = false, placeholder = "225/45 R17") { setStock(stock.copy(tyre = it)) }
        }
        Halves { half ->
            Field(R.string.width, form.width, half, "cm") { onChange(form.copy(width = it)) }
            Field(R.string.height, form.height, half, "cm") { onChange(form.copy(height = it)) }
        }
        Halves { half ->
            Field(R.string.frontal_area, stock.area, half, "m²", placeholder = form.suggestedArea) { setStock(stock.copy(area = it)) }
            Field(R.string.drag, stock.cw, half, placeholder = Garage.decimal(0.32, 2)) { setStock(stock.copy(cw = it)) }
        }
        Soft(stringResource(R.string.optional_hint), Modifier.padding(horizontal = 4.dp))
    } else {
        LinkItem(stringResource(R.string.more_details)) { onEdit(form.copy(more = true)) }
    }

    SwitchItem(stringResource(R.string.differs), null, form.tuned, 0, 1) { onChange(form.copy(tuned = it)) }
    if (form.tuned) {
        PowerFields(mod, stock, setMod)
        Halves { half ->
            Field(R.string.torque, mod.nm, half, "Nm", placeholder = stock.nm) { setMod(mod.copy(nm = it)) }
            Field(R.string.weight, mod.kg, half, "kg", placeholder = stock.kg) { setMod(mod.copy(kg = it)) }
        }
        Halves { half ->
            Field(R.string.rated_rpm, mod.rpm, half, "1/min", placeholder = stock.rpm) { setMod(mod.copy(rpm = it)) }
            Field(R.string.tyres, mod.tyre, half, numeric = false, placeholder = stock.tyre) { setMod(mod.copy(tyre = it)) }
        }
        Halves { half ->
            Field(R.string.frontal_area, mod.area, half, "m²", placeholder = stock.area.ifEmpty { form.suggestedArea }) { setMod(mod.copy(area = it)) }
            Field(R.string.drag, mod.cw, half, placeholder = stock.cw) { setMod(mod.copy(cw = it)) }
        }
        Field(R.string.note, mod.note, numeric = false, placeholder = stringResource(R.string.example, "Stage 1")) { setMod(mod.copy(note = it)) }
        Soft(stringResource(R.string.modified_hint), Modifier.padding(horizontal = 4.dp))
    }

    if (stored != null) {
        Heading(stringResource(R.string.stored_data))
        SegmentedListItem(
            onClick = onClear, shapes = ListItemDefaults.segmentedShapes(0, 1), colors = listColors(),
            leadingContent = { Icon(painterResource(R.drawable.delete), null, tint = MaterialTheme.colorScheme.error) },
            supportingContent = { Text(stored) }
        ) { Text(stringResource(R.string.clear_car), color = MaterialTheme.colorScheme.error) }
    }
}

private val TANKS = listOf(0.1, 0.3, 0.5, 0.7, 0.9)

/** Beladung und Temperatur eines Laufs. */
@Composable
fun LoadPage(form: LoadForm, padding: PaddingValues, onEdit: (LoadForm) -> Unit) = Page(padding, form = true) {
    val onChange = { next: LoadForm -> onEdit(next.copy(error = null)) }
    ErrorText(form.error)
    Heading(stringResource(R.string.people))
    Choice(listOf(1, 2, 3, 4, 5), form.people, { onChange(form.copy(people = it)) }) { "$it" }
    Heading(stringResource(R.string.tank))
    Choice<Double?>(TANKS, form.tank, { onChange(form.copy(tank = it)) }) {
        when (it) {
            0.1 -> stringResource(R.string.tank_empty)
            0.3 -> "¼"
            0.5 -> "½"
            0.7 -> "¾"
            else -> stringResource(R.string.tank_full)
        }
    }
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(R.string.luggage, form.extra, unit = "kg", placeholder = "0") { onChange(form.copy(extra = it)) }
        // Die Zahlentastatur hat oft kein Minus
        Field(
            R.string.outside_temperature, form.temperature, unit = "°C", keyboard = KeyboardType.Text,
            placeholder = form.measured?.let { Garage.decimal(it, 1) }.orEmpty()
        ) { onChange(form.copy(temperature = it)) }
    }
    Soft(stringResource(R.string.load_hint), Modifier.padding(horizontal = 4.dp))
}
