package com.socialhub.drive.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.armory.ArmoryRegistry;
import com.socialhub.promotion.PromotionQueries;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Las comprobaciones periódicas de Drive y de los latidos: qué se registra y cuándo, sin Spring. */
class DriveChecksUnitTest {

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ArmoryRegistry armory = mock(ArmoryRegistry.class);
    @TempDir Path root;

    // ------------------------------------------------------------- Drive

    @Test
    void withoutFoldersDriveIsIdle() {
        assertThat(DriveCheckService.evaluate(Set.of())).isEqualTo(new DriveCheckService.Result("IDLE", "Sin carpetas configuradas"));
    }

    @Test
    void existingFoldersAreOkAndTheNoteCountsThem() throws Exception {
        Path a = Files.createDirectory(root.resolve("a"));
        Path b = Files.createDirectory(root.resolve("b"));
        assertThat(DriveCheckService.evaluate(Set.of(a.toString()))).isEqualTo(new DriveCheckService.Result("OK", "1 carpeta accesible"));
        assertThat(DriveCheckService.evaluate(new LinkedHashSet<>(List.of(a.toString(), b.toString()))))
                .isEqualTo(new DriveCheckService.Result("OK", "2 carpetas accesibles"));
    }

    @Test
    void missingFoldersBlockAndTheNoteListsAtMostThree() throws Exception {
        Path ok = Files.createDirectory(root.resolve("ok"));
        Set<String> one = new LinkedHashSet<>(List.of(ok.toString(), root.resolve("falta").toString()));
        assertThat(DriveCheckService.evaluate(one)).isEqualTo(new DriveCheckService.Result("BLOCKED",
                "No disponible: " + root.resolve("falta") + ". ¿Está abierto Google Drive para ordenador?"));
        Set<String> three = new LinkedHashSet<>();
        for (int i = 1; i <= 3; i++) three.add(root.resolve("m" + i).toString());
        assertThat(DriveCheckService.evaluate(three).note()).startsWith("No disponibles (3): ").doesNotContain("…")
                .contains(root.resolve("m1") + " · " + root.resolve("m2") + " · " + root.resolve("m3") + ".");
        three.add(root.resolve("m4").toString());
        assertThat(DriveCheckService.evaluate(three).note()).startsWith("No disponibles (4): ")
                .contains(root.resolve("m3") + "…").doesNotContain("m4");
    }

    @Test
    void anInvalidPathCountsAsMissingAndAFileIsNotAFolder() throws Exception {
        Path file = Files.writeString(root.resolve("archivo"), "x");
        assertThat(DriveCheckService.evaluate(Set.of("a\u0000b")).status()).isEqualTo("BLOCKED");
        assertThat(DriveCheckService.evaluate(Set.of(file.toString())).status()).isEqualTo("BLOCKED");
    }

    @Test
    void theArmoryIsOnlyTouchedWhenTheResultChanges() throws Exception {
        DriveCheckService service = new DriveCheckService(promotions, armory);
        Path a = Files.createDirectory(root.resolve("a"));
        when(promotions.allFolders()).thenReturn(List.of(a.toString(), a.toString()));
        service.check();
        service.check();
        verify(armory, times(1)).registerService(eq("google-drive"), eq("Google Drive (carpetas)"), any(), eq("OK"),
                eq("1 carpeta accesible"), eq(List.of("Leer material", "Guardar piezas", "Encargos")));
        Files.delete(a);
        service.check();
        verify(armory).registerService(eq("google-drive"), any(), any(), eq("BLOCKED"), any(), anyList());
        verify(armory, times(2)).registerService(any(), any(), any(), any(), any(), anyList());
    }

    @Test
    void aFailureWhileCheckingDoesNotEscape() {
        when(promotions.allFolders()).thenThrow(new IllegalStateException("sin base de datos"));
        new DriveCheckService(promotions, armory).check();
        verify(armory, never()).registerService(any(), any(), any(), any(), any(), anyList());
    }

    // ------------------------------------------------------------- latidos

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private final Clock clock = Clock.fixed(NOW, java.time.ZoneOffset.UTC);

    private LatidoCheckService latidos() {
        return new LatidoCheckService(promotions, armory, clock);
    }

