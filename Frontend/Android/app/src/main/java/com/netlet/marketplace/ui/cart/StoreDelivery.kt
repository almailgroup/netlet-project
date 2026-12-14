package com.netlet.marketplace.ui.cart

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BagGroup
import com.netlet.marketplace.model.CartStoreDelivery
import com.netlet.marketplace.model.DeliverySlot
import com.netlet.marketplace.model.StoreDeliveryChange
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.BoltGlyph
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.PinGlyph
import com.netlet.marketplace.ui.components.TruckGlyph
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A chosen delivery day said one way everywhere — the cart, checkout and the
 * order: "Today, Evening 4 – 9pm", "Wed 19 Nov, Morning 9am – 12pm" (the web's
 * `useSlotWords`, the iPhone's `SlotWords`), on Kuwait's calendar.
 */
object SlotWords {
    val windows = listOf("morning", "afternoon", "evening")
    private val kuwait: ZoneId = ZoneId.of("Asia/Kuwait")

    fun today(): LocalDate = LocalDate.now(kuwait)

    fun day(app: AppModel, date: String, today: LocalDate = today()): String {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
        if (parsed == today) return app.t("storeDelivery.today")
        if (parsed == today.plusDays(1)) return app.t("storeDelivery.tomorrow")
        val arabic = app.language == Language.AR
        val pattern = if (arabic) "EEEE d MMM" else "EEE d MMM"
        return DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(if (arabic) "ar-KW-u-nu-latn" else "en-GB")).format(parsed)
    }

    fun slot(app: AppModel, slot: DeliverySlot, today: LocalDate = today()): String {
        val window = slot.window.takeIf { it in windows } ?: "morning"
        return app.t("slot.line", "day" to day(app, slot.date, today), "window" to app.t("slot.$window"), "hours" to app.t("slot.${window}Hours"))
    }

    /** The slowest band among a store's lines, which is when its parcel is complete (`slowestSpeed`). */
    fun slowest(speeds: List<String?>): String? {
        val order = listOf("same_day", "next_day", "two_to_four", "up_to_week", "made_to_order")
        return speeds.filterNotNull().filter { it in order }.maxByOrNull { order.indexOf(it) }
    }
}

/**
 * Each store's delivery under its lines (migration 0085), one borderless line
 * as on the iPhone: a small truck, "To Home · Standard · Free delivery", and
 * Change. The day chosen, or one no longer offered, is a small line under it;
 * then the way to free delivery. A press opens the store's sheet, where each
 * choice goes at once through the bag's lock, so the fee, free delivery and
 * the total are the server's again a moment later.
 */
@Composable
fun StoreDeliveryRow(group: BagGroup, store: CartStoreDelivery, go: Go) {
    val app = LocalApp.current
    val cart = app.cart.cart
    val ready = cart?.slotsReady == true
    var open by remember { mutableStateOf(false) }
    val total = group.delivery.sumOf { it.fee.fils }
    val free = total == 0L
    val currency = group.delivery.firstOrNull()?.fee?.currencyCode ?: "KWD"
    val fee = if (free) app.t("storeDelivery.free") else app.t("storeDelivery.fee", "fee" to app.price(Money(total, currency)))
    val kind = when (store.choice) {
        "fast" -> app.t("storeDelivery.express")
        "mixed" -> app.t("storeDelivery.both")
        else -> app.t("storeDelivery.standard")
    }
    val chosen = store.slot?.takeIf { ready && store.slotState == "kept" }?.let { SlotWords.slot(app, it) }
    val nudge = group.delivery.firstOrNull { it.toFree?.isZero == false }
    Column(Modifier.alpha(if (app.cart.syncing) 0.6f else 1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = app.t("storeDelivery.open", "name" to group.store.name(app.language))
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TruckGlyph(16.dp, if (free) Brand.success else Brand.navy)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Brand.body)) { append(destination(app, store) + " · " + kind + " · ") }
                        withStyle(SpanStyle(color = if (free) Brand.success else Brand.navy, fontWeight = FontWeight.Bold)) { append(fee) }
                    },
                    style = inter(13.sp, 600, Brand.body),
                    maxLines = 2,
                )
                chosen?.let { Text(it, style = inter(12.sp, 400, Brand.muted), maxLines = 1) }
                if (ready && store.slotGone) Text(app.t("storeDelivery.slotGone"), style = inter(12.sp, 700, Brand.danger))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.t("cart.change"), style = inter(13.sp, 700, Brand.navy))
                ChevronGlyph(11.dp, Brand.navy)
            }
        }
        val toFree = nudge?.toFree
        val progress = nudge?.let { BagGroup.freeProgress(it) }
        if (toFree != null && progress != null) {
            Text(app.t("cart.storeToFree", "amount" to app.price(toFree)), style = inter(12.sp, 700, Brand.accentInk))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                color = Brand.navy,
                trackColor = Brand.tint,
                drawStopIndicator = {},
            )
        }
    }
    if (open) StoreDeliverySheet(group, store.vendorId, go) { open = false }
}

