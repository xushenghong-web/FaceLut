@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.facelut.studio.core.di.FaceLutApplication
import com.facelut.studio.core.log.L
import com.facelut.studio.core.log.LogExporter
import com.facelut.studio.core.ui.TestTags
import com.facelut.studio.core.ui.theme.Background
import com.facelut.studio.core.ui.theme.Divider
import com.facelut.studio.core.ui.theme.FaceLutTheme
import com.facelut.studio.core.ui.theme.OnPrimary
import com.facelut.studio.core.ui.theme.Primary
import com.facelut.studio.core.ui.theme.Surface
import com.facelut.studio.core.ui.theme.TextPrimary
import com.facelut.studio.feature.batch.BatchScreen
import com.facelut.studio.feature.edit.EditScreen
import com.facelut.studio.feature.gallery.GalleryScreen
import com.facelut.studio.feature.settings.SettingsScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val mock = intent.extras?.getBoolean(EXTRA_MOCK, false) == true
        L.d(TAG, "aad_mock=$mock")
        setContent {
            FaceLutTheme {
                FaceLutApp(mock = mock, modifier = Modifier.fillMaxSize())
            }
        }
    }

    private companion object {
        const val EXTRA_MOCK = "aad_mock"
    }
}

private const val TAG = "MainActivity"
private const val HOME_PAGE = "P1"

@Composable
@Suppress("LongMethod")
private fun FaceLutApp(mock: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = (context.applicationContext as FaceLutApplication).container
    val scope = rememberCoroutineScope()
    var pageStack by rememberSaveable { mutableStateOf(arrayListOf(HOME_PAGE)) }
    val page = pageStack.last()
    var pendingPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPlaceholder by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var showPickDir by rememberSaveable { mutableStateOf(false) }
    val appState by container.repository.state.collectAsStateWithLifecycle()

    fun navigate(target: String) {
        L.breadcrumb("navigate $target")
        pageStack = if (target == HOME_PAGE) {
            arrayListOf(HOME_PAGE)
        } else {
            ArrayList(pageStack).apply { add(target) }
        }
    }

    fun goBack() {
        if (pageStack.size > 1) {
            pageStack = ArrayList(pageStack).apply { removeAt(lastIndex) }
        }
    }

    fun breadcrumb(action: String) = L.breadcrumb(action)

    fun enterEdit() {
        pendingPhotoId?.let { container.repository.pickPhoto(it, pendingPlaceholder) }
        pendingPhotoId = null
        pendingPlaceholder = null
        showPickDir = false
        navigate(PAGE_EDIT)
    }

    fun exportLog() {
        val file = LogExporter.zip(context)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = LOG_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(share, LOG_CHOOSER_TITLE))
    }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) {
            pendingPhotoId = null
            pendingPlaceholder = null
            return@rememberLauncherForActivityResult
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            L.w(TAG, "persist tree permission failed: ${e.message}")
        }
        scope.launch {
            container.repository.selectOutputTree(uri)
            enterEdit()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(pickItemsLimit()),
    ) { uris ->
        if (uris.isNotEmpty()) container.repository.importPhotos(uris)
    }

    // R1.8.9: OEM pickers (e.g. ColorOS) mask DISPLAY_NAME with a numeric media
    // id. MediaStore read permission lets us resolve the real file name. Denial
    // still opens the picker so importing never breaks.
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        L.i(TAG, "media permission granted=$granted")
        photoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    /** FR-027: entering the edit page always goes through the output dir gate. */
    fun openPhoto(photoId: String, placeholder: android.graphics.Bitmap?) {
        pendingPlaceholder = placeholder
        pendingPhotoId = photoId
        if (container.repository.currentOutputTree() == null) {
            treeLauncher.launch(null)
        } else {
            showPickDir = true
        }
    }

    fun repickOutDir() {
        L.breadcrumb("pick_tree out")
        treeLauncher.launch(null)
    }

    fun importPhotos() {
        L.breadcrumb("pick_photos")
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val granted = ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } else {
            mediaPermissionLauncher.launch(permission)
        }
    }

    BackHandler(enabled = pageStack.size > 1 && !showPickDir) {
        goBack()
    }

    val root = modifier.semantics { testTagsAsResourceId = true }
    when (page) {
        "P1" -> GalleryScreen(
            state = appState, repo = container.repository, modifier = root,
            onNavigate = ::navigate, onOpenPhoto = ::openPhoto,
            onImportPhotos = ::importPhotos, onRepickOutDir = ::repickOutDir,
            breadcrumb = ::breadcrumb,
        )
        PAGE_EDIT -> EditScreen(
            state = appState, repo = container.repository, modifier = root,
            onNavigate = ::navigate, onBack = ::goBack, breadcrumb = ::breadcrumb,
        )
        "P4" -> BatchScreen(
            state = appState, repo = container.repository, modifier = root,
            onBack = ::goBack, onPickOutDir = ::repickOutDir, breadcrumb = ::breadcrumb,
        )
        "P5" -> SettingsScreen(
            state = appState, repo = container.repository, modifier = root,
            onNavigate = ::navigate, onExportLog = ::exportLog, breadcrumb = ::breadcrumb,
        )
    }

    if (showPickDir) {
        // FR-027: bottom sheet showing the last chosen output folder.
        ModalBottomSheet(
            onDismissRequest = { showPickDir = false; pendingPhotoId = null; pendingPlaceholder = null },
            sheetState = rememberModalBottomSheetState(),
            containerColor = Surface,
            modifier = Modifier.testTag(TestTags.DIALOG_PICK_DIR),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text(
                    text = "选择保存目录",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Text(
                    text = appState.outDir,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SheetAction(
                        "用此目录", TestTags.dialogAction("pickDir", "use"), true,
                        modifier = Modifier.weight(1f),
                        onClick = { enterEdit() },
                    )
                    SheetAction(
                        "重新选择", TestTags.dialogAction("pickDir", "repick"), false,
                        modifier = Modifier.weight(1f),
                        onClick = { repickOutDir() },
                    )
                    val cancelAction = {
                        showPickDir = false
                        pendingPhotoId = null
                        pendingPlaceholder = null
                    }
                    SheetAction(
                        "取消", TestTags.dialogAction("pickDir", "cancel"), false,
                        modifier = Modifier.weight(1f),
                        onClick = cancelAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetAction(
    label: String,
    tag: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) Primary else Surface)
            .border(1.dp, if (primary) Primary else Divider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (primary) OnPrimary else Primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

private const val PAGE_EDIT = "P2"
private const val LEGACY_PICK_LIMIT = 100
private const val LOG_MIME = "application/zip"
private const val LOG_CHOOSER_TITLE = "导出诊断日志"

/** The system rejects limits above MediaStore.getPickImagesMaxLimit() (API 30+). */
@SuppressLint("NewApi")
private fun pickItemsLimit(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        MediaStore.getPickImagesMaxLimit()
    } else {
        LEGACY_PICK_LIMIT
    }
