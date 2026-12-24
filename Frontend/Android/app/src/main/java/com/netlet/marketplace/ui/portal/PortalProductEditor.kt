package com.netlet.marketplace.ui.portal

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.AddonRules
import com.netlet.marketplace.model.EditableProduct
import com.netlet.marketplace.model.ListingChecks
import com.netlet.marketplace.model.OptionPair
import com.netlet.marketplace.model.PortalCategory
import com.netlet.marketplace.model.StockMove
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.CalmField
import com.netlet.marketplace.ui.components.CalmRim
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.product.kuwaitToday
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * One product in the portal — the web's `/admin/products/:id` and the
 * iPhone's `PortalProductEditorView`. Each section folds and saves its own
 * fields alone, so somebody fixing a spelling does not rewrite the price on
 * the way past; publishing is its own act and says what happened ("sent for
 * review" for a store whose listings are checked first).
 */
@Composable
fun PortalProductEditor(go: Go, productId: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val stateAnswer = rememberOwn("PortalProductEditor.state", productId) { Answer<EditableProduct?>() }
    val state by stateAnswer
    var categories by rememberOwnState<List<PortalCategory>>("PortalProductEditor.categories") { emptyList() }
    var open by rememberOwnState("PortalProductEditor.open", productId) { setOf("details") }
    var busy by remember { mutableStateOf(false) }
    suspend fun load() {
        stateAnswer.ask {
            try {
                app.client.call(PortalApi.editable, PortalApi.RowIdInput(productId))
            } catch (error: com.netlet.marketplace.net.ApiError.Server) {
                // Another store's product reads as not found, as the web's editor says.
                if (error.status == 403 || error.status == 404) null else throw error
            }
        }
    }
    LaunchedEffect(productId) {
        categories = runCatching { app.client.call(PortalApi.categories) }.getOrDefault(categories)
        load()
    }
    val product = (state as? LoadState.Loaded)?.data
    PortalFrame(go, product?.let { "⁨${it.title}⁩" } ?: app.t("admin.products"), null) {
        when (val current = state) {
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            is LoadState.Loaded -> {
                val p = current.data
                if (p == null) item { Text(app.t("product.notFound"), style = inter(15.sp, 500, Brand.body), modifier = PortalCard.padding(20.dp)) }
                else {
                    val mayEdit = app.sellerCan("product.edit", p.vendorId)
                    val mayStock = app.sellerCan("stock.adjust", p.vendorId)
                    item {
                        EditorHeader(p, busy, mayPublish = app.sellerCan("product.publish", p.vendorId), view = { go.product(p.handle) }) { status ->
                            busy = true
                            scope.launch {
                                try {
                                    val became = app.client.call(PortalApi.setStatus, PortalApi.ProductStatus(p.id, status))
                                    app.toast(app.t(when (became) { "pending_review" -> "admin.sentForReview"; "published" -> "admin.nowLive"; else -> "admin.saved" }))
                                    if (became != "draft" && p.offerHidden != null) app.toast(app.t(offerHiddenKey(p.offerHidden)))
                                    load()
                                } catch (failure: Throwable) {
                                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                                    app.toast(saveRefusal(app, failure))
                                } finally { busy = false }
                            }
                        }
                    }
                    fun toggle(id: String) { open = if (id in open) open - id else open + id }
                    item(key = "details") {
                        Fold(app.t("admin.sectionDetails"), "details" in open, { toggle("details") }) {
                            DetailsSection(p, categories, mayEdit) { scope.launch { load() } }
                        }
                    }
                    // New or refurbished, saved as it changes: the refurbished section is a shop of its own.
                    item(key = "condition") { ConditionSection(p, mayEdit) { scope.launch { load() } } }
                    // How many opened it, in the app or on the website, and what came of it (0084).
                    item(key = "views") { ProductViewsCard(p.id, published = p.status == "published", go) }
                    item(key = "photos") {
                        Fold(app.t("admin.images"), "photos" in open, { toggle("photos") }) {
                            GallerySection(p, mayEdit) { scope.launch { load() } }
                        }
                    }
                    // The product's catalogues: PDFs listed under it on its page.
                    if (mayEdit) item(key = "catalogues") {
                        Fold(app.t("catalogue.heading"), "catalogues" in open, { toggle("catalogues") }) { CatalogueEditorSection(p.id) }
                    }
                    item(key = "variants") {
                        Fold(app.t("admin.variants"), "variants" in open, { toggle("variants") }) {
                            VariantsSection(p, mayEdit, mayStock) { scope.launch { load() } }
                        }
                    }
                    item(key = "shipping") {
                        Fold(app.t("admin.sectionShipping"), "shipping" in open, { toggle("shipping") }) {
                            ShippingSection(p, categories.firstOrNull { it.id == p.categoryId }?.slug, mayEdit) { scope.launch { load() } }
                        }
                    }
                    item(key = "sizes") {
                        Fold(app.t("admin.sectionSizes"), "sizes" in open, { toggle("sizes") }) {
                            SizeChartSection(p, mayEdit) { scope.launch { load() } }
                        }
                    }
                    item(key = "extras") {
                        Fold(app.t("admin.addons"), "extras" in open, { toggle("extras") }) {
                            AddonsSection(p, mayEdit) { scope.launch { load() } }
                        }
                    }
                    // Tax at checkout (0087): read by every rank, changed by NetLet alone.
                    item(key = "tax") {
                        Fold(app.t("tax.editorTitle"), "tax" in open, { toggle("tax") }) { ProductTaxSection(p.id) }
                    }
                    if (mayEdit) item(key = "affiliates") {
                        Fold(app.t("admin.productAffiliates"), "affiliates" in open, { toggle("affiliates") }) {
                            AffiliateSection(p) { scope.launch { load() } }
                        }
                    }
                    if (app.sellerCan("vendor.setCommission")) item(key = "commission") {
                        Fold(app.t("admin.productCommission"), "commission" in open, { toggle("commission") }) {
                            CommissionSection(p) { scope.launch { load() } }
                        }
                    } else if (mayEdit && app.seller?.kind == "vendor") item(key = "propose") {
                        // A store asking for a rate of its own (3.3.2); NetLet's own people set a rate or do not.
                        Fold(app.t("commission.proposeTitle"), "propose" in open, { toggle("propose") }) {
                            ProposeCommissionSection(p, mayStoreWide = app.sellerCan("vendor.editProfile", p.vendorId))
                        }
                    }
                    if (app.sellerCan("product.reassign")) item(key = "store") {
                        Fold(app.t("admin.sectionStore"), "store" in open, { toggle("store") }) {
                            StoreSection(p) { scope.launch { load() } }
                        }
                    }
                    if (app.sellerCan("product.delete", p.vendorId)) item(key = "delete") {
                        DeleteProductCard(p) { go.back() }
                    }
                }
            }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().heightIn(min = 120.dp)) }
        }
    }
}

