package com.netlet.marketplace.net

import com.netlet.marketplace.model.InvoicePage
import com.netlet.marketplace.model.InvoiceRecord
import com.netlet.marketplace.model.VerifiedDocument
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable

/** Invoices and credit notes: one opened by its number, checked by its code, and NetLet's list of them. */
object InvoiceApi {
    @Serializable data class Number(val number: String)
    @Serializable data class Verify(val number: String, val code: String)
    @Serializable data class Query(val page: Int? = null, val query: String? = null)

    /** Answers only the order's shopper and NetLet; any other number reads as not found. */
    val get = Procedure.query("invoices.get", Number.serializer(), InvoiceRecord.serializer())
    /** Public: a wrong code and an unknown number are the same null. */
    val verify = Procedure.query("invoices.verify", Verify.serializer(), VerifiedDocument.serializer().nullable)
    val list = Procedure.query("invoices.list", Query.serializer(), InvoicePage.serializer())
}
