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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.PhotoPrep
import com.netlet.marketplace.model.DraftSpec
import com.netlet.marketplace.model.GeneratedListing
import com.netlet.marketplace.model.ListingChecks
import com.netlet.marketplace.model.ListingFill
import com.netlet.marketplace.model.OwnStore
import com.netlet.marketplace.model.PortalCategory
import com.netlet.marketplace.model.ProductDraft
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.net.AIApi
import com.netlet.marketplace.net.AIGateway
import com.netlet.marketplace.net.CatalogAssistBody
import com.netlet.marketplace.net.CatalogImage
import com.netlet.marketplace.net.GatewayRefusal
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.CalmField
import com.netlet.marketplace.ui.components.CalmRim
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A photo on the new-product form: stored on its way in, or added by its address; a failed one says why. */
private class NewPhoto(val url: String? = null, val failure: String? = null, val pending: Boolean = false, val key: Int, val jpeg: ByteArray? = null)

/**
 * Adding a product — the web's `/admin/products/new` and the iPhone's
 * `NewListingView`: what a shopper decides on, step by step (the basics, the
 * photos, the price and stock, the description), each problem said under its
 * box with Create. The product, its first variant, its opening count and its
 * photos are one transaction on the server, so Create is one outcome and
 * leaving is none; publishing is its own act after it, and the editor opens
 * on what was made.
 */
