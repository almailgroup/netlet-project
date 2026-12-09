package com.netlet.marketplace.net

import com.netlet.marketplace.model.AdBooked
import com.netlet.marketplace.model.AdBooking
import com.netlet.marketplace.model.AdQuote
import com.netlet.marketplace.model.BannerReviewed
import com.netlet.marketplace.model.FulfilmentPage
import com.netlet.marketplace.model.PlacementCalendar
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Paid placements (`ads.*`), the iPhone's procedures in `PortalWarehouse.swift`. */
object PlacementsApi {
    @Serializable data class BookingPage(val page: Int = 1, val waiting: Boolean? = null)
    @Serializable data class Ask(val productId: Int, val slot: String, val startsOn: String, val days: Int)
    @Serializable data class CalendarAsk(val productId: Int, val slot: String)
    @Serializable data class Banner(val mediaId: String, val headline: String, val headlineAr: String? = null)
    @Serializable data class Book(val productId: Int, val slot: String, val startsOn: String, val days: Int, val banner: Banner? = null)
    @Serializable data class Id(val id: Int)
    @Serializable data class Decision(val id: Int, val decision: String, val note: String? = null)

    val list = Procedure.query("ads.list", BookingPage.serializer(), FulfilmentPage.serializer(AdBooking.serializer()))
    val quote = Procedure.query("ads.quote", Ask.serializer(), AdQuote.serializer())
    val calendar = Procedure.query("ads.calendar", CalendarAsk.serializer(), PlacementCalendar.serializer())
    val book = Procedure.mutation("ads.book", Book.serializer(), AdBooked.serializer())
    val cancel = Procedure.mutation("ads.cancel", Id.serializer(), JsonElement.serializer())
    val reviewBanner = Procedure.mutation("ads.reviewBanner", Decision.serializer(), BannerReviewed.serializer())
}