private fun offerHiddenKey(reason: String?) = if (reason == "expired") "admin.offerHiddenExpired" else "admin.offerHiddenMissing"

/** A save refused: the server's own sentence, else that the save did not go through. */
internal fun saveRefusal(app: com.netlet.marketplace.app.AppModel, failure: Throwable): String {
    val key = failure.asApiError().sayKey
    return app.t(if (key == "error.serverProblem") "admin.saveFailed" else key)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorHeader(product: EditableProduct, busy: Boolean, mayPublish: Boolean, view: () -> Unit, setStatus: (String) -> Unit) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            StatusPill(app.t(statusKey(product.status)), statusTone(product.status))
            if (product.status == "published") OutlineButton(app.t("admin.viewInShop"), onClick = view)
            if (mayPublish) {
                if (product.status == "published") OutlineButton(app.t("admin.unpublish"), enabled = !busy) { setStatus("draft") }
                else NavyButton(app.t("admin.publish"), enabled = !busy) { setStatus("published") }
            }
        }
        // A was-price the store's permit does not cover stays saved and is not shown.
        product.offerHidden?.let { reason ->
            Text(app.t(offerHiddenKey(reason)), style = inter(13.sp, 400, Brand.body), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp))
        }
        product.reviewNote?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(13.sp, 500, Brand.danger)) }
    }
}

internal fun statusKey(status: String) = when (status) {
    "published" -> "status.published"
    "pending_review" -> "status.pending_review"
    "archived" -> "status.archived"
    else -> "status.draft"
}

/** A section that opens in place: on a phone the editor is one long page, so each part folds and the details start open. */
@Composable
private fun Fold(title: String, open: Boolean, toggle: () -> Unit, content: @Composable () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = toggle).semantics {
                role = Role.Button
                selected = open
            }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = inter(16.sp, 700, Brand.navy), modifier = Modifier.weight(1f).semantics { heading() })
            Text(if (open) "▴" else "▾", style = inter(14.sp, 600, Brand.muted))
        }
        if (open) {
            HorizontalDivider(color = Brand.cardLine)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        }
    }
}

