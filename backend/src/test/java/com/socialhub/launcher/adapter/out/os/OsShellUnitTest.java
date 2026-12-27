package com.socialhub.launcher.adapter.out.os;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.platform.AppPaths;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.ConfigurableApplicationContext;

class OsShellUnitTest {

    @SuppressWarnings("unchecked")
    private static OsShell shell(BuildProperties info) {
        ObjectProvider<BuildProperties> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(info);
        return new OsShell(mock(ConfigurableApplicationContext.class), provider, mock(AppPaths.class));
    }

    @Test
    void theVersionComesFromTheBuildOrIsUnknown() {
        Properties p = new Properties();
        p.setProperty("version", "2.4.1");
        p.setProperty("time", Instant.now().toString());
        assertThat(shell(new BuildProperties(p)).version()).isEqualTo("2.4.1");
        assertThat(shell(null).version()).isEqualTo("desconocida");
    }
}
