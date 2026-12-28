package com.socialhub.brandkit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.brandkit.BrandKits;
import com.socialhub.brandkit.domain.BrandKit;
import com.socialhub.brandkit.domain.ImageArea;
import com.socialhub.brandkit.domain.KitContent;
import com.socialhub.brandkit.domain.KitPiece;
import com.socialhub.brandkit.domain.KitStatus;
import com.socialhub.brandkit.domain.KitTemplate;
import com.socialhub.pieces.ApprovedTemplate;
import com.socialhub.pieces.TemplateChecks;
import com.socialhub.pieces.TemplateZone;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Las plantillas del kit aprobado tal como las ve el módulo de piezas. */
@SuppressWarnings("unchecked")
class ApprovedKitTemplatesUnitTest {

    private final BrandKits kits = mock(BrandKits.class);
    private final ObjectProvider<BrandKits> provider = mock(ObjectProvider.class);
    private final TemplateChecks checks = mock(TemplateChecks.class);
    private final ApprovedKitTemplates templates = new ApprovedKitTemplates(provider, checks);

    private void approved(KitTemplate... list) {
        when(provider.getObject()).thenReturn(kits);
        var kit = new BrandKit(1L, "b", 1, KitStatus.APPROVED, new KitContent(List.of(), null, List.of(list)), "j", null, null,
                Instant.EPOCH, Instant.EPOCH);
        when(kits.approved("b")).thenReturn(Optional.of(kit));
    }

    @Test
    void withoutAnApprovedKitThereAreNoTemplates() {
        when(provider.getObject()).thenReturn(kits);
        when(kits.approved("b")).thenReturn(Optional.empty());
        assertThat(templates.of("b")).isEmpty();
    }

    @Test
    void eachTemplateCarriesItsPieceZoneSizeRatioAndFields() {
        var t = new KitTemplate("cierre-4x5", KitPiece.CIERRE, "Cierre", "<svg/>", new ImageArea(1, 2, 3, 4));
        approved(t);
        when(checks.check("<svg/>")).thenReturn(new TemplateChecks.Report(1080, 1350, List.of("titulo", "texto", "extra"), List.of("marca"), List.of()));
        assertThat(templates.of("b")).containsExactly(new ApprovedTemplate("cierre-4x5", "cierre", "Cierre", "<svg/>",
                new TemplateZone(1, 2, 3, 4), List.of("titulo", "texto"), List.of("extra"), List.of("marca"), "4:5", 1080, 1350));
    }

    @Test
    void aFixedRequiredFieldIsNotRequiredAndAnUnknownRatioIsWrittenAsSize() {
        var t = new KitTemplate("cita", KitPiece.CITA, "Cita", "<svg/>", null);
        approved(t);
        when(checks.check("<svg/>")).thenReturn(new TemplateChecks.Report(1000, 1000, List.of("autor"), List.of("cita"), List.of()));
        var out = templates.of("b").getFirst();
        assertThat(out.image()).isNull();
        assertThat(out.required()).isEmpty();
        assertThat(out.optional()).containsExactly("autor");
        assertThat(out.ratio()).isEqualTo("1000:1000");
    }

    @Test
    void theNineBySixteenRatioIsRecognised() {
        var t = new KitTemplate("h", KitPiece.HISTORIA, "H", "<svg/>", new ImageArea(0, 0, 1, 1));
        approved(t);
        when(checks.check("<svg/>")).thenReturn(new TemplateChecks.Report(1080, 1920, List.of("titulo", "texto", "cta"), List.of(), List.of()));
        assertThat(templates.of("b").getFirst().ratio()).isEqualTo("9:16");
    }
}
