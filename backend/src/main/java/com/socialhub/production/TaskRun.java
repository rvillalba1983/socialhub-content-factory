package com.socialhub.production;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Lo que el ejecutor sabe de la tarea y cómo informa de su avance. */
public interface TaskRun {
    String taskId();

    @Nullable String promotionId();

    List<String> inputs();

    /** Línea del registro de ejecución, visible en el historial de la tarea. */
    void log(String message);

    /** Avance de 0 a 100. */
    void progress(double percent);
}
