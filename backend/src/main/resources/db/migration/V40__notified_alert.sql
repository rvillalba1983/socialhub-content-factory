-- Alertas de «Necesita atención» de las que ya se avisó con un globo de Windows (decisión 89): cada una avisa una sola vez,
-- también tras reiniciar. Se borran cuando la alerta deja de existir, así que la tabla no crece sin fin.
create table notified_alert (
    alert_key   text        primary key,
    notified_at timestamptz not null default now()
);
