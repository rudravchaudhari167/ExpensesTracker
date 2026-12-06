package com.rudra.expense_tracker.controller;

import com.rudra.expense_tracker.dto.ai.*;
import com.rudra.expense_tracker.service.AiFinancialService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

/**
 * REST endpoints exposing Spring AI financial analysis, smart budget recommendations,
 * and interactive personal finance chat backed strictly by server-side transaction data.
 */
@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/ai")
public class AiFinancialController {

    private final AiFinancialService aiFinancialService;

    public AiFinancialController(AiFinancialService aiFinancialService) {
        this.aiFinancialService = aiFinancialService;
    }

    /**
     * Reports Spring AI provider readiness (never exposes secrets).
     */
    @GetMapping("/status")
    public AiStatusResponse getStatus() {
        return aiFinancialService.getStatus();
    }

    /**
     * Retrieves the AI Insights Dashboard combining deterministic metrics and Spring AI insights.
     */
    @GetMapping("/insights")
    public AiInsightsDashboardResponse getInsights(
            Principal principal,
            @RequestParam(defaultValue = "INR") String currency,
            @RequestParam(defaultValue = "false") boolean refresh) {
        return aiFinancialService.getInsightsDashboard(principal, currency, refresh);
    }

    /**
     * Triggers a fresh AI expense analysis and regenerates narrative insights.
     */
    @PostMapping("/analyze")
    public AiInsightsDashboardResponse analyzeExpenses(
            Principal principal,
            @RequestParam(defaultValue = "INR") String currency) {
        return aiFinancialService.getInsightsDashboard(principal, currency, true);
    }

    /**
     * Retrieves smart monthly budget recommendations and spending alerts.
     */
    @GetMapping("/budgets")
    public AiBudgetsResponse getSmartBudgets(
            Principal principal,
            @RequestParam(defaultValue = "INR") String currency) {
        return aiFinancialService.getSmartBudgets(principal, currency);
    }

    /**
     * Interactive AI Financial Assistant chatbot grounded in the caller's verified database data.
     */
    @PostMapping("/chat")
    public AiChatResponse chat(
            Principal principal,
            @Valid @RequestBody AiChatRequest request) {
        return aiFinancialService.chat(principal, request);
    }
}
