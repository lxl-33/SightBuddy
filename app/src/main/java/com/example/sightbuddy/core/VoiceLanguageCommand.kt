package com.example.sightbuddy.core

import java.util.Locale

/** Match the entire utterance so a question or a negated request cannot change the locale. */
internal object VoiceLanguageCommand {
    private val names = mapOf(
        "en" to listOf("英语", "英文", "英語", "english", "englanti", "englanniksi", "angielski"),
        "zh-CN" to listOf("中文", "汉语", "普通话", "简体中文", "簡體中文", "chinese", "simplified chinese",
            "mandarin", "kiina", "kiinaksi", "chiński"),
        "fi" to listOf("芬兰语", "芬蘭語", "finnish", "suomi", "suomeksi", "fiński"),
        "pl" to listOf("波兰语", "波蘭語", "polish", "polski", "puola", "puolaksi"),
    )
    private val chinese = Regex("""(?:请)?(?:(?:帮我)?(?:把|将)?(?:应用|界面|使用|系统)?(?:的)?(?:语言)?(?:(?:切换|更改|改变|修改|设置)(?:使用)?语言(?:到|成|为)|切换到|切换成|切换为|改成|改为|换成|设为|设置为|变成)|使用|用)?(.+?)(?:吧)?""")
    private val prefixes = listOf(
        "please switch the language to ", "switch the language to ", "change the language to ",
        "change language to ", "set language to ", "set the language to ", "switch to ", "use ",
        "vaihda kieleksi ", "vaihda kieli ", "zmień język na ", "ustaw język na ",
    )

    fun resolve(transcript: String): String? {
        val words = transcript.replace("語言", "语言").replace("切換", "切换").replace("設為", "设为")
            .lowercase(Locale.ROOT).trim().trimEnd('.', '!', '。', '！')
            .trim().replace(Regex("""\s+"""), " ")
        val prefix = prefixes.firstOrNull { words.startsWith(it) }
        val target = if (prefix != null) words.removePrefix(prefix)
            else chinese.matchEntire(words.replace(Regex("""\s+(?=[一-鿿])"""), ""))?.groupValues?.get(1)
        return names.entries.firstOrNull { target in it.value }?.key
    }
}
