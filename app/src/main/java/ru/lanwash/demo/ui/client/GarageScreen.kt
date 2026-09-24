package ru.lanwash.demo.ui.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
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
    var brandDialog by rememberSaveable { mutableStateOf(false) }
    var modelDialog by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (adding) { adding = false; plateField = PlateField.NONE } else onBack() }, enabled = !loading) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.client_back)) }
            Column {
                Text(stringResource(if (adding) R.string.client_add_car else R.string.client_garage), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (!adding) Text(stringResource(R.string.client_garage_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            if (adding) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.client_brand), style = MaterialTheme.typography.labelLarge)
                if (customBrand) {
                    OutlinedTextField(brand, { brand = it; model = "" }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.client_brand)) }, shape = RoundedCornerShape(14.dp))
                } else ChoiceField(brand.ifBlank { stringResource(R.string.client_select_brand) }, Icons.Default.DirectionsCar, true) { brandDialog = true }
                Text(stringResource(R.string.client_model), style = MaterialTheme.typography.labelLarge)
                if (customModel || customBrand) {
                    OutlinedTextField(model, { model = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = brand.isNotBlank(),
                        label = { Text(stringResource(R.string.client_model)) }, shape = RoundedCornerShape(14.dp))
                } else ChoiceField(model.ifBlank { stringResource(if (brand.isBlank()) R.string.client_select_brand_first else R.string.client_select_model) }, Icons.AutoMirrored.Filled.List, brand.isNotBlank()) { modelDialog = true }
                Text(stringResource(R.string.client_plate), style = MaterialTheme.typography.labelLarge)
                PlateInput(plate, region, plateField, { plateField = it }, { plate = it }, { region = it })
                Text(stringResource(R.string.client_plate_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                if (cars.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp))
                        Text(stringResource(R.string.client_garage_empty), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.client_garage_empty_body), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
                cars.forEach { car ->
                    OutlinedCard(shape = RoundedCornerShape(14.dp), border = BorderStroke(if (car.isDefault) 1.5.dp else 1.dp, if (car.isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Text(car.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                if (car.isDefault) Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(8.dp)) {
                                    Text(stringResource(R.string.client_primary), Modifier.padding(horizontal = 8.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(onClick = { deleteId = car.id }, enabled = !loading) { Icon(Icons.Default.DeleteOutline, stringResource(R.string.client_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            RegistrationPlate(car.plate, car.region, Modifier.fillMaxWidth())
                            if (!car.isDefault) TextButton(onClick = { onSetPrimary(car.id) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.client_make_primary)) }
                        }
                    }
                }
                OutlinedButton(onClick = { adding = true; plateField = PlateField.PLATE }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_add_car))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        if (adding) {
            Surface(shadowElevation = 1.dp) {
                Button(onClick = { onAdd(brand.trim(), model.trim(), normalizePlate(plate), region) {
                    adding = false; brand = ""; model = ""; plate = ""; region = ""; plateField = PlateField.NONE; customBrand = false; customModel = false
                } },
                    enabled = !loading && brand.trim().length in 2..50 && model.trim().length in 2..50 && isValidPlate(plate) && isValidRegion(region),
                    modifier = Modifier.fillMaxWidth().padding(20.dp).height(52.dp), shape = RoundedCornerShape(14.dp)) { Text(stringResource(if (loading) R.string.client_loading else R.string.client_save_car)) }
            }
        }
    }
    if (brandDialog) SearchChoiceDialog(stringResource(R.string.client_search_brand), CarCatalog.brands, stringResource(R.string.client_other_brand),
        onDismiss = { brandDialog = false }, onChoice = { brand = it; model = ""; customModel = false; brandDialog = false }, onOther = { brandDialog = false; customBrand = true; brand = ""; model = "" })
    if (modelDialog) SearchChoiceDialog(stringResource(R.string.client_search_model), CarCatalog.models(brand), stringResource(R.string.client_other_model),
        onDismiss = { modelDialog = false }, onChoice = { model = it; modelDialog = false }, onOther = { modelDialog = false; customModel = true; model = "" })
    if (deleteId != null) AlertDialog(onDismissRequest = { if (!loading) deleteId = null }, title = { Text(stringResource(R.string.client_delete_car_title)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.client_delete_car_body))
            if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } }, confirmButton = { TextButton(onClick = { deleteId?.let { id -> onDelete(id) { deleteId = null } } }, enabled = !loading) { Text(stringResource(R.string.client_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleteId = null }, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
}

@Composable
private fun ChoiceField(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f), textAlign = TextAlign.Start); Icon(Icons.Default.ExpandMore, null)
    }
}

@Composable
private fun SearchChoiceDialog(title: String, options: List<String>, other: String, onDismiss: () -> Unit, onChoice: (String) -> Unit, onOther: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = options.filter { it.contains(query, ignoreCase = true) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) })
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
                items(filtered) { option -> TextButton(onClick = { onChoice(option) }, modifier = Modifier.fillMaxWidth()) { Text(option, Modifier.fillMaxWidth(), textAlign = TextAlign.Start) } }
                if (filtered.isEmpty()) item { Text(stringResource(R.string.client_search_empty), Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { HorizontalDivider(); TextButton(onClick = onOther) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(other) } }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.client_close)) } })
}

private const val PlateAspect = 520f / 112f

@Composable
fun RegistrationPlate(plate: String, region: String, modifier: Modifier = Modifier, compact: Boolean = false) {
    val normal = normalizePlate(plate)
    val ink = Color(0xFF172238)
    val description = "${stringResource(R.string.client_plate)}: $normal. ${stringResource(R.string.client_plate_region)}: $region."
    val signWidth = if (compact) 176.dp else 232.dp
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