/** A box of several lines with its label above, the calm field's colours; the details' descriptions. */
@Composable
private fun LongField(label: String, value: String, onChange: (String) -> Unit, hint: String? = null, max: Int = 20_000, enabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(max)) },
            enabled = enabled,
            textStyle = inter(15.sp, 400, Brand.ink),
            cursorBrush = SolidColor(Brand.navy),
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp).clip(RoundedCornerShape(14.dp)).background(CalmField)
                .border(1.dp, CalmRim, RoundedCornerShape(14.dp)).semantics { contentDescription = label }.padding(14.dp),
        )
        hint?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
    }
}

// Details

@Composable
private fun DetailsSection(product: EditableProduct, categories: List<PortalCategory>, mayEdit: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var title by remember(product) { mutableStateOf(product.title) }
    var titleAr by remember(product) { mutableStateOf(product.titleAr.orEmpty()) }
    var description by remember(product) { mutableStateOf(product.description.orEmpty()) }
    var descriptionAr by remember(product) { mutableStateOf(product.descriptionAr.orEmpty()) }
    var categoryId by remember(product) { mutableStateOf(product.categoryId) }
    var tags by remember(product) { mutableStateOf(product.tags.joinToString(", ")) }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val max = app.reference.rules.listing
    val tagsProblem = ListingChecks.tagsProblem(tags)
    LabeledField(app.t("admin.fieldTitle"), title, { title = it.take(max.maxTitle) }, problem = if (tried && title.isBlank()) app.t("admin.newTitleRequired") else null)
    LabeledField(app.t("admin.fieldTitleAr"), titleAr, { titleAr = it.take(max.maxTitle) })
    val arabic = app.language.isRightToLeft
    val noDepartment = app.t("admin.fieldNoCategory")
    val shown = categories.firstOrNull { it.id == categoryId }?.let { if (arabic) it.nameAr ?: it.name else it.name } ?: noDepartment
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(app.t("admin.fieldCategory"), style = inter(14.sp, 600, Brand.ink))
        MenuChoice(shown, app.t("admin.fieldCategory"), listOf<Pair<Int?, String>>(null to noDepartment) + categories.map { it.id to (if (arabic) it.nameAr ?: it.name else it.name) }, Modifier.fillMaxWidth()) { categoryId = it }
    }
    LongField(app.t("admin.fieldDescription"), description, { description = it }, max = max.maxDescription, enabled = mayEdit)
    LongField(app.t("admin.fieldDescriptionAr"), descriptionAr, { descriptionAr = it }, hint = app.t("admin.fieldDescriptionArHint"), max = max.maxDescription, enabled = mayEdit)
    LabeledField(
        app.t("admin.fieldTags"), tags, { tags = it },
        problem = if (tried && tagsProblem != null) app.t(tagsProblem.first, "max" to tagsProblem.second) else null,
    )
    Text(app.t("admin.tagsHint"), style = inter(12.sp, 400, Brand.muted))
    if (mayEdit) {
        NavyButton(app.t("admin.save"), enabled = !saving) {
            if (title.isBlank() || tagsProblem != null) { tried = true; return@NavyButton }
            tried = false
            saving = true
            scope.launch {
                try {
                    app.client.call(PortalApi.updateDetails, PortalApi.detailsInput(product.id, title, titleAr, description, descriptionAr, categoryId, ListingChecks.tags(tags)))
                    app.toast(app.t("admin.saved"))
                    saved()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { saving = false }
            }
        }
    }
}

// Photos

