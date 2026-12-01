package com.socialhub.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** El interruptor «Avisos de Windows»: activado por defecto y se guarda de verdad. */
@SpringBootTest(properties = {
        "socialhub.data-dir=target/it/${random.uuid}",
        "socialhub.postgres.port=0",
        "socialhub.postgres.runtime-dir=target/pg-runtime",
        "socialhub.demo.simulate=false",
        "socialhub.default-mode=DEMO"
})
@AutoConfigureMockMvc
class NoticeSettingsApiTest {

    @Autowired MockMvc mvc;
    @Autowired NoticeSettings settings;

    private ResultActions save(String body) throws Exception {
        return mvc.perform(put("/api/settings/notices").header("X-SocialHub-Request", "1")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void isOnByDefaultAndTheSwitchIsSaved() throws Exception {
        mvc.perform(get("/api/settings/notices")).andExpect(status().isOk())
                .andExpect(jsonPath("$.desktop_alerts_enabled").value(true));
        assertThat(settings.desktopAlertsEnabled()).isTrue();

        save("{\"desktop_alerts_enabled\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.desktop_alerts_enabled").value(false));
        assertThat(settings.desktopAlertsEnabled()).isFalse();
        mvc.perform(get("/api/settings/notices")).andExpect(jsonPath("$.desktop_alerts_enabled").value(false));

        save("{\"desktop_alerts_enabled\":true}").andExpect(status().isOk());
        assertThat(settings.desktopAlertsEnabled()).isTrue();
    }

    @Test
    void theValueIsRequired() throws Exception {
        save("{}").andExpect(status().isBadRequest());
    }
}
