package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.training.dto.TrainingPlanPhaseDTO;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class TrainingPlanPhasesTest {
    @Test void openPlanSettingsContinueBeyondTheFirstYearAndHaveNoEndDate() {
        plan.setEndDate(null);
        plan.getPhases().addAll(TrainingPlanPhases.build(plan, List.of(settings()), 180));
        assertThat(TrainingPlanPhases.phaseOn(plan, plan.getStartDate().plusYears(3))).isPresent();
        assertThat(TrainingPlanPhases.phaseOn(plan, plan.getStartDate().minusDays(1))).isEmpty();
        assertThat(TrainingPlanPhases.rangeOf(plan, plan.getPhases().getFirst())[1]).isNull();
        var dto = TrainingPlanPhases.toDtos(plan, 180).getFirst();
        assertThat(dto.getEndDate()).isNull();
        assertThat(dto.getWeeks()).isNull();
    }

    @Test void finitePlanPhaseLookupStopsAtTheRealEndDate() {
        plan.getPhases().addAll(TrainingPlanPhases.build(plan, List.of(settings()), 180));
        assertThat(TrainingPlanPhases.phaseOn(plan, plan.getEndDate().plusDays(1))).isEmpty();
    }

    @Test void createRequestDoesNotRequireEndDate() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var request = com.horsetrack.equinecare.modules.training.dto.TrainingPlanCreateRequestDTO.builder()
                    .horseId(1).planName("Plan").startDate(LocalDate.now()).build();
            assertThat(factory.getValidator().validate(request)).isEmpty();
        }
    }
    private final TrainingPlan plan = TrainingPlan.builder().planName("Tập sức bền")
            .startDate(LocalDate.of(2027, 1, 1)).endDate(LocalDate.of(2027, 1, 10)).build();

    private TrainingPlanPhaseDTO settings() {
        return TrainingPlanPhaseDTO.builder().intensity("MEDIUM").trackType("DIRT")
                .targetSpeedKmh(new BigDecimal("25.50")).distanceM(new BigDecimal("1500")).build();
    }

    @Test void speedAndDistanceSettingsCoverTheWholePlanWithoutWeeksOrFrequency() {
        var phases = TrainingPlanPhases.build(plan, List.of(settings()), 180);
        plan.getPhases().addAll(phases);
        assertThat(phases.getFirst().getPhaseName()).isEqualTo("Tập sức bền");
        assertThat(phases.getFirst().getDurationWeeks()).isEqualTo(2);
        assertThat(phases.getFirst().getSessionsPerWeek()).isNull();
        assertThat(phases.getFirst().getTargetSpeedKmh()).isEqualByComparingTo("25.50");
        assertThat(phases.getFirst().getDistanceM()).isEqualByComparingTo("1500");
        assertThat(TrainingPlanPhases.phaseOn(plan, LocalDate.of(2027, 1, 10))).isPresent();
        assertThat(TrainingPlanPhases.toDtos(plan, 180).getFirst().getEndDate()).isEqualTo(LocalDate.of(2027, 1, 10));
    }

    @Test void newSettingsRequirePositiveSpeedAndDistance() {
        var input = settings();
        input.setTargetSpeedKmh(BigDecimal.ZERO);
        assertThatThrownBy(() -> TrainingPlanPhases.build(plan, List.of(input), 180)).isInstanceOf(IllegalArgumentException.class);
        input.setTargetSpeedKmh(BigDecimal.TEN);
        input.setDistanceM(null);
        assertThatThrownBy(() -> TrainingPlanPhases.build(plan, List.of(input), 180)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void legacyPhasePayloadRemainsSupported() {
        var input = settings();
        input.setName("Giáo án cũ");
        input.setWeeks(1);
        input.setSessionsPerWeek(3);
        assertThat(TrainingPlanPhases.build(plan, List.of(input), 180).getFirst().getDurationWeeks()).isEqualTo(1);
    }

    @Test void legacyUpperBoundOfFortyIsPreservedWhenResolvingTheMissingLowerBound() {
        var legacy = TrainingPlanPhases.build(plan, List.of(settings()), 180).getFirst();
        legacy.setHrLimitBpm(40);
        plan.getPhases().add(legacy);

        var response = TrainingPlanPhases.toDtos(plan, 180).getFirst();
        assertThat(response.getMinHeartRate()).isEqualTo(39);
        assertThat(response.getMaxHeartRate()).isEqualTo(40);
    }

    @Test void phaseRejectsALowerBoundEqualToItsEffectiveUpperBound() {
        var input = settings();
        input.setMinHeartRate(180);
        assertThatThrownBy(() -> TrainingPlanPhases.build(plan, List.of(input), 180))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
