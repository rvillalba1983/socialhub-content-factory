package pitprobes;

/** Sonda de PitUnitProfileGuardTest: toca la base de datos solo desde una clase interna. No es una prueba (sin @Test) y no se ejecuta. */
public class WithPostgresInInnerClass {
    static class Inner {
        com.socialhub.platform.postgres.EmbeddedPostgres database;
    }
}