@Composable
private fun GallerySection(product: EditableProduct, mayEdit: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember(product) { mutableStateListOf<EditableProduct.Image>().apply { addAll(product.images) } }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Int?>(null) }
    /** A photo on its way: the phone's or a maker's, shown as taken, fixed and squared before one is chosen. */
    var intake by remember { mutableStateOf<PhotoIntake?>(null) }
    var makerOpen by remember { mutableStateOf(false) }
    val maxPhotos = app.reference.rules.listing.maxPhotos
    val problems = ListingChecks.galleryProblems(rows, maxPhotos)
    val full = rows.size >= maxPhotos

    fun upload(uri: Uri) {
        uploading = true
        scope.launch {
            try {
                // Read here; made ready (turned, fixed if chosen, shrunk, a JPEG) in the choice sheet, which stores the one chosen.
                intake = PhotoIntake(withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t("media.notAnImage"))
            } finally { uploading = false }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::upload) }
    // A sheet opened here stays up however the page moves: the section is kept while it is.
    com.netlet.marketplace.ui.components.KeepWhileOpen(makerOpen || intake != null)
    intake?.let { coming ->
        PhotoChoiceSheet(coming, onClose = { intake = null }) { stored, _ ->
            if (rows.size < maxPhotos) rows.add(EditableProduct.Image(url = stored.url))
            app.toast(app.t("media.uploaded"))
        }
    }
    if (makerOpen) MakerImagesSheet(product.title, onClose = { makerOpen = false }) { found -> intake = found }

    Text(app.t("admin.imagesHint"), style = inter(13.sp, 400, Brand.muted))
    if (rows.isEmpty()) Text(app.t("admin.noImages"), style = inter(14.sp, 400, Brand.muted))
    rows.forEachIndexed { index, image ->
        val filledIndex = rows.take(index + 1).count { it.url.isNotBlank() }
        val urlProblem = when {
            !tried -> null
            problems.url.getOrNull(index) != null -> app.t(problems.url[index]!!, "scheme" to "https://")
            problems.tooMany && image.url.isNotBlank() && filledIndex > maxPhotos ->
                app.t("admin.galleryTooMany", "max" to maxPhotos, "extra" to rows.count { it.url.isNotBlank() } - maxPhotos)
            else -> null
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RemotePhoto(if (image.kind == "video") image.posterUrl else image.url, null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Brand.tint))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField(app.t("admin.imageUrl"), image.url, { rows[index] = image.copy(url = it.trim()) }, keyboard = KeyboardType.Uri, ltr = true, problem = urlProblem)
                LabeledField(app.t("admin.imageAlt"), image.altText.orEmpty(), { rows[index] = image.copy(altText = it.take(255)) })
                MenuChoice(
                    app.t(if (image.kind == "video") "admin.mediaVideo" else "admin.mediaImage"), app.t("admin.mediaKind"),
                    listOf("image" to app.t("admin.mediaImage"), "video" to app.t("admin.mediaVideo")), Modifier.fillMaxWidth(),
                ) { rows[index] = image.copy(kind = it) }
                if (image.kind == "video") {
                    LabeledField(
                        app.t("admin.mediaPoster"), image.posterUrl.orEmpty(), { rows[index] = image.copy(posterUrl = it.trim()) }, keyboard = KeyboardType.Uri, ltr = true,
                        problem = if (tried) problems.poster.getOrNull(index)?.let { app.t(it, "scheme" to "https://") } else null,
                    )
                    Text(app.t("admin.mediaPosterHint"), style = inter(12.sp, 400, Brand.muted))
                }
            }
            if (mayEdit) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable { removing = index }
                        .semantics { role = Role.Button; contentDescription = app.t("admin.removeImage") },
                    contentAlignment = Alignment.Center,
                ) { Text("✕", style = inter(16.sp, 700, Brand.danger)) }
            }
        }
        HorizontalDivider(color = Brand.cardLine)
    }
    if (mayEdit) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton(app.t("media.upload"), enabled = !uploading && !full) {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            OutlineButton(app.t("admin.addImage"), enabled = !full) { rows.add(EditableProduct.Image(url = "")) }
        }
        OutlineButton(app.t("manufacturer.open"), Modifier.fillMaxWidth(), enabled = !full) { makerOpen = true }
        // Said beside the greyed Upload, rather than a button that only greys out at the ceiling.
        if (full && !(tried && problems.tooMany)) Text(app.t("admin.galleryFull", "max" to maxPhotos), style = inter(12.sp, 400, Brand.muted))
        NavyButton(app.t("admin.save"), enabled = !saving && !uploading) {
            // Asked before sending: the server holds the same lines, and refuses them as one "not in the shape we expected".
            if (problems.url.any { it != null } || problems.poster.any { it != null } || problems.tooMany) { tried = true; return@NavyButton }
            tried = false
            saving = true
            scope.launch {
                try {
                    app.client.call(PortalApi.setImages, PortalApi.galleryInput(product.id, rows.toList()))
                    app.toast(app.t("admin.saved"))
                    saved()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { saving = false }
            }
        }
    }
    removing?.let { index ->
        RemoveRowQuestion(onCancel = { removing = null }) {
            if (index < rows.size) rows.removeAt(index)
            removing = null
        }
    }
}

// Warranty and installation

/** One extra as the section holds it: a key for the screen, the row it came from, and the draft. */
private data class AddonRow(val key: String, val stored: Int?, val draft: AddonRules.Draft)

/**
 * Warranty and installation (3.1.2), the iPhone's `AddonsSection` and the
 * web's `AddonsEditor`: an installation fee of its own, extended warranty
 * plans each with a length and a price, and any other extra, every one named
 * in English and Arabic or named for the seller. A problem is said under its
 * box once Save is pressed, the server's own rule; a row sent back with its id
 * is updated where it stands, so a shopper's ticked fitting stays in the bag.
 */
