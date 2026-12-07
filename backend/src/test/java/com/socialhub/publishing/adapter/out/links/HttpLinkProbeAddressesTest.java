package com.socialhub.publishing.adapter.out.links;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Clasificación de direcciones sin red ni DNS: las direcciones se construyen con sus bytes. */
class HttpLinkProbeAddressesTest {

    private static InetAddress v4(int a, int b, int c, int d) throws UnknownHostException {
        return InetAddress.getByAddress(new byte[] {(byte) a, (byte) b, (byte) c, (byte) d});
    }

    /** Doce bytes a cero y después la IPv4 indicada: la forma antigua ::a.b.c.d. */
    private static InetAddress compatible(int a, int b, int c, int d) throws UnknownHostException {
        byte[] raw = new byte[16];
        raw[12] = (byte) a;
        raw[13] = (byte) b;
        raw[14] = (byte) c;
        raw[15] = (byte) d;
        return InetAddress.getByAddress(raw);
    }

    @Test
    void theIPv4RangesThatTheJdkDoesNotNameAreNotPublic() throws UnknownHostException {
        assertThat(HttpLinkProbe.notPublic(v4(0, 1, 2, 3))).as("0.0.0.0/8").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(100, 64, 0, 1))).as("100.64/10 desde el principio").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(100, 127, 255, 255))).as("100.64/10 hasta el final").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(192, 0, 0, 1))).as("192.0.0.1, asignación de protocolo").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(198, 18, 0, 1))).as("198.18/15 desde el principio").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(198, 19, 255, 255))).as("198.18/15 hasta el final").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(240, 0, 0, 1))).as("240/4").isTrue();
        assertThat(HttpLinkProbe.notPublic(v4(255, 255, 255, 255))).as("broadcast").isTrue();
    }

    @Test
    void theAddressesJustOutsideThoseRangesArePublic() throws UnknownHostException {
        assertThat(HttpLinkProbe.notPublic(v4(100, 63, 255, 255))).as("antes de 100.64").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(100, 128, 0, 0))).as("después de 100.127").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(192, 1, 0, 1))).as("192.1.0.1, fuera del bloque 192.0").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(192, 0, 1, 1))).as("192.0.1.1, fuera de 192.0.0.0/24").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(192, 0, 78, 17))).as("wordpress.com, pública").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(192, 0, 80, 239))).as("gravatar.com, pública").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(198, 17, 255, 255))).as("antes de 198.18").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(198, 20, 0, 1))).as("después de 198.19").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(223, 255, 255, 255))).as("último antes de 224").isFalse();
        assertThat(HttpLinkProbe.notPublic(v4(8, 8, 8, 8))).as("pública").isFalse();
    }

    @Test
    void anIPv6AddressInTheOldCompatibleFormWithAPrivateIPv4IsNotPublic() throws UnknownHostException {
        assertThat(HttpLinkProbe.notPublic(compatible(0, 0, 0, 0))).as("::").isTrue();
        assertThat(HttpLinkProbe.notPublic(compatible(10, 0, 0, 1))).as("::10.0.0.1").isTrue();
    }

    @Test
    void anIPv6AddressInTheMappedFormIsJudgedByItsIPv4() throws UnknownHostException {
        InetAddress privateMapped = mapped(10, 0, 0, 1);
        assertThat(privateMapped).isInstanceOf(Inet6Address.class);
        assertThat(HttpLinkProbe.notPublic(privateMapped)).as("::ffff:10.0.0.1").isTrue();
        assertThat(HttpLinkProbe.notPublic(mapped(8, 8, 8, 8))).as("::ffff:8.8.8.8").isFalse();
        assertThat(HttpLinkProbe.notPublic(mapped(172, 16, 0, 1))).as("::ffff:172.16.0.1").isTrue();
        assertThat(HttpLinkProbe.notPublic(mapped(172, 31, 0, 1))).as("::ffff:172.31.0.1").isTrue();
        assertThat(HttpLinkProbe.notPublic(mapped(224, 0, 0, 1))).as("::ffff:224.0.0.1").isTrue();
        assertThat(HttpLinkProbe.notPublic(mapped(192, 168, 1, 1))).as("::ffff:192.168.1.1").isTrue();
        assertThat(HttpLinkProbe.notPublic(mapped(192, 0, 0, 1))).as("::ffff:192.0.0.1").isTrue();
        assertThat(HttpLinkProbe.notPublic(mapped(192, 0, 78, 17))).as("::ffff:192.0.78.17, pública").isFalse();
        assertThat(HttpLinkProbe.notPublic(mapped(100, 64, 0, 1))).as("::ffff:100.64.0.1").isTrue();
    }

    @Test
    void theNeighboursOfEveryNonPublicRangeAreStillPublic() throws UnknownHostException {
        for (InetAddress a : List.of(v4(8, 0, 0, 1), v4(8, 16, 0, 1), v4(8, 18, 0, 1), v4(8, 64, 0, 1), v4(8, 168, 0, 1),
                v4(8, 254, 0, 1), v4(169, 1, 1, 1), v4(169, 253, 0, 1), v4(172, 15, 0, 1), v4(192, 169, 0, 1))) {
            assertThat(HttpLinkProbe.notPublic(a)).as(a.getHostAddress()).isFalse();
        }
    }

    @Test
    void anIPv6AddressThatOnlyLooksMappedIsNotJudgedByItsLastFourBytes() throws UnknownHostException {
        byte[] raw = {0x26, 0x06, 0x47, 0x00, 0, 0, 0, 0, 0, 0, (byte) 0xff, (byte) 0xff, (byte) 192, (byte) 168, 1, 1};
        assertThat(HttpLinkProbe.notPublic(InetAddress.getByAddress(raw))).as("2606:4700::ffff:192.168.1.1").isFalse();
    }

    /** Forma ::ffff:a.b.c.d como Inet6Address. InetAddress.getByAddress la convertiría en Inet4Address, así que se crea así. */
    private static InetAddress mapped(int a, int b, int c, int d) throws UnknownHostException {
        byte[] raw = new byte[16];
        raw[10] = (byte) 0xff;
        raw[11] = (byte) 0xff;
        raw[12] = (byte) a;
        raw[13] = (byte) b;
        raw[14] = (byte) c;
        raw[15] = (byte) d;
        return Inet6Address.getByAddress(null, raw, 0);
    }
}
