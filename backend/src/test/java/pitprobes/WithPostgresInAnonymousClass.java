package pitprobes;

/** Sonda de PitUnitProfileGuardTest: toca la base de datos solo desde una clase anónima. No es una prueba (sin @Test) y no se ejecuta. */
public class WithPostgresInAnonymousClass {
    Object anonymous = new Object() {
        com.socialhub.platform.postgres.EmbeddedPostgres database;
    };
}