@Composable
private fun AddonsSection(product: EditableProduct, mayEdit: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val rules = app.addonRules
    val scope = rememberCoroutineScope()
    val rows = remember(product.addons) {
        mutableStateListOf<AddonRow>().apply {
            product.addons.forEach { addon ->
                add(AddonRow(java.util.UUID.randomUUID().toString(), addon.id, rules.draft(addon.kind, addon.label, addon.labelAr, addon.price, addon.warrantyMonths)))
            }
        }
    }
    var attempted by remember(product.addons) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    val sent = rows.filter { !rules.isBlank(it.draft) }
    val problems = sent.map { it.key }.zip(rules.problems(sent.map { it.draft })).toMap()

    Text(app.t("admin.addonsNote"), style = inter(13.sp, 400, Brand.muted))
    AddonRules.GROUPS.forEach { kind ->
        val own = rows.filter { it.draft.kind == kind }
        // One installation fee: a second would be the same visit twice.
        val mayAdd = mayEdit && rows.size < rules.maxAddons && (kind != "installation" || own.isEmpty())
        val (title, note, add) = addonWords(kind)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t(title), style = inter(15.sp, 600, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t(note), style = inter(13.sp, 400, Brand.muted))
            }
            own.forEach { row ->
                AddonItem(row, if (attempted) problems[row.key].orEmpty() else emptyList(), mayEdit, { removing = row.key }) { draft ->
                    val index = rows.indexOfFirst { it.key == row.key }
                    if (index >= 0) rows[index] = rows[index].copy(draft = draft)
                }
            }
            if (mayAdd) {
                OutlineButton("+ " + app.t(add)) { rows.add(AddonRow(java.util.UUID.randomUUID().toString(), null, AddonRules.Draft(kind))) }
            }
        }
        HorizontalDivider(color = Brand.cardLine)
    }
    if (mayEdit) {
        NavyButton(app.t("admin.save"), enabled = !saving) {
            if (problems.values.any { it.isNotEmpty() }) {
                attempted = true
                app.toast(app.t("admin.addonsFix"))
                return@NavyButton
            }
            attempted = false
            saving = true
            scope.launch {
                try {
                    app.client.call(PortalApi.setAddons, PortalApi.ProductAddons(product.id, sent.map { rules.input(it.stored, it.draft) }))
                    app.toast(app.t("admin.saved"))
                    saved()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    // The form asks the same rule first, so this is a row the server saw differently; the boxes say which.
                    val notSellable = (failure.asApiError() as? com.netlet.marketplace.net.ApiError.Server)?.key == "error.invalidInput"
                    if (notSellable) attempted = true
                    app.toast(if (notSellable) app.t("admin.addonsFix") else saveRefusal(app, failure))
                } finally { saving = false }
            }
        }
    }
    removing?.let { key ->
        RemoveRowQuestion(onCancel = { removing = null }) {
            rows.removeAll { it.key == key }
            removing = null
        }
    }
}

@Composable
private fun AddonItem(row: AddonRow, problems: List<AddonRules.Problem>, enabled: Boolean, remove: () -> Unit, change: (AddonRules.Draft) -> Unit) {
    val app = LocalApp.current
    val rules = app.addonRules
    val draft = row.draft
    fun said(vararg parts: AddonRules.Problem) = problems.firstOrNull { it in parts }?.let { app.t(it.key) }
    val optional = " (${app.t("admin.optional")})"
    val named = draft.kind != "other"
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.line, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (draft.kind == "warranty") {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("admin.warrantyLength"), style = inter(14.sp, 600, Brand.ink))
                    MenuChoice(
                        draft.warrantyMonths?.let { rules.lengthWords(it, app.language) } ?: app.t("admin.warrantyLengthChoose"),
                        app.t("admin.warrantyLength"),
                        rules.warrantyMonths.map { it to rules.lengthWords(it, app.language) },
                        Modifier.fillMaxWidth(),
                    ) { if (enabled) change(draft.copy(warrantyMonths = it)) }
                    said(AddonRules.Problem.WARRANTY_LENGTH, AddonRules.Problem.WARRANTY_TWICE)?.let {
                        Text(it, style = inter(13.sp, 500, Brand.danger))
                    }
                }
            }
            LabeledField(
                app.t("admin.addonPrice"), draft.price, { change(draft.copy(price = it.take(13))) }, Modifier.weight(1f),
                keyboard = KeyboardType.Decimal, ltr = true, placeholder = "5.000", problem = said(AddonRules.Problem.PRICE), enabled = enabled,
            )
            if (enabled) {
                Box(
                    Modifier.padding(top = 26.dp).size(44.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = remove)
                        .semantics { role = Role.Button; contentDescription = app.t("admin.addonRemove") },
                    contentAlignment = Alignment.Center,
                ) { Text("✕", style = inter(16.sp, 700, Brand.danger)) }
            }
        }
        LabeledField(
            app.t("admin.addonNameEn") + if (named) optional else "", draft.label, { change(draft.copy(label = it.take(rules.nameMax))) },
            placeholder = if (named) rules.defaultName(draft.kind, draft.warrantyMonths, com.netlet.marketplace.core.Language.EN) else null,
            problem = said(AddonRules.Problem.NAME, AddonRules.Problem.NAME_LONG), enabled = enabled, ltr = true,
        )
        LabeledField(
            app.t("admin.addonNameAr") + optional, draft.labelAr, { change(draft.copy(labelAr = it.take(rules.nameMax))) },
            placeholder = if (named) rules.defaultName(draft.kind, draft.warrantyMonths, com.netlet.marketplace.core.Language.AR) else null, enabled = enabled, rtl = true,
        )
        val fallback = rules.defaultName(draft.kind, draft.warrantyMonths, app.language)
        if (fallback != null && draft.label.isBlank() && draft.labelAr.isBlank()) {
            Text(app.t("admin.addonNamedForYou", "name" to "⁨$fallback⁩"), style = inter(12.sp, 400, Brand.muted))
        }
    }
}