@Composable
fun PortalNewProduct(go: Go, vendorFromAddress: Int?) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val limits = app.reference.rules.listing
    val admin = app.seller?.kind == "admin"
    var categories by remember { mutableStateOf<List<PortalCategory>>(emptyList()) }
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var ownStore by remember { mutableStateOf<OwnStore?>(null) }
    var chosenStore by remember { mutableStateOf(vendorFromAddress) }
    var draft by remember { mutableStateOf(ProductDraft()) }
    var descriptionAr by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<Int?>(null) }
    var tags by remember { mutableStateOf("") }
    var refurbished by remember { mutableStateOf(false) }
    val photos = remember { mutableStateListOf<NewPhoto>() }
    var photoLink by remember { mutableStateOf("") }
    var linkProblem by remember { mutableStateOf<String?>(null) }
    var submitted by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf<String?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var skuTaken by remember { mutableStateOf(false) }
    var nextKey by remember { mutableStateOf(0) }
    // "Generate with AI" and the Arabic name's draft: a model's words, kept only when the seller says so.
    var notes by remember { mutableStateOf("") }
    var generator by remember { mutableStateOf<GeneratorState>(GeneratorState.Idle) }
    var needInput by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf<Job?>(null) }
    var specs by remember { mutableStateOf<List<DraftSpec>>(emptyList()) }
    var arabicDraftOn by remember { mutableStateOf(false) }
    var draftingArabic by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        categories = runCatching { app.client.call(PortalApi.categories) }.getOrDefault(emptyList())
        if (admin) stores = runCatching { app.client.call(PortalApi.storeList, PortalApi.StoreQuery()) }.getOrNull()?.rows.orEmpty()
        else ownStore = runCatching { app.client.call(PortalApi.myStore) }.getOrNull()
        arabicDraftOn = runCatching { app.client.call(PortalApi.arabicDraftAvailable) }.getOrDefault(false)
    }
    // A store's own people act for theirs; an administrator chooses, the store they came from first.
    val vendorId: Int? = when {
        app.seller?.kind == "vendor" -> app.seller?.vendorId
        chosenStore != null && stores.any { it.id == chosenStore } -> chosenStore
        else -> stores.firstOrNull()?.id ?: chosenStore
    }
    val arabic = app.language.isRightToLeft
    val departmentSlug = categories.firstOrNull { it.id == categoryId }?.slug
    val folded = draft.copy(price = ListingChecks.fold(draft.price), compareAtPrice = ListingChecks.fold(draft.compareAtPrice), stock = ListingChecks.fold(draft.stock))
    val problems = ListingChecks.draftProblems(folded, departmentSlug, limits).toMutableMap().apply { if (skuTaken) put("sku", "admin.skuTaken") }
    val tagsProblem = ListingChecks.tagsProblem(tags)
    fun said(field: String) = if (submitted || (field == "sku" && skuTaken)) problems[field]?.let { app.t(it) } else null
    val uploading = photos.any { it.pending }
    val full = photos.size >= limits.maxPhotos
    val mayPublish = vendorId != null && app.sellerCan("product.publish", vendorId)
    val goesToReview = app.seller?.kind == "vendor" && ownStore?.autoPublish == false
    val ai = app.reference.rules.ai
    // The photos a draft looks at: the first uploads — a photo added by its address is on somebody else's server.
    val draftPhotos = photos.filter { it.url != null && it.jpeg != null }.take(ai.maxDraftImages)
    val shownSpecs = GeneratedListing.shownSpecs(specs, app.reference.editor, departmentSlug)
    // A token is signed only for somebody who may create a product in that store, so each store has its own.
    val gateway = remember(vendorId) {
        vendorId?.let { store ->
            AIGateway(app.client, { app.reference.rules.ai }, { url, token, json, onLine -> app.chatLines.post(url, token, json, onLine) },
                mint = { app.client.call(AIApi.catalogSession, AIApi.CatalogScope(store)) })
        }
    }

    fun generate() {
        val trimmed = notes.trim()
        val sending = draftPhotos
        if (trimmed.isEmpty() && sending.isEmpty()) { needInput = true; return }
        needInput = false
        val asking = gateway ?: return
        generator = GeneratorState.Working
        generating?.cancel()
        generating = scope.launch {
            try {
                val images = withContext(Dispatchers.Default) {
                    sending.mapNotNull { photo ->
                        photo.jpeg?.let { PhotoPrep.searchDataUrl(it, ai.photoMaxEdge, ai.maxPhotoChars) }?.let { CatalogImage("image/jpeg", it.substringAfter(',')) }
                    }
                }
                generator = GeneratorState.Done(asking.catalog(CatalogAssistBody(app.language.code, trimmed, departmentSlug, images)))
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                generator = GeneratorState.Failed(GeneratedListing.messageFor((failure as? GatewayRefusal)?.code ?: "model_unavailable"))
            }
        }
    }

    fun useDraft(generated: com.netlet.marketplace.net.CatalogDraft) {
        val filled = GeneratedListing.use(ListingFill(draft, descriptionAr, categoryId, tags, specs), generated, categories)
        draft = filled.draft
        descriptionAr = filled.descriptionAr
        categoryId = filled.categoryId
        tags = filled.tags
        specs = filled.specs
        skuTaken = false
        generator = GeneratorState.Idle
        app.toast(app.t("admin.genApplied"))
    }

    fun draftArabicName() {
        val store = vendorId ?: return
        val title = draft.title.trim()
        if (title.isEmpty() || draftingArabic) return
        draftingArabic = true
        scope.launch {
            try {
                val answer = app.client.call(PortalApi.draftArabicTitle, PortalApi.ArabicTitleAsk(store, title))
                val text = answer.text?.takeIf { answer.kind == "draft" && it.isNotBlank() }
                if (text == null) app.toast(app.t("admin.arabicDraftUnavailable")) else draft = draft.copy(titleAr = text.take(limits.maxTitle))
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t("admin.arabicDraftUnavailable"))
            } finally { draftingArabic = false }
        }
    }

    /** A photo on its way: the phone's or a maker's, shown as taken, fixed and squared before one is chosen and stored. */
    var intake by remember { mutableStateOf<PhotoIntake?>(null) }
    var makerOpen by remember { mutableStateOf(false) }

    fun upload(uri: Uri) {
        scope.launch {
            try {
                intake = PhotoIntake(withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } ?: throw PhotoPrep.Problem.Unreadable)
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                photos.add(NewPhoto(failure = "media.notAnImage", key = nextKey++))
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::upload) }
    intake?.let { coming ->
        PhotoChoiceSheet(coming, onClose = { intake = null }) { stored, jpeg ->
            if (photos.size < limits.maxPhotos) photos.add(NewPhoto(url = stored.url, key = nextKey++, jpeg = jpeg))
        }
    }
    if (makerOpen) MakerImagesSheet(draft.title, onClose = { makerOpen = false }) { found -> intake = found }

    fun create(publish: Boolean) {
        submitted = true
        refusal = null
        val vendor = vendorId ?: run { refusal = "admin.needVendorFirst"; return }
        if (problems.isNotEmpty() || tagsProblem != null || uploading) return
        creating = if (publish) "publish" else "draft"
        scope.launch {
            try {
                val created = app.client.call(
                    PortalApi.create,
                    PortalApi.createInput(vendor, folded, descriptionAr, categoryId, ListingChecks.tags(tags), photos.mapNotNull { it.url }, refurbished, shownSpecs),
                )
                val named = app.t("admin.newCreated", "title" to "⁨${draft.title.trim()}⁩")
                val message = if (!publish) "$named ${app.t("admin.newDraftNote")}" else try {
                    val became = app.client.call(PortalApi.setStatus, PortalApi.ProductStatus(created.id, "published"))
                    "$named ${app.t(if (became == "pending_review") "admin.sentForReview" else "admin.nowLive")}"
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    // Made, and left a draft: the reason it was not published is said with it.
                    app.t("admin.newCreatedDraft", "title" to "⁨${draft.title.trim()}⁩", "reason" to saveRefusal(app, failure))
                }
                app.toast(message)
                go.portal("/admin/products/${created.id}")
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                val key = failure.asApiError().sayKey
                if (key == "admin.skuTaken") skuTaken = true
                refusal = if (key == "error.serverProblem") "admin.saveFailed" else key
            } finally { creating = null }
        }
    }

    PortalFrame(go, app.t("admin.newHeading"), app.t("admin.newIntro")) {
        // A draft to start from, where a model can be asked for one.
        if (app.aiCatalog && vendorId != null) {
            item {
                GenerateCard(
                    notes = notes, onNotes = { notes = it; needInput = false },
                    draftPhotos = draftPhotos.mapNotNull { it.url },
                    canAddPhoto = !full, addPhoto = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    needInput = needInput, state = generator, categories = categories,
                    generate = ::generate,
                    cancel = { generating?.cancel(); generating = null; generator = GeneratorState.Idle },
                    use = ::useDraft,
                    discard = { generator = GeneratorState.Idle },
                )
            }
        }
        // 1. The basics: where it is sold, its names, its department and its condition.
        item {
            Step(1, app.t("admin.newStepBasics")) {
                if (admin) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.t("admin.newStore"), style = inter(14.sp, 600, Brand.ink))
                        val shown = stores.firstOrNull { it.id == vendorId }?.let { if (arabic) it.nameAr ?: it.name else it.name } ?: ""
                        MenuChoice(shown, app.t("admin.newStore"), stores.map { it.id to (if (arabic) it.nameAr ?: it.name else it.name) }, Modifier.fillMaxWidth()) { chosenStore = it }
                        Text(app.t("admin.newStoreHint"), style = inter(12.sp, 400, Brand.muted))
                    }
                }
                LabeledField(app.t("admin.newTitle"), draft.title, { draft = draft.copy(title = it.take(limits.maxTitle)) }, problem = said("title"))
                Text(app.t("admin.newTitleHint"), style = inter(12.sp, 400, Brand.muted))
                LabeledField(app.t("admin.newTitleAr"), draft.titleAr, { draft = draft.copy(titleAr = it.take(limits.maxTitle)) }, problem = said("titleAr"))
                if (arabicDraftOn && vendorId != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = draft.title.isNotBlank() && !draftingArabic, onClick = ::draftArabicName)
                                .semantics { role = Role.Button }.padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (draftingArabic) androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), color = Brand.navy, strokeWidth = 2.dp)
                            else com.netlet.marketplace.ui.components.SparkleGlyph(14.dp, Brand.navy)
                            Text(app.t("admin.arabicDraft"), style = inter(14.sp, 600, if (draft.title.isNotBlank()) Brand.navy else Brand.muted))
                        }
                        Text(app.t("admin.arabicDraftNote"), style = inter(12.sp, 400, Brand.muted))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("admin.fieldCategory"), style = inter(14.sp, 600, Brand.ink))
                    val none = app.t("admin.fieldNoCategory")
                    val shown = categories.firstOrNull { it.id == categoryId }?.let { if (arabic) it.nameAr ?: it.name else it.name } ?: none
                    MenuChoice(shown, app.t("admin.fieldCategory"), listOf<Pair<Int?, String>>(null to none) + categories.map { it.id to (if (arabic) it.nameAr ?: it.name else it.name) }, Modifier.fillMaxWidth()) { categoryId = it }
                }
                // A warranty is asked for where the department needs one stated (electronics), and offered everywhere.
                LabeledField(app.t("admin.newWarranty"), draft.warranty, { draft = draft.copy(warranty = it.take(200)) }, placeholder = app.t("admin.newWarrantyPlaceholder"), problem = said("warranty"))
                Text(app.t("admin.newWarrantyHint"), style = inter(12.sp, 400, Brand.muted))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.t("refurbished.conditionLabel"), style = inter(14.sp, 600, Brand.ink))
                    ConditionRow(app.t("refurbished.conditionNew"), app.t("refurbished.conditionNewHint"), !refurbished) { refurbished = false }
                    ConditionRow(app.t("refurbished.conditionRefurbished"), app.t("refurbished.conditionRefurbishedHint"), refurbished) { refurbished = true }
                }
            }
        }
        // 2. The photos: the first is the one on the card.
        item {
            Step(2, app.t("admin.newStepPhotos")) {
                Text(app.t("admin.newPhotosHint"), style = inter(13.sp, 400, Brand.muted))
                Text(app.t("admin.newPhotoCount", "count" to photos.size, "max" to limits.maxPhotos), style = inter(13.sp, 600, Brand.navy))
                if (photos.isEmpty()) Text(app.t("admin.newPhotosNone"), style = inter(14.sp, 400, Brand.muted))
                photos.forEachIndexed { index, photo ->
                    PhotoRow(photo, cover = index == 0, makeCover = { photos.add(0, photos.removeAt(index)) }, remove = { photos.removeAt(index) })
                }
                OutlineButton(app.t("media.upload"), enabled = !full) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                OutlineButton(app.t("manufacturer.open"), Modifier.fillMaxWidth().testTag("new-product-maker"), enabled = !full) { makerOpen = true }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabeledField(app.t("admin.newPhotoLink"), photoLink, { photoLink = it; linkProblem = null }, Modifier.weight(1f), keyboard = KeyboardType.Uri, ltr = true,
                        problem = linkProblem?.let { app.t(it, "scheme" to "https://") })
                    OutlineButton(app.t("admin.newPhotoAdd"), enabled = !full) {
                        val value = photoLink.trim()
                        // A photo by its address is the gallery's own rule: a full web address.
                        if (value.isEmpty() || !Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(value)) { linkProblem = "admin.newPhotoUrl"; return@OutlineButton }
                        if (photos.none { it.url == value }) photos.add(NewPhoto(url = value, key = nextKey++))
                        photoLink = ""
                    }
                }
                if (full) Text(app.t("admin.galleryFull", "max" to limits.maxPhotos), style = inter(12.sp, 400, Brand.muted))
            }
        }
        // 3. The price and stock.
        item {
            Step(3, app.t("admin.newStepPrice")) {
                LabeledField(app.t("admin.newPrice"), draft.price, { draft = draft.copy(price = it) }, keyboard = KeyboardType.Decimal, ltr = true, problem = said("price"))
                Text(app.t("admin.priceHint"), style = inter(12.sp, 400, Brand.muted))
                LabeledField("${app.t("admin.newWas")} · ${app.t("admin.optional")}", draft.compareAtPrice, { draft = draft.copy(compareAtPrice = it) }, keyboard = KeyboardType.Decimal, ltr = true, problem = said("compareAtPrice"))
                Text(app.t("admin.newWasHint"), style = inter(12.sp, 400, Brand.muted))
                LabeledField(app.t("admin.newSku"), draft.sku, { draft = draft.copy(sku = it); skuTaken = false }, ltr = true, problem = said("sku"))
                Text(app.t("admin.newSkuHint"), style = inter(12.sp, 400, Brand.muted))
                LabeledField(app.t("admin.newStock"), draft.stock, { draft = draft.copy(stock = it) }, keyboard = KeyboardType.Number, ltr = true, problem = said("stock"))
                Text(app.t("admin.newStockHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        // 4. The description, in both languages, and the tags.
        item {
            Step(4, app.t("admin.newStepDescription")) {
                Description(app.t("admin.fieldDescription"), draft.description, app.t("admin.newDescriptionHint"), said("description")) { draft = draft.copy(description = it.take(limits.maxDescription)) }
                Description(app.t("admin.fieldDescriptionAr"), descriptionAr, app.t("admin.fieldDescriptionArHint"), null) { descriptionAr = it.take(limits.maxDescription) }
                LabeledField(app.t("admin.fieldTags"), tags, { tags = it }, problem = if (submitted && tagsProblem != null) app.t(tagsProblem.first, "max" to tagsProblem.second) else null)
                Text(app.t("admin.tagsHint"), style = inter(12.sp, 400, Brand.muted))
                DraftSpecRows(
                    shownSpecs, departmentSlug,
                    change = { key, value -> specs = specs.map { if (it.key == key) it.copy(value = value) else it } },
                    remove = { key -> specs = specs.filterNot { it.key == key } },
                )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val wrong = problems.size + (if (tagsProblem != null) 1 else 0)
                if (submitted && wrong > 0) {
                    Text(app.t(if (wrong == 1) "admin.newFixOne" else "admin.newFixMany", "count" to wrong), style = inter(14.sp, 600, Brand.danger))
                }
                refusal?.let { Text(app.t(it), style = inter(14.sp, 600, Brand.danger)) }
                if (mayPublish) {
                    NavyButton(
                        app.t(if (creating == "publish") "admin.newCreating" else if (goesToReview) "admin.newCreateReview" else "admin.newCreatePublish"),
                        Modifier.fillMaxWidth(), enabled = creating == null,
                    ) { create(publish = true) }
                }
                OutlineButton(app.t(if (creating == "draft") "admin.newCreating" else "admin.newCreateDraft"), Modifier.fillMaxWidth(), enabled = creating == null) { create(publish = false) }
                Text(app.t("admin.newDraftNote"), style = inter(12.sp, 400, Brand.muted))
            }
        }
    }
}

/** One numbered step of the form: the steps are a sequence, so their numbers say where somebody is. */
@Composable
private fun Step(number: Int, title: String, content: @Composable () -> Unit) {
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Brand.navyFill), contentAlignment = Alignment.Center) {
                Text("$number", style = inter(14.sp, 700, androidx.compose.ui.graphics.Color.White))
            }
            Text(title, style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        }
        content()
    }
}

