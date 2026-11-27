package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeRepositoryTest {
    @Test
    fun mapsExtensionsToHomeCategories() {
        assertEquals(HomeCategory.IMAGES, HomeRepository.mapCategory("jpg"))
        assertEquals(HomeCategory.VIDEO, HomeRepository.mapCategory("mp4"))
        assertEquals(HomeCategory.AUDIO, HomeRepository.mapCategory("mp3"))
        assertEquals(HomeCategory.DOCUMENTS, HomeRepository.mapCategory("pdf"))
        assertEquals(HomeCategory.ARCHIVES, HomeRepository.mapCategory("zip"))
        assertEquals(HomeCategory.APPS, HomeRepository.mapCategory("apk"))
        assertNull(HomeRepository.mapCategory("bin"))
    }

    @Test
    fun parsesCategoryRoute() {
        assertEquals(HomeCategory.IMAGES, HomeCategory.fromRoute("home:cat/IMAGES"))
        assertEquals(HomeCategory.RECENT, HomeCategory.fromRoute("home:cat/RECENT"))
        assertNull(HomeCategory.fromRoute("home:"))
    }
}
