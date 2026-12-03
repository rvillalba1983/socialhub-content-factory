package archprobes.adapter.in;

import archprobes.domain.ProbeRepository;

/** Sonda: un adaptador de entrada atiende un puerto de salida del dominio. */
public class SecondaryImplInInbound implements ProbeRepository {
    @Override public String find(String id) { return id; }
}
