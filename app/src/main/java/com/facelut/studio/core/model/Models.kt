// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.model

/** UI-SPEC states 的数据模型，所有字段与 spec.vars 同名。 */

data class Photo(
    val id: String,
    val name: String,
    val faceTag: String = "",
    val hasFace: Boolean = false,
    val dark: Boolean = false,
    val artClass: String = "",
    val uri: String? = null,
    val mime: String = "",
    val selected: Boolean = false,
    val rotation: Int = 0,
)

data class LogEntry(
    val id: String,
    val tm: String,
    val msg: String,
)

data class Thumb(
    val id: String,
    val hasFace: Boolean,
    val mark: String,
    val artClass: String,
    val uri: String? = null,
    val rotation: Int = 0,
)

/** 全局设置（P5），与 Settings DataStore 对应。 */
data class Settings(
    val boost: Int = BOOST_DEFAULT,
    val suffix: String = SUFFIX_DEFAULT,
    val keepFormat: Boolean = true,
    val concurrency: Int = 1,
    val fileLogging: Boolean = false,
) {
    companion object {
        const val BOOST_DEFAULT = 45
        const val SUFFIX_DEFAULT = "_edited"
    }
}

/** 配方（P2），确认后快照进批量任务；R1.8 起不含 LUT 字段。 */
data class Recipe(
    val curveName: String = "S 曲线",
    val exposure: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val temperature: Int = 0,
    val highlights: Int = 0,
    val shadows: Int = 0,
)
