package com.tensei.freetube

import androidx.media3.decoder.flac.FlacLibrary
import androidx.media3.extractor.DefaultExtractorsFactory
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeFlacTest {
    @Test fun bundledDecoderLoadsAndExtractorIsSelected() {
        assertTrue("flacJNI could not be loaded", FlacLibrary.isAvailable())
        val extractors = DefaultExtractorsFactory().createExtractors()
        assertTrue(extractors.any { it.javaClass.name == "androidx.media3.decoder.flac.FlacExtractor" })
    }
}
