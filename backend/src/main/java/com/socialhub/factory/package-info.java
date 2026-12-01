/**
 * Vista completa del anillo ({@code GET /api/factory}): compone lo que exponen los demás módulos por sus puertos
 * primarios y por las vistas de su interfaz {@code web}, y reúne lo que necesita la atención de Raúl. Además avisa con un globo
 * de Windows de lo que sale en «Necesita atención» (una sola vez cada aviso, decisión 89).
 *
 * <ul>
 *   <li>Raíz: puertos primarios ({@code FactoryAttention}, {@code ServicesCheck}, {@code DesktopAlerts}).</li>
 *   <li>{@code domain}: avisos, recomendaciones («Qué hacer ahora») y el puerto de salida de los avisos ya dados.</li>
 *   <li>{@code application}: avisos, recomendaciones, comprobación de servicios y avisos de Windows.</li>
 *   <li>{@code adapter.in.web}: el controlador, que traduce a los DTO del contrato. {@code adapter.in.scheduling}: los relojes.</li>
 *   <li>{@code adapter.out}: la tabla {@code notified_alert}. El globo lo pone el lanzador, por el puerto {@code platform.desktop.DesktopNotifier}.</li>
 * </ul>
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"promotion", "promotion::web", "production", "production::web", "publishing", "publishing::web", "settings", "armory", "armory::web", "ai", "ai::domain", "backup", "brandkit", "pieces", "platform", "platform::desktop", "platform::postgres", "api"})
@org.jspecify.annotations.NullMarked
package com.socialhub.factory;
