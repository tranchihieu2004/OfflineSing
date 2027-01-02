package com.tranchihieu.offlinesing.core.playback

import com.tranchihieu.offlinesing.separation.Model
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceOrderTest {
    @Test
    fun asksForTheModelFirstThenTheHeaviest() {
        assertEquals(
            listOf(Model.MDX_VOC_FT, Model.ROFORMER, Model.MDX_9482, Model.SPLEETER),
            voiceOrder(Model.MDX_VOC_FT),
        )
    }

    @Test
    fun eachModelAppearsOnceWhateverIsAsked() {
        for (model in Model.entries) {
            val order = voiceOrder(model)
            assertEquals(model, order.first())
            assertEquals(Model.entries.size, order.distinct().size)
        }
    }
}
