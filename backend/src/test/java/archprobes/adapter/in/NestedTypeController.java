package archprobes.adapter.in;

import archprobes.domain.NestedProbeGateway;

/** Sonda: un controlador que solo toca un tipo anidado de un puerto de salida, sin nombrar el puerto en sí. */
public class NestedTypeController {

    String describe(NestedProbeGateway.Item item) { return item.id(); }
}
