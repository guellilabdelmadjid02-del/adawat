package com.motalim.adawat

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.motalim.adawat.core.Catalog
import com.motalim.adawat.core.L10n
import com.motalim.adawat.core.Operation
import com.motalim.adawat.core.WheelMode
import com.motalim.adawat.ui.AdawatTheme
import com.motalim.adawat.ui.WheelScreen
import com.motalim.adawat.work.Inputs
import com.motalim.adawat.work.JobState
import com.motalim.adawat.work.Jobs
import com.motalim.adawat.work.WheelVisibility
import com.motalim.adawat.work.WorkService
import com.motalim.adawat.work.stageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Holds the shared files and the running job across rotations. */
class WheelModel(application: Application) : AndroidViewModel(application) {
    /** Null while the shared files are being copied in. */
    val files = MutableStateFlow<List<File>?>(null)
    val failed = MutableStateFlow(false)
    val mode = MutableStateFlow(WheelMode.Convert)
    val job = MutableStateFlow<String?>(null)
    /** Debug builds only: a tool whose screen opens as soon as the files are ready. */
    val testOpen = MutableStateFlow<String?>(null)
    var started = false
        private set

    var awaitingResult = false
    var printing = false
    val saving = MutableStateFlow(false)
    val savedMessage = MutableStateFlow<String?>(null)

    fun saveTo(tree: Uri) {
        val staged = files.value ?: return
        if (saving.value) return
        saving.value = true
        viewModelScope.launch {
            try {
                savedMessage.value = Actions.saveToTree(getApplication(), tree, staged)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                savedMessage.value = L10n.t("Could not save files.")
            } finally {
                saving.value = false
            }
        }
    }

    private var staging: kotlinx.coroutines.Job? = null

    fun stage(uris: List<Uri>, text: String?) {
        if (started) return
        started = true
        staging = viewModelScope.launch {
            val staged = withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val fromUris = Inputs.stage(app, uris)
                if (fromUris.isEmpty() && !text.isNullOrBlank()) listOf(Inputs.stageText(app, text)) else fromUris
            }
            if (staged.isEmpty()) failed.value = true
            else {
                mode.value = WheelMode.entries.firstOrNull { Catalog.forMode(it, staged).isNotEmpty() } ?: WheelMode.Actions
                files.value = staged
            }
        }
    }

    fun restart(uris: List<Uri>, text: String?) {
        staging?.cancel()
        testOpen.value = null
        files.value = null
        failed.value = false
        job.value = null
        savedMessage.value = null
        started = false
        stage(uris, text)
    }

    fun run(operation: Operation, options: Map<String, String> = emptyMap()) {
        if (operation.id == Catalog.PDF_EDITOR || job.value != null) return
        val staged = files.value ?: return
        val id = UUID.randomUUID().toString()
        WheelVisibility.watching = id
        job.value = id
        val state = JobState(id, L10n.t(operation.title))
        try {
            WorkService.start(getApplication(), state, operation.id, staged, options)
        } catch (_: RuntimeException) {
            Jobs.put(state.copy(finished = true, error = L10n.t("Could not start this tool.")))
        }
    }
}

class WheelActivity : ComponentActivity() {
    private val fromHome = androidx.compose.runtime.mutableStateOf(false)
    private val model: WheelModel by viewModels()

    /** A folder picker or print dialog is open on top and will come back here. */
    private var awaitingResult: Boolean
        get() = model.awaitingResult
        set(value) { model.awaitingResult = value }
    private var printing: Boolean
        get() = model.printing
        set(value) { model.printing = value }

