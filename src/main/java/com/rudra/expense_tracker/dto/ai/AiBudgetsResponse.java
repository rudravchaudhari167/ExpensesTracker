package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;
import java.util.List;

/**
 * Smart budget recommendations response payload.
 */
public record AiBudgetsResponse(
        boolean hasData,
        boolean aiPowered,
        String aiStatus,
        String currency,
        BigDecimal currentMonthExpenses,
        BigDecimal estimatedMonthlySavingsPotential,
        List<AiBudgetRecommendationDto> recommendations,
        List<String> warnings,
        List<AiAnomalyAlertDto> anomalyAlerts,
        String generatedAt
) {
}
