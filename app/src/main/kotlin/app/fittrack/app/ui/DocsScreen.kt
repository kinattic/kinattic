package app.fittrack.app.ui

import app.fittrack.ui.keepsSwipes
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.fittrack.shared.docs.Block
import app.fittrack.app.docs.DocHit
import app.fittrack.app.docs.DocPage
import app.fittrack.app.docs.DocSearch
import app.fittrack.app.docs.withPluginGuides
import app.fittrack.shared.docs.Inline
import app.fittrack.content.LanguagePack
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ScreenHeader
import kotlinx.coroutines.launch

/** The documents packed into the app (assets/docs, copied from the repo's docs/ at build time). */
object Docs {
    const val GUIDE = "user-guide.md"
    const val QUICK_START = "quick-start.md"
    const val FOLDER = "docs/"
    const val FILES = "docs/files/"
}

/** A search among the pages of [DocsScreen] is kept as this mark and the words, so back returns to its results. */
private const val SEARCH = '?'

/** Marks a link target that is a block number instead of a heading's anchor. */
private const val BLOCK = '@'

/** The searchable documents: the guides first, then the reference pages. */
private val SEARCH_ORDER = listOf(Docs.GUIDE, Docs.QUICK_START)

/** Pages of legal text, which would only get in the way of what is searched for. */
private val NOT_SEARCHED = setOf("license-texts.md")

/** A document in the app's language when its pack brings it (then [language] is set), else in English. */
private class LoadedDoc(val page: DocPage, val language: String?)

private fun loadDoc(context: Context, name: String, plugins: List<InstalledPlugin>): LoadedDoc {
    val translated = runCatching { LanguagePack.doc(name) }.getOrNull()
    val text = translated?.first ?: runCatching { context.assets.open(Docs.FOLDER + name).bufferedReader().use { it.readText() } }.getOrDefault("")
    val page = DocPage.parse(name, text)
    return LoadedDoc(if (name == Docs.GUIDE) page.withPluginGuides(plugins.map { it.guide }) else page, translated?.second)
}

/** How to draw text: where links go, and which searched words to mark. */
private class Reading(val words: List<String> = emptyList(), val target: (String) -> (() -> Unit)?)

/**
 * Reads the user guide inside the app, with the guides of the installed plugins, and searches it. Links between sections and documents stay in here,
 * web links open the browser, and example .fittrack files open with [onOpenFile] (an asset path),
 * the same preview as a file from a chat.
 */