    private val editor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        awaitingResult = false
    }

    private fun openEditor() {
        if (awaitingResult) return
        val source = Catalog.editorSource(model.files.value.orEmpty()) ?: run {
            model.failed.value = true
            return
        }
        awaitingResult = true
        editor.launch(Intent(this, com.motalim.adawat.pdf.PdfActivity::class.java)
            .putExtra("staged", source.absolutePath))
    }

    private var paused = false

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val saveTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        awaitingResult = false
        if (tree != null) model.saveTo(tree)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // One wheel at a time: a new share replaces a wheel still open from before.
        current?.get()?.takeIf { it !== this && !it.isFinishing && !it.isDestroyed && !it.isChangingConfigurations }?.finish()
        current = java.lang.ref.WeakReference(this)
        // Brought back after its process ended (an update, low memory): the shared files' permission is gone with it.
        if (savedInstanceState != null && !model.started) {
            finish()
            return
        }
        fromHome.value = intent.getBooleanExtra(FROM_HOME, false)
        model.stage(sharedUris(intent), intent.getStringExtra(Intent.EXTRA_TEXT))
        if (savedInstanceState == null) runTestOperation(intent)
        setContent {
            AdawatTheme {
                WheelScreen(
                    model = model,
                    fromHome = fromHome.value,
                    onRun = { operation, options ->
                        if (operation.id == Catalog.PDF_EDITOR) openEditor()
                        else if (operation.id.startsWith("action.")) perform(operation)
                        else {
                            askForNotifications()
                            model.run(operation, options)
                        }
                    },
                    onDismiss = ::finish,
                )
            }
        }
    }

    /** Files shared again while the wheel is open start a fresh wheel. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (awaitingResult || model.saving.value || (model.job.value != null && Jobs.all.value[model.job.value]?.finished == false)) {
            startActivity(Intent(intent).setClass(this, WheelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
            return
        }
        setIntent(intent)
        fromHome.value = intent.getBooleanExtra(FROM_HOME, false)
        model.restart(sharedUris(intent), intent.getStringExtra(Intent.EXTRA_TEXT))
        runTestOperation(intent)
    }

    override fun onDestroy() {
        // A configuration replacement reuses the activity token. Finishing its old
        // instance from the replacement's onCreate also finishes the new wheel.
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        WheelVisibility.watching = model.job.value
    }

    override fun onPause() {
        super.onPause()
        paused = true
    }

    override fun onResume() {
        super.onResume()
        // Back from the print dialog: printing is done with the wheel.
        if (printing && paused) finish()
        paused = false
    }

    override fun onStop() {
        super.onStop()
        // Preserve the wheel across child activities and configuration changes.
        if (!isChangingConfigurations && !awaitingResult && !model.saving.value) finish()
        // Once the wheel is gone, a finished job is announced by notification instead.
        if (WheelVisibility.watching == model.job.value) WheelVisibility.watching = null
    }

    /** Debug builds can run a tool straight away, for tests driven over adb. */
    private fun runTestOperation(intent: Intent) {
        if (!BuildConfig.DEBUG) return
        intent.getStringExtra("adawat.test.open")?.let { model.testOpen.value = it }
        val id = intent.getStringExtra("adawat.test.operation") ?: return
        lifecycleScope.launch {
            val files = model.files.filterNotNull().first()
            // Options as "key=value;key=value".
            val options = intent.getStringExtra("adawat.test.options").orEmpty().split(';').filter { it.contains('=') }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
            Catalog.find(id, files)?.let { if (id == Catalog.PDF_EDITOR) openEditor() else model.run(it, options) }
        }
    }

    companion object {
        const val FROM_HOME = "com.motalim.adawat.FROM_HOME"
        private var current: java.lang.ref.WeakReference<WheelActivity>? = null
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun perform(operation: Operation) {
        val files = model.files.value ?: return
        when (operation.id) {
            "action.share" -> { Actions.share(this, files); finish() }
            "action.open" -> { Actions.openWith(this, files); finish() }
            "action.copy" -> { Actions.copy(this, files); finish() }
            "action.save" -> { awaitingResult = true; saveTree.launch(null) }
            "action.print" -> { awaitingResult = true; printing = true; Actions.print(this, files) }
        }
    }

    private fun sharedUris(intent: Intent): List<Uri> {
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::addAll)
            else -> intent.data?.let(uris::add)
        }
        if (uris.isEmpty()) intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(uris::add) }
        return uris.distinct()
    }
}
