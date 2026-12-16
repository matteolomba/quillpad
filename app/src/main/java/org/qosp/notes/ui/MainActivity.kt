package org.qosp.notes.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import androidx.activity.addCallback
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.os.bundleOf
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.size
import androidx.core.view.updateLayoutParams
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.Lifecycle
import androidx.fragment.app.clearFragmentResult
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDeepLinkBuilder
import androidx.navigation.fragment.FragmentNavigatorExtras
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.navigateUp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.qosp.notes.R
import org.qosp.notes.components.backup.BackupService
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.Notebook
import org.qosp.notes.data.sync.core.BackendProvider
import org.qosp.notes.data.sync.core.SyncStatusTracker
import org.qosp.notes.data.sync.fs.StorageConfig
import org.qosp.notes.data.sync.fs.toFriendlyString
import org.qosp.notes.data.sync.nextcloud.NextcloudConfig
import org.qosp.notes.databinding.ActivityMainBinding
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.DockLabels
import org.qosp.notes.preferences.SortNavdrawerNotebooksMethod
import org.qosp.notes.ui.attachments.fromUri
import org.qosp.notes.ui.utils.closeAndThen
import org.qosp.notes.ui.utils.collect
import org.qosp.notes.ui.utils.hideKeyboard
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.qosp.notes.ui.compose.dockComposeView
import org.qosp.notes.ui.ds.DockNavHelper
import org.qosp.notes.ui.recorder.RECORD_CODE
import org.qosp.notes.ui.recorder.RECORDED_ATTACHMENT
import org.qosp.notes.ui.recorder.RecordAudioDialog
import org.qosp.notes.ui.utils.ChooseFilesContract
import org.qosp.notes.ui.utils.TakePictureContract
import org.qosp.notes.ui.utils.views.BottomSheet
import org.qosp.notes.ui.utils.navigateTopLevel
import org.qosp.notes.ui.widget.WidgetUpdateHelper

class MainActivity : BaseActivity() {
    lateinit var appBarConfiguration: AppBarConfiguration
    lateinit var navController: NavController

    private val TAG = "MainActivity"

    private lateinit var binding: ActivityMainBinding
    private val activityModel: ActivityViewModel by viewModel()
    private val backendProvider by inject<BackendProvider>()
    private val syncStatusTracker by inject<SyncStatusTracker>()

    /** Pages that show the dock: the six main sections, never editor/search. */
    private val dockDestinations = setOf(
        R.id.fragment_main,
        R.id.fragment_notebook,
        R.id.fragment_archive,
        R.id.fragment_deleted,
        R.id.fragment_tags,
        R.id.fragment_manage_notebooks,
    )

