// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.facelut.studio.core.model.Recipe
import com.facelut.studio.core.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Snapshot persisted across process restarts; URI permissions are rechecked on load. */
data class PersistedState(
    val importedPhotos: List<ImportedPhoto> = emptyList(),
    val outputTreeUri: String = "",
    val settings: Settings = Settings(),
    val recipe: Recipe = Recipe(),
    val batchDone: Set<String> = emptySet(),
    val batchTotal: Int = 0,
    val rotations: Map<String, Int> = emptyMap(),
)

/** One gallery entry: the Photo Picker uri, its display name, mime and EXIF angle. */
data class ImportedPhoto(
    val name: String,
    val uri: String,
    val mime: String = "",
    val rotation: Int = 0,
)

/** Preferences-backed persistence; plain strings keep the dependency surface small. */
class PreferencesStore(private val context: Context) {
    private val store: DataStore<Preferences> = context.appDataStore

    val state: Flow<PersistedState> = store.data
        .catch { error ->
            // A corrupted store must degrade to defaults instead of crashing on
            // every launch; the gallery is re-importable so nothing is lost.
            if (error is IOException || error is androidx.datastore.core.CorruptionException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            PersistedState(
                importedPhotos = decodeImported(prefs[Keys.IMPORTED].orEmpty()),
                outputTreeUri = prefs[Keys.OUTPUT_TREE].orEmpty(),
                settings = Settings(
                    boost = prefs[Keys.BOOST] ?: Settings.BOOST_DEFAULT,
                    suffix = prefs[Keys.SUFFIX] ?: Settings.SUFFIX_DEFAULT,
                    keepFormat = prefs[Keys.KEEP_FORMAT] ?: true,
                    concurrency = prefs[Keys.CONCURRENCY] ?: 1,
                    fileLogging = prefs[Keys.FILE_LOGGING] ?: false,
                ),
                recipe = decodeRecipe(prefs[Keys.RECIPE].orEmpty()),
                batchDone = decodeNames(prefs[Keys.BATCH_DONE].orEmpty()),
                batchTotal = prefs[Keys.BATCH_TOTAL] ?: 0,
                rotations = decodeRotations(prefs[Keys.ROTATIONS].orEmpty()),
            )
        }

    suspend fun save(state: PersistedState) {
        store.edit { prefs ->
            prefs[Keys.IMPORTED] = encodeImported(state.importedPhotos)
            prefs[Keys.OUTPUT_TREE] = state.outputTreeUri
            prefs[Keys.BOOST] = state.settings.boost
            prefs[Keys.SUFFIX] = state.settings.suffix
            prefs[Keys.KEEP_FORMAT] = state.settings.keepFormat
            prefs[Keys.CONCURRENCY] = state.settings.concurrency
            prefs[Keys.FILE_LOGGING] = state.settings.fileLogging
            prefs[Keys.RECIPE] = encodeRecipe(state.recipe)
            prefs[Keys.BATCH_DONE] = encodeNames(state.batchDone)
            prefs[Keys.BATCH_TOTAL] = state.batchTotal
            prefs[Keys.ROTATIONS] = encodeRotations(state.rotations)
        }
    }

    private fun encodeImported(photos: List<ImportedPhoto>): String = photos.joinToString(LINE) {
        "${it.name}${FIELD}${it.uri}${FIELD}${it.mime}${FIELD}${it.rotation}"
    }

    private fun decodeImported(text: String): List<ImportedPhoto> {
        if (text.isEmpty()) return emptyList()
        return text.lines().mapNotNull { line ->
            val parts = line.split(FIELD, limit = FOUR)
            when {
                parts.size >= FOUR -> ImportedPhoto(
                    parts[ZERO], parts[ONE], parts[TWO],
                    parts[THREE].toIntOrNull() ?: 0,
                )
                parts.size == THREE -> ImportedPhoto(parts[ZERO], parts[ONE], parts[TWO])
                parts.size == TWO -> ImportedPhoto(parts[ZERO], parts[ONE])
                else -> null
            }
        }
    }

    /** R1.8: 7 fields; tolerates the pre-R1.8 9-field format (leading lutId/lutName). */
    private fun encodeRecipe(recipe: Recipe): String = listOf(
        recipe.curveName,
        recipe.exposure, recipe.contrast, recipe.saturation,
        recipe.temperature, recipe.highlights, recipe.shadows,
    ).joinToString(FIELD)

    private fun decodeRecipe(text: String): Recipe {
        var parts = text.split(FIELD)
        if (parts.size == LEGACY_RECIPE_FIELDS) parts = parts.drop(LEGACY_LUT_FIELDS)
        if (parts.size < RECIPE_FIELDS) return Recipe()
        return Recipe(
            curveName = parts[0],
            exposure = parts[1].toIntOrNull() ?: 0,
            contrast = parts[2].toIntOrNull() ?: 0,
            saturation = parts[3].toIntOrNull() ?: 0,
            temperature = parts[4].toIntOrNull() ?: 0,
            highlights = parts[5].toIntOrNull() ?: 0,
            shadows = parts[6].toIntOrNull() ?: 0,
        )
    }

    private fun encodeNames(names: Set<String>): String = names.joinToString(FIELD)

    private fun decodeNames(text: String): Set<String> =
        if (text.isEmpty()) emptySet() else text.split(FIELD).filter { it.isNotEmpty() }.toSet()

    private fun encodeRotations(rotations: Map<String, Int>): String {
        val entries = rotations.filter { entry -> entry.value != 0 }
            .map { entry -> "${entry.key}${FIELD}${entry.value}" }
        return entries.joinToString(LINE)
    }

    private fun decodeRotations(text: String): Map<String, Int> {
        if (text.isEmpty()) return emptyMap()
        return text.lines().mapNotNull { line ->
            val parts = line.split(FIELD, limit = TWO)
            if (parts.size == TWO) {
                val angle = parts[ONE].toIntOrNull()
                if (angle != null) parts[ZERO] to ((angle % FULL_TURN + FULL_TURN) % FULL_TURN) else null
            } else {
                null
            }
        }.toMap()
    }

    private object Keys {
        val IMPORTED = stringPreferencesKey("imported_photos")
        val OUTPUT_TREE = stringPreferencesKey("output_tree")
        val BOOST = intPreferencesKey("boost")
        val SUFFIX = stringPreferencesKey("suffix")
        val KEEP_FORMAT = booleanPreferencesKey("keep_format")
        val CONCURRENCY = intPreferencesKey("concurrency")
        val FILE_LOGGING = booleanPreferencesKey("file_logging")
        val RECIPE = stringPreferencesKey("recipe")
        val BATCH_DONE = stringPreferencesKey("batch_done")
        val BATCH_TOTAL = intPreferencesKey("batch_total")
        val ROTATIONS = stringPreferencesKey("rotations")
    }

    private companion object {
        const val FIELD = "\u0001"
        const val LINE = "\n"
        const val ZERO = 0
        const val ONE = 1
        const val TWO = 2
        const val THREE = 3
        const val FOUR = 4
        const val RECIPE_FIELDS = 7
        const val LEGACY_RECIPE_FIELDS = 9
        const val LEGACY_LUT_FIELDS = 2
        const val FULL_TURN = 360
    }
}

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "facelut")
