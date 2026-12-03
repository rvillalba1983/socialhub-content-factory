package archprobes.application;

import archprobes.domain.UnannotatedPort;

/** Sonda: implementa desde la aplicación una interfaz del dominio sin anotar. */
public class UnannotatedPortImpl implements UnannotatedPort {
    @Override public String value() { return "x"; }
}
