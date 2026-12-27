package com.socialhub.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.AppModeHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiErrorLogFilterUnitTest {

    private final ApiErrorLogFilter filter = new ApiErrorLogFilter();

    @AfterEach
    void resume() { AppModeHolder.resume(); }

    private static MockHttpServletRequest request(String uri) {
        var r = new MockHttpServletRequest("GET", uri);
        r.setRequestURI(uri);
        return r;
    }

    @Test
    void onlyApiRequestsAreFiltered() {
        assertThat(filter.shouldNotFilter(request("/api/estado"))).isFalse();
        assertThat(filter.shouldNotFilter(request("/api/"))).isFalse();
        assertThat(filter.shouldNotFilter(request("/index.html"))).isTrue();
        assertThat(filter.shouldNotFilter(request("/apix/estado"))).isTrue();
    }

    @Test
    void aNormalResponsePassesThrough() throws Exception {
        var response = new MockHttpServletResponse();
        boolean[] called = {false};
        filter.doFilterInternal(request("/api/x"), response, (req, res) -> called[0] = true);
        assertThat(called[0]).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void aServerErrorStatusDoesNotChangeTheResponse() throws Exception {
        var response = new MockHttpServletResponse();
        filter.doFilterInternal(request("/api/x"), response, (req, res) -> ((MockHttpServletResponse) res).setStatus(503));
        assertThat(response.getStatus()).isEqualTo(503);
        AppModeHolder.halt("parada");
        filter.doFilterInternal(request("/api/x"), response, (req, res) -> {});
        assertThat(response.getStatus()).isEqualTo(503);
    }

    @Test
    void everyKindOfFailureIsRethrownUnchanged() {
        var response = new MockHttpServletResponse();
        var runtime = new IllegalStateException("fallo");
        FilterChain chain = (req, res) -> { throw runtime; };
        assertThatThrownBy(() -> filter.doFilterInternal(request("/api/x"), response, chain)).isSameAs(runtime);
        var servlet = new ServletException("envoltorio", new IllegalArgumentException("causa"));
        assertThatThrownBy(() -> filter.doFilterInternal(request("/api/x"), response, (req, res) -> { throw servlet; })).isSameAs(servlet);
        var io = new IOException("disco");
        assertThatThrownBy(() -> filter.doFilterInternal(request("/api/x"), response, (req, res) -> { throw io; })).isSameAs(io);
    }
}
