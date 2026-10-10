package ru.lanwash.demo.domain

import java.util.Locale

fun normalizePhone(input: String): String {
    val digits = input.filter(Char::isDigit)
    val national = if (digits.length == 11 && digits.first() in "78") digits.drop(1) else digits
    return if (national.length == 10) "+7$national" else "+$digits"
}

fun isValidPhone(input: String): Boolean = normalizePhone(input).matches(Regex("\\+7[0-9]{10}"))

fun passwordScore(password: String): Int {
    val hasBothCases = password.any(Char::isLowerCase) && password.any(Char::isUpperCase)
    val hasDigit = password.any(Char::isDigit)
    var score = if (password.length >= 8) 1 else 0
    if (hasBothCases) score++
    if (hasDigit) score++
    if (password.any { !it.isLetterOrDigit() && !it.isWhitespace() }) score++
    if (password.length >= 12 && hasDigit && hasBothCases) score++
    return score.coerceIn(if (password.isEmpty()) 0 else 1, 4)
}

fun isValidPassword(password: String): Boolean = password.length in 8..128 && passwordScore(password) >= 3 &&
    password.any(Char::isLetter) && password.any(Char::isDigit) && !password.any(Char::isWhitespace)

fun normalizePlate(input: String): String {
    val latinToCyrillic = mapOf('A' to 'А', 'B' to 'В', 'E' to 'Е', 'K' to 'К', 'M' to 'М', 'H' to 'Н',
        'O' to 'О', 'P' to 'Р', 'C' to 'С', 'T' to 'Т', 'Y' to 'У', 'X' to 'Х')
    return input.uppercase(Locale.ROOT).filterNot(Char::isWhitespace).map { latinToCyrillic[it] ?: it }.joinToString("")
}

fun isValidPlate(plate: String): Boolean = normalizePlate(plate).matches(Regex("[АВЕКМНОРСТУХ][0-9]{3}[АВЕКМНОРСТУХ]{2}"))

val validRegionCodes: Set<String> = (1..99).map { it.toString().padStart(2, '0') }.toSet() + setOf(
    "102", "103", "104", "107", "109", "110", "111", "113", "116", "118", "121", "123", "124", "125", "126",
    "134", "136", "138", "139", "142", "147", "150", "152", "154", "155", "156", "158", "159", "161", "163",
    "164", "167", "169", "172", "173", "174", "176", "177", "178", "180", "181", "182", "184", "185", "186",
    "188", "190", "192", "193", "194", "195", "196", "197", "198", "199", "702", "716", "725", "750", "761",
    "763", "774", "777", "784", "790", "797", "799",
)

fun isValidRegion(region: String): Boolean = region in validRegionCodes

fun isValidTaxId(input: String): Boolean {
    if (!input.matches(Regex("[0-9]{10}|[0-9]{12}")) || input.all { it == '0' }) return false
    val digits = input.map { it.digitToInt() }
    fun control(weights: List<Int>): Int = weights.mapIndexed { index, weight -> digits[index] * weight }.sum() % 11 % 10
    return if (digits.size == 10) control(listOf(2, 4, 10, 3, 5, 9, 4, 6, 8)) == digits[9]
    else control(listOf(7, 2, 4, 10, 3, 5, 9, 4, 6, 8)) == digits[10] &&
        control(listOf(3, 7, 2, 4, 10, 3, 5, 9, 4, 6, 8)) == digits[11]
}

