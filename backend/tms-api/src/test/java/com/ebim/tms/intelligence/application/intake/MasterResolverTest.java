package com.ebim.tms.intelligence.application.intake;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MasterResolverTest {

    private final InMemoryIntakeMasters masters = new InMemoryIntakeMasters()
            .origin("CD-LIMA", "Centro de Distribución Lima")
            .destination("T-045", "TOTTUS MEGAPLAZA")
            .destination("T-046", "TOTTUS PUENTE PIEDRA")
            .destination("PV-012", "Plaza Vea Megaplaza")
            .destination("MM-001", "Metro Independencia")
            .material("SKU-100", "Cemento Sol 42.5 kg")
            .material("SKU-200", "Fierro corrugado 1/2");

    private MasterResolver resolver(Set<String> destinationCodes) {
        return new MasterResolver(masters, Set.of(), destinationCodes, Set.of("sku-100"));
    }

    @Test
    @DisplayName("an exact code wins, case-insensitively, with score 1")
    void exactCode() {
        MasterMatch match = resolver(Set.of("t-045")).destination("t-045", "algo distinto");
        assertThat(match.status()).isEqualTo(MasterMatch.Status.RESOLVED);
        assertThat(match.matchedBy()).isEqualTo(MasterMatch.MatchedBy.CODE);
        assertThat(match.code()).isEqualTo("T-045");
        assertThat(match.id()).isEqualTo(masters.destinationCoded("T-045").id());
        assertThat(match.score()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("a name with a typo and different casing resolves to the one clear winner")
    void nameSimilarity() {
        MasterMatch match = resolver(Set.of()).destination("", "Tottus Megaplasa");
        assertThat(match.status()).isEqualTo(MasterMatch.Status.RESOLVED);
        assertThat(match.matchedBy()).isEqualTo(MasterMatch.MatchedBy.NAME);
        assertThat(match.code()).isEqualTo("T-045");
        assertThat(match.score()).isGreaterThanOrEqualTo(MasterResolver.RESOLVE_AT);
    }

    @Test
    @DisplayName("a name several masters share is AMBIGUOUS with ranked candidates")
    void ambiguous() {
        MasterMatch match = resolver(Set.of()).destination("", "Megaplaza");
        assertThat(match.status()).isEqualTo(MasterMatch.Status.AMBIGUOUS);
        assertThat(match.candidates()).extracting(MasterMatch.Candidate::code)
                .contains("T-045", "PV-012");
        assertThat(match.id()).isNull();
    }

    @Test
    @DisplayName("a name nothing resembles - or an unknown code - is UNKNOWN, never a guess")
    void unknown() {
        assertThat(resolver(Set.of()).destination("", "Wong Benavides").status())
                .isEqualTo(MasterMatch.Status.UNKNOWN);
        MasterMatch code = resolver(Set.of("X-999")).destination("X-999", "");
        assertThat(code.status()).isEqualTo(MasterMatch.Status.UNKNOWN);
        assertThat(code.query()).isEqualTo("X-999");
    }

    @Test
    @DisplayName("no origin in the text: the company's only origin; several -> pick one of them")
    void defaultOrigin() {
        MasterMatch only = resolver(Set.of()).origin("", "");
        assertThat(only.status()).isEqualTo(MasterMatch.Status.RESOLVED);
        assertThat(only.matchedBy()).isEqualTo(MasterMatch.MatchedBy.ONLY_ONE);
        assertThat(only.code()).isEqualTo("CD-LIMA");

        masters.origin("CD-ARQ", "CD Arequipa");
        MasterMatch two = resolver(Set.of()).origin(null, null);
        assertThat(two.status()).isEqualTo(MasterMatch.Status.AMBIGUOUS);
        assertThat(two.candidates()).hasSize(2);
    }

    @Test
    @DisplayName("materials: exact code, then description similarity")
    void materials() {
        MasterResolver resolver = resolver(Set.of());
        assertThat(resolver.material("sku-100", "").code()).isEqualTo("SKU-100");
        MasterMatch byName = resolver.material("", "fierro corrugado 1/2");
        assertThat(byName.status()).isEqualTo(MasterMatch.Status.RESOLVED);
        assertThat(byName.code()).isEqualTo("SKU-200");
        assertThat(resolver.material("ZZ-1", "Pintura látex").status()).isEqualTo(MasterMatch.Status.UNKNOWN);
    }

    @Test
    @DisplayName("normalisation drops accents, punctuation and legal suffixes")
    void normalisation() {
        assertThat(TextSimilarity.normalize("  Distribución   Ñaña S.A.C. ")).isEqualTo("distribucion nana s a c");
        assertThat(TextSimilarity.tokens("Tienda Metro S.A.C.")).containsExactly("metro");
        assertThat(TextSimilarity.score("METRO INDEPENDENCIA", "Metro Independencia")).isEqualTo(1.0);
    }
}
