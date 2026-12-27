package com.socialhub.platform.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationFailedEvent;
import org.springframework.boot.context.event.ApplicationPreparedEvent;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.event.ApplicationStartingEvent;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;

/** Las fases del arranque que se apuntan en arranque.log (sin arrancar Spring: los eventos se construyen a mano). */
class StartupPhasesUnitTest {

    private final StartupPhases phases = new StartupPhases();
    private final SpringApplication application = new SpringApplication();
    private final ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);

    @AfterEach
    void close() {
        StartupLog.reset();
    }

    private String log(Path dir) throws IOException {
        return Files.readString(dir.resolve("logs").resolve(StartupLog.FILE_NAME));
    }

    @Test
    void eachPhaseIsWrittenWithItsText(@TempDir Path dir) throws IOException {
        StartupLog.init(dir.resolve("logs"), false);
        phases.onApplicationEvent(new ApplicationStartingEvent(null, application, new String[0]));
        phases.onApplicationEvent(new ApplicationPreparedEvent(application, new String[0], context));
        WebServer server = mock(WebServer.class);
        when(server.getPort()).thenReturn(8765);
        WebServerInitializedEvent web = mock(WebServerInitializedEvent.class);
        when(web.getWebServer()).thenReturn(server);
        phases.onApplicationEvent(web);
        phases.onApplicationEvent(new ApplicationReadyEvent(application, new String[0], context, null));
        phases.onApplicationEvent(new ApplicationFailedEvent(application, new String[0], context, new IllegalStateException("boom")));
        phases.onApplicationEvent(new ContextRefreshedEvent(context));
        String text = log(dir);
        assertThat(text).contains("[arranque] Spring arrancando", "[arranque] Configuración leída; se crean las piezas de la aplicación",
                "[arranque] Servidor web en el puerto 8765", "[arranque] SocialHub listo",
                "[ERROR] El arranque ha fallado", "IllegalStateException: boom");
        assertThat(text.lines().filter(l -> l.contains("[arranque]")).count()).isEqualTo(4);
    }

    @Test
    void theVersionComesFromTheBuildInfo() {
        org.junit.jupiter.api.Assumptions.assumeTrue(StartupPhases.class.getResource("/META-INF/build-info.properties") != null,
                "sin build-info.properties (no se compiló con Maven)");
        assertThat(StartupPhases.version()).matches("\\S+ \\(commit \\S+\\)").doesNotContain("desconocida");
    }
}
