package com.netlet.marketplace.ui.product

import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.components.ChevronGlyph
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.CatalogueCard
import com.netlet.marketplace.model.CataloguePdf
import com.netlet.marketplace.model.FileSize
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.CatalogueApi
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.openFile
import com.netlet.marketplace.ui.components.shareBytes
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A product's catalogues, under the product on its page — the iPhone's
 * `ProductCataloguesSection` and the web's `ProductCatalogues`, on the
 * owner's word ("add Product catalogue for products … should show
 * automatically … opened and shown to the user"): the first shown open, its
 * pages to swipe through, a row of the others when there are several, then
 * its name, its size, View and Download. Nothing at all for a product with
 * none, and nothing is asked until the section is within about a screen of
 * being seen, so a shopper who never scrolls that far spends no data on it.
 */
@Composable
fun ProductCatalogues(product: Product) {
    val app = LocalApp.current
    val screen = LocalConfiguration.current.screenHeightDp
    val density = LocalDensity.current
    var near by rememberKeptState("ProductCatalogues.near", product.id) { false }
    var cards by rememberKeptState<List<CatalogueCard>>("ProductCatalogues.cards", product.id) { emptyList() }
    var chosenId by rememberKeptState<Int?>("ProductCatalogues.chosenId", product.id) { null }

    LaunchedEffect(product.id, near) {
        if (!near) return@LaunchedEffect
        cards = try {
            app.client.call(CatalogueApi.forProduct, CatalogueApi.ForProduct(product.id))
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            cards
        }
    }

    Column(
        Modifier.fillMaxWidth().onGloballyPositioned { coordinates ->
            if (!near) {
                val top = with(density) { coordinates.positionInWindow().y.toDp() }
                if (top.value < screen * 2f) near = true
            }
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val chosen = cards.firstOrNull { it.id == chosenId } ?: cards.firstOrNull() ?: return@Column
        Text(app.t("catalogue.heading"), style = inter(18.sp, 700, Brand.ink), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
        if (cards.size > 1) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).semantics { contentDescription = app.t("catalogue.choose") },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                cards.forEach { card -> Chip(card.name(app.language), card.id == chosen.id) { chosenId = card.id } }
            }
        }
        CatalogueReader(chosen)
        CatalogueCardRow(chosen)
    }
}

/** A catalogue's bytes, whole or put together from its parts; the newest four are kept for the next look. */
internal object CatalogueFiles {
    private val kept = object : LinkedHashMap<Int, ByteArray>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?) = size > 4
    }

    suspend fun read(app: AppModel, card: CatalogueCard): ByteArray {
        synchronized(kept) { kept[card.id] }?.let { return it }
        val parts = app.reference.selling.catalogues.paths(card.id, card.sizeBytes).map { path ->
            app.client.fetchFile(path, "catalogue.openFailed").bytes
        }
        val whole = parts.fold(ByteArray(0)) { all, part -> all + part }
        if (!CataloguePdf.isPdf(whole)) throw ApiError.Server("catalogue.openFailed", "BAD_REQUEST", 400)
        synchronized(kept) { kept[card.id] = whole }
        return whole
    }
}

/**
 * The file opened by the phone's own PDF drawing (`PdfRenderer`), one page at
 * a time and only the page asked for: a long brochure is never held whole as
 * pictures. The renderer opens one page at a time, so every page is drawn
 * under one lock.
 */
private class CatalogueDocument(file: File) : AutoCloseable {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(descriptor)
    private val lock = Mutex()
    val count: Int = renderer.pageCount

    /** Each page's width over its height, read once as the file opens. */
    val shapes: List<Float> = (0 until count).map { index ->
        renderer.openPage(index).use { page -> if (page.height > 0) page.width.toFloat() / page.height else 0.707f }
    }

    suspend fun picture(index: Int, widthPx: Int): Bitmap? = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                renderer.openPage(index).use { page ->
                    val width = widthPx.coerceIn(200, 1600)
                    val height = (width / shapes[index]).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    // Paper is white, whatever is behind it.
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }.getOrNull()
        }
    }

    override fun close() {
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}

