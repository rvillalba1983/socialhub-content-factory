package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.socialhub.platform.DomainException;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Motor de publicación de extremo a extremo con un reloj que se adelanta a mano: Publer con encargos en
 * {@code para-claude-pc}, comprobación, reintentos, LEEME para publicar a mano, duplicados y cancelación.
 */
@SpringBootTest(properties = {
        "socialhub.data-dir=target/it/${random.uuid}",
        "socialhub.postgres.port=0",
        "socialhub.postgres.runtime-dir=target/pg-runtime",
        "socialhub.demo.simulate=false",
        "socialhub.engine.poll-millis=200",
        "socialhub.engine.initial-delay-millis=200",
        "socialhub.ai.initial-delay-millis=300",
        "socialhub.ai.dispatch-millis=300",
        "socialhub.ai.read-millis=300",
        "socialhub.ai.auto-initial-delay-millis=3600000",
        "socialhub.publishing.initial-delay-millis=3600000"
})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PublishingEngineTest {

    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Reloj de la prueba: empieza ahora y se adelanta a mano. */
    static final MovableClock CLOCK = new MovableClock();
    static final LocalDate DAY = LocalDate.now(MADRID).plusDays(10);

    @TempDir static Path drive;
    static Path orders;
    static Path approved;
    static Path story;

    @Autowired MockMvc mvc;
    /** Estas pruebas se escribieron con el margen de 6 horas de antes del ajuste: lo fijan para conservar sus horarios. */
    @Autowired com.socialhub.settings.PublishSettings margin;
    @org.junit.jupiter.api.BeforeEach void sixHourMargin() { margin.update(360, 360); }
    @org.junit.jupiter.api.AfterEach void defaultMargin() { margin.update(com.socialhub.settings.PublishSettings.DEFAULT_MINUTES, com.socialhub.settings.PublishSettings.TIKTOK_DEFAULT_MINUTES); }
    @Autowired PublishingEngine engine;
    @Autowired PublicationMetrics metrics;
    private final JsonMapper json = JsonMapper.builder().build();

    @TestConfiguration
    static class Config {
        @Bean @Primary Clock movableClock() { return CLOCK; }
    }

    @BeforeAll
    static void folders() throws Exception {
        orders = Files.createDirectories(drive.resolve("DeLito/encargos"));
        approved = Files.createDirectories(drive.resolve("DeLito/aprobados"));
        BufferedImage image = new BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(178, 34, 34));
        g.fillRect(0, 0, 1080, 1920);
        g.dispose();
        story = approved.resolve("historia.jpg");
        ImageIO.write(image, "jpg", story.toFile());
    }

    @Test
    @Order(1)
    void setup() throws Exception {
        write(post("/api/brands"), "{\"name\":\"El DeLito\",\"handle\":\"@elde_lito\",\"color\":\"#D23A2E\"}");
        write(post("/api/promotions"), """
                {"brand_id":"el-delito","name":"Poemario","starts_on":"%s","ends_on":"%s","status":"ACTIVE"}"""
                .formatted(LocalDate.now(MADRID), DAY.plusDays(30))).andExpect(status().isCreated());
        write(put("/api/brands/el-delito/folders"), """
                {"items":[{"role":"ORDERS","location":%s},{"role":"APPROVED","location":%s}]}"""
                .formatted(q(orders), q(approved))).andExpect(status().isOk());
        // Publer: sin la cuenta de la marca en esa red no se crea el encargo (lo prueba PublerAccountTest)
        write(put("/api/brands/el-delito/publer-accounts"), "{\"items\":[{\"platform\":\"INSTAGRAM\",\"account_name\":\"El DeLito\"}]}")
                .andExpect(status().isOk());
        // El límite diario no frena los encargos de publicación
        write(put("/api/ai/settings"), "{\"daily_limit\":1,\"models\":[]}").andExpect(status().isOk());
        // Al guardar la promoción se pidió ya la primera semana de propuestas (un encargo normal, que sí cuenta para el
        // límite). Se espera a que salga para que lo que se mida después sea solo lo de publicación.
        long deadline = System.currentTimeMillis() + 5_000;
        while (get("/api/ai/settings").get("used_today").asLong() == 0 && System.currentTimeMillis() < deadline) Thread.sleep(100);
        usedBeforePublishing = get("/api/ai/settings").get("used_today").asLong();
    }

    /** Encargos normales ya gastados hoy antes de publicar (las propuestas de la primera semana, pedidas al guardar). */
    static long usedBeforePublishing;

    @Test
    @Order(2)
    void publerSchedulesItAndTheCheckConfirmsIt() throws Exception {
        String id = approvedStory("09:00");
        Instant at = DAY.atTime(9, 0).atZone(MADRID).toInstant();

        // No se puede encargar a mano
        write(post("/api/promotions/poemario/ai-orders"),
                "{\"type\":\"PUBLER_SCHEDULE\",\"goal\":\"x\",\"inputs\":[\"" + id + "\"]}").andExpect(status().isBadRequest());

        schedule(id);
        JsonNode job = job(id);
        assertThat(job.get("status").asString()).isEqualTo("WORKING");
        assertThat(job.get("route").asString()).isEqualTo("Publer");
        String task = job.get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "encargo enviado");

        // Va a para-claude-pc, con la hora límite 8 h antes y lo que hace falta para programarla
        JsonNode request = pcRequest(task);
        assertThat(request.get("type").asString()).isEqualTo("socialhub.publer-schedule");
        assertThat(Instant.parse(request.get("deadline").asString())).isEqualTo(at.minus(Duration.ofHours(8)));
        assertThat(request.get("inputs").get("publication").get("scheduled_at").asString()).isEqualTo(at.toString());
        assertThat(request.get("inputs").get("publer_account").asString()).isEqualTo("El DeLito");
        assertThat(request.get("inputs").get("how").toString()).contains("en la cuenta «El DeLito» de Publer");
        assertThat(request.get("inputs").get("publication").get("files").get(0).asString()).isEqualTo(story.toRealPath().toString());
        assertThat(Files.exists(orders.resolve("para-claude"))
                ? list(orders.resolve("para-claude")).stream().noneMatch(p -> p.getFileName().toString().startsWith(task)) : true)
                .isTrue();
        // Los encargos de publicación (en el PC) no cuentan para el límite diario
        assertThat(get("/api/ai/settings").get("used_today").asLong()).isEqualTo(usedBeforePublishing);

        // Quedó a otra hora: no vale
        result(task, completed(task, "{\"scheduled\":true,\"scheduled_for\":\"%s\"}".formatted(at.plusSeconds(3600))));
        waitFor(() -> "FAILED".equals(task(task).get("status").asString()), "hora equivocada");
        assertThat(task(task).get("error").asString()).contains("otra hora");
        // … y se sigue: Publora y la API oficial no están configuradas, así que reintento en una hora
        job = job(id);
        assertThat(job.get("status").asString()).isEqualTo("RETRY_WAIT");
        assertThat(job.get("log").toString()).contains("Publora: no configurada").contains("API oficial: no configurada");

        CLOCK.forward(Duration.ofMinutes(61));
        assertThat(engine.tick()).isEqualTo(1);
        String retry = job(id).get("task_id").asString();
        assertThat(retry).isNotEqualTo(task);
        waitFor(() -> "WAITING".equals(task(retry).get("status").asString()), "segundo encargo");
        result(retry, completed(retry, "{\"scheduled\":true,\"scheduled_for\":\"%s\",\"publer_id\":\"p-77\"}"
                .formatted(DAY.atTime(9, 0).atZone(MADRID).toOffsetDateTime())));
        waitFor(() -> "SCHEDULED".equals(job(id).get("status").asString()), "programada en Publer");
        assertThat(job(id).get("external_id").asString()).isEqualTo("p-77");
        assertThat(task(retry).get("result").asString()).startsWith("Programada en Publer");

        // A la hora pasa a «Publicando»; 15 minutos después se encarga la comprobación
        CLOCK.set(at.plusSeconds(60));
        engine.tick();
        assertThat(publication(id).get("status").asString()).isEqualTo("PUBLISHING");
        CLOCK.set(at.plus(Duration.ofMinutes(16)));
        engine.tick();
        job = job(id);
        assertThat(job.get("status").asString()).isEqualTo("CHECKING");
        String check = job.get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(check).get("status").asString()), "comprobación enviada");
        assertThat(pcRequest(check).get("type").asString()).isEqualTo("socialhub.publish-check");
        assertThat(pcRequest(check).get("inputs").get("external_id").asString()).isEqualTo("p-77");

        // Sin enlace ni identificador no se da por publicada
        result(check, completed(check, "{\"published\":true}"));
        waitFor(() -> "FAILED".equals(task(check).get("status").asString()), "sin prueba");
        assertThat(publication(id).get("status").asString()).isEqualTo("PUBLISH_ERROR");
        assertThat(alerts()).anyMatch(a -> a.get("target_type").asString().equals("PUBLICATION")
                && a.get("target_id").asString().equals(id) && a.get("kind").asString().equals("FAILED"));
    }

    @Test
    @Order(3)
    void confirmedWithTheLink() throws Exception {
        CLOCK.reset();
        String id = approvedStory("10:00");
        Instant at = DAY.atTime(10, 0).atZone(MADRID).toInstant();
        schedule(id);
        String task = job(id).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "encargo enviado");
        result(task, completed(task, "{\"scheduled\":true,\"scheduled_for\":\"%s\"}".formatted(at)));
        waitFor(() -> "SCHEDULED".equals(job(id).get("status").asString()), "programada");

        CLOCK.set(at.plus(Duration.ofMinutes(20)));
        engine.tick();
        String check = job(id).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(check).get("status").asString()), "comprobación enviada");
        result(check, completed(check, "{\"published\":true,\"url\":\"https://www.instagram.com/stories/elde_lito/1\"}"));
        waitFor(() -> "PUBLISHED".equals(publication(id).get("status").asString()), "publicada");
        assertThat(job(id).get("url").asString()).isEqualTo("https://www.instagram.com/stories/elde_lito/1");
        assertThat(publication(id).get("confirmation").asString()).contains("instagram.com");
    }

    @Test
    @Order(4)
    void withoutTimeItGoesManualAndALateResultIsAPossibleDuplicate() throws Exception {
        CLOCK.reset();
        String id = approvedStory("11:00");
        Instant at = DAY.atTime(11, 0).atZone(MADRID).toInstant();
        schedule(id);
        String task = job(id).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "encargo enviado");

        // Claude no lo hace: 7 h antes se deja de esperar y no da tiempo a reintentar sin bajar de 6 h
        CLOCK.set(at.minus(Duration.ofHours(7)));
        engine.tick();
        JsonNode job = job(id);
        assertThat(job.get("status").asString()).isEqualTo("MANUAL");
        Path leeme = Path.of(job.get("manual_file").asString());
        // Rutas reales: en Windows y macOS la carpeta temporal tiene dos nombres (RUNNER~1, /private/var…)
        assertThat(Files.isSameFile(leeme.getParent(), approved)).isTrue();
        assertThat(Files.readString(leeme)).contains("PUBLICAR A MANO").contains(story.toRealPath().toString())
                .contains("no lo hizo a tiempo");
        assertThat(publication(id).get("flag").asString()).startsWith("Publicación manual con LEEME");
        assertThat(alerts()).anyMatch(a -> a.get("target_id").asString().equals(id) && a.get("kind").asString().equals("BLOCKED"));

        // El resultado llega tarde: puede haber un duplicado en Publer
        result(task, completed(task, "{\"scheduled\":true,\"scheduled_for\":\"%s\"}".formatted(at)));
        waitFor(() -> "COMPLETED".equals(task(task).get("status").asString()), "resultado tardío");
        assertThat(publication(id).get("flag").asString()).startsWith("Posible duplicado");
        assertThat(job(id).get("status").asString()).isEqualTo("MANUAL");

        // A mano se comprueba 2 h después de la hora; si no aparece, error
        CLOCK.set(at.plus(Duration.ofMinutes(30)));
        engine.tick();
        assertThat(job(id).get("status").asString()).isEqualTo("MANUAL");
        assertThat(publication(id).get("status").asString()).isEqualTo("PUBLISHING");
        CLOCK.set(at.plus(Duration.ofHours(2)).plusSeconds(60));
        engine.tick();
        String check = job(id).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(check).get("status").asString()), "comprobación enviada");
        result(check, completed(check, "{\"published\":false,\"note\":\"No está en el perfil\"}"));
        waitFor(() -> "PUBLISH_ERROR".equals(publication(id).get("status").asString()), "no aparece");
        assertThat(job(id).get("last_error").asString()).isEqualTo("No está en el perfil");
    }

    @Test
    @Order(5)
    void leavingScheduledStopsItAndWarnsIfPublerHasIt() throws Exception {
        CLOCK.reset();
        String id = approvedStory("12:00");
        Instant at = DAY.atTime(12, 0).atZone(MADRID).toInstant();
        schedule(id);
        String task = job(id).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "encargo enviado");
        result(task, completed(task, "{\"scheduled\":true,\"scheduled_for\":\"%s\"}".formatted(at)));
        waitFor(() -> "SCHEDULED".equals(job(id).get("status").asString()), "programada");

        // Programada no se edita: ni datos ni archivos
        write(put("/api/publications/" + id), """
                {"platform":"INSTAGRAM","type":"Historia","title":"Otra","scheduled_on":"%s","scheduled_time":"12:00"}"""
                .formatted(DAY)).andExpect(status().isConflict());
        write(delete("/api/publications/" + id + "/files").param("path", story.toString()), "").andExpect(status().isConflict());

        write(post("/api/publications/" + id + "/status-changes"), "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
        assertThat(job(id).get("status").asString()).isEqualTo("CANCELLED");
        // Estaba en Publer: SocialHub pide a Claude que la borre allí (decisión 66) y mientras tanto lo dice
        assertThat(publication(id).get("flag").asString()).isEqualTo("Pendiente de borrar en Publer");

        write(delete("/api/publications/" + id + "/flag"), "").andExpect(status().isNoContent());
        JsonNode cleared = publication(id);
        assertThat(!cleared.has("flag") || cleared.get("flag").isNull()).isTrue();
        assertThat(alerts()).noneMatch(a -> a.get("target_id").asString().equals(id));

        // Al reloj no le toca nada con una cancelada
        CLOCK.set(at.plusSeconds(3600));
        engine.tick();
        assertThat(publication(id).get("status").asString()).isEqualTo("APPROVED");
    }

    @Test
    @Order(6)
    void aWeekLaterItsMetricsAreRead() throws Exception {
        String id = DAY + "-instagram-2"; // la publicada en confirmedWithTheLink
        Instant at = DAY.atTime(10, 0).atZone(MADRID).toInstant();
        assertThat(publication(id).get("status").asString()).isEqualTo("PUBLISHED");
        CLOCK.set(at.plus(Duration.ofDays(6)));
        assertThat(metrics.requestDue()).isZero();
        CLOCK.set(at.plus(Duration.ofDays(7)).plus(Duration.ofHours(1)));
        assertThat(metrics.requestDue()).isEqualTo(1);
        assertThat(metrics.requestDue()).isZero(); // una sola vez
        JsonNode m = get("/api/publications/" + id + "/metrics");
        assertThat(m.get("status").asString()).isEqualTo("REQUESTED");
        String taskId = metricsOrder(null);
        JsonNode request = pcRequest(taskId);
        assertThat(request.get("inputs").get("publications").get(0).get("url").asString()).contains("instagram.com");

        // Una cifra negativa no vale; null es «sin dato»
        result(taskId, completed(taskId, "{\"metrics\":[{\"publication_id\":\"" + id + "\",\"likes\":-3}]}"));
        waitFor(() -> "FAILED".equals(task(taskId).get("status").asString()), "cifra no válida");
        assertThat(get("/api/publications/" + id + "/metrics").get("status").asString()).isEqualTo("FAILED");

        // Al día siguiente se vuelve a pedir
        CLOCK.set(at.plus(Duration.ofDays(8)).plus(Duration.ofHours(2)));
        assertThat(metrics.requestDue()).isEqualTo(1);
        String second = metricsOrder(taskId);
        waitFor(() -> "WAITING".equals(task(second).get("status").asString()), "segundo encargo");
        result(second, completed(second, "{\"metrics\":[{\"publication_id\":\"" + id
                + "\",\"views\":null,\"reach\":812,\"likes\":64,\"comments\":5,\"saves\":9,\"shares\":3,\"note\":\"Historia: sin reproducciones\"}],\"summary\":\"ok\"}"));
        waitFor(() -> "DONE".equals(get("/api/publications/" + id + "/metrics").get("status").asString()), "métricas guardadas");
        m = get("/api/publications/" + id + "/metrics");
        assertThat(m.get("reach").asLong()).isEqualTo(812);
        assertThat(m.get("likes").asLong()).isEqualTo(64);
        assertThat(m.get("attempts").asInt()).isEqualTo(2);
        assertThat(m.has("views") && !m.get("views").isNull()).isFalse();
        CLOCK.reset();
    }

    // ---------------------------------------------------------------- «Cancelar en Publer» (decisión 66)

    @Test
    @Order(7)
    void cancellingWhatWasScheduledInPublerAsksClaudeToDeleteItAndEachResultLeavesItsMark() throws Exception {
        CLOCK.reset();
        // Estos encargos sí cuentan en el límite diario (no son automáticos): se sube para que salgan
        write(put("/api/ai/settings"), "{\"daily_limit\":50,\"models\":[]}").andExpect(status().isOk());
        String deleted = scheduledInPubler("13:00");
        String missing = scheduledInPubler("14:00");
        String published = scheduledInPubler("15:00");
        String failed = scheduledInPubler("16:00");
        for (String id : List.of(deleted, missing, published, failed)) cancel(id);

        // Cada una deja UN encargo, con la cuenta, la hora y el texto para buscarla, y mientras no vuelva dice que está pendiente
        for (String id : List.of(deleted, missing, published, failed)) {
            assertThat(publication(id).get("flag").asString()).isEqualTo("Pendiente de borrar en Publer");
            assertThat(cancelOrders(id)).hasSize(1);
        }
        String task = cancelOrders(deleted).getFirst();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "encargo de cancelación enviado");
        JsonNode request = pcRequest(task);
        assertThat(request.get("type").asString()).isEqualTo("socialhub.publer-cancel");
        JsonNode inputs = request.get("inputs");
        assertThat(inputs.get("publer_account").asString()).isEqualTo("El DeLito");
        assertThat(inputs.get("publication").get("id").asString()).isEqualTo(deleted);
        assertThat(inputs.get("publication").get("scheduled_at").asString()).isEqualTo(DAY.atTime(13, 0).atZone(MADRID).toInstant().toString());
        assertThat(inputs.get("search").get("account").asString()).isEqualTo("El DeLito");
        assertThat(inputs.get("how").toString()).contains("BORRA solo esa entrada");
        assertThat(request.get("rules").toString()).contains("SOLO la entrada indicada");

        // Borrada: «Cancelada en Publer» y ya no queda el aviso de borrarla a mano
        result(task, completed(task, "{\"deleted\":true,\"found\":true,\"published\":false,\"summary\":\"Borrada\"}"));
        waitFor(() -> "COMPLETED".equals(task(task).get("status").asString()), "borrada");
        assertThat(publication(deleted).get("flag").asString()).isEqualTo("Cancelada en Publer");
        assertThat(alerts()).noneMatch(a -> a.get("target_id").asString().equals(deleted));

        // No aparece: se revisa a mano
        String t2 = cancelOrders(missing).getFirst();
        waitFor(() -> "WAITING".equals(task(t2).get("status").asString()), "segundo encargo enviado");
        result(t2, completed(t2, "{\"deleted\":false,\"found\":false,\"published\":false,\"summary\":\"No está\"}"));
        waitFor(() -> "COMPLETED".equals(task(t2).get("status").asString()), "no encontrada");
        assertThat(publication(missing).get("flag").asString()).isEqualTo("No aparece en Publer; revísalo a mano");
        assertThat(alerts()).anyMatch(a -> a.get("target_id").asString().equals(missing));

        // Ya publicada (Claude pide ayuda y no la borra): se mantiene «bórrala allí a mano», con el motivo
        String t3 = cancelOrders(published).getFirst();
        waitFor(() -> "WAITING".equals(task(t3).get("status").asString()), "tercer encargo enviado");
        result(t3, """
                {"contract":"socialhub.task-result","version":1,"taskId":"%s","status":"needs_human","error":"Ya está publicada en Publer",
                 "outputs":{"deleted":false,"found":true,"published":true,"summary":"salió"},
                 "agent":{"runtime":"tarea programada en el PC","model":"sonnet"}}""".formatted(t3));
        waitFor(() -> publication(published).get("flag").asString("").contains("Ya está publicada en Publer"), "publicada");
        assertThat(publication(published).get("flag").asString()).startsWith("Estaba programada en Publer: bórrala allí a mano");
        assertThat(alerts()).anyMatch(a -> a.get("target_id").asString().equals(published));

        // Falla: lo mismo, con su motivo
        String t4 = cancelOrders(failed).getFirst();
        waitFor(() -> "WAITING".equals(task(t4).get("status").asString()), "cuarto encargo enviado");
        result(t4, """
                {"contract":"socialhub.task-result","version":1,"taskId":"%s","status":"failed","error":"Publer no responde","outputs":{},
                 "agent":{"runtime":"tarea programada en el PC","model":"sonnet"}}""".formatted(t4));
        waitFor(() -> publication(failed).get("flag").asString("").contains("Publer no responde"), "fallida");
        assertThat(publication(failed).get("flag").asString()).startsWith("Estaba programada en Publer: bórrala allí a mano");
    }

    @Test
    @Order(8)
    void nothingIsAskedOfClaudeForWhatWasNeverScheduledInPubler() throws Exception {
        CLOCK.reset();
        // Aprobada y nunca programada: cancelarla no toca nada
        String approvedOnly = approvedStory("17:00");
        cancel(approvedOnly);
        assertThat(cancelOrders(approvedOnly)).isEmpty();
        assertThat(publication(approvedOnly).path("flag").isNull() || !publication(approvedOnly).has("flag")).isTrue();

        // Programada, pero con el encargo «Programar en Publer» aún sin resultado: se retira ese encargo y no hay nada que borrar
        String waiting = approvedStory("18:00");
        schedule(waiting);
        write(post("/api/publications/" + waiting + "/status-changes"), "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
        assertThat(cancelOrders(waiting)).isEmpty();
        assertThat(publication(waiting).path("flag").isNull() || !publication(waiting).has("flag")).isTrue();

        // Un solo encargo vivo por publicación: sacarla dos veces de «Programada» (con una reprogramación en medio) no deja dos
        String again = scheduledInPubler("19:00");
        write(post("/api/publications/" + again + "/status-changes"), "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
        assertThat(cancelOrders(again)).hasSize(1);
        String first = cancelOrders(again).getFirst();
        waitFor(() -> "WAITING".equals(task(first).get("status").asString()), "primer encargo enviado");
        // Reprogramar mientras el borrado anterior sigue abierto: la nueva programación espera (decisión 78)
        schedule(again);
        assertThat(job(again).get("status").asString()).isEqualTo("HELD");
        // Claude borra la entrada anterior; cuando termina, la reprogramación sale en el siguiente intento
        result(first, completed(first, "{\"deleted\":true}"));
        waitFor(() -> "COMPLETED".equals(task(first).get("status").asString()), "borrado hecho");
        CLOCK.forward(Duration.ofMinutes(6));
        engine.tick();
        String task = job(again).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "reprogramación enviada");
        result(task, completed(task, "{\"scheduled\":true,\"scheduled_for\":\"%s\"}".formatted(DAY.atTime(19, 0).atZone(MADRID).toInstant())));
        waitFor(() -> "SCHEDULED".equals(job(again).get("status").asString()), "reprogramada");
        write(post("/api/publications/" + again + "/status-changes"), "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
        assertThat(openCancelOrders(again)).hasSize(1).doesNotContain(first);
        assertThat(task(first).get("status").asString()).isEqualTo("COMPLETED");
    }

    @Test
    @Order(9)
    void aPublicationScheduledInPublerCannotBeRescheduledInPlace() throws Exception {
        CLOCK.reset();
        String id = scheduledInPubler("18:00");
        assertThatThrownBy(() -> engine.requireNotScheduledInPubler(id))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("pásala a «Aprobada»");
    }

    @Test
    @Order(10)
    void aFailedDeletionKeepsAHeldScheduleFromGoingAhead() throws Exception {
        CLOCK.reset();
        String id = scheduledInPubler("20:00");
        write(post("/api/publications/" + id + "/status-changes"), "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
        String deletion = cancelOrders(id).getFirst();
        waitFor(() -> "WAITING".equals(task(deletion).get("status").asString()), "borrado enviado");

        // Reprogramar mientras Claude borra: la nueva programación espera al borrado
        schedule(id);
        assertThat(job(id).get("status").asString()).isEqualTo("HELD");

        // El borrado falla: la nueva programación no se hace y queda el aviso para borrar a mano
        result(deletion, """
                {"contract":"socialhub.task-result","version":1,"taskId":"%s","status":"failed","error":"Publer no responde","outputs":{},
                 "agent":{"runtime":"tarea programada en el PC","model":"sonnet"}}""".formatted(deletion));
        waitFor(() -> publication(id).get("flag").asString("").contains("No se ha programado"), "aviso");
        CLOCK.forward(Duration.ofMinutes(6));
        engine.tick();
        assertThat(job(id).get("status").asString()).isEqualTo("CANCELLED");
        assertThat(publication(id).get("flag").asString()).startsWith("Estaba programada en Publer: bórrala allí a mano");
    }

    /** Aprobada, programada y con el encargo de Claude hecho: queda «Programada» en Publer. */
    private String scheduledInPubler(String time) throws Exception {
        String id = approvedStory(time);
        int hour = Integer.parseInt(time.substring(0, 2));
        Instant at = DAY.atTime(hour, 0).atZone(MADRID).toInstant();
        schedule(id);
        String task = job(id).get("task_id").asString();
        waitFor(() -> "WAITING".equals(task(task).get("status").asString()), "encargo enviado");
        result(task, completed(task, "{\"scheduled\":true,\"scheduled_for\":\"%s\"}".formatted(at)));
        waitFor(() -> "SCHEDULED".equals(job(id).get("status").asString()), "programada");
        return id;
    }

    private void cancel(String id) throws Exception {
        write(post("/api/publications/" + id + "/status-changes"), "{\"status\":\"CANCELLED\",\"reason\":\"REPEATED\"}").andExpect(status().isOk());
    }

    /** Los encargos «Cancelar en Publer» de esa publicación (en la cola o ya enviados): sus tareas, sin repetir. */
    /** Los encargos de borrar de esa publicación que aún no tienen resultado. */
    private List<String> openCancelOrders(String publicationId) throws Exception {
        List<String> found = new java.util.ArrayList<>();
        for (JsonNode t : get("/api/tasks").get("items")) {
            if (t.path("type").asString("").equals("AI_PUBLER_CANCEL") && t.path("inputs").toString().contains(publicationId)
                    && !List.of("CANCELLED", "COMPLETED").contains(t.path("status").asString())) found.add(t.get("id").asString());
        }
        return found;
    }

    private List<String> cancelOrders(String publicationId) throws Exception {
        List<String> found = new java.util.ArrayList<>();
        for (JsonNode t : get("/api/tasks").get("items")) {
            if (t.path("type").asString("").equals("AI_PUBLER_CANCEL") && t.path("inputs").toString().contains(publicationId)
                    && !"CANCELLED".equals(t.path("status").asString())) found.add(t.get("id").asString());
        }
        return found;
    }

    /** Espera al encargo «Leer métricas» enviado a para-claude-pc (distinto de {@code besides}) y devuelve su tarea. */
    private String metricsOrder(String besides) throws Exception {
        String[] found = new String[1];
        waitFor(() -> {
            for (Path f : list(orders.resolve("para-claude-pc"))) {
                String name = f.getFileName().toString();
                // El despachador escribe en un temporal «.id.json.part» y lo mueve: ese no es un encargo todavía
                if (name.startsWith(".") || !name.endsWith(".json")) continue;
                if (besides != null && name.startsWith(besides)) continue;
                String text;
                try {
                    text = Files.readString(f);
                } catch (java.nio.file.NoSuchFileException moved) {
                    return false; // se movió mientras se listaba: se reintenta
                }
                if (text.contains("socialhub.metrics-read")) {
                    found[0] = name.substring(0, name.lastIndexOf('-'));
                    return true;
                }
            }
            return false;
        }, "encargo de métricas enviado");
        return found[0];
    }

    // ---------------------------------------------------------------- utilidades

    private String approvedStory(String time) throws Exception {
        String body = write(post("/api/promotions/poemario/publications"), """
                {"platform":"INSTAGRAM","type":"Historia","title":"Historia %s","scheduled_on":"%s",
                 "scheduled_time":"%s","initial_status":"IN_PRODUCTION"}""".formatted(time, DAY, time))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("id").asString();
        write(post("/api/publications/" + id + "/files"), "{\"path\":" + q(story) + "}").andExpect(status().isCreated());
        for (String s : List.of("DRAFT", "IN_REVIEW", "APPROVED")) {
            write(post("/api/publications/" + id + "/status-changes"), "{\"status\":\"" + s + "\"}").andExpect(status().isOk());
        }
        return id;
    }

    private void schedule(String id) throws Exception {
        write(post("/api/publications/" + id + "/status-changes"), "{\"status\":\"SCHEDULED\"}").andExpect(status().isOk());
    }

    private JsonNode job(String id) throws Exception { return get("/api/publications/" + id + "/publish-job"); }

    private JsonNode task(String id) throws Exception { return get("/api/tasks/" + id); }

    private List<JsonNode> alerts() throws Exception {
        List<JsonNode> list = new java.util.ArrayList<>();
        get("/api/factory").get("alerts").forEach(list::add);
        return list;
    }

    private JsonNode publication(String id) throws Exception {
        for (JsonNode p : get("/api/promotions/poemario/publications").get("items")) {
            if (p.get("id").asString().equals(id)) return p;
        }
        throw new AssertionError("No existe " + id);
    }

    private JsonNode pcRequest(String taskId) throws Exception {
        Path file = list(orders.resolve("para-claude-pc")).stream()
                .filter(p -> p.getFileName().toString().startsWith(taskId)).reduce((a, b) -> b).orElseThrow();
        return json.readTree(Files.readString(file));
    }

    private static String completed(String taskId, String outputs) {
        return """
                {"contract":"socialhub.task-result","version":1,"taskId":"%s","status":"completed","outputs":%s,
                 "agent":{"runtime":"tarea programada en el PC","model":"sonnet"}}""".formatted(taskId, outputs);
    }

    private void result(String taskId, String content) throws Exception {
        Path file = Files.createDirectories(orders.resolve("de-claude")).resolve(taskId + "-" + System.nanoTime() + ".json");
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minusSeconds(30)));
    }

    private JsonNode get(String url) throws Exception {
        return json.readTree(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url))
                .andReturn().getResponse().getContentAsString());
    }

    private static List<Path> list(Path dir) throws Exception {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private String q(Object text) throws Exception { return json.writeValueAsString(text.toString()); }

    private void waitFor(Callable<Boolean> condition, String what) throws Exception {
        long deadline = System.currentTimeMillis() + 30_000;
        while (!condition.call()) {
            assertThat(System.currentTimeMillis()).as(what).isLessThan(deadline);
            Thread.sleep(150);
        }
    }

    private ResultActions write(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("X-SocialHub-Request", "1").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Reloj que se puede adelantar. */
    static final class MovableClock extends Clock {
        private volatile Duration offset = Duration.ZERO;

        void forward(Duration d) { offset = offset.plus(d); }

        void set(Instant at) { offset = Duration.between(Instant.now(), at); }

        void reset() { offset = Duration.ZERO; }

        @Override public ZoneId getZone() { return MADRID; }

        @Override public Clock withZone(ZoneId zone) { return this; }

        @Override public Instant instant() { return Instant.now().plus(offset); }
    }
}
