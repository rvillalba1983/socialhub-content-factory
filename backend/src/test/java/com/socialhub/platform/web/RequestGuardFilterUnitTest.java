package com.socialhub.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.platform.AppModeHolder;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** El filtro de seguridad local: host, cabecera en las peticiones que cambian algo y parada de emergencia. */
class RequestGuardFilterUnitTest {

    private final RequestGuardFilter filter = new RequestGuardFilter();
    private final AtomicInteger passed = new AtomicInteger();
    private final FilterChain chain = (req, res) -> passed.incrementAndGet();

    @AfterEach
    void resume() {
        AppModeHolder.resume();
    }

    private MockHttpServletResponse send(String method, String uri, String host, String header) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setServerName(host);
        if (header != null) request.addHeader(RequestGuardFilter.HEADER, header);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    @Test
    void localHostsPassInAnyCase() throws Exception {
        for (String host : new String[] {"localhost", "LOCALHOST", "127.0.0.1", "[::1]", "::1"}) {
            assertThat(send("GET", "/api/x", host, null).getStatus()).as(host).isEqualTo(200);
        }
        assertThat(passed).hasValue(5);
    }

    @Test
    void otherHostsAreRejectedBeforeAnythingElse() throws Exception {
        MockHttpServletResponse response = send("GET", "/api/x", "evil.example.com", "1");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo("application/problem+json;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo(
                "{\"title\":\"Forbidden\",\"status\":403,\"detail\":\"Solo se aceptan peticiones a localhost\"}");
        assertThat(passed).hasValue(0);
    }

    @Test
    void changingRequestsToTheApiNeedTheHeaderWithValueOne() throws Exception {
        for (String method : new String[] {"POST", "PUT", "PATCH", "DELETE"}) {
            MockHttpServletResponse response = send(method, "/api/x", "localhost", null);
            assertThat(response.getStatus()).as(method).isEqualTo(403);
            assertThat(response.getContentAsString()).contains("Falta la cabecera X-SocialHub-Request: 1");
        }
        assertThat(send("POST", "/api/x", "localhost", "0").getStatus()).isEqualTo(403);
        assertThat(passed).hasValue(0);
        assertThat(send("POST", "/api/x", "localhost", "1").getStatus()).isEqualTo(200);
        assertThat(passed).hasValue(1);
    }

    @Test
    void safeMethodsAndNonApiPathsNeedNoHeader() throws Exception {
        for (String method : new String[] {"GET", "HEAD", "OPTIONS"}) {
            assertThat(send(method, "/api/x", "localhost", null).getStatus()).as(method).isEqualTo(200);
        }
        assertThat(send("POST", "/otra/cosa", "localhost", null).getStatus()).isEqualTo(200);
        assertThat(passed).hasValue(4);
    }

    @Test
    void whenHaltedChangingApiCallsGetA503ExceptShutdown() throws Exception {
        AppModeHolder.halt("Base de datos \"rota\"");
        MockHttpServletResponse response = send("POST", "/api/x", "localhost", "1");
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentType()).isEqualTo("application/problem+json;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo(
                "{\"title\":\"SocialHub está parado\",\"status\":503,\"detail\":\"Base de datos 'rota'\"}");
        assertThat(passed).hasValue(0);
        assertThat(send("POST", "/api/app/shutdown", "localhost", "1").getStatus()).isEqualTo(200);
        assertThat(send("GET", "/api/x", "localhost", null).getStatus()).isEqualTo(200);
        assertThat(send("POST", "/fuera", "localhost", null).getStatus()).isEqualTo(200);
        assertThat(passed).hasValue(3);
    }

    @Test
    void theHostIsTheServerNameInLowerCase() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName("LocalHost");
        assertThat(RequestGuardFilter.host(request)).isEqualTo("localhost");
    }
}
