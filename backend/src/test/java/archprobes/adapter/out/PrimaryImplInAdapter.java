package archprobes.adapter.out;

import archprobes.alpha.PrimaryProbePort;

/** Sonda: un adaptador implementa un puerto primario, que es de la aplicación. */
public class PrimaryImplInAdapter implements PrimaryProbePort {
    @Override public String run() { return "x"; }
}
