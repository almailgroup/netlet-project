package com.netlet.marketplace.model

import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The home page's front door, the website's grid of three tiles
 * (`HomeHero.tsx`), on the owner's word: which picture stands in which tile
 * is the web's `heroLayout` on its own cases, and the geometry is the web's at
 * a phone's width and a wide screen's — the iPhone's `HomeHeroTests`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeHeroTest {
    private val slides = listOf("hero-street.webp", "hero-02-on-the-road.webp", "hero-03-one-cart.webp", "hero-04-unboxing.webp", "hero-05-delivery.webp")

    @Test fun theSmallTilesTakeThePicturesNamedForThemAndTheStoryKeepsTheRest() {
        val layout = HeroLayout.of(slides)
        assertEquals(
            listOf(HeroLayout.Tile(HeroLayout.Kind.NEW_ARRIVALS, "hero-03-one-cart.webp"), HeroLayout.Tile(HeroLayout.Kind.DEALS, "hero-04-unboxing.webp")),
            layout.tiles,
        )
        assertEquals(listOf("hero-street.webp", "hero-02-on-the-road.webp", "hero-05-delivery.webp"), layout.story)
    }

    @Test fun aMissingPictureIsTheLastOneNotUsedNeverTheStreet() {
        val layout = HeroLayout.of(listOf("hero-street.webp", "hero-a.webp", "hero-b.webp", "hero-c.webp"))
        assertEquals(listOf("hero-c.webp", "hero-b.webp"), layout.tiles.map { it.slide })
        assertEquals(listOf("hero-street.webp", "hero-a.webp"), layout.story)
    }

    @Test fun fewerThanThreePicturesAreTheLargeTileAlone() {
        val layout = HeroLayout.of(listOf("hero-street.webp", "hero-a.webp"))
        assertEquals(emptyList<HeroLayout.Tile>(), layout.tiles)
        assertEquals(listOf("hero-street.webp", "hero-a.webp"), layout.story)
    }

    @Test fun theAppsOwnPicturesMakeTheWebsitesGrid() {
        val assets = ApplicationProvider.getApplicationContext<android.content.Context>().assets
        val names = Reference.read(assets).assets.heroSlides
        val layout = HeroLayout.of(names)
        assertEquals(listOf("03-one-cart", "04-unboxing"), layout.tiles.map { HeroLayout.stem(it.slide) })
        assertEquals("street", HeroLayout.stem(layout.story.first()))
        for (name in layout.story + layout.tiles.map { it.slide }) {
            assertTrue("$name is not in the app", assets.list("")!!.contains(name))
        }
    }

    @Test fun theStreetIsFramedOnItsTowersAndItsVan() {
        assertEquals(0.5f to 0.34f, HeroLayout.focus("hero-street.webp"))
        assertEquals(0.5f to 0.5f, HeroLayout.focus("hero-02-on-the-road.webp"))
    }

    /** A phone 390 wide: the page's 16 each side, the large tile at 16:10, the small ones a row of two under it, 10 between. */
    @Test fun aPhonesGridIsTheWebsites() {
        val (frames, height) = HeroGrid.frames(390f, 3)
        assertEquals(HeroFrame(16f, 12f, 358f, 223.75f), frames[0])
        assertEquals(HeroFrame(16f, 245.75f, 174f, 108.75f), frames[1])
        assertEquals(HeroFrame(200f, 245.75f, 174f, 108.75f), frames[2])
        assertEquals(366.5f, height, 0.001f)
    }

    /** From 640 the large tile is 2:1 under a 24 gutter. */
    @Test fun aWiderScreenHasTheWiderLargeTile() {
        val (frames, _) = HeroGrid.frames(800f, 3)
        assertEquals(2f, frames[0].width / frames[0].height, 0.001f)
        assertEquals(24f, frames[0].x)
        assertEquals(frames[0].bottom + 12f, frames[1].y, 0.001f)
    }

    /** From 1024 the small tiles stand beside the large one, one over the other, together its height. */
    @Test fun aWideScreenStandsTheSmallTilesBesideTheLargeOne() {
        val (frames, height) = HeroGrid.frames(1366f, 3)
        val (large, first, second) = frames
        assertEquals(32f, large.x)
        assertEquals(1.9f, large.width / large.height, 0.001f)
        assertEquals(large.right + 16f, first.x, 0.001f)
        assertEquals(large.y, first.y)
        assertEquals(large.bottom, second.bottom, 0.001f)
        assertEquals(first.bottom + 16f, second.y, 0.001f)
        assertEquals(1366f - 32f, first.right, 0.001f)
        assertEquals(large.bottom + 20f, height, 0.001f)
    }

    /** A small tile on a phone holds the picture at half its size; the large one, and the street, whole. */
    @Test fun aTilesPictureIsDecodedOnlyAsLargeAsItNeeds() {
        val small = HeroGrid.frames(390f, 3).first[1]
        val large = HeroGrid.frames(390f, 3).first[0]
        val density = 3f
        assertEquals(2, com.netlet.marketplace.ui.components.coverSample(1600, 900, (small.width * density).toInt(), (small.height * density).toInt()))
        assertEquals(1, com.netlet.marketplace.ui.components.coverSample(1600, 900, (large.width * density).toInt(), (large.height * density).toInt()))
        assertEquals(1, com.netlet.marketplace.ui.components.coverSample(1120, 840, (large.width * density).toInt(), (large.height * density).toInt()))
        assertEquals(4, com.netlet.marketplace.ui.components.coverSample(1600, 900, 300, 160))
        assertEquals(1, com.netlet.marketplace.ui.components.coverSample(0, 0, 300, 160))
    }

    @Test fun oneTileIsTheWholeWidth() {
        assertEquals(listOf(HeroFrame(16f, 12f, 358f, 223.75f)), HeroGrid.frames(390f, 1).first)
    }
}
