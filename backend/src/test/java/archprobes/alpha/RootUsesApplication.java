package archprobes.alpha;

import archprobes.alpha.application.Orchestrator;

/** Sonda: la raíz de un módulo que conoce su aplicación. */
public class RootUsesApplication {
    Orchestrator orchestrator = new Orchestrator();
}
