package com.allniteco.nitelm

import com.allniteco.nitelm.ui.CompanionGroup
import com.allniteco.nitelm.ui.VoiceCompanion
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCompanionTest {
    @Test fun thirtyCompanionsTenPerGroup() {
        assertEquals(30, VoiceCompanion.entries.size)
        CompanionGroup.entries.forEach { group -> assertEquals(10, VoiceCompanion.entries.count { it.group == group }) }
    }

    @Test fun echoIsTheDefaultAndUnknownNamesFallBackToIt() {
        assertEquals(VoiceCompanion.Echo, VoiceCompanion.named(null))
        assertEquals(VoiceCompanion.Echo, VoiceCompanion.named("Orb"))
        assertEquals(VoiceCompanion.Luma, VoiceCompanion.named("Luma"))
    }

    @Test fun tintIsTheBodyUnlessTheBodyIsNeutral() {
        assertEquals(VoiceCompanion.Bloom.body, VoiceCompanion.Bloom.tint) // green, not its yellow flower
        assertEquals(VoiceCompanion.Halo.accent, VoiceCompanion.Halo.tint) // pale cream body, gold accent
        assertEquals(VoiceCompanion.Pebble.accent, VoiceCompanion.Pebble.tint) // grey stone, green moss
    }
}
