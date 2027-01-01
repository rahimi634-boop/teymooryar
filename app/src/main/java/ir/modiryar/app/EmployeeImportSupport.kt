
package ir.modiryar.app

enum class EmployeeImportMode {
    ADD,
    REPLACE,
    UPDATE
}

val employeeImportFieldNames = listOf(
    "کد ملی",
    "کد پرسنلی",
    "نام",
    "نام خانوادگی",
    "نام پدر",
    "جنسیت",
    "شماره موبایل",
    "مدرک تحصیلی",
    "رشته تحصیلی",
    "سمت",
    "کد مدرسه",
    "شهر محل تولد",
    "تاریخ تولد",
    "تاریخ استخدام",
    "محل کار",
    "نوع تأهل",
    "تعداد فرزند",
    "نوع بیمه",
    "سابقه خدمت",
    "وضعیت ایثارگری",
    "وضعیت جاری",
    "نام واحد سازمانی",
    "شماره حساب",
    "شماره شبا"
)

data class ImportedEmployee(
    val values: List<String>
) {
    val nationalCode: String
        get() = values[0]

    val personnelCode: String
        get() = values[1]
}

fun importedEmployee(row: List<String>): ImportedEmployee? {
    if (row.size < employeeImportFieldNames.size) return null

    val values = row.take(24).map { it.trim() }

    if (values[0].isBlank()) return null
    if (values[16].isNotBlank() && values[16].toIntOrNull() == null) {
        return null
    }

    return ImportedEmployee(values)
}

fun mergeImportedEmployee(
    old: List<String>,
    imported: ImportedEmployee,
    selectedFields: Set<Int>,
    clearEmpty: Boolean
): List<String> {
    val result = MutableList(24) { index ->
        old.getOrElse(index) { "" }
    }

    selectedFields.forEach { index ->
        if (index !in 0..23) return@forEach

        val incoming = imported.values[index]

        if (incoming.isNotBlank() || clearEmpty) {
            result[index] = incoming
        }
    }

    return result
}

fun normalizeEmployeeDigits(value: String): String =
    value.map { c ->
        when (c) {
            in '۰'..'۹' -> ('0'.code + c.code - '۰'.code).toChar()
            in '٠'..'٩' -> ('0'.code + c.code - '٠'.code).toChar()
            else -> c
        }
    }.joinToString("")

fun employeeNationalCodeIsValid(value: String): Boolean {
    val code = normalizeEmployeeDigits(value).trim()

    if (code.length != 10 || !code.all { it.isDigit() }) return false
    if (code.all { it == code[0] }) return false

    val check = code[9].digitToInt()
    val sum = (0..8).sumOf { index ->
        code[index].digitToInt() * (10 - index)
    }
    val remainder = sum % 11

    val expected = if (remainder < 2) remainder else 11 - remainder

    return check == expected
}
