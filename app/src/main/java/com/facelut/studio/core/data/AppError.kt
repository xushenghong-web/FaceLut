// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.data

/** Repository 层业务错误（android-kotlin-standard architecture.md §6）。 */
sealed interface AppError {
    data class Storage(val detail: String) : AppError
    data class Decode(val detail: String) : AppError
    data class InvalidLut(val detail: String) : AppError
}