object CarCatalog {
    val modelsByBrand: Map<String, List<String>> = linkedMapOf(
        "Lada" to listOf("Granta", "Vesta", "Niva", "Niva Travel", "Largus", "Priora", "Kalina", "XRAY"),
        "Kia" to listOf("Rio", "Ceed", "Sportage", "K5", "Sorento", "Cerato", "Optima", "Seltos", "Soul", "Picanto"),
        "Hyundai" to listOf("Solaris", "Creta", "Elantra", "Tucson", "Santa Fe", "Sonata", "i30", "i40", "Accent", "Getz"),
        "Toyota" to listOf("Camry", "Corolla", "RAV4", "Land Cruiser", "Land Cruiser Prado", "Hilux", "Highlander", "C-HR", "Avensis", "Auris"),
        "Renault" to listOf("Logan", "Duster", "Sandero", "Kaptur", "Arkana", "Megane", "Dokker", "Fluence"),
        "Nissan" to listOf("Qashqai", "X-Trail", "Almera", "Juke", "Terrano", "Note", "Murano", "Teana", "Patrol"),
        "Volkswagen" to listOf("Polo", "Golf", "Passat", "Tiguan", "Jetta", "Touareg", "Transporter"),
        "Škoda" to listOf("Octavia", "Rapid", "Kodiaq", "Fabia", "Superb", "Karoq", "Yeti"),
        "Mazda" to listOf("3", "6", "CX-5", "CX-3", "Demio"),
        "Mitsubishi" to listOf("Lancer", "Outlander", "ASX", "Pajero", "L200"),
        "Ford" to listOf("Focus", "Fiesta", "Mondeo", "Kuga", "EcoSport", "Explorer"),
        "Chevrolet" to listOf("Niva", "Cruze", "Lacetti", "Aveo", "Cobalt", "Captiva"),
        "Opel" to listOf("Astra", "Corsa", "Insignia", "Mokka", "Zafira"),
        "BMW" to listOf("3 Series", "5 Series", "X3", "X5", "X1", "X6", "1 Series", "7 Series"),
        "Mercedes-Benz" to listOf("C-Class", "E-Class", "GLC", "GLE", "A-Class", "S-Class", "GLA"),
        "Audi" to listOf("A3", "A4", "A6", "Q3", "Q5", "Q7"),
        "Lexus" to listOf("RX", "NX", "ES", "LX", "IS"),
        "Volvo" to listOf("XC60", "XC90", "XC40", "S60", "V40"),
        "Suzuki" to listOf("SX4", "Vitara", "Grand Vitara", "Swift", "Jimny"),
        "Subaru" to listOf("Forester", "Outback", "XV", "Legacy", "Impreza"),
        "Haval" to listOf("Jolion", "F7", "F7x", "M6", "Dargo"),
        "Chery" to listOf("Tiggo 4", "Tiggo 7", "Tiggo 8", "Tiggo 7 Pro Max", "Tiggo 8 Pro Max", "Arrizo 8"),
        "Geely" to listOf("Coolray", "Atlas", "Monjaro", "Emgrand", "Tugella", "Okavango"),
        "Exeed" to listOf("TXL", "LX", "RX", "VX"),
        "Omoda" to listOf("C5", "S5", "S5 GT"),
        "Changan" to listOf("CS35 Plus", "CS55 Plus", "CS75 Plus", "UNI-K", "UNI-T", "UNI-V"),
        "GAC" to listOf("GS4", "GS8", "M8"),
        "FAW" to listOf("Bestune T77", "Bestune B70", "Bestune T90"),
        "JAC" to listOf("JS3", "JS6", "T8"),
        "Tank" to listOf("300", "500"),
        "UAZ" to listOf("Patriot", "Hunter", "Профи"),
        "Москвич" to listOf("3", "3е", "6"),
    )
    val brands: List<String> = modelsByBrand.keys.toList()
    fun models(brand: String): List<String> = modelsByBrand[brand].orEmpty()
}

fun isValidWashHours(input: String): Boolean {
    if (input == "Круглосуточно") return true
    val match = Regex("([0-2][0-9]):([0-5][0-9])–([0-2][0-9]):([0-5][0-9])").matchEntire(input) ?: return false
    val (fromH, fromM, toH, toM) = match.destructured
    return fromH.toInt() < 24 && toH.toInt() < 24 && (fromH.toInt() * 60 + fromM.toInt()) < (toH.toInt() * 60 + toM.toInt())
}
