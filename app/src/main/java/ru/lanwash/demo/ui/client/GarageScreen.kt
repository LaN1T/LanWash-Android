package ru.lanwash.demo.ui.client

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors

private enum class PlateField { NONE, PLATE, REGION }

@Composable
fun GarageScreen(
    snapshot: AppSnapshot,
    onBack: () -> Unit,
    onAdd: (String, String, String, String, () -> Unit) -> Unit,
    onSetPrimary: (String) -> Unit,
    onDelete: (String, () -> Unit) -> Unit,
    error: String? = null,
    loading: Boolean = false,
) {
    val cars = snapshot.cars.filter { it.userId == snapshot.currentUserId }.sortedByDescending { it.isDefault }
    var adding by rememberSaveable { mutableStateOf(false) }
    var brand by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    var plate by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf("") }
    var plateField by rememberSaveable { mutableStateOf(PlateField.NONE) }
    var customBrand by rememberSaveable { mutableStateOf(false) }
    var customModel by rememberSaveable { mutableStateOf(false) }
    var brandSheet by rememberSaveable { mutableStateOf(false) }
    var modelSheet by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = adding && !loading) { adding = false; plateField = PlateField.NONE }
    val missing = buildList {
        if (brand.trim().length !in 2..50) add(stringResource(R.string.ui_missing_brand))
        if (model.trim().length !in 2..50) add(stringResource(R.string.ui_missing_model))
        if (!isValidPlate(plate) || !isValidRegion(region)) add(stringResource(R.string.ui_missing_plate))
    }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(if (adding) R.string.client_add_car else R.string.client_garage),
            subtitle = if (adding) null else stringResource(R.string.client_garage_subtitle),
            onBack = { if (adding) { adding = false; plateField = PlateField.NONE } else onBack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LwErrorText(error)
            if (adding) {
                Text(stringResource(R.string.client_brand), style = MaterialTheme.typography.titleSmall)
                if (customBrand) LwTextField(brand, { brand = it; model = "" }, stringResource(R.string.client_brand), enabled = !loading)
                else ChoiceField(brand.ifBlank { stringResource(R.string.client_select_brand) }, brand.isNotBlank(), Icons.Rounded.DirectionsCar, true) { brandSheet = true }
                Text(stringResource(R.string.client_model), style = MaterialTheme.typography.titleSmall)
                if (customModel || customBrand) LwTextField(model, { model = it }, stringResource(R.string.client_model), enabled = brand.isNotBlank() && !loading)
                else ChoiceField(model.ifBlank { stringResource(if (brand.isBlank()) R.string.client_select_brand_first else R.string.client_select_model) },
                    model.isNotBlank(), Icons.Rounded.Category, brand.isNotBlank()) { modelSheet = true }
                Text(stringResource(R.string.client_plate), style = MaterialTheme.typography.titleSmall)
                LwCard(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PlateInput(plate, region, plateField, { plateField = it }, { plate = it }, { region = it })
                    }
                }
                Text(stringResource(R.string.client_plate_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                if (cars.isEmpty()) LwEmptyState(Icons.Rounded.DirectionsCar, stringResource(R.string.client_garage_empty), body = stringResource(R.string.client_garage_empty_body))
                cars.forEach { car ->
                    LwCard(border = if (car.isDefault) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LwIconTile(Icons.Rounded.DirectionsCar)
                            Text(car.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (car.isDefault) LwStatus(stringResource(R.string.client_primary), Tone.BRAND, icon = Icons.Rounded.Star)
                        }
                        RegistrationPlate(car.plate, car.region, Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!car.isDefault) LwButton(stringResource(R.string.client_make_primary), { onSetPrimary(car.id) }, style = LwButtonStyle.SECONDARY,
                                height = 44.dp, enabled = !loading)
                            Spacer(Modifier.weight(1f))
                            TextButton({ deleteId = car.id }, enabled = !loading) {
                                Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.client_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        LwBottomBar {
            if (adding) {
                LwButton(stringResource(R.string.client_save_car), {
                    onAdd(brand.trim(), model.trim(), normalizePlate(plate), region) {
                        adding = false; brand = ""; model = ""; plate = ""; region = ""; plateField = PlateField.NONE; customBrand = false; customModel = false
                    }
                }, Modifier.fillMaxWidth(), enabled = missing.isEmpty(), loading = loading)
                LwMissingHint(missing)
            } else LwButton(stringResource(R.string.client_add_car), { adding = true; plateField = PlateField.PLATE }, Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add, enabled = !loading)
        }
    }
    if (brandSheet) SearchChoiceSheet(stringResource(R.string.client_search_brand), CarCatalog.brands, stringResource(R.string.client_other_brand),
        onDismiss = { brandSheet = false }, onChoice = { brand = it; model = ""; customModel = false; brandSheet = false },
        onOther = { brandSheet = false; customBrand = true; brand = ""; model = "" })
    if (modelSheet) SearchChoiceSheet(stringResource(R.string.client_search_model), CarCatalog.models(brand), stringResource(R.string.client_other_model),
        onDismiss = { modelSheet = false }, onChoice = { model = it; modelSheet = false }, onOther = { modelSheet = false; customModel = true; model = "" })
    cars.find { it.id == deleteId }?.let { car ->
        LwConfirmSheet(stringResource(R.string.client_delete_car_title), stringResource(R.string.client_delete_car_body),
            confirm = stringResource(R.string.client_delete), onConfirm = { onDelete(car.id) { deleteId = null } }, onDismiss = { deleteId = null },
            destructive = true, loading = loading, error = error, icon = Icons.Rounded.DeleteOutline) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(car.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                RegistrationPlate(car.plate, car.region, compact = true)
            }
        }
    }
}

@Composable
private fun ChoiceField(label: String, filled: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                color = if (filled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchChoiceSheet(title: String, options: List<String>, other: String, onDismiss: () -> Unit, onChoice: (String) -> Unit, onOther: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = options.filter { it.contains(query, ignoreCase = true) }
    LwSheet(onDismiss) {
        LwSheetTitle(title)
        LwTextField(query, { query = it }, title, leadingIcon = Icons.Rounded.Search)
        LwGroup {
            filtered.take(40).forEachIndexed { index, option ->
                if (index > 0) LwDivider(16.dp)
                LwListRow(option, onClick = { onChoice(option) }, trailing = {})
            }
            if (filtered.isEmpty()) Text(stringResource(R.string.client_search_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LwButton(other, onOther, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, icon = Icons.Rounded.Add)
    }
}

private const val PlateAspect = 520f / 112f

@Composable
fun RegistrationPlate(plate: String, region: String, modifier: Modifier = Modifier, compact: Boolean = false) {
    val normal = normalizePlate(plate)
    val ink = Color(0xFF172238)
    val description = "${stringResource(R.string.client_plate)}: $normal. ${stringResource(R.string.client_plate_region)}: $region."
    // Номер — аккуратное дополнение к названию машины, а не главный элемент строки.
    val signWidth = if (compact) 116.dp else 168.dp
    val signHeight = signWidth / PlateAspect
    val density = LocalDensity.current
    val plateFont = MaterialTheme.typography.titleLarge.fontFamily
    // Sizes are derived from the physical sign height via toSp() so a larger fontScale cannot clip the glyphs.
    val numberStyle = TextStyle(fontFamily = plateFont, fontWeight = FontWeight.ExtraBold,
        fontSize = with(density) { (signHeight * .6f).toSp() }, letterSpacing = with(density) { (signHeight * .018f).toSp() },
        platformStyle = PlatformTextStyle(includeFontPadding = false))
    val regionStyle = TextStyle(fontFamily = plateFont, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
        fontSize = with(density) { (signHeight * .4f).toSp() }, platformStyle = PlatformTextStyle(includeFontPadding = false))
    // The outer box absorbs a caller's fillMaxWidth without stretching the physical plate.
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Surface(
            modifier = Modifier.width(signWidth).aspectRatio(PlateAspect)
                .clearAndSetSemantics { contentDescription = description },
            color = Color.White, contentColor = ink, shape = RoundedCornerShape(signHeight * .09f), border = BorderStroke(1.dp, ink),
        ) {
            Box(Modifier.padding(signHeight * .04f).border(BorderStroke(signHeight * .045f, ink), RoundedCornerShape(signHeight * .05f))) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(.74f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Text(normal, style = numberStyle, maxLines = 1, softWrap = false)
                    }
                    Box(Modifier.width(signHeight * .035f).fillMaxHeight().background(ink))
                    Column(Modifier.weight(.26f).fillMaxHeight().padding(bottom = signHeight * .06f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(region, style = regionStyle, maxLines = 1, softWrap = false)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(signHeight * .06f)) {
                            Text("RUS", style = TextStyle(fontFamily = plateFont, fontWeight = FontWeight.Bold,
                                fontSize = with(density) { (signHeight * .16f).toSp() },
                                platformStyle = PlatformTextStyle(includeFontPadding = false)), maxLines = 1, softWrap = false)
                            RussianFlag(Modifier.width(signHeight * .52f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RussianFlag(modifier: Modifier = Modifier.width(14.dp)) {
    Column(modifier.aspectRatio(3f / 2f).border(.5.dp, Color(0xFFCBD2DA))) {
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.White))
        Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF0039A6)))
        Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFFD52B1E)))
    }
}

@Composable
private fun PlateCountryMark() {
    Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("RUS", style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 7.sp,
            lineHeight = 8.sp, platformStyle = PlatformTextStyle(includeFontPadding = false)), maxLines = 1, softWrap = false)
        RussianFlag()
    }
}

@Composable
private fun PlateInput(plate: String, region: String, activeField: PlateField, onActiveField: (PlateField) -> Unit, onPlate: (String) -> Unit, onRegion: (String) -> Unit) {
    val valid = isValidPlate(plate) && isValidRegion(region)
    val regionValid = isValidRegion(region)
    val plateDescription = stringResource(R.string.client_plate)
    val regionDescription = stringResource(R.string.client_plate_region)
    val ink = Color(0xFF172238)
    val hintColor = Color(0xFFA1ACBC)
    val success = MaterialTheme.extendedColors.success
    val frameColor = if (valid) success else ink
    val signWidth = 288.dp
    val signHeight = 64.dp
    val density = LocalDensity.current
    val plateFont = MaterialTheme.typography.titleLarge.fontFamily
    val mainStyle = TextStyle(fontFamily = plateFont, fontWeight = FontWeight.ExtraBold,
        fontSize = with(density) { (signHeight * .42f).toSp() }, letterSpacing = with(density) { (signHeight * .012f).toSp() },
        platformStyle = PlatformTextStyle(includeFontPadding = false))
    val regionStyle = TextStyle(fontFamily = plateFont, textAlign = TextAlign.Center,
        fontWeight = FontWeight.ExtraBold, fontSize = with(density) { (signHeight * .3f).toSp() },
        platformStyle = PlatformTextStyle(includeFontPadding = false))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(modifier = Modifier.width(signWidth), color = Color.White, contentColor = ink,
            shape = RoundedCornerShape(signHeight * .09f), border = BorderStroke(1.dp, frameColor)) {
            Box(Modifier.padding(3.dp).border(BorderStroke(2.5.dp, frameColor), RoundedCornerShape(signHeight * .05f))) {
                Row(Modifier.height(signHeight), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(.74f).fillMaxHeight().clickable { onActiveField(if (activeField == PlateField.PLATE) PlateField.NONE else PlateField.PLATE) }.padding(horizontal = 10.dp)
                        .semantics { contentDescription = plateDescription }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(if (plate.isEmpty()) stringResource(R.string.client_plate_hint).replace(" ", "") else plate,
                            color = if (plate.isEmpty()) hintColor else ink, style = mainStyle, maxLines = 1, softWrap = false)
                        Box(Modifier.padding(top = 2.dp).width(140.dp).height(2.dp).background(if (activeField == PlateField.PLATE) MaterialTheme.colorScheme.primary else Color.Transparent))
                    }
                    Box(Modifier.width(2.5.dp).fillMaxHeight().background(frameColor))
                    Column(Modifier.weight(.26f).fillMaxHeight().clickable { onActiveField(if (activeField == PlateField.REGION) PlateField.NONE else PlateField.REGION) }
                        .semantics { contentDescription = regionDescription }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(if (region.isEmpty()) "00" else region, color = when {
                            region.isEmpty() -> hintColor
                            !regionValid -> MaterialTheme.colorScheme.error
                            else -> ink
                        }, style = regionStyle, maxLines = 1, softWrap = false)
                        Box(Modifier.padding(top = 2.dp).width(40.dp).height(2.dp).background(if (activeField == PlateField.REGION) MaterialTheme.colorScheme.primary else Color.Transparent))
                        PlateCountryMark()
                    }
                }
            }
        }
        if (plate.isNotEmpty() || region.isNotEmpty()) Text(stringResource(if (valid) R.string.client_plate_valid else R.string.client_plate_invalid), style = MaterialTheme.typography.bodySmall, color = if (valid) success else MaterialTheme.colorScheme.onSurfaceVariant)
        if (activeField != PlateField.NONE) PlateKeyboard(activeField, plate, region, onActiveField, onPlate, onRegion)
    }
}

@Composable
private fun PlateKeyboard(field: PlateField, plate: String, region: String, onActiveField: (PlateField) -> Unit, onPlate: (String) -> Unit, onRegion: (String) -> Unit) {
    val letters = "АВЕКМНОРСТУХ"
    val digits = "1234567890"
    val lettersEnabled = field == PlateField.PLATE && plate.length < 6 && plate.length in listOf(0, 4, 5)
    val digitsEnabled = when (field) {
        PlateField.PLATE -> plate.length in 1..3
        PlateField.REGION -> region.length < 3
        PlateField.NONE -> false
    }
    fun append(symbol: Char) {
        if (field == PlateField.PLATE) {
            val next = plate + symbol
            onPlate(next)
            if (next.length == 6) onActiveField(PlateField.REGION)
        } else onRegion(region + symbol)
    }
    fun backspace() {
        if (field == PlateField.PLATE) {
            if (plate.isNotEmpty()) onPlate(plate.dropLast(1))
        } else if (region.isNotEmpty()) onRegion(region.dropLast(1)) else onActiveField(PlateField.PLATE)
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (field == PlateField.PLATE) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { letters.take(6).forEach { PlateKey(it.toString(), lettersEnabled) { append(it) } } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { letters.drop(6).forEach { PlateKey(it.toString(), lettersEnabled) { append(it) } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { digits.forEach { PlateKey(it.toString(), digitsEnabled) { append(it) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlateKey(stringResource(R.string.client_plate_done), true, Modifier.weight(2f)) { onActiveField(PlateField.NONE) }
                PlateKey("⌫", field == PlateField.PLATE && plate.isNotEmpty() || field == PlateField.REGION, Modifier.weight(1f), stringResource(R.string.client_plate_backspace)) { backspace() }
            }
        }
    }
}

@Composable
private fun RowScope.PlateKey(label: String, enabled: Boolean, modifier: Modifier = Modifier.weight(1f), description: String? = null, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = modifier.height(44.dp), shape = RoundedCornerShape(8.dp),
        color = if (enabled) MaterialTheme.colorScheme.surface else Color.Transparent,
        contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .4f)) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, Modifier.semantics { if (description != null) contentDescription = description }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
