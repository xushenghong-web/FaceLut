// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.di

import android.app.Application
import com.facelut.studio.core.data.DocumentTreeDataSource
import com.facelut.studio.core.data.FaceLutRepository
import com.facelut.studio.core.data.ImagePipeline
import com.facelut.studio.core.data.PreferencesStore
import com.facelut.studio.core.engine.FaceMaskDetector
import com.facelut.studio.core.log.CrashGuard
import com.facelut.studio.core.log.L
import com.facelut.studio.core.log.isDebuggable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual DI container. Every long-lived dependency is created once here.
 * The IO dispatcher is injectable so repository tests can drive it deterministically.
 */
class AppContainer(
    val app: Application,
    val appScope: CoroutineScope,
    val mock: Boolean = false,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val documentTreeDataSource: DocumentTreeDataSource by lazy {
        DocumentTreeDataSource(app.applicationContext)
    }

    private val preferences: PreferencesStore by lazy { PreferencesStore(app.applicationContext) }

    private val faceDetector: FaceMaskDetector by lazy { FaceMaskDetector(ioDispatcher) }

    private val imagePipeline: ImagePipeline by lazy {
        ImagePipeline(app.contentResolver, documentTreeDataSource, faceDetector, ioDispatcher)
    }

    val repository: FaceLutRepository by lazy {
        FaceLutRepository(
            appScope, ioDispatcher, app.applicationContext, documentTreeDataSource,
            preferences, imagePipeline, mock,
        )
    }
}

class FaceLutApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        L.attach(this, appScope, debug = isDebuggable())
        CrashGuard(this).install()
        container = AppContainer(this, appScope)
    }
}
