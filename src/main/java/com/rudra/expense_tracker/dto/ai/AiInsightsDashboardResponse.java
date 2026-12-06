package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;
import java.util.List;

/**
 * Complete AI Insights Dashboard payload combining deterministic financial metrics with Spring AI insights.
 */
public record AiInsightsDashboardResponse(
        boolean hasData,
        boolean aiPowered,
        String aiStatus,
        String currency,
        int totalTransactions,
        BigDecimal totalIncome,
        BigDecimal totalExpenses,
        BigDecimal netBalance,
        double savingsRatePercent,
        String healthScoreLabel,
        int healthScore,
        AiCategoryStatDto biggestCategory,
        List<AiCategoryStatDto> topCategories,
        List<AiMonthlyTrendPointDto> monthlyTrend,
        AiMonthlyComparisonDto monthlyComparison,
        List<AiUnnecessaryExpenseDto> unnecessaryExpenses,
        List<AiBudgetRecommendationDto> budgetRecommendations,
        List<AiAnomalyAlertDto> anomalyAlerts,
        BigDecimal estimatedMonthlySavingsPotential,
        String financialHealthSummary,
        String spendingBehaviorSummary,
        List<String> moneyWastingHabits,
        List<String> reductionOpportunities,
        List<String> practicalSavingTips,
        List<String> budgetWarnings,
        String generatedAt
) {
}
