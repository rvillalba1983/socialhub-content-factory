package com.socialhub.publishing.adapter.out.keyfile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.socialhub.platform.AppPaths;
import com.socialhub.platform.SocialHubProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Claves en disco sin Spring: la carpeta de datos es un directorio temporal. */
class FileSecretStoreTest {

    @TempDir
    Path data;

    private FileSecretStore store() {
        return new FileSecretStore(new AppPaths(new SocialHubProperties(data.toString(), null, null, null)));
    }

    private Path secrets() {
        return data.resolve("secretos");
    }

    @Test
    void aMissingKeyIsEmpty() {
        assertThat(store().get("publora")).isEmpty();
    }

    @Test
    void aPutKeyCanBeReadBackAndIsStoredAsAKeyFile() throws IOException {
        FileSecretStore store = store();
        store.put("publora", "clave-secreta");
        assertThat(store.get("publora")).contains("clave-secreta");
        assertThat(Files.readString(secrets().resolve("publora.key"))).isEqualTo("clave-secreta");
    }

    @Test
    void theValueIsStrippedWhenStoredAndWhenRead() throws IOException {
        FileSecretStore store = store();
        store.put("publora", "  clave \n");
        assertThat(Files.readString(secrets().resolve("publora.key"))).isEqualTo("clave");
        Files.writeString(secrets().resolve("publora.key"), "\n  otra\t");
        assertThat(store.get("publora")).contains("otra");
    }

    @Test
    void aKeyFileWithOnlyBlanksIsEmpty() throws IOException {
        Files.createDirectories(secrets());
        Files.writeString(secrets().resolve("publora.key"), " \n\t ");
        assertThat(store().get("publora")).isEmpty();
    }

    @Test
    void aPutReplacesTheOldValue() {
        FileSecretStore store = store();
        store.put("publora", "antigua");
        store.put("publora", "nueva");
        assertThat(store.get("publora")).contains("nueva");
    }

    @Test
    void aLeftoverPartialFileFromAnInterruptedWriteDoesNotGetInTheWay() throws IOException {
        Files.createDirectories(secrets());
        Files.writeString(secrets().resolve(".publora.part"), "restos de una escritura interrumpida");
        FileSecretStore store = store();
        store.put("publora", "buena");
        assertThat(store.get("publora")).contains("buena");
        assertThat(secrets().resolve(".publora.part")).doesNotExist();
    }

    @Test
    void deleteRemovesTheKeyAndDeletingAMissingKeyIsNotAnError() {
        FileSecretStore store = store();
        store.put("publora", "clave");
        store.delete("publora");
        assertThat(store.get("publora")).isEmpty();
        assertThatCode(() -> store.delete("publora")).doesNotThrowAnyException();
    }

    @Test
    void aNameOfFortyLowerCaseCharactersIsAcceptedAndOneOfFortyOneIsNot() {
        FileSecretStore store = store();
        store.put("a".repeat(40), "v");
        assertThat(store.get("a".repeat(40))).contains("v");
        assertThatThrownBy(() -> store.put("a".repeat(41), "v")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNameOutsideLowerCaseLettersDigitsAndHyphensIsRefusedByEveryOperation() {
        FileSecretStore store = store();
        for (String name : List.of("", "Publora", "con espacio", "../fuera", "a/b")) {
            assertThatThrownBy(() -> store.get(name)).as(name).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> store.put(name, "v")).as(name).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> store.delete(name)).as(name).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void aKeyThatIsNotUtf8IsReportedAsAReadError() throws IOException {
        Files.createDirectories(secrets());
        Files.write(secrets().resolve("publora.key"), new byte[] {(byte) 0xff, (byte) 0xfe});
        assertThatThrownBy(() -> store().get("publora"))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("No se puede leer la clave publora");
    }

    @Test
    void aPutThatCannotCreateTheFolderIsReportedAsAWriteError() throws IOException {
        Files.writeString(secrets(), "esto es un archivo, no una carpeta");
        assertThatThrownBy(() -> store().put("publora", "clave"))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("No se puede guardar la clave publora");
    }

    @Test
    void aFailedWriteDoesNotLeaveThePartialValueReadableByOthers() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        // un surrogate suelto no se puede codificar en UTF-8: la escritura falla después de crear el parcial
        assertThatThrownBy(() -> store().put("publora", "\uD800")).isInstanceOf(UncheckedIOException.class);
        Path partial = secrets().resolve(".publora.part");
        // si el parcial queda en disco, tiene que ser solo del propietario
        if (Files.exists(partial)) {
            assertThat(Files.getPosixFilePermissions(partial)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    void onPosixSystemsOnlyTheOwnerCanReadTheFolderAndTheKey() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        store().put("publora", "clave");
        assertThat(Files.getPosixFilePermissions(secrets())).isEqualTo(PosixFilePermissions.fromString("rwx------"));
        assertThat(Files.getPosixFilePermissions(secrets().resolve("publora.key")))
                .isEqualTo(PosixFilePermissions.fromString("rw-------"));
    }

    @Test
    void onSystemsWithAccessListsOnlyTheOwnerCanUseTheFolderAndTheKey() throws IOException {
        // En Windows (sin permisos POSIX): la carpeta y la clave solo se dejan al propietario
        assumeTrue(!FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("acl"));
        store().put("publora", "clave");

        for (Path path : List.of(secrets(), secrets().resolve("publora.key"))) {
            AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class);
            List<AclEntry> entries = view.getAcl();
            assertThat(entries).as(path.toString()).isNotEmpty();
            assertThat(entries).as(path.toString()).allSatisfy(entry -> {
                assertThat(entry.type()).isEqualTo(AclEntryType.ALLOW);
                assertThat(entry.principal()).isEqualTo(view.getOwner());
            });
        }
    }
}
