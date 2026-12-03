package archprobes.domain;

/** Sonda: un puerto de salida que declara un tipo anidado (lo que el dominio debería tener como tipo propio). */
@org.jmolecules.architecture.hexagonal.SecondaryPort
public interface NestedProbeGateway {

    record Item(String id) {}

    Item find(String id);
}
