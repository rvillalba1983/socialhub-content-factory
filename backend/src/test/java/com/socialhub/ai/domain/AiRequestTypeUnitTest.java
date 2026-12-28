package com.socialhub.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Las reglas de cada tipo de encargo, tipo a tipo: cada una es de exactamente los tipos que se nombran. */
class AiRequestTypeUnitTest {

    private static Set<AiRequestType> those(java.util.function.Predicate<AiRequestType> rule) {
        return EnumSet.copyOf(Arrays.stream(AiRequestType.values()).filter(rule).toList().isEmpty()
                ? EnumSet.noneOf(AiRequestType.class) : Arrays.stream(AiRequestType.values()).filter(rule).toList());
    }

    private static final Set<AiRequestType> PC = EnumSet.of(AiRequestType.PUBLER_SCHEDULE, AiRequestType.PUBLER_CANCEL,
            AiRequestType.PUBLISH_CHECK, AiRequestType.CALENDAR_READ, AiRequestType.METRICS_READ);

    @Test
    void onlyThePublerAndReadingTypesRunOnThePc() {
        assertThat(those(AiRequestType::onPc)).isEqualTo(PC);
    }

    @Test
    void automaticOnesAreTheOnPcOnesExceptCancelPlusPublicLink() {
        assertThat(those(AiRequestType::automatic)).containsExactlyInAnyOrder(AiRequestType.PUBLER_SCHEDULE,
                AiRequestType.PUBLISH_CHECK, AiRequestType.CALENDAR_READ, AiRequestType.METRICS_READ, AiRequestType.PUBLIC_LINK);
    }

    @Test
    void theDailyLimitCountsTheOnesThatAreNeitherAutomaticNorCancel() {
        assertThat(those(AiRequestType::countsInDailyLimit)).containsExactlyInAnyOrder(AiRequestType.WEEKLY_SPEC,
                AiRequestType.CAPTIONS, AiRequestType.WEEKLY_BALANCE, AiRequestType.RESEARCH, AiRequestType.QUALITY_REVIEW,
                AiRequestType.WEEKLY_PROPOSALS, AiRequestType.BRAND_KIT);
    }

    @Test
    void onlyThreeTypesHaveADeadline() {
        assertThat(those(AiRequestType::hasDeadline)).containsExactlyInAnyOrder(AiRequestType.PUBLER_SCHEDULE,
                AiRequestType.PUBLIC_LINK, AiRequestType.PUBLER_CANCEL);
    }

    @Test
    void helpIsReportedByTheAutomaticOnesAndCancel() {
        assertThat(those(AiRequestType::reportsHelp)).containsExactlyInAnyOrder(AiRequestType.PUBLER_SCHEDULE,
                AiRequestType.PUBLISH_CHECK, AiRequestType.CALENDAR_READ, AiRequestType.METRICS_READ,
                AiRequestType.PUBLIC_LINK, AiRequestType.PUBLER_CANCEL);
    }

    @Test
    void onlyTheScheduleToPublerHidesTheWorkTitle() {
        assertThat(those(AiRequestType::hidesWorkTitle)).containsExactly(AiRequestType.PUBLER_SCHEDULE);
    }

    @Test
    void urgencyDependsOnPublicationsForSpecCaptionsAndReview() {
        assertThat(those(AiRequestType::dependsOnPublications)).containsExactlyInAnyOrder(AiRequestType.WEEKLY_SPEC,
                AiRequestType.CAPTIONS, AiRequestType.QUALITY_REVIEW);
    }

    @Test
    void urgencyCanRiseWithADeadlineOrWithPublications() {
        assertThat(those(AiRequestType::urgencyCanRise)).containsExactlyInAnyOrder(AiRequestType.WEEKLY_SPEC,
                AiRequestType.CAPTIONS, AiRequestType.QUALITY_REVIEW, AiRequestType.PUBLER_SCHEDULE,
                AiRequestType.PUBLIC_LINK, AiRequestType.PUBLER_CANCEL);
    }

    @Test
    void theTaskTypeAndTheLookupGoBothWays() {
        assertThat(AiRequestType.CAPTIONS.taskType()).isEqualTo("AI_CAPTIONS");
        for (AiRequestType type : AiRequestType.values()) {
            assertThat(AiRequestType.ofTaskType(type.taskType())).contains(type);
        }
        assertThat(AiRequestType.ofTaskType("AI_NO_EXISTE")).isEmpty();
        assertThat(AiRequestType.ofTaskType("CAPTIONS")).isEmpty();
    }

    @Test
    void labelStationAndContractTypeAreTheOnesOfTheTable() {
        assertThat(AiRequestType.PUBLER_SCHEDULE.label()).isEqualTo("Programar en Publer");
        assertThat(AiRequestType.PUBLER_SCHEDULE.stationId()).isEqualTo("prog");
        assertThat(AiRequestType.PUBLER_SCHEDULE.contractType()).isEqualTo("socialhub.publer-schedule");
        assertThat(AiRequestType.CAPTIONS.stationId()).isEqualTo("gen");
        assertThat(AiRequestType.CAPTIONS.contractType()).isEqualTo("socialhub.captions");
    }
}
