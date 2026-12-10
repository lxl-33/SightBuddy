package com.example.sightbuddy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceLanguageCommandTest {
    @Test fun recognisesSupportedChanges() {
        mapOf("请把使用语言改成英语。" to "en", "切换语言到中文" to "zh-CN",
            "把语言改成英文" to "en", "把语言改成中文。" to "zh-CN", "把語言改成中文" to "zh-CN",
            "Switch to Finnish." to "fi", "zmień język na angielski" to "en",
            "vaihda kieleksi puola" to "pl", "波兰语" to "pl").forEach { (command, tag) ->
            assertEquals(command, tag, VoiceLanguageCommand.resolve(command))
        }
    }

    @Test fun ignoresNegationAmbiguityAndUnsupportedLanguages() {
        for (command in listOf("不要切换到英语", "英语还是中文", "switch to Spanish", "don't use English", "")) {
            assertNull(command, VoiceLanguageCommand.resolve(command))
        }
    }
}