    private val chooseFileLauncher = registerForActivityResult(ChooseFilesContract) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        val attachments = uris.map {
            contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Attachment.fromUri(this, it)
        }
        goToNewNoteEditor(attachments = attachments)
    }

    private val takePhotoLauncher = registerForActivityResult(TakePictureContract) { saved ->
        if (!saved) return@registerForActivityResult
        activityModel.tempPhotoUri?.toString()?.let { path ->
            goToNewNoteEditor(attachments = listOf(Attachment(Attachment.Type.IMAGE, path = path)))
        }
        activityModel.tempPhotoUri = null
    }
    private val topLevelMenu get() = binding.navigationView.menu
    private val notebooksMenu get() = topLevelMenu.findItem(R.id.menu_notebooks).subMenu

    /**
     * Everything the dock or the drawer opens directly is top-level: the app bar
     * shows the drawer indicator, never a `<` back arrow. Only the editor and
     * the search screen are hierarchical details.
     */
    private val primaryDestinations = setOf(
        R.id.fragment_main,
        R.id.fragment_archive,
        R.id.fragment_deleted,
        R.id.fragment_notebook,
        R.id.fragment_tags,
        R.id.fragment_manage_notebooks,
        R.id.fragment_settings,
        R.id.fragment_about,
    )
    private val secondaryDestinations = setOf(
        R.id.fragment_editor,
        R.id.fragment_search,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupNavigation()

        // androidx.fragment:1.3.3 caused the FragmentContainerView to apply padding to itself when
        // the attribute fitsSystemWindows is enabled. We override it here and let the fragments decide their padding
        ViewCompat.setOnApplyWindowInsetsListener(binding.navHostFragment) { view, insets ->
            insets
        }

        // Apply insets to the NavigationView to prevent it from overlapping with the status bar
        // This is to fix the insets after Android 15 enforcing edge-to-edge display
        ViewCompat.setOnApplyWindowInsetsListener(binding.navigationView) { view, insets ->
            // The top inset is handled by the drawer header. The bottom inset must be applied here,
            // otherwise the last menu entry sits under the 3-button navigation bar.
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        setupDock()
        setupDockInsets()
        setupDrawerHeader()

        WidgetUpdateHelper.updateAllWidgets(this)
        if (intent != null) handleIntent(intent)

        onBackPressedDispatcher.addCallback(this) {
            when {
                binding.drawer.isDrawerOpen(GravityCompat.START) ->
                    binding.drawer.closeDrawer(GravityCompat.START)
                // SPA behaviour: back on a main page reveals the navigation drawer,
                // except on home where it would trap the user in an open/close loop.
                navController.currentDestination?.id in primaryDestinations &&
                    navController.currentDestination?.id != navController.graph.startDestinationId ->
                    binding.drawer.openDrawer(GravityCompat.START)
                navController.previousBackStackEntry != null ->
                    navController.popBackStack()
                else -> moveTaskToBack(true)
            }
        }
    }

    /** The single navigation bar, hosted here so every page shares one instance. */
    val dockView: android.view.View
        get() = composeNewView ?: binding.dockContainer

    private var dockHiddenForSelection = false
    private var dockShowLabels by mutableStateOf(true)
    private var dockSelection by mutableStateOf(DockNavHelper.Selection.NOTES)
    private var dockVisibleState by mutableStateOf(true)
    private var composeNewView: android.view.View? = null

    private fun setupDock() {
        val dock = dockComposeView(
            context = this,
            showLabels = { dockShowLabels },
            selected = { dockSelection },
            visible = { dockVisibleState },
            onNotes = { goToDockDestination(R.id.fragment_main) },
            onNotebooks = { goToDockDestination(R.id.fragment_manage_notebooks) },
            onTags = { goToDockDestination(R.id.fragment_tags) },
            onNew = { showCreateSheet() },
            onNewView = { composeNewView = it },
        )
        binding.dockContainer.addView(
            dock,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        supportFragmentManager.setFragmentResultListener(RECORD_CODE, this) { _, bundle ->
            val attachment = bundle.getParcelable<Attachment>(RECORDED_ATTACHMENT)
                ?: return@setFragmentResultListener
            goToNewNoteEditor(attachments = listOf(attachment))
        }
        lifecycleScope.launch {
            preferenceRepository.get<DockLabels>().collect { pref ->
                dockShowLabels = pref == DockLabels.YES
            }
        }
    }

    /** Keep the pill above the system navigation bar (3-button nav is tall). */
    private fun setupDockInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContent) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val marginPx = (16 * resources.displayMetrics.density).toInt() + bars.bottom
            binding.dockContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = marginPx
            }
            insets
        }
    }

    private fun goToDockDestination(destinationId: Int) {
        if (navController.currentDestination?.id != destinationId) {
            navController.navigateTopLevel(destinationId)
        }
    }

    private fun updateDock(destinationId: Int) {
        dockVisibleState = !dockHiddenForSelection && destinationId in dockDestinations
        dockSelection = DockNavHelper.selectionFor(destinationId)
        binding.dockContainer.isVisible = dockVisibleState
    }

    /** Selection mode (multi-select in the lists) hides the dock, as before. */
    fun setDockHiddenForSelection(hidden: Boolean) {
        dockHiddenForSelection = hidden
        val visible = !hidden && navController.currentDestination?.id in dockDestinations
        dockVisibleState = visible
        binding.dockContainer.isVisible = visible
    }

    private fun showCreateSheet() {
        BottomSheet.show(getString(R.string.action_new_note), supportFragmentManager) {
            action(R.string.action_new_note, R.drawable.ic_add) {
                goToNewNoteEditor()
            }
            action(R.string.action_create_list, R.drawable.ic_box_checked_outline) {
                goToNewNoteEditor(isList = true)
            }
            action(R.string.action_attach_files, R.drawable.ic_file) {
                chooseFileLauncher.launch(null)
            }
            action(R.string.action_take_photo, R.drawable.ic_camera) {
                lifecycleScope.launch {
                    runCatching {
                        activityModel.createImageFile()?.let { takePhotoLauncher.launch(it) }
                    }.getOrElse { Log.e(TAG, "Cannot launch camera app", it) }
                }
            }
            action(R.string.action_record_audio, R.drawable.ic_microphone) {
                clearFragmentResult(RECORD_CODE)
                RecordAudioDialog().show(supportFragmentManager, null)
            }
        }
    }

    /**
     * Opens the editor for a new note. The destination is reached by id (no
     * per-page action), and the notebook context comes from the current entry,
     * so creating from inside a notebook still files the note there.
     */
    private fun goToNewNoteEditor(
        attachments: List<Attachment> = emptyList(),
        isList: Boolean = false,
    ) {
        val notebookId = navController.currentBackStackEntry?.arguments?.getLong("notebookId", 0L) ?: 0L
        val args = bundleOf(
            "transitionName" to "editor_create",
            "noteId" to 0L,
            "newNoteIsList" to isList,
            "newNoteNotebookId" to notebookId,
            "newNoteAttachments" to attachments.toTypedArray(),
        )
        navController.navigate(
            R.id.fragment_editor,
            args,
            null,
            FragmentNavigatorExtras((composeNewView ?: dockView) to "editor_create"),
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onSupportNavigateUp(): Boolean {
        return navController.navigateUp(appBarConfiguration) || super.onSupportNavigateUp()
    }


    /**
     * Copies shared media from a URI to the app's private storage.
     * @param uri The source URI of the media file to copy
     * @return The new URI in app's private storage, or null if copy failed
     */
    private suspend fun copySharedMedia(uri: Uri): Uri? = withContext(Dispatchers.IO) {
        try {
            val mimeType = contentResolver.getType(uri) ?: return@withContext null
            val newUri = activityModel.copyMediaToPrivateStorage(uri, mimeType) ?: return@withContext null

            contentResolver.openInputStream(uri)?.use { input ->
                contentResolver.openOutputStream(newUri)?.use { output ->
                    input.copyTo(output)
                }
            }
            newUri
        } catch (e: Exception) {
            null
        }
    }

    private fun handleIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val title = intent.getStringExtra(Intent.EXTRA_TITLE) ?: ""
                val content = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                var uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }

                // Try getting URI from ClipData if not in EXTRA_STREAM
                if (uri == null && intent.clipData != null && intent.clipData!!.itemCount > 0) {
                    uri = intent.clipData!!.getItemAt(0).uri
                }

                lifecycleScope.launch {
                    val args = bundleOf(
                        "transitionName" to "",
                        "newNoteTitle" to title,
                        "newNoteContent" to content,
                    )

                    if (uri != null) {
                        val newUri = copySharedMedia(uri)
                        if (newUri != null) {
                            withContext(Dispatchers.IO) {
                                val attachment = Attachment.fromUri(this@MainActivity, newUri)
                                args.putParcelableArray("newNoteAttachments", arrayOf(attachment))
                            }
                        }
                    }
                    navController.handleDeepLink(getDeepLink(args))
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                var uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }

                // Try getting URIs from ClipData if not in EXTRA_STREAM
                if (uris == null && intent.clipData != null) {
                    uris = ArrayList()
                    for (i in 0 until intent.clipData!!.itemCount) {
                        intent.clipData!!.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }

                if (!uris.isNullOrEmpty()) {
                    lifecycleScope.launch {
                        val args = bundleOf(
                            "transitionName" to "",
                            "newNoteTitle" to (intent.getStringExtra(Intent.EXTRA_TITLE) ?: ""),
                            "newNoteContent" to (intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""),
                        )

                        withContext(Dispatchers.IO) {
                            val attachments = uris.mapNotNull { uri ->
                                copySharedMedia(uri)?.let { newUri ->
                                    Attachment.fromUri(this@MainActivity, newUri)
                                }
                            }.toTypedArray()

                            if (attachments.isNotEmpty()) {
                                args.putParcelableArray("newNoteAttachments", attachments)
                            }
                        }
                        navController.handleDeepLink(getDeepLink(args))
                    }
                }
            }

            "org.qosp.notes.NEW_NOTE" -> {
                // Request to create a new note from the widget
                val args = bundleOf("transitionName" to "", "newNoteTitle" to "", "newNoteContent" to "")
                navController.handleDeepLink(getDeepLink(args))
                return
            }

            else -> {
                // Request to open a note from the widget
                val noteId = intent.getLongExtra("noteId", -1L)
                if (noteId > 0) {
                    val args = bundleOf("noteId" to noteId, "transitionName" to "")
                    navController.handleDeepLink(getDeepLink(args))
                    return
                } else {
                    navController.handleDeepLink(intent)
                }
            }
        }
    }

    private fun getDeepLink(args: Bundle): Intent? = NavDeepLinkBuilder(this@MainActivity)
        .setGraph(R.navigation.nav_graph)
        .setDestination(R.id.fragment_editor)
        .setArguments(args)
        .createTaskStackBuilder()
        .first()

    private fun setupDrawerHeader() {
        val header = binding.navigationView.getHeaderView(0)
        val textViewUsername = header.findViewById<AppCompatTextView>(R.id.text_view_username)
        val textViewProvider = header.findViewById<AppCompatTextView>(R.id.text_view_provider)
        val textViewSyncStatus = header.findViewById<AppCompatTextView>(R.id.text_view_sync_status)
        // Fixes bug that causes the header to have large padding when the keyboard is open
        ViewCompat.setOnApplyWindowInsetsListener(header) { view, insets ->
            header.setPadding(0, insets.getInsets(WindowInsetsCompat.Type.systemBars()).top, 0, 0)
            WindowInsetsCompat.CONSUMED
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                syncStatusTracker.overview.collect { overview ->
                    textViewSyncStatus.text = when {
                        overview.paused -> getString(R.string.preferences_sync_paused_status)
                        overview.conflictCount > 0 -> getString(R.string.preferences_sync_status_conflicts, overview.conflictCount)
                        overview.errorCount > 0 -> getString(R.string.preferences_sync_status_errors, overview.errorCount)
                        overview.pendingCount > 0 -> getString(R.string.preferences_sync_status_pending, overview.pendingCount)
                        overview.lastError != null -> getString(R.string.preferences_sync_status_last_failed)
                        overview.lastSyncAtEpochSec != null -> getString(R.string.preferences_sync_status_ok)
                        else -> ""
                    }
                    textViewSyncStatus.isVisible = textViewSyncStatus.text.isNotEmpty()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                backendProvider.syncProvider.collect { backend ->
                    when (backend?.type) {
                        CloudService.NEXTCLOUD -> {
                            NextcloudConfig.fromPreferences(preferenceRepository)
                                .filterNotNull().firstOrNull()?.let { config ->
                                    textViewUsername.text = config.username
                                    textViewProvider.text = getString(R.string.preferences_cloud_service_nextcloud)
                                }
                        }

                        CloudService.FILE_STORAGE -> {
                            val uri = StorageConfig.storageLocation(preferenceRepository)
                                .filterNotNull().firstOrNull()?.location
                            if (uri != null && uri.toString().isNotEmpty()) {
                                textViewUsername.text =
                                    uri.toFriendlyString(applicationContext)
                                textViewProvider.text = getString(R.string.preferences_cloud_service_files)
                            } else {
                                textViewUsername.text = getString(R.string.preferences_cloud_service)
                                textViewProvider.text = getString(R.string.preferences_cloud_service_disabled)
                            }
                        }
                        CloudService.WEBDAV -> {
                            val cfg = org.qosp.notes.data.sync.webdav.WebDavConfig.fromPreferences(preferenceRepository)
                                .filterNotNull().firstOrNull()
                            if (cfg != null) {
                                textViewUsername.text = cfg.username
                                textViewProvider.text = getString(R.string.preferences_cloud_service_webdav)
                            } else {
                                textViewUsername.text = getString(R.string.preferences_cloud_service)
                                textViewProvider.text = getString(R.string.preferences_cloud_service_disabled)
                            }
                        }
                        CloudService.SMB -> {
                            val cfg = org.qosp.notes.data.sync.smb.SmbConfig.fromPreferences(preferenceRepository)
                                .filterNotNull().firstOrNull()
                            if (cfg != null) {
                                textViewUsername.text = cfg.username
                                textViewProvider.text = getString(R.string.preferences_cloud_service_smb)
                            } else {
                                textViewUsername.text = getString(R.string.preferences_cloud_service)
                                textViewProvider.text = getString(R.string.preferences_cloud_service_disabled)
                            }
                        }
                        CloudService.SYNC_HUB -> {
                            val cfg = org.qosp.notes.data.sync.hub.SyncHubConfig.fromPreferences(preferenceRepository)
                                .filterNotNull().firstOrNull()
                            if (cfg != null) {
                                textViewUsername.text = cfg.baseUrl
                                textViewProvider.text = getString(R.string.preferences_cloud_service_sync_hub)
                            } else {
                                textViewUsername.text = getString(R.string.preferences_cloud_service)
                                textViewProvider.text = getString(R.string.preferences_cloud_service_disabled)
                            }
                        }

                        CloudService.DISABLED, null -> {
                            textViewUsername.text = getString(R.string.preferences_cloud_service)
                            textViewProvider.text = getString(R.string.preferences_cloud_service_disabled)
                        }
                    }
                }
            }
        }
    }

    private fun selectCurrentDestinationMenuItem(
        destinationId: Int? = null,
        arguments: Bundle? = null
    ) {
        val destinationId =
            when (val id = destinationId ?: navController.currentDestination?.id ?: return) {
                R.id.fragment_search -> R.id.fragment_main
                else -> id
            }

        val arguments = arguments ?: navController.currentBackStackEntry?.arguments
        val notebookId = arguments?.getLong("notebookId", -1L)?.takeIf { it >= 0L }

        binding.navigationView.post {
            ((notebooksMenu?.children ?: emptySequence()) + topLevelMenu.children)
                .forEach { item ->
                    item.isChecked = when (notebookId) {
                        null -> item.itemId == destinationId
                        else -> item.itemId == notebookId.toInt()
                    }
                }
        }
    }

    private fun setupDrawerMenuItems() {
        // Alternative of setupWithNavController(), NavigationUI.java
        // Sets up click listeners for all drawer menu items except from notebooks.
        // Those are handled in createNotebookMenuItems()
        (topLevelMenu.children + listOfNotNull(notebooksMenu?.findItem(R.id.fragment_manage_notebooks)))
            .forEach { item ->
                if (item.itemId !in primaryDestinations + secondaryDestinations) return@forEach

                item.setOnMenuItemClickListener {
                    binding.drawer.closeAndThen {
                        navController.navigateTopLevel(item.itemId)
                    }
                    false // Returning true would cause the menu item to become checked.
                    // We check the menu items only when the destination changes.
                }
            }

        notebooksMenu?.findItem(R.id.nav_default_notebook)?.setOnMenuItemClickListener {
            binding.drawer.closeAndThen {
                navController.navigateTopLevel(
                    R.id.fragment_notebook,
                    bundleOf(
                        "notebookId" to R.id.nav_default_notebook.toLong(),
                        "notebookName" to getString(R.string.default_notebook),
                    ),
                    singleTop = false,
                )
            }
            false // Returning true would cause the menu item to become checked.
            // We check the menu items only when the destination changes.
        }
    }

    private fun setupNavigation() {
        fun createNotebookMenuItems(notebooks: List<Notebook>) {

            // Obtaining the current setting of notebook sorting order.
            val sort = runBlocking {
                return@runBlocking preferenceRepository
                    .getAll()
                    .map { it.sortNavdrawerNotebooksMethod }
                    .first()
                    .name
            }

            // Sorting the notebooks.
            val sortedNotebooks: List<Notebook> = when (sort) {
                SortNavdrawerNotebooksMethod.CREATION_ASC.name -> notebooks.sortedBy { it.id }
                SortNavdrawerNotebooksMethod.CREATION_DESC.name -> notebooks.sortedByDescending { it.id }
                SortNavdrawerNotebooksMethod.TITLE_ASC.name -> notebooks.sortedBy { it.name }
                SortNavdrawerNotebooksMethod.TITLE_DESC.name -> notebooks.sortedByDescending { it.name }
                else -> notebooks.sortedBy { it.name }
            }

            // Displaying the notebooks.
            sortedNotebooks.forEach { notebook ->
                val menuItem = notebooksMenu?.findItem(notebook.id.toInt())
                if (menuItem != null && notebook.name != menuItem.title) {
                    menuItem.title = notebook.name
                }
                if (menuItem == null) {
                    notebooksMenu?.add(
                        R.id.section_notebooks,
                        notebook.id.toInt(),
                        0,
                        notebook.name
                    )
                        ?.setIcon(R.drawable.ic_notebook)
                        ?.setCheckable(true)
                        ?.setOnMenuItemClickListener {
                            binding.drawer.closeAndThen {
                                navController.navigateTopLevel(
                                    R.id.fragment_notebook,
                                    bundleOf(
                                        "notebookId" to notebook.id,
                                        "notebookName" to notebook.name,
                                    ),
                                    singleTop = false,
                                )
                            }
                            false // Returning true would cause the menu item to become checked.
                            // We check the menu items only when the destination changes.
                        }
                }
            }

            selectCurrentDestinationMenuItem()
        }

        appBarConfiguration = AppBarConfiguration(
            primaryDestinations,
            binding.drawer
        )

        navController =
            (supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment).navController

        setupDrawerMenuItems()

        navController.addOnDestinationChangedListener { controller, destination, arguments ->
            currentFocus?.hideKeyboard()
            selectCurrentDestinationMenuItem(destination.id, arguments)
            updateDock(destination.id)

            setDrawerEnabled(destination.id != R.id.fragment_editor)
        }

        activityModel.notebooks.collect(this) { (showDefaultNotebook, notebooks) ->
            val notebookIds = (notebooks.map { it.id.toInt() } + R.id.nav_default_notebook).toSet()

            // Remove deleted notebooks from the menu
            (primaryDestinations + secondaryDestinations + notebookIds).let { dests ->
                notebooksMenu?.let { nbMenu ->
                    var index = 0
                    while (index < nbMenu.size) {
                        val item = nbMenu[index]
                        if (item.itemId !in dests) nbMenu.removeItem(item.itemId) else index++
                    }
                }
            }

            createNotebookMenuItems(notebooks)

            val defaultTitle = getString(R.string.default_notebook)
            notebooksMenu?.findItem(R.id.nav_default_notebook)?.apply {
                isVisible = showDefaultNotebook
                title =
                    defaultTitle + " (${getString(R.string.default_string)})".takeIf { notebooks.any { it.name == defaultTitle } }
                        .orEmpty()
            }
        }
    }

    private fun setDrawerEnabled(enabled: Boolean) {
        binding.drawer.setDrawerLockMode(
            if (enabled) DrawerLayout.LOCK_MODE_UNLOCKED else DrawerLayout.LOCK_MODE_LOCKED_CLOSED
        )
    }

    fun startBackup(backupUri: Uri) {
        BackupService.backupNotes(this, activityModel.notesToBackup, backupUri)
    }

    fun restoreNotes(backupUri: Uri) {
        BackupService.restoreNotes(this, backupUri)
    }
}
