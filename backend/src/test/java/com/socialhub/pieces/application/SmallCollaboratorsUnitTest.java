package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.pieces.ApprovedTemplate;
import com.socialhub.pieces.ApprovedTemplates;
import com.socialhub.pieces.domain.BrandLook;
import com.socialhub.pieces.domain.PromoSpec;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishingQueries;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** Las clases pequeñas de apoyo del generador de piezas: marca, redes y publicaciones del spec. */
class SmallCollaboratorsUnitTest {

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublishingQueries publishing = mock(PublishingQueries.class);

    private static PromoSpec.Piece piece(String name, String publication) {
        return new PromoSpec.Piece("historia", name, null, publication, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private static PromoSpec spec(PromoSpec.Piece... pieces) {
        return new PromoSpec("out", null, null, List.of(pieces));
    }

    @Test
    void setupAsksOnlyForTheDistinctStrippedPublicationsAndMarksTikTokAsVertical() {
        when(promotions.brandOf("p1")).thenReturn("brand-1");
        when(publishing.networks(any())).thenReturn(Map.of("a", PublishingQueries.Network.TIKTOK, "b", PublishingQueries.Network.INSTAGRAM));
        GenerationSetup setup = new GenerationSetups(promotions, publishing)
                .of("p1", spec(piece("1", " a "), piece("2", "a"), piece("3", "b"), piece("4", null), piece("5", "  ")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(publishing).networks(ids.capture());
        assertThat(ids.getValue()).containsExactly("a", "b");
        assertThat(setup.brandId()).isEqualTo("brand-1");
        assertThat(setup.verticalNetwork().test("a")).isTrue();
        assertThat(setup.verticalNetwork().test("b")).isFalse();
        assertThat(setup.verticalNetwork().test("unknown")).isFalse();
    }

    @Test
    void publicationsOfThePromotionPassAndAnUnknownOneNamesThePiece() {
        when(publishing.belongsTo("p1", "ok")).thenReturn(true);
        PiecePublications check = new PiecePublications(publishing);
        check.check("p1", spec(piece("a", null), piece("b", " "), piece("c", " ok ")));
        assertThatThrownBy(() -> check.check("p1", spec(piece("ok-1", "ok"), piece("lost", " zzz "))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Pieza «lost»: la publicación «zzz» no existe en esta promoción");
    }

    @Test
    void theBrandColorIsKeptOnlyWhenItIsSixHexDigits(@TempDir Path material) throws Exception {
        when(promotions.brandOf("p1")).thenReturn("b1");
        when(promotions.brandMaterialFolder("b1")).thenReturn(Optional.of(material.toString()));
        BrandLooks looks = new BrandLooks(promotions);

        when(promotions.colorOf("b1")).thenReturn("#B22222");
        assertThat(looks.of("p1")).isEqualTo(new BrandLook("#B22222", null));
        when(promotions.colorOf("b1")).thenReturn("#b2222f");
        assertThat(looks.of("p1").color()).isEqualTo("#b2222f");
        for (String bad : new String[] {"B22222", "#B2222", "#B222222", "#GGGGGG", "rojo", "#B22222 "}) {
            when(promotions.colorOf("b1")).thenReturn(bad);
            assertThat(looks.of("p1").color()).as(bad).isNull();
        }

        Path cover = Files.writeString(material.resolve("Portada.PNG"), "x");
        when(promotions.colorOf("b1")).thenReturn("#112233");
        assertThat(looks.cover("p1")).contains(cover);
        assertThat(looks.of("p1")).isEqualTo(new BrandLook("#112233", cover));
    }

    @Test
    void withoutAMaterialFolderOrWithAnInvalidOneThereIsNoCover() {
        when(promotions.brandOf("p1")).thenReturn("b1");
        BrandLooks looks = new BrandLooks(promotions);
        when(promotions.brandMaterialFolder("b1")).thenReturn(Optional.empty());
        assertThat(looks.cover("p1")).isEmpty();
        when(promotions.brandMaterialFolder("b1")).thenReturn(Optional.of("a\u0000b"));
        assertThat(looks.cover("p1")).isEmpty();
        when(promotions.colorOf("b1")).thenReturn("#112233");
        assertThat(looks.of("p1")).isEqualTo(new BrandLook("#112233", null));
    }

    @Test
    void findLooksTheTemplateUpByIdInsideTheBrandKit() {
        ApprovedTemplate first = template("cierre-4x5");
        ApprovedTemplate second = template("historia-9x16");
        ApprovedTemplates kit = brand -> brand.equals("b1") ? List.of(first, second) : List.of();
        assertThat(kit.find("b1", "historia-9x16")).containsSame(second);
        assertThat(kit.find("b1", "cierre-4x5")).containsSame(first);
        assertThat(kit.find("b1", "nope")).isEmpty();
        assertThat(kit.find("other", "cierre-4x5")).isEmpty();
    }

    private static ApprovedTemplate template(String id) {
        return new ApprovedTemplate(id, "cierre", id, "<svg/>", null, List.of(), List.of(), List.of(), "4:5", 1080, 1350);
    }
}
