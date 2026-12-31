package app.fittrack.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** File types offered under "Choose a file". Workout files (GPX, TCX, ZWO) often have no type of their own. */
private val FILE_TYPES = arrayOf("image/*", "application/pdf", "text/*", "application/json", "application/xml", "application/gpx+xml", "application/octet-stream")

/**
 * "Attach" for an AI request box: a button that asks what to attach (take a photo, choose photos,
 * choose a file) and the list of what is attached, each with a remove button. The screen holds the
 * [files]; nothing is sent until the person sends the request.
 */
@Composable
fun AttachmentPicker(files: List<AiAttachment>, onChange: (List<AiAttachment>) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(files)
    val change by rememberUpdatedState(onChange)
    var menu by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Saved, because Android may close the app while the camera is open.
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun add(readers: List<() -> AiAttachment>) {
        if (readers.isEmpty()) return
        loading = true
        problem = null
        scope.launch {
            val problems = mutableListOf<String>()
            val added = mutableListOf<AiAttachment>()
            for (read in readers) {
                if (current.size + added.size >= AiAttachment.MAX_FILES) { problems += tr("Up to {0} files fit in one request.", AiAttachment.MAX_FILES); break }
                try {
                    val file = withContext(Dispatchers.IO) { read() }
                    if ((current + added).sumOf { it.size } + file.size > AiAttachment.MAX_TOTAL_BYTES) {
                        problems += tr("{0} does not fit: the files are too big together.", file.name)
                    } else added += file
                } catch (e: AttachmentException) {
                    problems += e.message.orEmpty()
                }
            }
            if (added.isNotEmpty()) change(current + added)
            problem = problems.joinToString("\n").ifBlank { null }
            loading = false
        }
    }
    fun addUris(uris: List<Uri>) = add(uris.map { uri -> { AttachmentLoader.load(context, uri) } })

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = photoPath?.let(::File)
        photoPath = null
        if (file != null) {
            if (taken) add(listOf({ try { AttachmentLoader.loadPhoto(file) } finally { file.delete() } })) else file.delete()
        }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(AiAttachment.MAX_FILES)) { addUris(it) }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { addUris(it) }

    /** Opens another app; phones without one for the job get a message. */
    fun open(launch: () -> Unit) {
        menu = false
        problem = null
        runCatching(launch).onFailure { problem = tr("No app on this phone can do that.") }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEach { f -> AttachmentRow(f, enabled) { onChange(files - f) } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { menu = true }, enabled = enabled && !loading && files.size < AiAttachment.MAX_FILES) {
                Icon(FitIcons.Paperclip, null, Modifier.size(18.dp))
                Text(tr("Attach photo or file"), Modifier.padding(start = 6.dp), maxLines = 1, softWrap = false)
            }
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = FitColors.Planner, strokeWidth = 2.dp)
        }
        if (files.isNotEmpty()) {
            Text(tr("Attached files go to your AI provider with this request."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
        }
        problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }

    if (menu) AttachMenu(
        onDismiss = { menu = false },
        onCamera = if (hasCamera(context)) ({
            open {
                val file = AttachmentLoader.newPhotoFile(context)
                photoPath = file.path
                camera.launch(AttachmentLoader.photoUri(context, file))
            }
        }) else null,
        onPhotos = { open { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        onFile = { open { documents.launch(FILE_TYPES) } },
    )
}

private fun hasCamera(context: Context) = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

/** The question behind the button: where should the attachment come from? */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttachMenu(onDismiss: () -> Unit, onCamera: (() -> Unit)?, onPhotos: () -> Unit, onFile: () -> Unit) {
    FitSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(tr("What do you want to attach?"), style = MaterialTheme.typography.titleLarge)
            if (onCamera != null) ListRow(FitIcons.Camera, FitColors.Planner, tr("Take a photo"), tr("A label, a meal, a machine, a whiteboard"), onClick = onCamera)
            ListRow(FitIcons.Picture, FitColors.Planner, tr("Choose photos"), tr("Pictures and screenshots on this phone"), onClick = onPhotos)
            ListRow(FitIcons.Document, FitColors.Planner, tr("Choose a file"), tr("PDF, text, CSV, GPX and similar"), onClick = onFile)
        }
    }
}

@Composable
private fun AttachmentRow(file: AiAttachment, enabled: Boolean, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(FitColors.CardRaised).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val preview = remember(file) {
            if (file.kind != AiAttachment.Kind.IMAGE) null
            else BitmapFactory.decodeByteArray(file.bytes, 0, file.bytes.size, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
        }
        if (preview != null) Image(preview, null, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        else Icon(FitIcons.Document, null, Modifier.size(36.dp).padding(6.dp), tint = FitColors.Planner)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (file.kind == AiAttachment.Kind.PDF) {
                Text(if (file.pages == 1) tr("{0} page", 1) else tr("{0} pages", file.pages), style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary)
            }
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(FitIcons.Close, contentDescription = tr("Remove {0}", file.name), tint = FitColors.TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
