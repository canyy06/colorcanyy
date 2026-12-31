package com.mertcan.colorcanyy.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.CROP_ANGLE
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.CurveChannel
import com.mertcan.colorcanyy.data.inGroups
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.SwitchRow
import com.mertcan.colorcanyy.ui.export.ExportHost
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.rememberPicker
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.text
import com.mertcan.colorcanyy.ui.theme.Spacing
import java.util.Locale
import kotlinx.coroutines.delay

/** The photo, as large as fits, and the tools that edit it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    exportViewModel: ExportViewModel,
    presetsViewModel: PresetsViewModel,
    /** In the order they were last used, see [open]. */
    sections: List<Section>,
    onSections: (List<Section>) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val presets by presetsViewModel.state.collectAsStateWithLifecycle()
    val presetGroups = remember(presets.all) { presets.all?.inGroups() }
    val exports by exportViewModel.exports.collectAsStateWithLifecycle()
    LaunchedEffect(exports.isBusy) { if (!exports.isBusy) viewModel.completeDetail() }
    val snackbars = remember { SnackbarHostState() }
    var exporting by rememberSaveable { mutableStateOf(false) }
    /** The slider whose number is being typed. */
    var typing by rememberSaveable { mutableStateOf<String?>(null) }
    /** The mask that is getting a name. */
    var naming by rememberSaveable { mutableStateOf<Long?>(null) }
    /** The band or region that is open in a section with a choice of them. */
    var chosen by rememberSaveable { mutableStateOf(mapOf<Section, Int>()) }
    /** The group of presets that is open; null until there are any. */
    var presetGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var savingPreset by rememberSaveable { mutableStateOf(false) }
    var typingStamp by rememberSaveable { mutableStateOf(false) }
    val language = Locale.forLanguageTag(stringResource(R.string.language_tag))
    SideEffect { viewModel.speak(language) }
    // of any type: Android does not know these files, and shows them as unknown ones
    val presetPicker = rememberPicker(OpenMultipleDocuments(), presetsViewModel::import)
    val pickPresets = { presetPicker(arrayOf("*/*")) }
    /** What was asked for with a preset, by its id. */
    var askedOfPreset by rememberSaveable { mutableStateOf<Pair<String, PresetAction>?>(null) }
    val onPreset = { preset: PresetInfo, action: PresetAction ->
        when (action) {
            PresetAction.AddFavorite, PresetAction.RemoveFavorite -> presetsViewModel.setFavorite(preset.id, action == PresetAction.AddFavorite)
            PresetAction.Rename, PresetAction.Delete -> askedOfPreset = preset.id to action
        }
    }
    LaunchedEffect(presets.added) { presets.added?.let { presetGroup = it.group } }
    var guides by rememberSaveable { mutableStateOf(Guides.Thirds) }
    /** The next touch on the photo says what is grey. */
    var picking by rememberSaveable { mutableStateOf(false) }
    /** The photo is shown without the marks of the Retouch tool. */
    var marksHidden by rememberSaveable { mutableStateOf(false) }
    /** What was done to the photo, for a screen reader that is not at it. */
    var said by remember { mutableStateOf("") }
    val zoom = rememberPhotoZoom(state.full)
    val say = { text: String -> said = if (text == said) "$text\u00A0" else text } // the same words again would be no change
    LaunchedEffect(said) {
        delay(3000)
        said = ""
    }
    val leveledTo = state.controls[CROP_ANGLE]?.let { stringResource(R.string.leveled, it.spec.format(it.value, LocalConfiguration.current.locales[0])) }
    val leveledBefore = remember(viewModel) { state.leveled }
    LaunchedEffect(state.leveled) { if (state.leveled > leveledBefore) leveledTo?.let(say) }
    val actions = remember(viewModel) {
        object : SliderActions {
            override fun drag(values: Map<String, Double>) = viewModel.drag(values)
            override fun endDrag(ids: Set<String>) = viewModel.endDrag(ids)
            override fun set(id: String, value: Double) = viewModel.set(id, value)
            override fun reset(ids: Set<String>) = viewModel.reset(ids)
            override fun type(id: String) {
                typing = id
            }
        }
    }

    val startExport = {
        snackbars.currentSnackbarData?.dismiss() // the sheet waits for the message about the last export
        exporting = true
    }

    if (state.gone) LaunchedEffect(Unit) { onBack() }
    // the app can be ended any time once it is not in front: what a held slider changed is saved before
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.endDrag() }
    state.notice?.let { notice ->
        val message = stringResource(notice.text)
        LaunchedEffect(notice) {
            try {
                snackbars.showSnackbar(message)
            } finally {
                viewModel.noticeShown(notice)
            }
        }
    }

    PresetNoticeHost(presets.notice, snackbars, presetsViewModel::noticeShown)

    state.done?.let { done ->
        val message = stringResource(done.text)
        LaunchedEffect(done) {
            try {
                if (done.quiet) say(message) else snackbars.showSnackbar(message)
            } finally {
                viewModel.doneShown(done)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconAction(R.drawable.ic_arrow_back, R.string.back, onClick = onBack) },
                actions = {
                    UndoAndRedo(state, viewModel)
                    IconToggleButton(
                        state.comparing,
                        {
                            viewModel.compare(it)
                            picking = false
                        },
                        Modifier.focusRing(),
                        enabled = state.opened,
                    ) { Icon(painterResource(R.drawable.ic_compare), stringResource(R.string.compare)) }
                    EditorMenu(state, viewModel)
                    ExportButton(enabled = state.photo != null, startExport)
                },
            )
        },
        // also behind the system's buttons, next to the panel
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { padding ->
        val section = sections.lastOrNull() ?: Section.Presets
        // the photo first: there is nothing to show the presets on without it
        LaunchedEffect(presetsViewModel, section == Section.Presets && state.opened) { if (section == Section.Presets && state.opened) presetsViewModel.refresh() }
        // chosen once: a preset that is applied or made a favorite later opens no other group
        LaunchedEffect(presetGroups, state.version == null) {
            if (presetGroups != null && state.version != null && presetGroup !in presetGroups) presetGroup = presetGroups.opensWith(state.preset?.presetId)
        }
        LaunchedEffect(viewModel, section == Section.Crop) { viewModel.openCrop(section == Section.Crop) }
        // again once the frame is there: until then the photo can be zoomed
        LaunchedEffect(section == Section.Crop, state.crop?.image == null) { if (section == Section.Crop) zoom.reset() }
        LaunchedEffect(section) { if (section != Section.Color) picking = false }
        BackHandler(picking) { picking = false }
        LaunchedEffect(viewModel, section.tool) { viewModel.openMarks(section.tool) }
        // opened again, the tool says "tap a spot": then that has to do something
        LaunchedEffect(section) { if (section != Section.Retouch) marksHidden = false }
        BackHandler(section == Section.Retouch && state.retouch.selected != null) { viewModel.select(null) }
        val tools: (@Composable (Modifier) -> Unit)? = when {
            section == Section.Retouch && !marksHidden -> ({ RetouchCanvas(state.retouch, state.sizing, zoom, viewModel, it) })
            section == Section.MaskShape && state.masks.shape?.kind.isDrawn -> ({ MaskCanvas(state.masks, state.sizing, zoom, viewModel, it) })
            else -> null
        }
        val help = stringResource(R.string.pick_neutral_help)
        val onPick: ((Double, Double) -> Unit)? = if (!picking || section != Section.Color) null else { x, y ->
            if (viewModel.pickNeutral(x, y)) picking = false
        }
        val onTool = { tool: Tool -> onSections(sections.open(sections.latestOf(tool))) }
        val panel = @Composable { modifier: Modifier ->
            ToolPanel(
                section, state.controls, actions, onSection = { onSections(sections.open(it)) }, modifier,
                state.blackAndWhite, chosen = chosen[section] ?: 0, onChosen = { chosen = chosen + (section to it) },
                top = {
                    if (section.tool == Tool.Mask) {
                        MaskList(state.masks, viewModel::selectMask, viewModel::showMask, onAdd = { kind ->
                            viewModel.addMask(kind, zoom.seen())
                            onSections(sections.open(if (kind.isDrawn) Section.MaskShape else Section.MaskAdjust))
                        })
                    }
                },
                hasSections = section.tool != Tool.Mask || state.masks.mask != null,
                above = {
                    if (section == Section.Presets) {
                        PresetStrip(
                            presetGroups, presetGroup, state.preset?.presetId, state.version, presetsViewModel.photoId, presetsViewModel.pictures,
                            presets.added, presetsViewModel::addedShown,
                            onCreate = { savingPreset = true }, onImport = pickPresets.takeUnless { presets.importing },
                            onOpen = { presetGroup = it }, onApply = viewModel::applyPreset, onAction = onPreset,
                        )
                    }
                    if (section == Section.Crop) CropRatios(state.crop, viewModel, say)
                    if (section.tool == Tool.Detail) DetailHeader(zoom, say)
                    if (section == Section.Retouch) RetouchHeader(state.retouch, viewModel)
                    if (section == Section.Stamp) StampPanel(state.stamp, viewModel::changeStamp, onType = { typingStamp = true })
                    if (section == Section.MaskShape) MaskShapePanel(state.masks, viewModel)
                    if (section == Section.Color) {
                        Box(Modifier.padding(horizontal = Spacing.medium)) {
                            SwitchRow(R.string.black_and_white, state.blackAndWhite, enabled = state.opened, onChange = viewModel::setBlackAndWhite)
                        }
                        WhiteBalanceHeader(picking, enabled = state.full != null, onPicking = {
                            picking = it
                            if (it) {
                                viewModel.compare(false)
                                say(help)
                            }
                        })
                    }
                },
                below = {
                    if (section == Section.Curve) CurveChannel.entries.getOrNull((chosen[section] ?: 0) - 1)?.let { channel ->
                        state.curves[channel]?.let { key(channel) { CurvePanel(channel, it, viewModel, say) } }
                    }
                    // beside it in the strip, so that it is clear which one they are about
                    if (section == Section.Presets) presetGroups?.get(presetGroup)?.firstOrNull { it.id == state.preset?.presetId }?.let { PresetButtons(it, onPreset) }
                    if (section == Section.Crop) CropButtons(state.crop, viewModel, say, guides, onGuides = { guides = it })
                    if (section == Section.Retouch) RetouchFooter(marksHidden, onHidden = { marksHidden = it })
                    if (section == Section.Stamp) StampCorners(state.stamp, viewModel::changeStamp)
                    if (section == Section.MaskShape && state.masks.mask != null) MaskActions(state.masks, viewModel, onName = { naming = state.masks.mask?.id }, onAdd = { op, kind -> viewModel.addMaskPart(op, kind, zoom.seen()) })
                },
                said = said,
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val size = LocalSettings.current.panel
            // the panel never takes more than the photo has: half of what the tabs leave
            if (maxWidth > maxHeight) {
                Row {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        // a color wheel and room to scroll beside it at least
                        val width = min(size.width, (maxWidth / 2).coerceAtLeast(160.dp))
                        Row {
                            Photo(state, snackbars, viewModel, guides, zoom, onPick, tools, presets.importing, Modifier.weight(1f).fillMaxHeight())
                            panel(Modifier.width(width).fillMaxHeight())
                        }
                    }
                    ToolRail(section.tool, onTool, Modifier.fillMaxHeight())
                }
            } else {
                val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
                Column {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        // two sliders under the section buttons at least; the Mask tool has its list and a heading there too, and the
                        // presets have one slider under two rows
                        val least = when (section.tool) {
                            Tool.Mask -> 284.dp
                            Tool.Presets -> 240.dp
                            else -> 200.dp
                        }
                        val height = (screen * size.heightShare).coerceAtLeast(least).coerceAtMost(maxHeight / 2)
                        Column {
                            Photo(state, snackbars, viewModel, guides, zoom, onPick, tools, presets.importing, Modifier.weight(1f).fillMaxWidth())
                            panel(Modifier.height(height).fillMaxWidth())
                        }
                    }
                    ToolTabs(section.tool, onTool, Modifier.fillMaxWidth())
                }
            }
        }
    }

    val named = state.masks.all.firstOrNull { it.id == naming }
    // the number of a mask that is gone can be another one's later
    LaunchedEffect(naming, named == null) { if (named == null) naming = null }
    named?.let { mask ->
        NameDialog(mask.title, R.string.mask_name_label, onDone = { viewModel.renameMask(mask.id, it) }, onClose = { naming = null })
    }
    if (typingStamp) {
        // after the phone was turned the photo can still be on its way
        state.stamp?.stamp?.let { stamp ->
            StampTextDialog(
                stamp.own,
                stamp.style.font,
                onDone = { typed, font -> viewModel.changeStamp { it.copy(own = typed, isOwn = true, style = it.style.copy(font = font)) } },
                onClose = { typingStamp = false },
            )
        }
    }
    if (savingPreset) {
        SavePresetSheet(onClose = { savingPreset = false }, onSave = { name, group, parts ->
            // what is held goes into it too
            viewModel.endDrag()
            presetsViewModel.create(name, group, parts)
        })
    }
    askedOfPreset?.let { (id, action) ->
        val close = { askedOfPreset = null }
        val preset = presets.all?.firstOrNull { it.id == id }
        when {
            // Android can give the question back before the list is read; the id of one that is gone can be another one's later
            preset == null -> if (presets.all != null) LaunchedEffect(Unit) { close() }
            action == PresetAction.Rename -> NameDialog(preset.name, R.string.preset_name_label, onClose = close, onDone = { name ->
                presetsViewModel.rename(id, name)
                true
            })
            else -> DeletePresetDialog(preset, onClose = close, onDelete = {
                viewModel.endDrag()
                presetsViewModel.delete(id)
                viewModel.readPreset()
            })
        }
    }
    typing?.let { id ->
        val control = state.controls[id]
        if (control != null) {
            NumberDialog(control, onDone = { viewModel.set(id, it) }, onClose = { typing = null })
        } else if (state.controls.isNotEmpty()) {
            // its slider is gone, as when a preset turned out to be damaged; another one can bring it back
            LaunchedEffect(Unit) { typing = null }
        }
    }

    state.photo?.let { ExportHost(it, exportViewModel, open = exporting, snackbars, onClose = { exporting = false }, stamp = state.stamp?.drawn) }
    state.error?.let { ErrorDialog(it, onRetry = viewModel::retry, onBack = onBack) }
}

