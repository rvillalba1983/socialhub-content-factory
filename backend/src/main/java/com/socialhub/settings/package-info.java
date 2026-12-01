/**
 * Ajustes generales de SocialHub que leen varios módulos. Por ahora, el «Margen mínimo de publicación»: cuánto antes de
 * su hora tiene que quedar una publicación para poder programarla (nunca se publica al instante); la carpeta de audio de
 * Litoques y el interruptor de los avisos de Windows (lo que necesita atención, decisión 89).
 *
 * <ul>
 *   <li>Raíz: puertos primarios ({@code PublishSettings}, {@code AudioSettings}, {@code NoticeSettings}).</li>
 *   <li>{@code domain}: el margen y el puerto de salida de los ajustes.</li>
 *   <li>{@code application}: implementación del puerto primario.</li>
 *   <li>{@code adapter.in.web}: la API. {@code adapter.out.persistence}: la tabla {@code app_setting}.</li>
 * </ul>
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"platform", "platform::live", "platform::postgres", "api"})
@org.jspecify.annotations.NullMarked
package com.socialhub.settings;
