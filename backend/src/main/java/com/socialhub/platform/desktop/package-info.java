/**
 * SocialHub instalado en el ordenador (con el instalador): abre el navegador al arrancar, no arranca dos veces y
 * guarda el registro en un archivo, porque no hay consola. También el puerto de salida {@code DesktopNotifier}, para avisar
 * con un globo junto al reloj (lo implementa el lanzador con su icono de la bandeja y lo usa la fábrica).
 */
@org.springframework.modulith.NamedInterface("desktop")
@org.jspecify.annotations.NullMarked
package com.socialhub.platform.desktop;