/** New or refurbished, a choice of two with what each means. */
@Composable
internal fun ConditionRow(label: String, hint: String, chosen: Boolean, choose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (chosen) Brand.tint else Brand.surface)
            .border(if (chosen) 2.dp else 1.dp, if (chosen) Brand.navy else Brand.line, RoundedCornerShape(12.dp))
            .clickable(onClick = choose).semantics { role = Role.RadioButton; selected = chosen }.padding(12.dp),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (chosen) Brand.navy else Brand.line, CircleShape), contentAlignment = Alignment.Center) {
            if (chosen) Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.navy))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = inter(15.sp, 600, Brand.ink))
            Text(hint, style = inter(12.sp, 400, Brand.muted))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoRow(photo: NewPhoto, cover: Boolean, makeCover: () -> Unit, remove: () -> Unit) {
    val app = LocalApp.current
    var asking by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Brand.tint), contentAlignment = Alignment.Center) {
            if (photo.url != null) RemotePhoto(photo.url, null, Modifier.size(64.dp))
            else if (photo.pending) androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), color = Brand.navy, strokeWidth = 2.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            photo.failure?.let { Text(app.t(it), style = inter(13.sp, 500, Brand.danger)) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (cover && photo.url != null) StatusPill(app.t("admin.newPhotoCover"), "navy")
                if (!cover && photo.url != null) OutlineButton(app.t("admin.newPhotoMakeCover"), onClick = makeCover)
            }
        }
        if (!photo.pending) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable { asking = true }.semantics { role = Role.Button; contentDescription = app.t("admin.removeImage") },
                contentAlignment = Alignment.Center,
            ) { Text("✕", style = inter(16.sp, 700, Brand.danger)) }
        }
    }
    if (asking) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(app.t("remove.formTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("remove.formBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { androidx.compose.material3.TextButton({ asking = false; remove() }) { Text(app.t("admin.remove"), style = inter(15.sp, 600, Brand.danger)) } },
            dismissButton = { androidx.compose.material3.TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** A box of several lines with its label above, its hint under it and its problem under that. */
@Composable
internal fun Description(label: String, value: String, hint: String, problem: String?, placeholder: String? = null, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = inter(14.sp, 600, Brand.ink))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = inter(15.sp, 400, Brand.ink),
            cursorBrush = SolidColor(Brand.navy),
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(14.dp)).background(CalmField)
                .border(1.dp, if (problem != null) Brand.danger else CalmRim, RoundedCornerShape(14.dp)).semantics { contentDescription = label }.padding(14.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty() && placeholder != null) Text(placeholder, style = inter(15.sp, 400, Brand.muted))
                    inner()
                }
            },
        )
        Text(hint, style = inter(12.sp, 400, Brand.muted))
        problem?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
    }
}
