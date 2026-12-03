package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlanTypeGuideTest {

    @ParameterizedTest
    @ValueSource(strings = {"Sức bền", "Tốc độ", "Phục hồi", "Kỹ thuật", "Khác"})
    void customGuideAppliesToEveryPlanType(String type) {
        var checked = PlanTypeGuide.require(type, " Đi đều ", List.of("Quan sát\ndáng đi", "Đo nhịp tim"));
        var guide = PlanTypeGuide.forPlan(TrainingPlan.builder()
                .planType(checked.type()).customSummary(checked.customSummary()).customSteps(checked.customSteps()).build());

        assertThat(guide.summary()).isEqualTo("Đi đều");
        assertThat(guide.steps()).containsExactly("Quan sát dáng đi", "Đo nhịp tim");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Sức bền", "Tốc độ", "Phục hồi", "Kỹ thuật"})
    void defaultsDescribeWorkAndThreeSegmentsWithoutFixedMinutes(String type) {
        var guide = PlanTypeGuide.forPlan(TrainingPlan.builder().planType(type).build());

        assertThat(String.join(" ", guide.steps())).doesNotContain("phút").contains("ba đoạn");
    }

    @Test
    void standardPlanRejectsCustomGuidesBeyondExistingLimits() {
        assertThatThrownBy(() -> PlanTypeGuide.require("Tốc độ", "a".repeat(1001), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PlanTypeGuide.require("Tốc độ", null, Collections.nCopies(16, "Đo nhịp tim")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PlanTypeGuide.require("Tốc độ", null, List.of("a".repeat(301))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void customSummaryKeepsDefaultStepsWhenNoStepsAreSupplied() {
        var checked = PlanTypeGuide.require("Tốc độ", "Theo dõi dáng đi", List.of());
        var guide = PlanTypeGuide.forPlan(TrainingPlan.builder().planType(checked.type())
                .customSummary(checked.customSummary()).customSteps(checked.customSteps()).build());

        assertThat(guide.summary()).isEqualTo("Theo dõi dáng đi");
        assertThat(String.join(" ", guide.steps())).contains("ba đoạn");
    }

    @Test
    void otherPlanStillRequiresSummaryAndSteps() {
        assertThatThrownBy(() -> PlanTypeGuide.require("Khác", null, List.of("Đi bộ")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PlanTypeGuide.require("Khác", "Mô tả", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