/**
 * A catalogue open on the product's page: its pages, one at a time, to swipe
 * through or step with the arrows under them, the page's number between, and
 * a press on a page opening the whole file in whatever the phone reads PDFs
 * with, where it zooms. A page is the column's width but never taller than
 * most of the screen, and the frame keeps its size while another catalogue
 * opens, so nothing under it moves.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CatalogueReader(card: CatalogueCard) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var document by remember(card.id) { mutableStateOf<CatalogueDocument?>(null) }
    var failed by remember(card.id) { mutableStateOf(false) }

    LaunchedEffect(card.id, attempt) {
        failed = false
        document = try {
            val bytes = CatalogueFiles.read(app, card)
            withContext(Dispatchers.IO) {
                val folder = File(context.cacheDir, "catalogues").apply { mkdirs() }
                val file = File(folder, "${card.id}.pdf")
                file.writeBytes(bytes)
                CatalogueDocument(file)
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failed = true
            null
        }
    }
    DisposableEffect(document) {
        val open = document
        onDispose { open?.close() }
    }

    val shown = document
    when {
        failed -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.well).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(app.t("catalogue.showFailed"), style = inter(14.sp, 500, Brand.body))
            OutlineButton(app.t("admin.retry")) { attempt += 1 }
        }
        shown == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Skeleton(Modifier.fillMaxWidth().aspectRatio(0.75f))
            Text(app.t("catalogue.opening"), style = inter(13.sp, 500, Brand.muted))
        }
        shown.count == 0 -> Text(app.t("catalogue.showFailed"), style = inter(14.sp, 500, Brand.body))
        else -> {
            val pager = rememberPagerState(pageCount = { shown.count })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
                HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 12.dp) { index ->
                    val picture by produceState<Bitmap?>(null, shown, index, widthPx) { value = shown.picture(index, widthPx) }
                    val name = app.t("catalogue.pagePicture", "name" to card.name(app.language), "page" to (index + 1).toString(), "total" to shown.count.toString())
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(shown.shapes[index].coerceIn(0.4f, 2.5f)).clip(RoundedCornerShape(12.dp))
                            .background(Color.White).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) {
                                scope.launch {
                                    val bytes = runCatching { CatalogueFiles.read(app, card) }.getOrNull()
                                    if (bytes == null || !openFile(context, app.t("catalogue.heading"), card.fileName, "application/pdf", bytes)) {
                                        app.toast(app.t("catalogue.openFailed"))
                                    }
                                }
                            }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bitmap = picture
                        if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                        else Skeleton(Modifier.fillMaxWidth().height(160.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                PageArrow(back = true, app.t("catalogue.previousPage"), enabled = pager.currentPage > 0) {
                    scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
                }
                Text(
                    app.t("catalogue.pageOf", "page" to (pager.currentPage + 1).toString(), "total" to shown.count.toString()),
                    style = inter(14.sp, 600, Brand.ink), modifier = Modifier.padding(horizontal = 16.dp),
                )
                PageArrow(back = false, app.t("catalogue.nextPage"), enabled = pager.currentPage < shown.count - 1) {
                    scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                }
            }
        }
    }
}

@Composable
private fun PageArrow(back: Boolean, name: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { ChevronGlyph(16.dp, Brand.navy, back = back) }
}

/** The catalogue's name, its size, and View and Download. */
@Composable
private fun CatalogueCardRow(card: CatalogueCard) {
    val app = LocalApp.current
    val (sizeKey, sizeValue) = FileSize.key(card.sizeBytes)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(card.name(app.language), style = inter(15.sp, 700, Brand.navy))
        // The size isolated: on the Arabic page the Latin "PDF" would pull its digits away from their unit.
        Text(app.t("catalogue.fileKind", "size" to "\u2068${app.t(sizeKey, "size" to sizeValue)}\u2069"), style = inter(13.sp, 400, Brand.muted))
        CatalogueActions(card)
    }
}

/**
 * View and Download for a catalogue — opened in whatever the phone reads PDFs
 * with, or handed to the share sheet — read whole or in parts. The editor and
 * NetLet's review queue draw them too.
 */
@Composable
internal fun CatalogueActions(card: CatalogueCard) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember(card.id) { mutableStateOf(false) }
    val name = card.name(app.language)

    fun fetch(then: (ByteArray) -> Boolean) {
        if (working) return
        working = true
        scope.launch {
            try {
                val bytes = CatalogueFiles.read(app, card)
                if (!then(bytes)) app.toast(app.t("catalogue.openFailed"))
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(app.t((error as? ApiError)?.sayKey ?: "catalogue.openFailed"))
            } finally { working = false }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlineButton(app.t(if (working) "catalogue.preparing" else "catalogue.view"), Modifier.weight(1f), enabled = !working) {
            fetch { bytes -> openFile(context, app.t("catalogue.heading"), card.fileName, "application/pdf", bytes) }
        }
        OutlineButton(app.t("catalogue.download"), Modifier.weight(1f).semantics { contentDescription = app.t("catalogue.downloadName", "name" to name) }, enabled = !working) {
            fetch { bytes -> shareBytes(context, app.t("catalogue.download"), card.fileName, "application/pdf", bytes) }
        }
    }
}
