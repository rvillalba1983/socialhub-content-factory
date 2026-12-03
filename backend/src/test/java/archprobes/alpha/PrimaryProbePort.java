package archprobes.alpha;

/** Sonda: un puerto primario en la raíz del módulo. */
@org.jmolecules.architecture.hexagonal.PrimaryPort
public interface PrimaryProbePort {
    String run();
}
