package com.netlet.marketplace.model

/**
 * The home page's front door, the website's `HomeHero` (and the iPhone's), on
 * the owner's word ("I want the banner in the homepage to be the same as the
 * website for iOS and Android"): a large tile showing the shop's story and two
 * small ones, New arrivals and Deals.
 *
 * **Which picture is which tile is its file's name** — the web's `heroLayout`:
 * the small tiles take the pictures named for them (`TILE_FILES`), or the last
 * one not yet used, never the street; the story keeps the rest in the
 * slideshow's order. With fewer than three pictures there are no small tiles.
 */
data class HeroLayout(val story: List<String>, val tiles: List<Tile>) {
    /** A tile, and what it is called (the web's `TILE_LINKS`). */
    enum class Kind(val label: String, val tag: String) {
        DEPARTMENTS("category.all", "departments"),
        NEW_ARRIVALS("footer.newArrivals", "newArrivals"),
        DEALS("nav.deals", "deals"),
    }

    data class Tile(val kind: Kind, val slide: String)

    companion object {
        /** The pictures that stand in the small tiles, by the web's file name. */
        val TILE_FILES = listOf(Kind.NEW_ARRIVALS to "03-one-cart", Kind.DEALS to "04-unboxing")

        fun of(slides: List<String>): HeroLayout {
            if (slides.size < 3) return HeroLayout(slides, emptyList())
            val used = mutableSetOf<String>()
            val tiles = TILE_FILES.mapNotNull { (kind, file) ->
                val chosen = slides.firstOrNull { stem(it) == file && it !in used }
                    ?: slides.asReversed().firstOrNull { it !in used && it != slides[0] }
                chosen?.let { used += it; Tile(kind, it) }
            }
            return HeroLayout(slides.filter { it !in used }, tiles)
        }

        /** A bundled picture's web name: `hero-03-one-cart.webp` is `03-one-cart`. */
        fun stem(file: String): String = file.substringAfterLast('/').substringBeforeLast('.').removePrefix("hero-")

        /**
         * Where a picture's subject sits, as fractions across and down (the
         * web's `object-position`): the street's towers to the road under the
         * van, `50% 34%`; the rest from their middle.
         */
        fun focus(file: String): Pair<Float, Float> = if (stem(file) == "street") 0.5f to 0.34f else 0.5f to 0.5f
    }
}

/** A tile's place in the grid, in dp from the grid's start and top. */
data class HeroFrame(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right get() = x + width
    val bottom get() = y + height
}

/**
 * The grid's geometry, the web's `.hero-grid` at the width it is given: the
 * page's gutter (16, 24 from 640, 32 from 1024 under a 1440 page), the room
 * above and below, the gap between the tiles and each one's shape. On a phone
 * the large tile is the column's width at 16:10 with the small ones a row of
 * two under it, from 640 it is 2:1, and from 1024 the small ones stand beside
 * it at the page's end side, one over the other, the large one two thirds of
 * the column at 19:10. Measured from the start side, so a right-to-left page
 * mirrors it, as the web's grid does.
 */
object HeroGrid {
    enum class Size { PHONE, ROOMY, WIDE }

    fun size(width: Float): Size = when {
        width >= 1024f -> Size.WIDE
        width >= 640f -> Size.ROOMY
        else -> Size.PHONE
    }

    /** The tiles' frames at this width (the large one first) and the grid's height with its room. */
    fun frames(width: Float, count: Int): Pair<List<HeroFrame>, Float> {
        if (count <= 0 || width <= 0f) return emptyList<HeroFrame>() to 0f
        val small = count > 1
        if (size(width) == Size.WIDE) {
            val gutter = 32f
            val top = 24f
            val bottom = 20f
            val gap = 16f
            val inner = minOf(width - gutter * 2, 1440f - gutter * 2)
            val start = (width - inner) / 2
            if (!small) {
                val height = inner / 1.9f
                return listOf(HeroFrame(start, top, inner, height)) to top + height + bottom
            }
            val column = (inner - gap * 2) / 3
            val largeWidth = column * 2 + gap
            val largeHeight = largeWidth / 1.9f
            val smallHeight = (largeHeight - gap) / 2
            val frames = listOf(HeroFrame(start, top, largeWidth, largeHeight)) +
                (0 until count - 1).map { row -> HeroFrame(start + largeWidth + gap, top + row * (smallHeight + gap), column, smallHeight) }
            return frames to top + largeHeight + bottom
        }
        val roomy = size(width) == Size.ROOMY
        val gutter = if (roomy) 24f else 16f
        val top = if (roomy) 20f else 12f
        val bottom = if (roomy) 16f else 12f
        val gap = if (roomy) 12f else 10f
        val inner = width - gutter * 2
        val largeHeight = inner / (if (roomy) 2f else 1.6f)
        val large = HeroFrame(gutter, top, inner, largeHeight)
        if (!small) return listOf(large) to top + largeHeight + bottom
        val across = count - 1
        val smallWidth = (inner - gap * (across - 1)) / across
        val smallHeight = smallWidth / 1.6f
        val frames = listOf(large) + (0 until across).map { index ->
            HeroFrame(gutter + index * (smallWidth + gap), top + largeHeight + gap, smallWidth, smallHeight)
        }
        return frames to top + largeHeight + gap + smallHeight + bottom
    }
}
