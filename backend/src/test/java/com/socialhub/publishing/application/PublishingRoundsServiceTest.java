package com.socialhub.publishing.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;

/** Cada ronda llama a su pieza y solo a esa. Las piezas se simulan: la lógica de cada una tiene sus propias pruebas. */
class PublishingRoundsServiceTest {

    private final PublishingEngine engine = mock(PublishingEngine.class);
    private final AutoRequests autoRequests = mock(AutoRequests.class);
    private final ExternalCalendarService calendar = mock(ExternalCalendarService.class);
    private final PublicationMetrics metrics = mock(PublicationMetrics.class);
    private final PublishingRoundsService rounds = new PublishingRoundsService(engine, autoRequests, calendar, metrics);

    @Test
    void publishRunsTheEngineAndNothingElse() {
        rounds.publish();

        verify(engine).run();
        verifyNoInteractions(autoRequests, calendar, metrics);
    }

    @Test
    void requestAutoRunsTheAutoRequestsAndNothingElse() {
        rounds.requestAuto();

        verify(autoRequests).run();
        verifyNoInteractions(engine, calendar, metrics);
    }

    @Test
    void readCalendarRunsTheCalendarAndNothingElse() {
        rounds.readCalendar();

        verify(calendar).run();
        verifyNoInteractions(engine, autoRequests, metrics);
    }

    @Test
    void readMetricsRunsTheMetricsAndNothingElse() {
        rounds.readMetrics();

        verify(metrics).run();
        verifyNoInteractions(engine, autoRequests, calendar);
    }
}
