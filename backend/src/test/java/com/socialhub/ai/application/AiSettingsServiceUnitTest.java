package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiSettings;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.ai.domain.AiSettingStore;
import com.socialhub.ai.domain.ClaudeModel;
import com.socialhub.platform.live.FactoryChanged;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** Ajustes de Claude: límite diario y modelo de cada tipo, con sus valores por defecto. */
class AiSettingsServiceUnitTest {

    private final AiSettingStore store = mock(AiSettingStore.class);
    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-01T22:30:00Z"), ZoneId.of("Europe/Madrid"));
    private final AiSettingsService service = new AiSettingsService(store, requests, events, clock);

    @Test
    void theDefaultsAreTenSendsADayAndSonnet() {
        when(store.get(anyKey())).thenReturn(Optional.empty());
        assertThat(service.dailyLimit()).isEqualTo(10);
        assertThat(service.model(AiRequestType.CAPTIONS)).isEqualTo(ClaudeModel.SONNET);
    }

    private static String anyKey() { return org.mockito.ArgumentMatchers.anyString(); }

    @Test
    void theStoredValuesWin() {
        when(store.get("daily_limit")).thenReturn(Optional.of("25"));
        when(store.get("model.CAPTIONS")).thenReturn(Optional.of("OPUS"));
        when(store.get("model.RESEARCH")).thenReturn(Optional.empty());
        assertThat(service.dailyLimit()).isEqualTo(25);
        assertThat(service.model(AiRequestType.CAPTIONS)).isEqualTo(ClaudeModel.OPUS);
        assertThat(service.model(AiRequestType.RESEARCH)).isEqualTo(ClaudeModel.SONNET);
    }

    @Test
    void todayCountsFromMidnightInTheLocalZoneWithoutTheTypesThatDoNotCount() {
        when(requests.countSentSinceExcluding(any(), anyCollection())).thenReturn(7L);
        assertThat(service.usedToday()).isEqualTo(7);
        ArgumentCaptor<Instant> since = ArgumentCaptor.forClass(Instant.class);
        @SuppressWarnings("unchecked") ArgumentCaptor<java.util.Collection<AiRequestType>> excluded = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(requests).countSentSinceExcluding(since.capture(), excluded.capture());
        // 22:30 UTC del 1 dic son las 23:30 en Madrid: el día empezó a las 00:00 de Madrid (23:00 UTC del día anterior)
        assertThat(since.getValue()).isEqualTo(Instant.parse("2026-11-30T23:00:00Z"));
        assertThat(excluded.getValue()).containsExactlyInAnyOrderElementsOf(
                java.util.Arrays.stream(AiRequestType.values()).filter(t -> !t.countsInDailyLimit()).toList());
    }

    @Test
    void theViewHasTheLimitTheUsageAndAModelForEveryType() {
        when(store.get(anyKey())).thenReturn(Optional.empty());
        when(requests.countSentSinceExcluding(any(), anyCollection())).thenReturn(3L);
        AiSettings.View view = service.view();
        assertThat(view.dailyLimit()).isEqualTo(10);
        assertThat(view.usedToday()).isEqualTo(3);
        assertThat(view.models()).hasSize(AiRequestType.values().length).containsEntry(AiRequestType.CAPTIONS, ClaudeModel.SONNET);
    }

    @Test
    void updatingSavesTheLimitAndTheModelsAndTellsTheScreen() {
        when(store.get(anyKey())).thenReturn(Optional.empty());
        Map<AiRequestType, ClaudeModel> models = new EnumMap<>(AiRequestType.class);
        models.put(AiRequestType.CAPTIONS, ClaudeModel.HAIKU);
        service.update(40, models);
        verify(store).put("daily_limit", "40");
        verify(store).put("model.CAPTIONS", "HAIKU");
        verify(events).publishEvent(isA(FactoryChanged.class));
    }

    @Test
    void theLimitAcceptsTheExtremes() {
        when(store.get(anyKey())).thenReturn(Optional.empty());
        service.update(0, Map.of());
        service.update(AiSettings.MAX_DAILY_LIMIT, Map.of());
        verify(store).put("daily_limit", "0");
        verify(store).put("daily_limit", String.valueOf(AiSettings.MAX_DAILY_LIMIT));
    }

    @Test
    void aLimitOutsideTheRangeIsRejectedWithoutSavingAnything() {
        assertThatThrownBy(() -> service.update(-1, Map.of())).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El límite diario debe estar entre 0 y " + AiSettings.MAX_DAILY_LIMIT);
        assertThatThrownBy(() -> service.update(AiSettings.MAX_DAILY_LIMIT + 1, Map.of())).isInstanceOf(IllegalArgumentException.class);
        verify(store, never()).put(anyKey(), anyKey());
    }
}
