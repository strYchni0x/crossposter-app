package org.willnat.crossposter

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.willnat.crossposter.app.App
import org.willnat.crossposter.app.ImagePrep
import org.willnat.crossposter.app.PickedImage
import org.willnat.crossposter.core.storage.AndroidPlatform

class MainActivity : ComponentActivity() {

    private var pending: CompletableDeferred<List<Uri>>? = null

    // Foto-Auswahl des Systems: keine Speicherberechtigung noetig.
    private val picker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ImagePrep.MAX_IMAGES)) { uris ->
        pending?.complete(uris)
        pending = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // "Teilen"-Menue anderer Apps: Text ins Eingabefeld, Bilder als Anhang.
        val sharedText = intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)
        val sharedImages = if (savedInstanceState == null) sharedImageUris(intent) else emptyList()
        val manager = AndroidPlatform.accountManager(applicationContext)
        val archive = AndroidPlatform.postArchive(applicationContext)
        val settings = AndroidPlatform.settings(applicationContext)
        setContent {
            App(
                manager,
                archive,
                settings,
                initialText = sharedText.orEmpty(),
                initialImages = { readImages(sharedImages) },
                pickImages = ::pickImages,
            )
        }
    }

    private suspend fun pickImages(max: Int): List<PickedImage> {
        if (max <= 0) return emptyList()
        val result = CompletableDeferred<List<Uri>>()
        pending?.cancel()
        pending = result
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        return readImages(result.await().take(max))
    }

    private suspend fun readImages(uris: List<Uri>): List<PickedImage> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            runCatching {
                contentResolver.openInputStream(uri)?.use { PickedImage(it.readBytes(), displayName(uri)) }
            }.getOrNull()
        }
    }

    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: ""

    @Suppress("DEPRECATION")
    private fun sharedImageUris(intent: Intent?): List<Uri> {
        if (intent == null || intent.type?.startsWith("image/") != true) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_STREAM),
            )
            Intent.ACTION_SEND_MULTIPLE ->
                (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
    }
}
