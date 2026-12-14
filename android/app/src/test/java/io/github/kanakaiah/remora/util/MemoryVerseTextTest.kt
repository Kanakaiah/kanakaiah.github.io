package io.github.kanakaiah.remora.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryVerseTextTest {
    @Test fun removesHeadingsAndKnownPsalmSuperscriptions() {
        assertEquals("The wicked fool says in his heart", memoryVerseText("<b>There Is No One Who Does Good</b><br/>For the choir director. Of David.The wicked fool says in his heart", 19, 1, "LSB"))
        assertEquals("How blessed is he", memoryVerseText("<b>You Forgave the Iniquity of My Sin</b><br/>Of David. A Maskil.How blessed is he", 19, 1, "LSB"))
        assertEquals("In the beginning was the Word.", memoryVerseText("<b>The Deity of Jesus Christ</b><br/>In the beginning was the Word.", 43, 1, "LSB"))
    }
    @Test fun preservesScriptureSentencesAndTranslatorWords() {
        assertEquals("In the beginning. God spoke.", memoryVerseText("In the <i>beginning</i>. God spoke.", 19, 1, "LSB"))
        assertEquals("How blessed is the man!", memoryVerseText("How blessed is the man!<br/>", 19, 2, "LSB"))
    }
}
