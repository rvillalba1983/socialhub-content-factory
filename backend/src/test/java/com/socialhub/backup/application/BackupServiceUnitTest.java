package com.socialhub.backup.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.socialhub.armory.ArmoryRegistry;
import com.socialhub.backup.Backups;
import com.socialhub.backup.domain.BackupFile;
import com.socialhub.backup.domain.BackupKind;
import com.socialhub.backup.domain.BackupName;
import com.socialhub.backup.domain.BackupStore;
import com.socialhub.backup.domain.BackupWriter;
import com.socialhub.backup.domain.DatabaseArchive;
import com.socialhub.backup.domain.SettingsRepository;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.AppPaths;
import com.socialhub.platform.DomainException;
import com.socialhub.platform.NotFoundException;
import com.socialhub.platform.SocialHubProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Las copias de seguridad: carpetas, rotación, copia diaria y restauración, con una réplica del almacén que escribe en disco y sin Spring. */
class BackupServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String TODAY_NAME = "socialhub-2026-12-01-100000-manual.zip";

    @TempDir Path root;
    private Path local;
    private final Map<String, String> settingValues = new HashMap<>();
    private final ArmoryRegistry armory = mock(ArmoryRegistry.class);
    private final List<Path> restored = new ArrayList<>();
    private RuntimeException restoreFails;
    private String haltedDuringRestore;
    private RuntimeException exportFails;
    private BackupService service;

    private final SettingsRepository settings = new SettingsRepository() {
        @Override public Optional<String> get(String key) { return Optional.ofNullable(settingValues.get(key)); }
        @Override public void put(String key, String value) { settingValues.put(key, value); }
        @Override public void delete(String key) { settingValues.remove(key); }
    };

    private final BackupStore store = new BackupStore() {
        @Override
        public List<BackupFile> list(Path folder, boolean isLocal) {
            if (!Files.isDirectory(folder)) return List.of();
            try (Stream<Path> files = Files.list(folder)) {
                return files.filter(Files::isRegularFile).flatMap(p -> BackupName.parse(p.getFileName().toString())
                        .map(n -> new BackupFile(p.getFileName().toString(), n.createdAt(), size(p), n.kind(), isLocal)).stream()).toList();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void write(Path folder, String name, BackupWriter writer) {
            if (exportFails != null) throw exportFails;
            try {
                Files.createDirectories(folder);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                writer.writeTo(out);
                Files.write(folder.resolve(name), out.toByteArray());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void delete(Path folder, String name) {
            try {
                Files.delete(folder.resolve(name));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    };

    private final DatabaseArchive archive = new DatabaseArchive() {
        @Override public void export(OutputStream out) throws IOException { out.write("datos".getBytes()); }
        @Override public void restore(Path zip) {
            haltedDuringRestore = AppModeHolder.haltedReason();
            if (restoreFails != null) throw restoreFails;
            restored.add(zip);
        }
    };

    private static long size(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void setUp() {
        Path data = root.resolve("datos");
        local = data.resolve("copias");
        service = new BackupService(store, archive, settings, armory, Clock.fixed(NOW, ZoneOffset.UTC),
                new AppPaths(new SocialHubProperties(data.toString(), null, null, null)));
    }

    @AfterEach
    void resume() {
        AppModeHolder.resume();
    }

    private Path chosen() throws IOException {
        Path chosen = Files.createDirectories(root.resolve("drive"));
        service.chooseFolder(chosen.toString());
        return chosen;
    }

    private void seed(Path folder, String name) throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(name), "x");
    }

    private static String name(int day, BackupKind kind) {
        return new BackupName(LocalDateTime.of(2026, 11, day, 9, 0, 0), kind).value();
    }

    private void armoryReported(String status, String note) {
        verify(armory, org.mockito.Mockito.atLeastOnce()).registerService("copias", "Copias de seguridad", BackupService.ARMORY_DESCRIPTION, status, note,
                List.of("Copias de seguridad"));
    }

    // ------------------------------------------------------------- carpetas

    @Test
    void withoutAChosenFolderEverythingIsLocal() {
        assertThat(service.hasChosenFolder()).isFalse();
        assertThat(service.folders()).isEqualTo(new Backups.Folders(null, false, local));
        assertThat(service.folders().target()).isEqualTo(local);
    }

    @Test
    void choosingAFolderStoresItsNormalizedAbsolutePathAndReportsOk() throws Exception {
        Path drive = Files.createDirectories(root.resolve("drive"));
        Backups.Folders folders = service.chooseFolder("  " + root + "/drive/../drive  ");
        assertThat(settingValues).containsEntry(SettingsRepository.BACKUP_FOLDER, drive.toString());
        assertThat(service.hasChosenFolder()).isTrue();
        assertThat(folders).isEqualTo(new Backups.Folders(drive, true, local));
        assertThat(folders.target()).isEqualTo(drive);
        armoryReported("OK", "En " + drive);
    }

    @Test
    void anInvalidOrMissingFolderIsRejectedAndNothingIsStored() {
        assertThatThrownBy(() -> service.chooseFolder("a\u0000b")).isInstanceOf(DomainException.class)
                .hasMessage("La carpeta no es válida: a\u0000b");
        Path missing = root.resolve("no-existe");
        assertThatThrownBy(() -> service.chooseFolder(missing.toString())).isInstanceOf(DomainException.class)
                .hasMessage("La carpeta no existe: " + missing);
        assertThat(settingValues).isEmpty();
        verify(armory, never()).registerService(any(), any(), any(), any(), any(), any());
    }

    @Test
    void anEmptyTextRemovesTheChosenFolderAndWarnsThatCopiesStayHere() throws Exception {
        chosen();
        assertThat(service.chooseFolder("   ")).isEqualTo(new Backups.Folders(null, false, local));
        assertThat(settingValues).isEmpty();
        armoryReported("BLOCKED", "Las copias se guardan solo en este ordenador (" + local + "). Elige una carpeta de Drive en «Copias».");
        service.chooseFolder(null);
        assertThat(settingValues).isEmpty();
    }

    @Test
    void aChosenFolderThatDisappearedFallsBackToLocalWithAWarning() throws Exception {
        Path drive = chosen();
        Files.delete(drive);
        assertThat(service.folders()).isEqualTo(new Backups.Folders(drive, false, local));
        assertThat(service.folders().target()).isEqualTo(local);
        service.create(BackupKind.MANUAL);
        assertThat(local.resolve(TODAY_NAME)).isRegularFile();
        armoryReported("BLOCKED", "La carpeta de copias no está disponible (" + drive
                + "); se guardan en este ordenador. ¿Está abierto Google Drive?");
    }

    // ------------------------------------------------------------- listar

    @Test
    void listMergesBothFoldersNewestFirstAndMarksTheLocalOnes() throws Exception {
        Path drive = chosen();
        seed(local, name(3, BackupKind.DAILY));
        seed(drive, name(5, BackupKind.MANUAL));
        seed(drive, name(1, BackupKind.DAILY));
        seed(drive, "otro-archivo.zip");
        List<BackupFile> all = service.list();
        assertThat(all).extracting(BackupFile::name).containsExactly(name(5, BackupKind.MANUAL), name(3, BackupKind.DAILY), name(1, BackupKind.DAILY));
        assertThat(all).extracting(BackupFile::local).containsExactly(false, true, false);
    }

    @Test
    void listDoesNotRepeatTheLocalFolderWhenItIsTheChosenOneNorReadAnUnavailableOne() throws Exception {
        seed(local, name(3, BackupKind.DAILY));
        settingValues.put(SettingsRepository.BACKUP_FOLDER, local.toString());
        assertThat(service.list()).hasSize(1);
        Path gone = root.resolve("desaparecida");
        settingValues.put(SettingsRepository.BACKUP_FOLDER, gone.toString());
        assertThat(service.list()).hasSize(1);
    }

    // ------------------------------------------------------------- crear

    @Test
    void creatingWritesTheNamedCopyInTheChosenFolderAndReportsOk() throws Exception {
        Path drive = chosen();
        BackupFile file = service.create(BackupKind.MANUAL);
        assertThat(file.name()).isEqualTo(TODAY_NAME);
        assertThat(file.local()).isFalse();
        assertThat(file.kind()).isEqualTo(BackupKind.MANUAL);
        assertThat(file.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 1, 10, 0, 0));
        assertThat(file.sizeBytes()).isEqualTo(5);
        assertThat(drive.resolve(TODAY_NAME)).hasContent("datos");
        armoryReported("OK", "En " + drive);
    }

    @Test
    void creatingLocallyMarksTheCopyAsLocal() {
        assertThat(service.create(BackupKind.DAILY).local()).isTrue();
        assertThat(local.resolve("socialhub-2026-12-01-100000-diaria.zip")).isRegularFile();
    }

    @Test
    void onlyTheFourteenNewestCopiesOfThatFolderAreKept() throws Exception {
        for (int day = 1; day <= 14; day++) seed(local, name(day, BackupKind.DAILY));
        Path other = Files.createDirectories(root.resolve("otra"));
        seed(other, name(1, BackupKind.DAILY));
        service.create(BackupKind.MANUAL);
        assertThat(store.list(local, true)).hasSize(14).extracting(BackupFile::name)
                .contains(TODAY_NAME).doesNotContain(name(1, BackupKind.DAILY)).contains(name(2, BackupKind.DAILY));
        assertThat(other.resolve(name(1, BackupKind.DAILY))).exists();
    }

    @Test
    void aFailureWhileWritingIsReportedAndRethrown() {
        exportFails = new IllegalStateException("disco lleno");
        assertThatThrownBy(() -> service.create(BackupKind.MANUAL)).isSameAs(exportFails);
        armoryReported("BLOCKED", "No se pudo hacer la copia: disco lleno");
    }

    @Test
    void aFailingArmoryDoesNotBreakTheCopy() {
        doThrow(new IllegalStateException("armería caída")).when(armory).registerService(any(), any(), any(), any(), any(), any());
        assertThat(service.create(BackupKind.MANUAL).name()).isEqualTo(TODAY_NAME);
    }

    // ------------------------------------------------------------- diaria

    @Test
    void theDailyCopyIsMadeOnlyWhenThereIsNoneFromToday() throws Exception {
        seed(local, name(30, BackupKind.DAILY));
        Optional<BackupFile> made = service.dailyIfNeeded();
        assertThat(made).hasValueSatisfying(f -> assertThat(f.kind()).isEqualTo(BackupKind.DAILY));
        assertThat(service.dailyIfNeeded()).isEmpty();
        assertThat(store.list(local, true)).hasSize(2);
    }

    @Test
    void anyKindOfCopyFromTodayInAnyFolderCountsAsTheDailyOne() throws Exception {
        Path drive = chosen();
        seed(drive, TODAY_NAME);
        assertThat(service.dailyIfNeeded()).isEmpty();
    }

    @Test
    void nothingIsCopiedWhileHalted() {
        AppModeHolder.halt("parado");
        assertThat(service.dailyIfNeeded()).isEmpty();
        assertThat(local).doesNotExist();
    }

    // ------------------------------------------------------------- restaurar

    @Test
    void restoringNeedsTheExactNameAsConfirmation() throws Exception {
        String copy = name(3, BackupKind.DAILY);
        seed(local, copy);
        assertThatThrownBy(() -> service.restore(copy, "otra")).isInstanceOf(DomainException.class)
                .hasMessage("Para restaurar, escribe exactamente el nombre de la copia: " + copy);
        assertThatThrownBy(() -> service.restore(copy, null)).isInstanceOf(DomainException.class);
        assertThat(restored).isEmpty();
    }

    @Test
    void restoringMakesASafetyCopyRestoresAndHaltsTheApp() throws Exception {
        String copy = name(3, BackupKind.DAILY);
        seed(local, copy);
        Backups.Restored result = service.restore(copy, "  " + copy + " ");
        assertThat(restored).containsExactly(local.resolve(copy));
        assertThat(haltedDuringRestore).isEqualTo("Restaurando la copia " + copy + "…");
        assertThat(result.restored()).isEqualTo(copy);
        assertThat(result.safetyBackup()).isEqualTo("socialhub-2026-12-01-100000-antes-de-restaurar.zip");
        assertThat(local.resolve(result.safetyBackup())).isRegularFile();
        String reason = "Se ha restaurado la copia " + copy + ". Cierra SocialHub y vuelve a abrirlo para seguir.";
        assertThat(result.haltedReason()).isEqualTo(reason);
        assertThat(AppModeHolder.haltedReason()).isEqualTo(reason);
    }

    @Test
    void theChosenFolderIsSearchedBeforeTheLocalOne() throws Exception {
        Path drive = chosen();
        String copy = name(3, BackupKind.DAILY);
        seed(drive, copy);
        seed(local, copy);
        service.restore(copy, copy);
        assertThat(restored).containsExactly(drive.resolve(copy));
        Files.delete(drive.resolve(copy));
        AppModeHolder.resume();
        service.restore(copy, copy);
        assertThat(restored).last().isEqualTo(local.resolve(copy));
    }

    @Test
    void anUnknownOrBadlyNamedCopyIsNotFound() {
        assertThatThrownBy(() -> service.restore("mala.zip", "mala.zip")).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la copia mala.zip");
        String missing = name(3, BackupKind.DAILY);
        assertThatThrownBy(() -> service.restore(missing, missing)).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la copia " + missing);
        assertThat(restored).isEmpty();
        assertThat(local).doesNotExist();
    }

    @Test
    void aFailedRestoreLeavesTheAppRunningAndRethrows() throws Exception {
        String copy = name(3, BackupKind.DAILY);
        seed(local, copy);
        restoreFails = new IllegalStateException("zip roto");
        assertThatThrownBy(() -> service.restore(copy, copy)).isSameAs(restoreFails);
        assertThat(AppModeHolder.haltedReason()).isNull();
        assertThat(store.list(local, true)).extracting(BackupFile::kind).contains(BackupKind.BEFORE_RESTORE);
    }

    @Test
    void restoringIsRefusedWhileHalted() throws Exception {
        String copy = name(3, BackupKind.DAILY);
        seed(local, copy);
        AppModeHolder.halt("parado por otra cosa");
        assertThatThrownBy(() -> service.restore(copy, copy)).isInstanceOf(DomainException.class)
                .hasMessage("SocialHub está parado: parado por otra cosa");
        assertThat(restored).isEmpty();
        verify(armory, never()).registerService(eq("copias"), any(), any(), any(), any(), any());
    }

    @Test
    void theLockIsReleasedAfterEachOperationEvenForAnotherThread() throws Exception {
        String copy = name(3, BackupKind.DAILY);
        seed(local, copy);
        service.create(BackupKind.MANUAL);
        service.restore(copy, copy);
        AppModeHolder.resume();
        java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
        Thread other = new Thread(() -> {
            try {
                service.create(BackupKind.DAILY);
                service.restore(copy, copy);
            } catch (Throwable e) {
                failure.set(e);
            }
        });
        other.start();
        other.join(5000);
        if (other.isAlive()) other.interrupt();
        assertThat(other.isAlive()).as("el otro hilo se quedó esperando el candado").isFalse();
        assertThat(failure.get()).isNull();
    }
}
