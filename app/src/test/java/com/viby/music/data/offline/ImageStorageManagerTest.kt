package com.viby.music.data.offline

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageStorageManagerTest {

    @Test
    fun computeInSampleSize_scalesLargeImagesSafelyWithoutUpscaling() {
        assertEquals(1, ImageStorageManager.computeInSampleSize(800, 800, 1024))
        assertEquals(1, ImageStorageManager.computeInSampleSize(2048, 2048, 1024))
        assertEquals(2, ImageStorageManager.computeInSampleSize(4000, 3000, 1024))
        assertEquals(4, ImageStorageManager.computeInSampleSize(8000, 6000, 1024))
        assertEquals(4, ImageStorageManager.computeInSampleSize(4096, 4096, 512))
        assertEquals(1, ImageStorageManager.computeInSampleSize(0, -10, 512))
    }
}
