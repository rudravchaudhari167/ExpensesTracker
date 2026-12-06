package com.rudra.expense_tracker.dto.ai;

import java.util.List;

/**
 * Structured output schema populated by Spring AI from verified backend metrics.
 */
public record AiStructuredInsightsDto(
        String financialHealthSummary,
        String spendingBehaviorSummary,
        List<String> moneyWastingHabits,
        List<String> reductionOpportunities,
        List<String> practicalSavingTips,
        List<String> budgetWarnings
) {
}
