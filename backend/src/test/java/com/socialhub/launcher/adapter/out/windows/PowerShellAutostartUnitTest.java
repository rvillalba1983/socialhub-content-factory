package com.socialhub.launcher.adapter.out.windows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** El inicio automático: las órdenes que se construyen y que fuera de SocialHub.exe no se hace nada. */
class PowerShellAutostartUnitTest {

    private final PowerShellAutostart autostart = new PowerShellAutostart();

    @Test
    void runningFromTheIdeOrJavaJarIsNotSupportedAndDoesNothing() {
        assertThat(autostart.supported()).isFalse();
        assertThat(autostart.exists()).isFalse();
        assertThatCode(() -> {
            autostart.register();
            autostart.unregister();
        }).doesNotThrowAnyException();
    }

    @Test
    void theValueQuotesTheProgramAndAddsTheBackgroundFlag() {
        assertThat(PowerShellAutostart.command("C:\\Program Files\\SocialHub\\SocialHub.exe"))
                .isEqualTo("\"C:\\Program Files\\SocialHub\\SocialHub.exe\" --background");
    }

    @Test
    void theSetScriptCreatesTheKeyIfNeededAndEscapesQuotes() {
        String script = PowerShellAutostart.setScript("C:\\O'Neil\\SocialHub.exe");
        assertThat(script).startsWith("if (-not (Test-Path '" + PowerShellAutostart.KEY + "')) { New-Item -Path '"
                + PowerShellAutostart.KEY + "' -Force | Out-Null }; Set-ItemProperty -Path '" + PowerShellAutostart.KEY
                + "' -Name 'SocialHub' -Value '");
        assertThat(script).endsWith("-Type String").contains("\"C:\\O''Neil\\SocialHub.exe\" --background");
    }

    @Test
    void theEncodedCommandIsBase64OfUtf16LittleEndian() {
        String encoded = PowerShellAutostart.encode("Get-Date ñ");
        assertThat(new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_16LE)).isEqualTo("Get-Date ñ");
    }

    @Test
    void thePowerShellCommandIsHiddenNonInteractiveAndEncoded() {
        assertThat(PowerShellAutostart.script("x")).containsExactly("powershell.exe", "-NoProfile", "-NonInteractive",
                "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-EncodedCommand", PowerShellAutostart.encode("x"));
    }
}