@Composable
fun DocsScreen(start: String = Docs.GUIDE, onOpenFile: (assetPath: String) -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val plugins = installedPlugins()
    val available = remember { context.assets.list(Docs.FOLDER.trimEnd('/')).orEmpty().toSet() }
    val files = remember { context.assets.list(Docs.FILES.trimEnd('/')).orEmpty().toSet() }
    // Pages opened by links here, newest last, as "doc#anchor", "doc#@block" or "?searched words".
    var stack by rememberSaveable { mutableStateOf(listOf(start)) }
    // How far each open page was scrolled, by its place in the stack, so back returns to the same spot.
    val scrolled = remember { mutableMapOf<Int, LazyListState>() }
    val current = stack.last()
    val query = current.takeIf { it.startsWith(SEARCH) }?.drop(1)
    val state = remember(stack.size, if (query != null) SEARCH else current) { scrolled.getOrPut(stack.size) { LazyListState() } }

    fun open(page: String) {
        scrolled.remove(stack.size + 1)
        stack = stack + page
    }
    BackHandler(enabled = stack.size > 1) { stack = stack.dropLast(1) }

    /** Where a link in [doc] goes: null when the target isn't in the app (a video, a repo folder). */
    fun target(doc: String, link: String): (() -> Unit)? {
        val decoded = java.net.URLDecoder.decode(link, "UTF-8")
        return when {
            link.startsWith("http://") || link.startsWith("https://") -> { { uri.openUri(link) } }
            link.startsWith("#") -> { { open(doc + link) } }
            decoded.endsWith(".fittrack") -> decoded.substringAfterLast('/').takeIf { it in files }?.let { name -> { onOpenFile(Docs.FILES + name) } }
            else -> {
                val name = decoded.substringBefore('#').substringAfterLast('/')
                if (name in available && name.endsWith(".md")) { { open(name + decoded.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }) } } else null
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        if (query != null) {
            val pages = remember(plugins) { (SEARCH_ORDER + (available.filter { it.endsWith(".md") }.sorted() - SEARCH_ORDER.toSet() - NOT_SEARCHED)).map { loadDoc(context, it, plugins).page } }
            DocSearchPage(
                query, pages, state,
                onQuery = { stack = stack.dropLast(1) + (SEARCH + it); state.requestScrollToItem(0) },
                onOpen = { open("${it.page.name}#$BLOCK${it.index}") },
            )
        } else {
            val (doc, anchor) = current.split('#', limit = 2).let { it[0] to it.getOrNull(1) }
            val loaded = remember(doc, plugins) { loadDoc(context, doc, plugins) }
            // Opened from the results: the words found stay marked.
            val words = if (anchor?.startsWith(BLOCK) == true) DocSearch.words(stack.getOrNull(stack.size - 2)?.takeIf { it.startsWith(SEARCH) }?.drop(1).orEmpty()) else emptyList()
            LaunchedEffect(stack.size, current) {
                val at = when {
                    anchor == null -> -1
                    anchor.startsWith(BLOCK) -> anchor.drop(1).toIntOrNull() ?: -1
                    else -> loaded.page.blocks.indexOfFirst { it is Block.Heading && it.anchor == anchor }
                }
                // Only on arrival, not on the way back. +2: the header and the language note come first.
                if (at >= 0 && !state.canScrollBackward) state.scrollToItem(at + 2)
            }
            DocText(loaded, state, Reading(words) { target(doc, it) }, onSearch = { open(SEARCH.toString()) })
        }
    }
}

@Composable
private fun DocText(doc: LoadedDoc, state: LazyListState, reading: Reading, onSearch: () -> Unit) {
    val headerGone by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    Box(Modifier.safeDrawingPadding()) {
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                ScreenHeader(doc.page.title ?: tr("User guide"), eyebrow = tr("Help")) {
                    IconButton(onClick = onSearch) { Icon(FitIcons.Search, contentDescription = tr("Search the help")) }
                }
            }
            item {
                if (I18n.activeTag != I18n.Language.EN.tag && doc.language == null) Text(tr("The guide is written in English."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
            }
            // Pictures of a translated document come from docs/<tag>/images when the app has them there.
            itemsIndexed(doc.page.blocks) { _, b -> DocBlock(b, doc.language, reading) }
        }
        // The guide is long: search and the way back to the top stay in reach after the header has scrolled away.
        if (headerGone) {
            val scope = rememberCoroutineScope()
            SmallFloatingActionButton(
                onClick = { scope.launch { state.animateScrollToItem(0) } }, containerColor = FitColors.CardRaised, contentColor = FitColors.Accent,
                modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
            ) { Icon(FitIcons.ToTop, contentDescription = tr("Back to top")) }
            SmallFloatingActionButton(
                onClick = onSearch, containerColor = FitColors.CardRaised, contentColor = FitColors.Accent,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Icon(FitIcons.Search, contentDescription = tr("Search the help")) }
        }
    }
}

@Composable
private fun DocSearchPage(query: String, pages: List<DocPage>, state: LazyListState, onQuery: (String) -> Unit, onOpen: (DocHit) -> Unit) {
    val words = remember(query) { DocSearch.words(query) }
    val hits = remember(query, pages) { DocSearch.find(pages, query) }
    val focus = remember { FocusRequester() }
    // The keyboard comes up for a new search, not on the way back to its results.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
        ScreenHeader(tr("Search the help"), eyebrow = tr("Help"))
        OutlinedTextField(
            value = query, onValueChange = onQuery, singleLine = true,
            placeholder = { Text(tr("What are you looking for?"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(FitIcons.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else { { IconButton(onClick = { onQuery("") }) { Icon(FitIcons.Close, contentDescription = tr("Clear")) } } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        LazyColumn(
            state = state, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (words.isNotEmpty() && hits.isEmpty()) item { Text(tr("Nothing found. Try fewer or shorter words."), color = FitColors.TextSecondary) }
            items(hits) { hit ->
                FitCard(padding = 14.dp, onClick = { onOpen(hit) }) {
                    // A found heading is the card's title already, so the line above it names only the document.
                    Text(listOfNotNull(hit.page.title, hit.section.takeIf { !hit.isHeading }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                    Text(
                        buildAnnotatedString { append(DocSearch.snippet(hit.text, words)); mark(words) },
                        style = if (hit.isHeading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** Marks the searched [words] in the text appended so far. */
internal fun AnnotatedString.Builder.mark(words: List<String>) {
    DocSearch.matches(toAnnotatedString().text, words).forEach { addStyle(SpanStyle(background = FitColors.Accent.copy(alpha = 0.35f)), it.first, it.last + 1) }
}

@Composable
private fun DocBlock(b: Block, pictureFolder: String?, reading: Reading) {
    val type = MaterialTheme.typography
    when (b) {
        is Block.Heading -> Text(
            rich(b.text, reading),
            style = when (b.level) { 2 -> type.headlineSmall; 3 -> type.titleLarge; else -> type.titleMedium },
            modifier = Modifier.padding(top = if (b.level == 2) 18.dp else 8.dp),
        )
        is Block.Paragraph -> Text(rich(b.text, reading), style = type.bodyMedium)
        is Block.Quote -> Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(3.dp).padding(vertical = 2.dp).background(FitColors.Accent))
            Text(rich(b.text, reading), style = type.bodyMedium, color = FitColors.TextSecondary, modifier = Modifier.padding(start = 10.dp))
        }
        is Block.Item -> Row(Modifier.padding(start = (b.depth * 18).dp)) {
            Text(b.number ?: "•", style = type.bodyMedium, color = FitColors.TextSecondary, modifier = Modifier.width(if (b.number != null) 24.dp else 16.dp))
            Text(rich(b.text, reading), style = type.bodyMedium)
        }
        is Block.Code -> Text(
            buildAnnotatedString { append(b.text); mark(reading.words) }, style = type.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(FitColors.Card).keepsSwipes().horizontalScroll(rememberScrollState()).padding(12.dp),
        )
        is Block.Table -> DocTable(b, reading)
        is Block.Images -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Up to three pictures side by side, as on GitHub; a single one stays phone-sized.
            b.images.take(3).forEach { im -> DocImage(im.src, im.alt, pictureFolder, Modifier.weight(1f)) }
            repeat(3 - b.images.size.coerceAtMost(3)) { if (b.images.size == 1 && it == 1) return@repeat; Box(Modifier.weight(1f)) }
        }
        Block.Rule -> HorizontalDivider(color = FitColors.Outline)
    }
}

@Composable
private fun DocTable(t: Block.Table, reading: Reading) {
    FitCard(padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                t.header.forEach { h -> Text(rich(h, reading), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = FitColors.TextSecondary, modifier = Modifier.weight(1f)) }
            }
            t.rows.forEach { r ->
                HorizontalDivider(color = FitColors.Outline)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    t.header.indices.forEach { i -> Text(rich(r.getOrElse(i) { "" }, reading), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun DocImage(src: String, alt: String, folder: String?, modifier: Modifier) {
    val context = LocalContext.current
    val bitmap = remember(src, folder) {
        // "images/home.png" (or "../images/home.png"): the language's own screenshot first, then the English one.
        val file = src.removePrefix("../")
        val paths = listOfNotNull(folder?.let { Docs.FOLDER + "$it/" + file }, Docs.FOLDER + file)
        paths.firstNotNullOfOrNull { p -> runCatching { context.assets.open(p).use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) Image(bitmap, contentDescription = alt, contentScale = ContentScale.FillWidth, modifier = modifier.clip(RoundedCornerShape(12.dp)))
    else Box(modifier)
}

/** Inline Markdown as styled text; links that lead nowhere in the app stay plain text. */
private fun rich(text: String, reading: Reading): AnnotatedString = buildAnnotatedString {
    for (s in Inline.parse(text)) {
        val style = SpanStyle(
            fontWeight = if (s.bold) FontWeight.Bold else null,
            fontStyle = if (s.italic) FontStyle.Italic else null,
            fontFamily = if (s.code) FontFamily.Monospace else null,
            background = if (s.code) FitColors.CardRaised else androidx.compose.ui.graphics.Color.Unspecified,
        )
        val link = s.link
        val go = link?.let(reading.target)
        if (link != null && go != null) {
            withLink(LinkAnnotation.Clickable(link, TextLinkStyles(SpanStyle(color = FitColors.Accent))) { go() }) { withStyle(style) { append(s.text) } }
        } else withStyle(style) { append(s.text) }
    }
    mark(reading.words)
}
