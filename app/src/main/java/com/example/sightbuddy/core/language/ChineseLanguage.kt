package com.example.sightbuddy.core.language

import com.example.sightbuddy.R
import com.example.sightbuddy.features.vision.CocoChinese

object ChineseLanguage : LanguagePack {
    override val tag = "zh-CN"
    override val englishName = "Simplified Chinese"
    override val ownName = R.string.language_chinese
    override val name = R.string.language_name_chinese
    override val objects = CocoChinese
    override val ocrScript = OcrScript.CHINESE
    override val readOriginal = setOf("朗读原文", "读原文", "读出原文")
    override val madeUpSpeech = emptySet<String>()
}
