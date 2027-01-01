package ir.modiryar.app

import ir.modiryar.app.data.Employee

enum class EmployeeImportMode {
    ADD,
    REPLACE,
    UPDATE
}

data class ImportedEmployee(
    val employee: Employee,
    val values: List<String>
)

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

fun importedEmployee(row: List<String>): ImportedEmployee? {
    if (row.size < 24) return null

    val values = row.take(24).map { it.trim() }
    val nationalCode = values[0]

    if (nationalCode.isBlank()) return null

    val childrenCount = values[16].toIntOrNull() ?: 0

    val employee = Employee(
        nationalCode = nationalCode,
        personnelCode = values[1],
        firstName = values[2],
        lastName = values[3],
        fatherName = values[4],
        gender = values[5],
        phone = values[6],
        education = values[7],
        fieldOfStudy = values[8],
        jobTitle = values[9],
        schoolCode = values[10],
        birthCity = values[11],
        birthDateJalali = values[12],
        hireDateJalali = values[13],
        workplace = values[14],
        maritalStatus = values[15],
        childrenCount = childrenCount,
        insuranceType = values[17],
        serviceRecord = values[18],
        isargariStatus = values[19],
        currentStatus = values[20],
        organizationalUnit = values[21],
        accountNumber = values[22],
        iban = values[23]
    )

    return ImportedEmployee(employee, values)
}

fun mergeImportedEmployee(
    old: Employee,
    imported: ImportedEmployee,
    selectedFields: Set<Int>,
    clearEmpty: Boolean
): Employee {
    val v = imported.values

    fun value(index: Int, oldValue: String): String {
        if (index !in selectedFields) return oldValue
        val incoming = v[index]
        return if (incoming.isBlank() && !clearEmpty) {
            oldValue
        } else {
            incoming
        }
    }

    val childrenValue = when {
        16 !in selectedFields -> old.childrenCount
        v[16].isBlank() && !clearEmpty -> old.childrenCount
        else -> v[16].toIntOrNull() ?: 0
    }

    return old.copy(
        personnelCode = value(1, old.personnelCode),
        firstName = value(2, old.firstName),
        lastName = value(3, old.lastName),
        fatherName = value(4, old.fatherName),
        gender = value(5, old.gender),
        phone = value(6, old.phone),
        education = value(7, old.education),
        fieldOfStudy = value(8, old.fieldOfStudy),
        jobTitle = value(9, old.jobTitle),
        schoolCode = value(10, old.schoolCode),
        birthCity = value(11, old.birthCity),
        birthDateJalali = value(12, old.birthDateJalali),
        hireDateJalali = value(13, old.hireDateJalali),
        workplace = value(14, old.workplace),
        maritalStatus = value(15, old.maritalStatus),
        childrenCount = childrenValue,
        insuranceType = value(17, old.insuranceType),
        serviceRecord = value(18, old.serviceRecord),
        isargariStatus = value(19, old.isargariStatus),
        currentStatus = value(20, old.currentStatus),
        organizationalUnit = value(21, old.organizationalUnit),
        accountNumber = value(22, old.accountNumber),
        iban = value(23, old.iban)
    )
}
