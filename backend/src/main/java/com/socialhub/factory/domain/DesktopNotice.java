package com.socialhub.factory.domain;

import java.util.ArrayList;
import java.util.List;

/** Un globo de aviso: lo que se enseña de una o de varias alertas nuevas de «Necesita atención». */
public record DesktopNotice(String title, String message) {

    /** Más de estos avisos nuevos de golpe salen en un solo globo, para no llenar la pantalla. */
    public static final int MAX_SEPARATE = 3;

    static final String FAILED_TITLE = "SocialHub: algo ha fallado";
    static final String BLOCKED_TITLE = "SocialHub: necesita tu atención";
    static final int MAX_MESSAGE = 200;

    /** Los globos de estas alertas nuevas: uno por alerta (las que fallan primero) o, si son muchas, uno solo. */
    public static List<DesktopNotice> of(List<FactoryAlert> fresh) {
        List<DesktopNotice> notices = new ArrayList<>();
        if (fresh.isEmpty()) return notices;
        List<FactoryAlert> ordered = new ArrayList<>(fresh);
        ordered.sort((a, b) -> a.kind() == b.kind() ? 0 : a.kind() == FactoryAlert.Kind.FAILED ? -1 : 1);
        if (ordered.size() > MAX_SEPARATE) {
            long failed = ordered.stream().filter(a -> a.kind() == FactoryAlert.Kind.FAILED).count();
            notices.add(new DesktopNotice(failed > 0 ? FAILED_TITLE : BLOCKED_TITLE,
                    "Hay " + ordered.size() + " avisos nuevos en «Necesita atención». Ábrelo en SocialHub para verlos."));
            return notices;
        }
        for (FactoryAlert alert : ordered) {
            String detail = alert.detail() == null ? "" : alert.detail().strip();
            String text = detail.isEmpty() ? alert.title() : alert.title() + ". " + detail;
            notices.add(new DesktopNotice(alert.kind() == FactoryAlert.Kind.FAILED ? FAILED_TITLE : BLOCKED_TITLE, cut(text)));
        }
        return notices;
    }

    private static String cut(String text) {
        return text.length() <= MAX_MESSAGE ? text : text.substring(0, MAX_MESSAGE - 1).stripTrailing() + "…";
    }
}