/** When the last step is undone the keyboard goes on to the other button: this one cannot have it any more. And the other way round. */
@Composable
private fun UndoAndRedo(state: EditorState, viewModel: EditorViewModel) {
    val (toUndo, toRedo) = remember { FocusRequester() to FocusRequester() }
    var focused by remember { mutableStateOf<FocusRequester?>(null) }
    /** The button that a key was pressed on. */
    var pressed by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(state.canUndo, state.canRedo) {
        if (pressed == toUndo && !state.canUndo && state.canRedo) toRedo.requestFocus()
        if (pressed == toRedo && !state.canRedo && state.canUndo) toUndo.requestFocus()
    }
    fun Modifier.follows(button: FocusRequester) = focusRequester(button).onFocusChanged { if (it.isFocused) focused = button else if (focused == button) focused = null }
    IconAction(R.drawable.ic_undo, R.string.undo, enabled = state.canUndo, Modifier.follows(toUndo)) {
        pressed = focused
        viewModel.undo()
    }
    IconAction(R.drawable.ic_redo, R.string.redo, enabled = state.canRedo, Modifier.follows(toRedo)) {
        pressed = focused
        viewModel.redo()
    }
}

/** A word, or an icon where there is no room for it beside the other buttons: with large text on a narrow phone. */
@Composable
private fun ExportButton(enabled: Boolean, onClick: () -> Unit) {
    val text = stringResource(R.string.export)
    val measured = rememberTextMeasurer().measure(text, MaterialTheme.typography.labelLarge, softWrap = false).size.width
    val (needed, width) = with(LocalDensity.current) { measured.toDp() + 24.dp to LocalWindowInfo.current.containerSize.width.toDp() }
    if (needed <= width - 8.dp - 48.dp * OTHER_BUTTONS) TextButton(onClick, enabled = enabled) { Text(text) } else IconAction(R.drawable.ic_file_export, R.string.export, enabled, onClick = onClick)
}

