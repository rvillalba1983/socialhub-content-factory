-- Fase 13, decisión 72: el tema de «elegir en la red» es opcional. Sin tema, la pieza sale sin sonido y con aviso.
-- El tema de Litoques en el vídeo sigue siendo obligatorio.
alter table publication drop constraint publication_sound_track_check;
alter table publication add constraint publication_sound_track_check
    check ((sound_mode = 'NONE' and sound_track is null)
        or (sound_mode = 'LITOQUES_TRACK' and sound_track is not null and length(btrim(sound_track)) > 0)
        or (sound_mode = 'NETWORK' and (sound_track is null or length(btrim(sound_track)) > 0)));
