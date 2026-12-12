package com.github.anrimian.musicplayer.data.listening

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class AppInformationRepositoryTest {
    @Test fun previewOnCurrentBaseDoesNotOfferTheSameReleaseAsAnUpgrade() {
        assertEquals(ReleaseStatus("v1.5.0", false), releaseStatus("1.5.0-astra.1", "v1.5.0"))
        assertFalse(releaseStatus("1.5.0", "v1.4.9").newer)
    }

    @Test fun versionComponentsAreComparedNumerically() {
        assertTrue(releaseStatus("1.5.9-astra.1", "v1.5.10").newer)
        assertTrue(releaseStatus("1.5.0", "2.0.0").newer)
        assertFalse(releaseStatus("1.10.0", "v1.9.4").newer)
    }

    @Test fun unknownTagsAreNeverPresentedAsAValidUpgrade() {
        for (tag in listOf("", "v1", "v2.0.-1", "v2.0.0-rc.1", "v1.0.1.2")) {
            assertThrows(IllegalArgumentException::class.java) { releaseStatus("1.5.0", tag) }
        }
    }
}
