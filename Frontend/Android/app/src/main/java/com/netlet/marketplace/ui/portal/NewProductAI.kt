package com.netlet.marketplace.ui.portal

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.DraftSpec
import com.netlet.marketplace.model.PortalCategory
import com.netlet.marketplace.model.SpecRules
import com.netlet.marketplace.net.CatalogDraft
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.SparkleGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/** Where "Generate with AI" stands: nothing asked, drafting, a draft to read, or why none came. */
internal sealed interface GeneratorState {
    data object Idle : GeneratorState
    data object Working : GeneratorState
    data class Done(val draft: CatalogDraft) : GeneratorState
    data class Failed(val key: String) : GeneratorState
}

/**
 * "Generate with AI" at the top of the new-product form — the web's
 * `GenerateDraft` and the iPhone's `generateCard`: a few notes and the first
 * photos uploaded, then the draft shown whole and labelled as a model's,
 * going into the boxes only on "Use this draft".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenerateCard(
    notes: String,
    onNotes: (String) -> Unit,
    draftPhotos: List<String>,
    canAddPhoto: Boolean,
    addPhoto: () -> Unit,
    needInput: Boolean,
    state: GeneratorState,
    categories: List<PortalCategory>,
    generate: () -> Unit,
    cancel: () -> Unit,
    use: (CatalogDraft) -> Unit,
    discard: () -> Unit,
) {
    val app = LocalApp.current
    val rules = app.reference.rules.ai
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SparkleGlyph(18.dp, Brand.navy)
            Text(app.t("admin.genHeading"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("admin.genIntro"), style = inter(13.sp, 400, Brand.muted))
        Description(app.t("admin.genNotes"), notes, app.t("admin.genNotesHint"), null, app.t("admin.genNotesPlaceholder")) { onNotes(it.take(rules.maxNotes)) }
        Text(app.t("admin.genPhotos"), style = inter(14.sp, 600, Brand.ink))
        Text(app.t("admin.genPhotosHint"), style = inter(12.sp, 400, Brand.muted))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            draftPhotos.forEach { url -> RemotePhoto(url, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))) }
            if (draftPhotos.isEmpty()) Text(app.t("admin.genPhotosNone"), style = inter(13.sp, 400, Brand.muted), modifier = Modifier.weight(1f, fill = false))
            if (canAddPhoto && draftPhotos.size < rules.maxDraftImages) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).border(1.5.dp, Brand.navy.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                        .clickable(onClick = addPhoto).semantics { role = Role.Button; contentDescription = app.t("media.upload") },
                    contentAlignment = Alignment.Center,
                ) { Text("+", style = inter(22.sp, 600, Brand.navy)) }
            }
        }
        if (needInput) Text(app.t("admin.genNeedInput"), style = inter(13.sp, 500, Brand.danger))
        when (state) {
            GeneratorState.Idle -> OutlineButton(app.t("admin.genGenerate"), Modifier.fillMaxWidth(), onClick = generate)
            is GeneratorState.Failed -> {
                Text(app.t(state.key), style = inter(13.sp, 500, Brand.danger))
                OutlineButton(app.t("admin.genGenerate"), Modifier.fillMaxWidth(), onClick = generate)
            }
            GeneratorState.Working -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Brand.navy, strokeWidth = 2.dp)
                Text(app.t("admin.genWorking"), style = inter(14.sp, 400, Brand.muted), modifier = Modifier.weight(1f))
                OutlineButton(app.t("admin.genCancel"), onClick = cancel)
            }
            is GeneratorState.Done -> DraftPanel(state.draft, categories, use, discard)
        }
    }
}

/** The draft, every field of it, for the seller to read before it goes into the boxes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftPanel(draft: CatalogDraft, categories: List<PortalCategory>, use: (CatalogDraft) -> Unit, discard: () -> Unit) {
    val app = LocalApp.current
    val arabic = app.language == Language.AR
    val fields = SpecRules.fields(app.reference.editor, draft.department)
    fun label(key: String) = fields.firstOrNull { it.key == key }?.shown(app.language) ?: key
    fun unit(key: String) = fields.firstOrNull { it.key == key }?.unit?.let { " $it" }.orEmpty()
    val none = app.t("admin.genNone")
    val comma = if (arabic) "، " else ", "
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.t("admin.genDraftHeading"), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("admin.genDraftNote"), style = inter(12.sp, 400, Brand.muted))
        DraftItem(app.t("admin.genNameEn"), draft.title.en.ifEmpty { none })
        DraftItem(app.t("admin.genNameAr"), draft.title.ar.ifEmpty { none })
        val department = draft.department?.let { slug ->
            categories.firstOrNull { it.slug == slug }?.let { if (arabic) it.nameAr ?: it.name else it.name } ?: slug
        }
        DraftItem(app.t("admin.genDepartment"), department ?: none)
        DraftItem(app.t("admin.genTags"), if (draft.tags.isEmpty()) none else draft.tags.joinToString(comma))
        DraftItem(app.t("admin.genSpecs"), if (draft.attributes.isEmpty()) none else draft.attributes.joinToString("\n") { "${label(it.key)}: ${it.value}${unit(it.key)}" })
        if (draft.missing.isNotEmpty()) {
            Text(app.t("admin.genMissing", "fields" to draft.missing.joinToString(comma) { label(it) }), style = inter(12.sp, 400, Brand.muted))
        }
        DraftItem(app.t("admin.genDescriptionEn"), draft.description.en.ifEmpty { none })
        DraftItem(app.t("admin.genDescriptionAr"), draft.description.ar.ifEmpty { none })
        if (draft.seo.title.isNotEmpty() || draft.seo.description.isNotEmpty()) {
            DraftItem(app.t("admin.genSeo"), listOf(draft.seo.title, draft.seo.description).filter { it.isNotEmpty() }.joinToString("\n"))
            Text(app.t("admin.genSeoNote"), style = inter(11.sp, 400, Brand.muted))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NavyButton(app.t("admin.genUse")) { use(draft) }
            OutlineButton(app.t("admin.genDiscard"), onClick = discard)
        }
        Text(app.t("admin.genUseNote"), style = inter(11.sp, 400, Brand.muted))
    }
}

@Composable
private fun DraftItem(term: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(term, style = inter(12.sp, 600, Brand.muted))
        Text(value, style = inter(14.sp, 400, Brand.ink))
    }
}

/**
 * The rows a draft filled, drawn under the description to change or take
 * out — only the ones the chosen department asks for.
 */
@Composable
internal fun DraftSpecRows(rows: List<DraftSpec>, departmentSlug: String?, change: (String, String) -> Unit, remove: (String) -> Unit) {
    val app = LocalApp.current
    if (rows.isEmpty()) return
    val fields = SpecRules.fields(app.reference.editor, departmentSlug)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("admin.newSpecs"), style = inter(14.sp, 600, Brand.ink))
        Text(app.t("admin.newSpecsHint"), style = inter(12.sp, 400, Brand.muted))
        rows.forEach { row ->
            val field = fields.firstOrNull { it.key == row.key }
            val shown = field?.shown(app.language) ?: row.key
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField(shown + (field?.unit?.let { " ($it)" }.orEmpty()), row.value, { change(row.key, it.take(500)) }, Modifier.weight(1f))
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable { remove(row.key) }
                        .semantics { role = Role.Button; contentDescription = app.t("admin.newSpecRemove", "label" to shown) },
                    contentAlignment = Alignment.Center,
                ) { Text("✕", style = inter(15.sp, 700, Brand.muted)) }
            }
        }
    }
}