/** In the top bar, beside the one that exports. */
private const val OTHER_BUTTONS = 5

/** The part of the screen that belongs to the photo; messages come up here, clear of the tools. */
@Composable
private fun Photo(
    state: EditorState,
    snackbars: SnackbarHostState,
    viewModel: EditorViewModel,
    guides: Guides,
    zoom: PhotoZoom,
    /** Takes a point of the photo, from 0 to 1, while one is asked for. */
    onPick: ((x: Double, y: Double) -> Unit)?,
    /** What a tool has on the photo: it takes the touches too. */
    tools: (@Composable (Modifier) -> Unit)?,
    /** Presets are being read from files: that goes on whatever is open. */
    importing: Boolean,
    modifier: Modifier,
) {
    val part = zoom.takeIf { it.isClose }?.run { area?.part(now) }
    LaunchedEffect(viewModel, part) { viewModel.look(part) }
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest).onSizeChanged {
            viewModel.fit(it.width, it.height)
            zoom.fit(it.width, it.height)
        },
        contentAlignment = Alignment.Center,
    ) {
        val (crop, uncropped) = state.crop?.crop to state.crop?.image
        val hasFrame = crop != null && uncropped != null
        val before = state.before?.takeIf { state.comparing && it.whole == hasFrame }?.image
        val detail = if (before == null) state.detail else state.detailBefore
        if (crop != null && uncropped != null) {
            CropFrame(
                before ?: uncropped, crop, viewModel.size(crop), guides, moving = state.crop?.straightening == true,
                onMove = { gesture, change -> viewModel.moveCrop(CropEdit.Frame, gesture, change) }, onEnd = { viewModel.endCrop(CropEdit.Frame) }, Modifier.fillMaxSize(),
            )
        } else state.image?.let {
            var held by remember { mutableStateOf(false) }
            PhotoView(
                before ?: it, detail, state.photo?.fileName, zoom,
                onHold = { holds ->
                    // switched on by the button in the top bar, it stays on
                    val changes = if (holds) !state.comparing else held
                    held = holds && changes
                    if (changes) viewModel.compare(holds)
                },
                Modifier.fillMaxSize(),
            )
            if (onPick != null) PointPicker(it, zoom, onPick, Modifier.fillMaxSize())
            // the photo before its edits has no spots
            if (tools != null && !state.comparing) tools(Modifier.fillMaxSize())
        }
        if (state.loading && !state.opened) Loading(isRaw = state.photo?.isRaw == true)
        if ((state.loading && state.opened) || (state.comparing && before == null) || state.detailing || state.applying) Refreshing(Modifier.align(Alignment.TopCenter))
        // below each other where there is no room for both
        FlowRow(Modifier.align(Alignment.TopStart).fillMaxWidth()) {
            if (before != null) PhotoNote(stringResource(R.string.before), announced = true)
            if (importing) PhotoNote(stringResource(R.string.presets_importing), announced = true)
            Spacer(Modifier.weight(1f))
            if (detail?.reduced == true && !hasFrame) PhotoNote(stringResource(R.string.detail_reduced), announced = true)
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Loading(isRaw: Boolean) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1000)
        slow = true
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
        val opening = stringResource(R.string.editor_loading)
        CircularProgressIndicator(Modifier.semantics { contentDescription = opening })
        if (isRaw && slow) {
            Text(stringResource(R.string.editor_loading_raw), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** A thin line over the photo, once a new preview takes long. */
@Composable
private fun Refreshing(modifier: Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        slow = true
    }
    if (slow) LinearProgressIndicator(modifier.fillMaxWidth().clearAndSetSemantics { })
}

@Composable
private fun ErrorDialog(error: EditorException, onRetry: () -> Unit, onBack: () -> Unit) {
    // trying again cannot help with a file that is damaged, too large or of an unknown kind
    val final = error is EditorException.Corrupt || error is EditorException.TooLarge || error is EditorException.Unsupported
    AlertDialog(
        onDismissRequest = onBack,
        text = { Text(stringResource(error.text), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { if (!final) TextButton(onRetry) { Text(stringResource(R.string.try_again)) } },
        dismissButton = { TextButton(onBack) { Text(stringResource(R.string.back)) } },
    )
}

/** The part of the photo that is on the screen. */
private fun PhotoZoom.seen() =
    (area?.visible(now) ?: Rect(0f, 0f, 1f, 1f)).run { CropRect(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble()) }
