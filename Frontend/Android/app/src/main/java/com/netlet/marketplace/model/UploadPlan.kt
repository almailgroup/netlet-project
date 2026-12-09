package com.netlet.marketplace.model

import com.netlet.marketplace.core.Department

/**
 * The spreadsheet import's rules, read from `portal.json` (`bulkUpload.ts`):
 * the columns a header may name each field by, the words that file a row
 * into a department, how many rows a file may make, what one row's cells may
 * hold before the server refuses the file (`BULK_LIMITS`), how many unplaced
 * rows the model files at once, and the template a seller downloads.
 */
data class UploadRules(
    val columns: Map<String, List<String>> = emptyMap(),
    val departmentWords: Map<String, List<String>> = emptyMap(),
    val limit: Int = 1000,
    val limits: Limits = Limits(),
    val categoriseBatch: Int = 100,
    val template: String = "",
) {
    data class Limits(
        val title: Int = 255,
        val sku: Int = 64,
        val description: Int = 20_000,
        val imageUrl: Int = 2000,
        val category: Int = 120,
        val stock: Int = 1_000_000,
    )
}

/**
 * A file read on the phone before anything is sent (`bulkUpload.ts`, the
 * iPhone's `UploadPlan`): the rows that become drafts, each one refused with
 * its line, and how many departments were guessed — the server makes them
 * only when Create is pressed.
 */
data class UploadPlan(val products: List<Row> = emptyList(), val problems: List<Problem> = emptyList()) {
    data class Row(
        val line: Int,
        val title: String,
        val sku: String?,
        val price: String,
        val compareAtPrice: String?,
        val stock: Int,
        val category: String?,
        val categoryGuessed: Boolean,
        val description: String,
        val imageUrl: String?,
    )

    data class Problem(val line: Int, val reason: String)

    val guessed: Int get() = products.count { it.categoryGuessed }

    /** The plan with the model's departments written into the rows it filed, each tagged as a guess like the words' own. */
    fun filing(filed: Map<Int, String>): UploadPlan = copy(products = products.map { row ->
        val department = filed[row.line]
        if (row.category == null && department != null) row.copy(category = department, categoryGuessed = true) else row
    })