private fun addonWords(kind: String): Triple<String, String, String> = when (kind) {
    "installation" -> Triple("admin.installTitle", "admin.installNote", "admin.installAdd")
    "warranty" -> Triple("admin.warrantyTitle", "admin.warrantyNote", "admin.warrantyAdd")
    else -> Triple("admin.otherTitle", "admin.otherNote", "admin.otherAdd")
}

/** A row off a form asks first; nothing changes in the shop until the form is saved. */
@Composable
internal fun RemoveRowQuestion(onCancel: () -> Unit, remove: () -> Unit) {
    val app = LocalApp.current
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(app.t("remove.formTitle"), style = inter(18.sp, 700, Brand.ink)) },
        text = { Text(app.t("remove.formBody"), style = inter(15.sp, 400, Brand.body)) },
        confirmButton = { TextButton(remove) { Text(app.t("admin.remove"), style = inter(15.sp, 600, Brand.danger)) } },
        dismissButton = { TextButton(onCancel) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

// Variants

@Composable
private fun VariantsSection(product: EditableProduct, mayEdit: Boolean, mayStock: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    val records = product.variants.map { it.options.orEmpty() }
    // Says how shoppers will choose: by the options when they tell every variant apart, by name otherwise (`choiceMode`).
    if (product.variants.size > 1) {
        Text(
            if (ListingChecks.optionsDistinguish(records)) app.t("admin.variantsByOptions", "names" to ListingChecks.varyingOptionNames(records).joinToString(if (app.language.isRightToLeft) "، " else ", ") { "⁨$it⁩" })
            else app.t("admin.variantsByName"),
            style = inter(13.sp, 400, Brand.body),
        )
    }
    val knownNames = records.flatMap { it.keys }.toSortedSet().toList()
    product.variants.forEach { variant ->
        androidx.compose.runtime.key(variant.id) {
            VariantEditor(product.id, variant, knownNames, mayEdit, mayStock && (variant.centreId == null || app.seller?.kind == "admin"), saved)
        }
    }
    if (mayEdit) {
        OutlineButton(app.t("admin.addVariant"), enabled = !adding) {
            adding = true
            scope.launch {
                try {
                    app.client.call(PortalApi.saveVariant, PortalApi.variantInput(id = null, productId = product.id, title = app.t("admin.addVariant"), price = "0.000"))
                    app.toast(app.t("admin.saved"))
                    saved()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { adding = false }
            }
        }
    }
}

/**
 * One variant: its name, code, prices, how it is sold, its options, its
 * pre-order allowance and its stock — which only moves by a change with a
 * reason, never by typing a new total.
 */
@Composable
private fun VariantEditor(productId: Int, variant: EditableProduct.Variant, knownNames: List<String>, mayEdit: Boolean, mayStock: Boolean, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.editor
    val limits = app.reference.rules.listing
    var title by remember(variant) { mutableStateOf(variant.title) }
    var sku by remember(variant) { mutableStateOf(variant.sku.orEmpty()) }
    var price by remember(variant) { mutableStateOf(variant.price) }
    var compareAt by remember(variant) { mutableStateOf(variant.compareAtPrice.orEmpty()) }
    var memberPrice by remember(variant) { mutableStateOf(variant.memberPrice.orEmpty()) }
    var unit by remember(variant) { mutableStateOf(variant.unit ?: "each") }
    var step by remember(variant) { mutableStateOf(ListingChecks.stepText(variant.step)) }
    var preorder by remember(variant) { mutableStateOf((variant.preorderStock ?: 0).toString()) }
    var releaseOn by remember(variant) { mutableStateOf(variant.preorderReleaseAt?.take(10)) }
    val pairs = remember(variant) { mutableStateListOf<OptionPair>().apply { addAll(variant.options.orEmpty().toSortedMap().map { OptionPair(it.key, it.value) }) } }
    var delta by remember { mutableStateOf(1) }
    var reason by remember { mutableStateOf("received") }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var removingOption by remember { mutableStateOf<Int?>(null) }
    val held = variant.centreId != null
    val stepValue = ListingChecks.fold(step).trim().toDoubleOrNull() ?: Double.NaN
    val measureOk = ListingChecks.isValidMeasure(rules, unit, stepValue)
    val allowance = ListingChecks.fold(preorder).trim().toIntOrNull() ?: -1
    val found = ListingChecks.variantProblems(title, sku, ListingChecks.fold(price), ListingChecks.fold(compareAt), ListingChecks.fold(preorder), held, limits)
    val memberProblem = ListingChecks.memberPriceProblem(Money.parse(ListingChecks.fold(price)), ListingChecks.fold(memberPrice))
    val optionProblem = ListingChecks.optionProblem(pairs, rules)
    fun said(field: String) = if (tried) found[field]?.let { app.t(it) } else null

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.pearl.copy(alpha = 0.6f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LabeledField(app.t("admin.variantTitle"), title, { title = it.take(limits.maxTitle) }, problem = said("title"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledField(app.t("admin.variantSku"), sku, { sku = it }, Modifier.weight(1f), ltr = true, problem = said("sku"))
            LabeledField(app.t("admin.variantPrice"), price, { price = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true, problem = said("price"))
        }
        Text(app.t("admin.priceHint"), style = inter(12.sp, 400, Brand.muted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledField(app.t("admin.variantCompareAt"), compareAt, { compareAt = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true, problem = said("compareAtPrice"))
            LabeledField(app.t("membership.memberPriceLabel"), memberPrice, { memberPrice = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true, problem = memberProblem?.let { app.t(it) })
        }
        if (memberProblem == null) Text(app.t("membership.memberPriceHint"), style = inter(12.sp, 400, Brand.muted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("admin.variantUnit"), style = inter(14.sp, 600, Brand.ink))
                MenuChoice(app.t(ListingChecks.unitKey(unit)), app.t("admin.variantUnit"), rules.sellUnits.map { it to app.t(ListingChecks.unitKey(it)) }, Modifier.fillMaxWidth()) {
                    unit = it
                    if (it == "each") step = "1"
                }
            }
            LabeledField(
                app.t("admin.variantStep"), step, { if (unit != "each") step = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true,
                problem = if (measureOk) null else app.t("admin.variantStepInvalid"),
            )
        }
        val perUnit = Money.parse(ListingChecks.fold(price))?.let { ListingChecks.unitPrice(rules, it, unit, stepValue) }
        Text(
            "${app.t("admin.variantUnitPrice")}: " + (perUnit?.let { app.t("unit.perUnit", "price" to app.money(it.first), "unit" to app.t(ListingChecks.unitKey(it.second))) } ?: "—"),
            style = inter(13.sp, 400, Brand.body),
        )
        // Options: how a shopper tells this variant from the others.
        Text(app.t("admin.variantOptions"), style = inter(14.sp, 600, Brand.ink))
        Text("${app.t("admin.variantOptionsHint")} ${app.t("admin.variantPhotoHint")}", style = inter(12.sp, 400, Brand.muted))
        pairs.forEachIndexed { index, pair ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LabeledField(app.t("admin.optionName"), pair.name, { pairs[index] = pair.copy(name = it.take(rules.optionNameMax)) }, Modifier.weight(1f))
                LabeledField(app.t("admin.optionValue"), pair.value, { pairs[index] = pair.copy(value = it.take(rules.optionValueMax)) }, Modifier.weight(1f))
                if (mayEdit) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable { removingOption = index }
                            .semantics { role = Role.Button; contentDescription = app.t("admin.removeOption") },
                        contentAlignment = Alignment.Center,
                    ) { Text("✕", style = inter(15.sp, 700, Brand.danger)) }
                }
            }
        }
        if (mayEdit) {
            OutlineButton(app.t("admin.addOption")) {
                val used = pairs.map { it.name.trim().lowercase() }.toSet()
                pairs.add(OptionPair(knownNames.firstOrNull { it.lowercase() !in used }.orEmpty(), ""))
            }
        }
        optionProblem?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
        // Pre-order: how many may be promised before any exist, and when they ship.
        LabeledField(app.t("admin.preorderStock"), preorder, { preorder = it }, keyboard = KeyboardType.Number, ltr = true, problem = said("preorderStock"))
        Text(app.t("admin.preorderStockHint"), style = inter(12.sp, 400, Brand.muted))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.preorderReleaseAt"), style = inter(14.sp, 600, Brand.ink))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // With no allowance there is nothing to ship later, and no day is sent.
                OutlineButton(releaseOn?.let { shopDay(it, app.language) } ?: app.t("cart.choose"), enabled = allowance > 0) { picking = true }
            }
            Text(app.t("admin.preorderReleaseHint"), style = inter(12.sp, 400, Brand.muted))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${app.t("admin.variantStock")}: ${variant.stock}", style = inter(14.sp, 700, if (variant.stock == 0) Brand.danger else Brand.navy), modifier = Modifier.weight(1f))
            if (held) StatusPill(app.t("fulfilment.heldBadge"), "navy")
            if (mayEdit) {
                NavyButton(app.t("admin.save"), enabled = !saving) {
                    // The measure, the member price and the options say theirs as typed; the rest is said with the press.
                    if (found.isNotEmpty() || !measureOk || memberProblem != null || optionProblem != null) { tried = true; return@NavyButton }
                    tried = false
                    saving = true
                    scope.launch {
                        try {
                            app.client.call(
                                PortalApi.saveVariant,
                                PortalApi.variantInput(
                                    id = variant.id, productId = productId, title = title, sku = sku, price = ListingChecks.fold(price).trim(),
                                    compareAt = ListingChecks.fold(compareAt), unit = unit, step = stepValue, preorder = allowance,
                                    releaseOn = if (allowance > 0) releaseOn else null, memberPrice = ListingChecks.fold(memberPrice),
                                    options = ListingChecks.optionsRecord(pairs),
                                ),
                            )
                            app.toast(app.t("admin.saved"))
                            saved()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally { saving = false }
                    }
                }
            }
        }
        if (mayStock) {
            HorizontalDivider(color = Brand.cardLine)
            val moveProblem = ListingChecks.stockMoveProblem(delta, reason)
            Text(app.t("admin.adjustBy"), style = inter(13.sp, 600, Brand.ink))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StepButton("−", "−1") { if (delta > -100_000) delta -= 1 }
                Text(latin(if (delta > 0) "+$delta" else "$delta"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { contentDescription = app.t("admin.adjustBy") + " $delta" })
                StepButton("+", "+1") { if (delta < 100_000) delta += 1 }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuChoice(StockMove.reasonKey(reason)?.let { app.t(it) } ?: reason, app.t("admin.reason"), rules.stockReasons.map { it to (StockMove.reasonKey(it)?.let { key -> app.t(key) } ?: it) }, Modifier.weight(1f)) { reason = it }
                NavyButton(app.t("admin.adjustStock"), enabled = !saving) {
                    if (moveProblem != null) return@NavyButton
                    saving = true
                    scope.launch {
                        try {
                            val now = app.client.call(PortalApi.adjustStock, PortalApi.StockChange(variant.id, delta, reason))
                            app.toast(app.t("admin.stockUpdated", "count" to now))
                            delta = 1
                            saved()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally { saving = false }
                    }
                }
            }
            moveProblem?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
        }
    }
    removingOption?.let { index ->
        RemoveRowQuestion(onCancel = { removingOption = null }) {
            if (index < pairs.size) pairs.removeAt(index)
            removingOption = null
        }
    }
    if (picking) ReleaseDayPicker(releaseOn, onDismiss = { picking = false }) { releaseOn = it; picking = false }
}

@Composable
private fun StepButton(sign: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(50))
            .clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = inter(20.sp, 600, Brand.navy)) }
}

/** A pre-order's release day on the phone's own calendar: a Kuwaiti day from today on. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ReleaseDayPicker(current: String?, onDismiss: () -> Unit, pastToo: Boolean = false, onPick: (String) -> Unit) {
    val app = LocalApp.current
    val today = kuwaitToday()
    val dayMs = 86_400_000L
    val start = current?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today.plusDays(14)
    // A day already gone can be recorded where it means something (a permit that has lapsed).
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = start.toEpochDay() * dayMs,
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = pastToo || utcTimeMillis / dayMs >= today.toEpochDay()
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({ state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / dayMs).toString()) } ?: onDismiss() }) {
                Text(app.t("cart.choose"), style = inter(15.sp, 600, Brand.navy))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
    ) {
        androidx.compose.material3.DatePicker(state)
    }
}
