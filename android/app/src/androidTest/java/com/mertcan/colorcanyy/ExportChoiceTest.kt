package com.mertcan.colorcanyy

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.fakeengine.ExportFormat
import com.mertcan.colorcanyy.fakeengine.ExportMetadata
import com.mertcan.colorcanyy.ui.export.ExportChoice
import com.mertcan.colorcanyy.ui.export.ExportSizes
import com.mertcan.colorcanyy.ui.export.SizeOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportChoiceTest {
    private val untouched = ExportChoice()

    @Test
    fun theDefaultsRemoveOnlyTheLocation() {
        val settings = checkNotNull(ExportSizes(6000, null).settings(untouched))
        assertEquals(ExportFormat.JPEG, settings.format)
        assertNull(settings.longEdge)
        assertEquals(ExportMetadata.ALL, settings.metadata)
        assertTrue(settings.removeLocation)
    }

    @Test
    fun sizesThatWouldEnlargeThePhotoAreNotOffered() {
        assertEquals(SizeOption.entries, ExportSizes(6000, null).offered)
        assertEquals(listOf(SizeOption.Full, SizeOption.Small, SizeOption.Custom), ExportSizes(2048, null).offered)
        assertEquals(listOf(SizeOption.Full), ExportSizes(200, null).offered)
    }

    @Test
    fun theLargestSizeThatFitsIsPreselected() {
        val sizes = ExportSizes(6000, 3000)
        assertFalse(sizes.fits(SizeOption.Full))
        assertFalse(sizes.fits(SizeOption.Large))
        assertEquals(SizeOption.Medium, sizes.selected(untouched))
        assertEquals("a size picked before the limit was known", SizeOption.Medium, sizes.selected(untouched.copy(size = SizeOption.Full)))
        assertEquals(SizeOption.Small, sizes.selected(untouched.copy(size = SizeOption.Small)))
    }

    @Test
    fun whenNoReadyMadeSizeFitsCustomStartsAtTheLimit() {
        assertEquals(900u, ExportSizes(6000, 900).settings(untouched)?.longEdge)
        assertEquals(100u, ExportSizes(200, 100).settings(untouched)?.longEdge)
        assertNull(ExportSizes(6000, 0).selected(untouched))
        assertNull(ExportSizes(6000, 0).settings(untouched))
    }

    @Test
    fun aCustomSizeOutsideTheRangeCannotBeExported() {
        val sizes = ExportSizes(6000, 3000)
        fun edge(text: String) = sizes.settings(ExportChoice(size = SizeOption.Custom, customEdge = text))?.longEdge
        assertEquals(256u, edge("256"))
        assertEquals(3000u, edge("3000"))
        for (refused in listOf("", "0", "255", "3001", "999999")) assertNull(refused, edge(refused))
    }

    @Test
    fun noMetadataWinsOverTheOtherSwitches() {
        val sizes = ExportSizes(6000, null)
        assertEquals(ExportMetadata.ALL_EXCEPT_CAMERA, sizes.settings(ExportChoice(removeCamera = true))?.metadata)
        val none = checkNotNull(sizes.settings(ExportChoice(removeLocation = false, removeCamera = true, noMetadata = true)))
        assertEquals(ExportMetadata.NONE, none.metadata)
        assertTrue(none.removeLocation)
    }
}
