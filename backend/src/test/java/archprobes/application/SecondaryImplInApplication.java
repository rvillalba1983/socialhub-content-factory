package archprobes.application;

import archprobes.domain.ProbeRepository;

/** Sonda: la aplicación implementa un puerto de salida del dominio en vez de un adaptador de salida. */
public class SecondaryImplInApplication implements ProbeRepository {
    @Override public String find(String id) { return id; }
}
