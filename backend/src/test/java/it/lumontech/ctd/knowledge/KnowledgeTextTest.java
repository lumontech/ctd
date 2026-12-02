package it.lumontech.ctd.knowledge;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeTextTest {

    @Test
    void extractsWikiLinks() {
        assertThat(KnowledgeService.links("Vedi [[Sede e indirizzi]] e [[Storia|la storia]] e [[Prodotti#denim]]"))
                .containsExactly("Sede e indirizzi", "Storia", "Prodotti");
    }

    @Test
    void speakableRemovesMarkdown() {
        String s = KnowledgeService.speakable("**CTD** è un grossista.\n\n- Vedi [[Storia]]\n- `codice`", 500);
        assertThat(s).doesNotContain("*", "[[", "`").contains("CTD è un grossista", "Vedi Storia");
    }
}