    companion object {
        private val AMOUNT = Regex("^\\d{1,9}(\\.\\d{1,3})?$")

        fun isAmount(text: String) = AMOUNT.matches(text)

        /**
         * A figure as a seller may type it: Arabic-Indic digits, and the
         * extended ones a spreadsheet saved on a Persian or Urdu system
         * writes, are digits, and ٫ is the point (the iPhone's `foldDigits`).
         */
        fun figure(text: String): String = text.map {
            when (it) {
                in '٠'..'٩' -> '0' + (it - '٠')
                in '۰'..'۹' -> '0' + (it - '۰')
                '٫' -> '.'
                else -> it
            }
        }.joinToString("")

        /** The file's characters, a byte-order mark dropped and a Windows line end read as one. */
        private fun characters(text: String): String = text.removePrefix("﻿").replace("\r\n", "\n")

        /**
         * Every record of a file, blank ones included, read with one separator.
         * A quote opens a quoted field only where the field starts, after any
         * spaces: one in the middle of a field — `Samsung 27" monitor` — is a
         * quote (`bulkUpload.ts`'s rule; unquoted, it used to swallow every row
         * after it).
         */
        private fun records(body: String, separator: Char, most: Int = Int.MAX_VALUE): List<List<String>> {
            val rows = mutableListOf<List<String>>()
            var row = mutableListOf<String>()
            val field = StringBuilder()
            var quoted = false
            var index = 0
            while (index < body.length && rows.size < most) {
                val character = body[index]
                if (quoted) {
                    if (character != '"') {
                        field.append(character)
                    } else if (index + 1 < body.length && body[index + 1] == '"') {
                        field.append('"')
                        index += 1
                    } else {
                        quoted = false
                    }
                } else if (character == '"' && field.isBlank()) {
                    field.clear()
                    quoted = true
                } else if (character == separator) {
                    row.add(field.toString())
                    field.clear()
                } else if (character == '\n') {
                    row.add(field.toString())
                    rows.add(row)
                    row = mutableListOf()
                    field.clear()
                } else if (character != '\r') {
                    field.append(character)
                }
                index += 1
            }
            if (rows.size < most) {
                row.add(field.toString())
                rows.add(row)
            }
            return rows
        }

        /**
         * The separator the header line uses (`csvSeparator`): whichever splits it
         * into the most columns — a semicolon from Excel on a computer whose list
         * separator is one, a tab from rows copied out of a sheet — else a comma.
         */
        fun separator(text: String): Char {
            val body = characters(text)
            var best = ','
            var most = 0
            for (candidate in listOf(',', ';', '\t')) {
                val count = records(body, candidate, most = 1).firstOrNull()?.size ?: 0
                if (count > most) {
                    best = candidate
                    most = count
                }
            }
            return best
        }

        /** A spreadsheet's rows with the numbers the spreadsheet gives them, blank rows counted and then left out (`readCsv`). */
        fun readCsv(text: String): List<Pair<Int, List<String>>> =
            records(characters(text), separator(text)).mapIndexed { index, cells -> (index + 1) to cells }
                .filter { (_, cells) -> cells.any { it.isNotBlank() } }

        fun parseCsv(text: String): List<List<String>> = readCsv(text).map { it.second }

        /** A department from the words, only ever one the shop carries. */
        fun suggestDepartment(text: String, rules: UploadRules, departments: List<Department>): String? {
            val haystack = " ${text.lowercase()} "
            var best: Pair<String, Int>? = null
            for (department in departments) {
                val score = rules.departmentWords[department.slug].orEmpty().count { haystack.contains(" $it") }
                if (score > 0 && score > (best?.second ?: 0)) best = department.name to score
            }
            return best?.first
        }

        /** The server counts a cell's length in UTF-16 units, as zod does — Kotlin's own length. */
        private fun longer(text: String, limit: Int) = text.length > limit

        fun plan(text: String, rules: UploadRules, departments: List<Department>): UploadPlan {
            val rows = readCsv(text)
            if (rows.size < 2) return UploadPlan(problems = listOf(Problem(1, "bulk.missingColumns")))
            val normalise = { value: String -> value.trim().lowercase().filter { it !in " _-" } }
            val headers = rows[0].second.map(normalise)
            fun column(name: String): Int {
                val aliases = rules.columns[name].orEmpty()
                return headers.indexOfFirst { it in aliases }
            }
            val title = column("title")
            val price = column("price")
            val stock = column("stock")
            val sku = column("sku")
            val compareAt = column("compareAtPrice")
            val category = column("category")
            val description = column("description")
            val image = column("imageUrl")
            if (title < 0 || price < 0) return UploadPlan(problems = listOf(Problem(rows[0].first, "bulk.missingColumns")))
            fun cell(row: List<String>, at: Int) = if (at >= 0 && at < row.size) row[at].trim() else ""
            val limits = rules.limits
            val products = mutableListOf<Row>()
            val problems = mutableListOf<Problem>()
            val seen = mutableSetOf<String>()
            for ((line, row) in rows.drop(1)) {
                fun refuse(reason: String) = problems.add(Problem(line, reason))
                val name = cell(row, title)
                if (name.isEmpty()) { refuse("bulk.noTitle"); continue }
                if (longer(name, limits.title)) { refuse("bulk.longTitle"); continue }
                val amount = figure(cell(row, price))
                if (!isAmount(amount)) { refuse("bulk.badPrice"); continue }
                val stockText = figure(cell(row, stock))
                val units = if (stockText.isEmpty()) 0 else stockText.toIntOrNull()
                if (units == null || units < 0) { refuse("bulk.badStock"); continue }
                if (units > limits.stock) { refuse("bulk.stockTooHigh"); continue }
                val code = cell(row, sku)
                if (longer(code, limits.sku)) { refuse("bulk.longSku"); continue }
                // A file naming one code twice contradicts itself.
                if (code.isNotEmpty() && code.lowercase() in seen) { refuse("bulk.duplicateSku"); continue }
                val about = cell(row, description)
                if (longer(about, limits.description)) { refuse("bulk.longDescription"); continue }
                val photo = cell(row, image)
                if (longer(photo, limits.imageUrl)) { refuse("bulk.longImage"); continue }
                if (code.isNotEmpty()) seen += code.lowercase()
                // A department name too long to be one names nothing, so it is read as none typed.
                val written = cell(row, category)
                val typed = if (longer(written, limits.category)) "" else written
                val guess = if (typed.isEmpty()) suggestDepartment("$name $about", rules, departments) else null
                val was = figure(cell(row, compareAt))
                products += Row(
                    line = line, title = name, sku = code.ifEmpty { null }, price = amount, compareAtPrice = if (isAmount(was)) was else null, stock = units,
                    category = typed.ifEmpty { guess }, categoryGuessed = typed.isEmpty() && guess != null, description = about, imageUrl = photo.ifEmpty { null },
                )
            }
            return UploadPlan(products, problems)
        }
    }
}
