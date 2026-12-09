package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A spreadsheet read on the phone before anything is sent — `bulkUpload.ts`
 * and the iPhone's `UploadPlan`, on the iPhone's own cases.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UploadPlanTest {
    private val reference = Reference.read(ApplicationProvider.getApplicationContext<Context>().assets)
    private val rules = reference.portal.upload
    private fun plan(text: String) = UploadPlan.plan(text, rules, reference.departments)

    @Test fun aSpreadsheetIsReadOnThePhoneFirst() {
        val csv = "﻿Name,Price,Qty,SKU,Description\r\n" +
            "Brass lamp,24.500,12,LAMP-01,\"A warm lamp, for a side table\"\r\n" +
            ",3.000,1,,\r\n" +
            "Kettle,free,1,,\r\n" +
            "Second lamp,20,2,lamp-01,\r\n" +
            "Basmati rice 5kg,4.750,,,\r\n"
        val plan = plan(csv)
        assertEquals(listOf("Brass lamp", "Basmati rice 5kg"), plan.products.map { it.title })
        assertEquals("a quoted comma is part of the field", "A warm lamp, for a side table", plan.products.first().description)
        assertEquals(listOf("bulk.noTitle", "bulk.badPrice", "bulk.duplicateSku"), plan.problems.map { it.reason })
        assertEquals(listOf(3, 4, 5), plan.problems.map { it.line })
        assertEquals("rice is guessed into the grocery department", "Grocery", plan.products.last().category)
        assertTrue(plan.products.last().categoryGuessed)
        assertEquals("an empty stock is none", 0, plan.products.last().stock)
        assertEquals("bulk.missingColumns", plan("title\nOnly a title").problems.first().reason)
        assertFalse(rules.template.isEmpty())
    }

    /** The files `bulkUpload.test.ts` reads as "an awkward file", read the same way on the phone. */
    @Test fun anAwkwardSpreadsheetIsReadAsTheWebsiteReadsIt() {
        // An inch mark nobody quoted no longer swallows every row after it.
        val inches = plan("title,price,stock\nSamsung 27\" monitor,49.900,5\nDesk lamp,12.500,3\nKettle,8.000,2\n")
        assertEquals(emptyList<UploadPlan.Problem>(), inches.problems)
        assertEquals(listOf("Samsung 27\" monitor", "Desk lamp", "Kettle"), inches.products.map { it.title })
        assertEquals(listOf("Lamp", "Warm, brass"), UploadPlan.parseCsv("title,description\nLamp, \"Warm, brass\"")[1])
        // A row keeps the spreadsheet's number after a blank row.
        assertEquals(listOf(UploadPlan.Problem(4, "bulk.badPrice")), plan("title,price\nLamp,12.500\n\nKettle,\n").problems)
        // Semicolons and tabs, and a semicolon inside a comma file's name.
        assertEquals("Warm; brass", plan("title;price;description\nDesk lamp;12.500;\"Warm; brass\"\n").products.first().description)
        assertEquals(3, plan("title\tprice\tstock\nDesk lamp\t12.500\t3\n").products.first().stock)
        assertEquals("Lamp; brass", plan("title,price\nLamp; brass,12.500\n").products.first().title)
        // Digits typed on an Arabic keyboard, and the extended ones.
        val arabic = plan("title,price,compareAtPrice,stock\nمصباح,١٢٫٥٠٠,۱۵٫۰۰۰,٣\n")
        assertEquals("12.500", arabic.products.first().price)
        assertEquals("15.000", arabic.products.first().compareAtPrice)
        assertEquals(3, arabic.products.first().stock)
        // A row over the server's limits is named, not sent.
        val limits = rules.limits
        assertEquals("portal.json carries BULK_LIMITS", 255, limits.title)
        val long = { count: Int -> "x".repeat(count) }
        val big = plan(listOf(
            "title,sku,price,stock,description,imageUrl",
            "${long(limits.title + 1)},,1.000,1,,",
            "Lamp,${long(limits.sku + 1)},1.000,1,,",
            "Lamp 2,,1.000,${limits.stock + 1},,",
            "Lamp 3,,1.000,1,${long(limits.description + 1)},",
            "Lamp 4,,1.000,1,,https://example.test/${long(limits.imageUrl)}",
            "${long(limits.title)},${long(limits.sku)},1.000,${limits.stock},${long(limits.description)},",
        ).joinToString("\n"))
        assertEquals(listOf("bulk.longTitle", "bulk.longSku", "bulk.stockTooHigh", "bulk.longDescription", "bulk.longImage"), big.problems.map { it.reason })
        assertEquals(listOf(2, 3, 4, 5, 6), big.problems.map { it.line })
        assertEquals(listOf(7), big.products.map { it.line })
        val department = plan("title,price,category\nWireless Headphones,10.000,${long(limits.category + 1)}\n")
        assertEquals("Electronics", department.products.first().category)
        assertTrue(department.products.first().categoryGuessed)
    }

    /** The model's departments go only into rows that had none, each tagged as a guess. */
    @Test fun theModelsFilingFillsOnlyWhatWasUnplaced() {
        val read = plan("title,price,category\nZorvex 9,5.000,\nDesk lamp,12.500,Home & kitchen\n")
        assertEquals(null, read.products.first().category)
        val filed = read.filing(mapOf(2 to "Toys & games", 3 to "Electronics"))
        assertEquals("Toys & games", filed.products[0].category)
        assertTrue(filed.products[0].categoryGuessed)
        assertEquals("a department the seller typed stands", "Home & kitchen", filed.products[1].category)
        assertFalse(filed.products[1].categoryGuessed)
    }

    /** A sheet is read as UTF-8 when it is, else as the code page an older Excel saves Arabic in. */
    @Test fun anArabicSheetFromAnOlderExcelIsRead() {
        val typed = "title,price\nمصباح,١٢٫٥٠٠\n"
        assertEquals(typed, com.netlet.marketplace.ui.portal.decodeSheet(typed.toByteArray(Charsets.UTF_8)))
        // The code page has Arabic letters and no Arabic-Indic digits: such a sheet carries Latin ones.
        val text = "title,price\nمصباح,12.500\n"
        val windows = text.toByteArray(java.nio.charset.Charset.forName("windows-1256"))
        assertEquals("Windows-1256 is not UTF-8", text, com.netlet.marketplace.ui.portal.decodeSheet(windows))
        assertEquals("12.500", plan(com.netlet.marketplace.ui.portal.decodeSheet(windows)!!).products.single().price)
    }
}