/** "To Home", "To more than one address", or "To your address" with none named. */
private fun destination(app: AppModel, store: CartStoreDelivery): String = when (val door = store.door) {
    CartStoreDelivery.Door.Mixed -> app.t("storeDelivery.toSeveral")
    is CartStoreDelivery.Door.Saved -> {
        val label = app.cart.cart?.addresses?.firstOrNull { it.id == door.id }?.label ?: app.delivery.inUse?.label.orEmpty()
        app.t("storeDelivery.to", "label" to "⁨$label⁩")
    }
    CartStoreDelivery.Door.Order -> app.delivery.inUse?.label?.let { app.t("storeDelivery.to", "label" to "⁨$it⁩") } ?: app.t("storeDelivery.toYourAddress")
}

/**
 * The store's delivery, all of it in one place: the type, the door, the day
 * and the time. Each press goes at once and is drawn ahead of the bag's
 * answer; a refusal says why and draws the bag's answer again.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun StoreDeliverySheet(group: BagGroup, vendorId: Int, go: Go, onClose: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val cart = app.cart.cart
    // Read from the bag each time, so a press shows the server's answer once it lands.
    val store = cart?.store(vendorId)
    var ahead by remember { mutableStateOf(StoreDeliveryChange()) }
    var pickedDay by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(store) { ahead = StoreDeliveryChange() }
    fun send(change: StoreDeliveryChange) {
        ahead = change.over(ahead)
        scope.launch {
            val refusal = app.cart.setStoreDelivery(vendorId, change)
            if (refusal != null) {
                ahead = StoreDeliveryChange()
                app.toast(app.t(refusal))
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        if (store == null) {
            Spacer(Modifier.height(1.dp))
            return@ModalBottomSheet
        }
        val choice = ahead.choice ?: store.choice
        val door: CartStoreDelivery.Door = when (val next = ahead.door) {
            StoreDeliveryChange.Door.Order -> CartStoreDelivery.Door.Order
            is StoreDeliveryChange.Door.Saved -> CartStoreDelivery.Door.Saved(next.id)
            null -> store.door
        }
        val slot = if (ahead.setsSlot) ahead.slot else store.slot
        val day = pickedDay ?: slot?.date
        val main = app.delivery.inUse
        val others = cart.addresses.orEmpty().filter { it.id != main?.id }
        val ready = cart.slotsReady == true
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.t("storeDelivery.title", "name" to "⁨${group.store.name(app.language)}⁩"),
                    style = inter(18.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() },
                )
                Text(
                    app.t("storeDelivery.done"), style = inter(15.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClose).semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Section(app.t("storeDelivery.typeHeading")) {
                    Radio(choice == "regular", { TruckGlyph(16.dp, Brand.navy) }, app.t("storeDelivery.standard"), standardNote(app, group, store)) {
                        send(StoreDeliveryChange(choice = "regular"))
                    }
                    val fast = store.fast
                    if (fast != null) {
                        val speed = fast.speed?.let { " · " + app.t("speed.$it") }.orEmpty()
                        val price = if (cart.delivery.memberFree) app.t("delivery.fastFreeMember") else app.price(fast.fee)
                        Radio(choice == "fast", { BoltGlyph(16.dp, Brand.navy) }, app.t("storeDelivery.express"), price + speed) {
                            send(StoreDeliveryChange(choice = "fast"))
                        }
                    } else {
                        Text(app.t("storeDelivery.noExpress"), style = inter(12.sp, 400, Brand.muted))
                    }
                }
                Section(app.t("storeDelivery.addressHeading")) {
                    val onMain = door == CartStoreDelivery.Door.Order || (main != null && door == CartStoreDelivery.Door.Saved(main.id))
                    Radio(onMain, { PinGlyph(16.dp, Brand.navy) }, app.t("address.orderAddress"), main?.label) {
                        send(StoreDeliveryChange(door = StoreDeliveryChange.Door.Order))
                    }
                    for (address in others) {
                        Radio(door == CartStoreDelivery.Door.Saved(address.id), { PinGlyph(16.dp, Brand.navy) }, address.label, null) {
                            send(StoreDeliveryChange(door = StoreDeliveryChange.Door.Saved(address.id)))
                        }
                    }
                    if (app.session.user != null) {
                        Text(
                            "+ " + app.t("address.add"), style = inter(13.sp, 700, Brand.navy),
                            modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { onClose(); go.addresses() }
                                .semantics { role = Role.Button }.padding(vertical = 12.dp),
                        )
                    } else {
                        Text(app.t("storeDelivery.signInForAddresses"), style = inter(12.sp, 400, Brand.muted))
                    }
                }
                if (ready) {
                    if (store.days.isEmpty()) {
                        Text(
                            app.t("storeDelivery.noDays"), style = inter(12.sp, 400, Brand.muted),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.ground).padding(12.dp),
                        )
                    } else {
                        Section(app.t("storeDelivery.dayHeading")) {
                            if (store.slotGone && !ahead.setsSlot) Text(app.t("storeDelivery.slotGone"), style = inter(12.sp, 700, Brand.danger))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Chip(day == null, app.t("storeDelivery.anyDay")) {
                                    pickedDay = null
                                    send(StoreDeliveryChange(setsSlot = true, slot = null))
                                }
                                for (entry in store.days) {
                                    Chip(day == entry.date, SlotWords.day(app, entry.date)) {
                                        pickedDay = entry.date
                                        // The time already chosen goes with the new day while that day has it.
                                        val window = slot?.window
                                        if (window != null && window in entry.windows) send(StoreDeliveryChange(setsSlot = true, slot = DeliverySlot(entry.date, window)))
                                    }
                                }
                            }
                        }
                        if (day != null) {
                            val open = store.days.firstOrNull { it.date == day }?.windows.orEmpty()
                            Section(app.t("storeDelivery.timeHeading")) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (window in SlotWords.windows) {
                                        Chip(
                                            slot?.date == day && slot.window == window, app.t("slot.$window"), app.t("slot.${window}Hours"),
                                            enabled = window in open, modifier = Modifier.weight(1f),
                                        ) { send(StoreDeliveryChange(setsSlot = true, slot = DeliverySlot(day, window))) }
                                    }
                                }
                                if (slot?.date != day) Text(app.t("storeDelivery.pickTime"), style = inter(12.sp, 700, Brand.accentInk))
                                Text(app.t("storeDelivery.preferredNote"), style = inter(12.sp, 400, Brand.muted))
                            }
                        }
                    }
                }
            }
            // What this store's delivery comes to, and the day asked for.
            HorizontalDivider(color = Brand.cardLine)
            val fee = group.delivery.sumOf { it.fee.fils }
            val currency = group.delivery.firstOrNull()?.fee?.currencyCode ?: "KWD"
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (fee == 0L) app.t("storeDelivery.free") else app.t("storeDelivery.fee", "fee" to app.price(Money(fee, currency))),
                    style = inter(14.sp, 800, if (fee == 0L) Brand.success else Brand.navy),
                )
                if (slot != null && !store.slotGone) Text(app.t("storeDelivery.preferred", "slot" to SlotWords.slot(app, slot)), style = inter(12.sp, 600, Brand.body))
            }
        }
    }
}

private fun standardNote(app: AppModel, group: BagGroup, store: CartStoreDelivery): String {
    val band = SlotWords.slowest(group.items.map { it.deliverySpeed })?.let { " · " + app.t("speed.$it") }.orEmpty()
    val fee = store.standard.fee ?: return app.t("storeDelivery.free") + band
    val over = store.standard.freeOver ?: return app.price(fee) + band
    return app.price(fee) + " · " + app.t("storeDelivery.freeOver", "amount" to app.price(over)) + band
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = inter(13.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        content()
    }
}

/** One choice of a group: a circle, its picture and name, and a note under it. */
@Composable
private fun Radio(on: Boolean, picture: @Composable () -> Unit, title: String, note: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Brand.tint else Brand.surface)
            .border(1.dp, if (on) Brand.navy else Brand.line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.RadioButton; selected = on }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (on) Brand.navy else Brand.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.navy)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                picture()
                Text(title, style = inter(14.sp, 800, Brand.navy))
            }
            note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(12.sp, 400, Brand.body)) }
        }
    }
}

/** A day or a time of day: navy once chosen, faint where the store does not offer it. */
@Composable
private fun Chip(on: Boolean, title: String, note: String? = null, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 44.dp).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(16.dp))
            .background(if (on) Brand.navyFill else Brand.surface)
            .border(1.dp, if (on) Brand.navy else Brand.line, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button; selected = on; if (!enabled) disabled() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = inter(13.sp, 700, if (on) Color.White else Brand.navy))
        note?.let { Text(it, style = inter(11.sp, 600, if (on) Color.White else Brand.navy)) }
    }
}