    @Test
    void workFoldersAreTheGeneratedOneTheInfoOneAndTheThreeOrderSubfolders() {
        when(promotions.brandIds()).thenReturn(List.of("b1", "b2"));
        when(promotions.brandGeneratedFolder("b1")).thenReturn(Optional.of(root.resolve("gen1").toString()));
        when(promotions.brandMaterialFolder("b1")).thenReturn(Optional.of(root.resolve("mat1").toString()));
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(root.resolve("enc1").toString()));
        when(promotions.brandGeneratedFolder("b2")).thenReturn(Optional.empty());
        when(promotions.brandMaterialFolder("b2")).thenReturn(Optional.of("a\u0000b"));
        when(promotions.brandOrdersFolder("b2")).thenReturn(Optional.of(root.resolve("enc1").toString()));
        assertThat(latidos().workFolders()).containsExactly(root.resolve("gen1"), root.resolve("mat1").resolve("info"),
                root.resolve("enc1").resolve("para-claude"), root.resolve("enc1").resolve("de-claude"),
                root.resolve("enc1").resolve("para-claude-pc"));
    }

    private void heartbeat(Path folder, Instant when) throws Exception {
        Files.createDirectories(folder);
        Path file = Files.writeString(folder.resolve("latido.txt"), "x");
        Files.setLastModifiedTime(file, FileTime.from(when));
    }

    @Test
    void checkRegistersOnlyWhenTheResultChanges() throws Exception {
        Path folder = root.resolve("gen");
        when(promotions.brandIds()).thenReturn(List.of("b1"));
        when(promotions.brandGeneratedFolder("b1")).thenReturn(Optional.of(folder.toString()));
        when(promotions.brandMaterialFolder("b1")).thenReturn(Optional.empty());
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.empty());
        LatidoCheckService service = latidos();
        service.check();
        verify(armory).registerService(eq("latidos"), eq("Latidos de las carpetas"), any(), eq("BLOCKED"), any(), eq(List.of()));
        service.check();
        verify(armory, times(1)).registerService(any(), any(), any(), any(), any(), anyList());
        heartbeat(folder, NOW);
        service.check();
        verify(armory).registerService(eq("latidos"), any(), any(), eq("OK"), eq("Latido de hoy en 1 carpeta"), eq(List.of()));
        verify(armory, times(2)).registerService(any(), any(), any(), any(), any(), anyList());
    }

    @Test
    void theDayIsTheMadridOneNotTheUtcOne() throws Exception {
        // 23:30 UTC del 30 es ya el 1 de diciembre en Madrid: un latido escrito a las 22:30 UTC del 30 es «de otro día»
        Clock lateUtc = Clock.fixed(Instant.parse("2026-11-30T23:30:00Z"), java.time.ZoneOffset.UTC);
        Path folder = root.resolve("gen");
        heartbeat(folder, Instant.parse("2026-11-30T22:30:00Z"));
        when(promotions.brandIds()).thenReturn(List.of("b1"));
        when(promotions.brandGeneratedFolder("b1")).thenReturn(Optional.of(folder.toString()));
        when(promotions.brandMaterialFolder("b1")).thenReturn(Optional.empty());
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.empty());
        new LatidoCheckService(promotions, armory, lateUtc).check();
        verify(armory).registerService(any(), any(), any(), eq("BLOCKED"), org.mockito.ArgumentMatchers.contains("latido de otro día"), anyList());
        assertThat(LatidoCheckService.problemOf(folder, LocalDate.of(2026, 11, 30))).isNull();
    }

    @Test
    void aFailureWhileCheckingLatidosDoesNotEscape() {
        when(promotions.brandIds()).thenThrow(new IllegalStateException("sin base de datos"));
        latidos().check();
        verify(armory, never()).registerService(any(), any(), any(), any(), any(), anyList());
    }

    @Test
    void theNoteListsAtMostThreeProblemsWithAnEllipsis() {
        List<Path> folders = new ArrayList<>();
        for (int i = 1; i <= 4; i++) folders.add(root.resolve("f" + i));
        LatidoCheckService.Result four = LatidoCheckService.evaluate(folders, LocalDate.of(2026, 11, 30));
        assertThat(four.note()).startsWith("Sin latido de hoy en 4 carpetas: ").endsWith("…").doesNotContain("f4");
        assertThat(LatidoCheckService.evaluate(folders.subList(0, 3), LocalDate.of(2026, 11, 30)).note()).doesNotContain("…");
        assertThat(LatidoCheckService.evaluate(folders.subList(0, 1), LocalDate.of(2026, 11, 30)).note()).startsWith("Sin latido de hoy en 1 carpeta: ");
    }
}
