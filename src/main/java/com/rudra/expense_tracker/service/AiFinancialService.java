package com.rudra.expense_tracker.service;

import com.rudra.expense_tracker.dto.ai.*;
import com.rudra.expense_tracker.entity.AllowanceCycle;
import com.rudra.expense_tracker.entity.Transaction;
import com.rudra.expense_tracker.service.AiFinancialAnalyticsService.FinancialSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.Principal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates Spring AI ChatClient calls with deterministic backend financial calculations.
 * Enforces data minimization, server-side scoping, structured output validation, and
 * graceful fallback handling when API keys are absent or external LLM calls fail.
 */
@Service
public class AiFinancialService {

    private static final Logger log = LoggerFactory.getLogger(AiFinancialService.class);
    private static final int MAX_CACHE_ENTRIES = 64;

    private static final String INSIGHTS_SYSTEM_PROMPT = """
            You are Spendl AI, an expert personal finance analyst inside the Spendl Expense Tracker app.
            Analyze ONLY the verified backend financial metrics provided in the user prompt.
            Rules:
            1. Never invent, estimate, or alter numerical figures—use exact numbers and the provided currency symbol from the context.
            2. Identify the highest spending areas, money-wasting patterns, unusual increases, and practical savings actions.
            3. Keep every bullet concise, specific, actionable, and grounded in actual categories or transactions from the context.
            4. Never reference internal IDs or sensitive personal information.
            """;

    private static final String CHAT_SYSTEM_PROMPT = """
            You are Spendl AI Assistant, a friendly, concise, data-driven personal finance advisor.
            Answer the user's question using ONLY the verified financial snapshot provided below.
            Rules:
            1. Every number, category total, comparison, or transaction you cite MUST come directly from the verified snapshot.
            2. If the user asks about a category or month with zero spending, state clearly that ₹0 / 0 was recorded for it.
            3. When giving savings advice (e.g., how to save a specific amount next month), break down concrete cuts across actual categories from their data.
            4. Keep responses clear, well-structured (short paragraphs or bullet points), and under 220 words unless detailed breakdown is requested.
            5. Never fabricate data or expose sensitive internal IDs.
            """;

    private final FinancialDataScopeService scopeService;
    private final AiFinancialAnalyticsService analyticsService;
    private final ChatClient chatClient;
    private final String apiKey;
    private final String baseUrl;
    private final String modelName;
    private final Map<String, CachedAiNarrative> insightsCache = new ConcurrentHashMap<>();

    @Autowired
    public AiFinancialService(
            FinancialDataScopeService scopeService,
            AiFinancialAnalyticsService analyticsService,
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
            @Value("${spring.ai.openai.api-key:not-configured}") String apiKey,
            @Value("${spring.ai.openai.base-url:https://api.openai.com}") String baseUrl,
            @Value("${spring.ai.openai.chat.model:gpt-4o-mini}") String modelName) {
        this.scopeService = scopeService;
        this.analyticsService = analyticsService;
        ChatClient.Builder builder = chatClientBuilderProvider != null ? chatClientBuilderProvider.getIfAvailable() : null;
        this.chatClient = builder != null ? builder.build() : null;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "https://api.openai.com";
        this.modelName = modelName != null ? modelName.trim() : "gpt-4o-mini";
    }

    /**
     * Package-private constructor for unit testing with a mocked ChatClient.
     */
    AiFinancialService(
            FinancialDataScopeService scopeService,
            AiFinancialAnalyticsService analyticsService,
            ChatClient chatClient,
            String apiKey,
            String baseUrl,
            String modelName) {
        this.scopeService = scopeService;
        this.analyticsService = analyticsService;
        this.chatClient = chatClient;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "https://api.openai.com";
        this.modelName = modelName != null ? modelName.trim() : "gpt-4o-mini";
    }

    /**
     * Returns AI provider readiness without ever exposing secrets.
     */
    public AiStatusResponse getStatus() {
        return new AiStatusResponse(
                isAiConfigured(),
                detectProviderLabel(),
                modelName
        );
    }

    /**
     * Generates the full AI Insights Dashboard combining deterministic backend math
     * with Spring AI structured financial insights.
     */
    public AiInsightsDashboardResponse getInsightsDashboard(Principal principal, String currency, boolean forceRefresh) {
        String scopeKey = scopeService.resolveScopeKey(principal);
        List<Transaction> transactions = scopeService.loadScopedTransactions(principal);
        Optional<AllowanceCycle> activeCycle = scopeService.loadActiveAllowanceCycle();
        FinancialSnapshot snapshot = analyticsService.analyze(transactions, activeCycle, currency);

        if (!snapshot.hasData()) {
            AiStructuredInsightsDto emptyInsights = analyticsService.buildDeterministicInsights(snapshot);
            return buildDashboardResponse(snapshot, emptyInsights, false, "EMPTY_DATA");
        }

        String fingerprint = scopeService.computeDataFingerprint(transactions, activeCycle);
        String cacheKey = scopeKey + ":" + snapshot.currency() + ":" + fingerprint;

        if (!forceRefresh) {
            CachedAiNarrative cached = insightsCache.get(cacheKey);
            if (cached != null) {
                return buildDashboardResponse(snapshot, cached.insights(), cached.aiPowered(), cached.aiStatus());
            }
        }

        AiStructuredInsightsDto deterministic = analyticsService.buildDeterministicInsights(snapshot);
        AiStructuredInsightsDto finalInsights = deterministic;
        boolean aiPowered = false;
        String aiStatus;

        if (!isAiConfigured()) {
            aiStatus = "FALLBACK_NO_API_KEY";
        } else {
            try {
                AiStructuredInsightsDto llmResult = chatClient.prompt()
                        .system(INSIGHTS_SYSTEM_PROMPT)
                        .user("Analyze this verified user financial snapshot and generate structured personal finance insights:\n\n"
                                + snapshot.sanitizedPromptContext())
                        .call()
                        .entity(AiStructuredInsightsDto.class);

                if (isValidStructuredOutput(llmResult)) {
                    finalInsights = mergeWithDeterministicDefaults(llmResult, deterministic);
                    aiPowered = true;
                    aiStatus = "LIVE_AI";
                    cacheNarrative(cacheKey, finalInsights, true, aiStatus);
                } else {
                    log.warn("Spring AI returned empty or incomplete structured insights; falling back to deterministic analysis.");
                    aiStatus = "FALLBACK_INVALID_RESPONSE";
                }
            } catch (Exception ex) {
                log.warn("Spring AI insights generation failed ({}): {}", ex.getClass().getSimpleName(), ex.getMessage());
                aiStatus = "FALLBACK_ERROR";
            }
        }

        return buildDashboardResponse(snapshot, finalInsights, aiPowered, aiStatus);
    }

    /**
     * Returns smart monthly budget recommendations and spending anomaly alerts.
     */
    public AiBudgetsResponse getSmartBudgets(Principal principal, String currency) {
        AiInsightsDashboardResponse dashboard = getInsightsDashboard(principal, currency, false);
        return new AiBudgetsResponse(
                dashboard.hasData(),
                dashboard.aiPowered(),
                dashboard.aiStatus(),
                dashboard.currency(),
                dashboard.monthlyComparison().currentMonthExpense(),
                dashboard.estimatedMonthlySavingsPotential(),
                dashboard.budgetRecommendations(),
                dashboard.budgetWarnings(),
                dashboard.anomalyAlerts(),
                dashboard.generatedAt()
        );
    }

    /**
     * Answers conversational personal finance questions grounded strictly in the user's real DB data.
     */
    public AiChatResponse chat(Principal principal, AiChatRequest request) {
        String userMessage = request.message() != null ? request.message().trim() : "";
        List<Transaction> transactions = scopeService.loadScopedTransactions(principal);
        Optional<AllowanceCycle> activeCycle = scopeService.loadActiveAllowanceCycle();
        FinancialSnapshot snapshot = analyticsService.analyze(transactions, activeCycle, request.currency());

        List<String> followUps = buildSuggestedFollowUps(snapshot);

        if (!snapshot.hasData()) {
            return new AiChatResponse(
                    analyticsService.buildDeterministicChatReply(snapshot, userMessage),
                    false,
                    "EMPTY_DATA",
                    List.of(
                            "How do I start tracking my monthly expenses?",
                            "What categories should I track first?"
                    ),
                    Instant.now().toString()
            );
        }

        if (!isAiConfigured()) {
            return new AiChatResponse(
                    analyticsService.buildDeterministicChatReply(snapshot, userMessage),
                    false,
                    "FALLBACK_NO_API_KEY",
                    followUps,
                    Instant.now().toString()
            );
        }

        try {
            String userPrompt = buildChatUserPrompt(snapshot, request.history(), userMessage);
            String reply = chatClient.prompt()
                    .system(CHAT_SYSTEM_PROMPT)
                    .user(userPrompt)
                    .call()
                    .content();

            if (reply == null || reply.isBlank()) {
                log.warn("Spring AI returned blank chat reply; using deterministic grounded answer.");
                return new AiChatResponse(
                        analyticsService.buildDeterministicChatReply(snapshot, userMessage),
                        false,
                        "FALLBACK_INVALID_RESPONSE",
                        followUps,
                        Instant.now().toString()
                );
            }

            return new AiChatResponse(
                    reply.trim(),
                    true,
                    "LIVE_AI",
                    followUps,
                    Instant.now().toString()
            );
        } catch (Exception ex) {
            log.warn("Spring AI chat call failed ({}): {}", ex.getClass().getSimpleName(), ex.getMessage());
            return new AiChatResponse(
                    analyticsService.buildDeterministicChatReply(snapshot, userMessage),
                    false,
                    "FALLBACK_ERROR",
                    followUps,
                    Instant.now().toString()
            );
        }
    }

    boolean isAiConfigured() {
        return chatClient != null
                && !apiKey.isBlank()
                && !"not-configured".equalsIgnoreCase(apiKey)
                && !"your_openai_api_key_here".equalsIgnoreCase(apiKey);
    }

    private String detectProviderLabel() {
        String lowerUrl = baseUrl.toLowerCase(Locale.ROOT);
        if (lowerUrl.contains("generativelanguage.googleapis.com")) return "Google Gemini (OpenAI-compat)";
        if (lowerUrl.contains("groq.com")) return "Groq";
        if (lowerUrl.contains("openrouter.ai")) return "OpenRouter";
        if (lowerUrl.contains("localhost") || lowerUrl.contains("127.0.0.1")) return "Local LLM / Ollama";
        return "OpenAI";
    }

    private String buildChatUserPrompt(FinancialSnapshot snapshot, List<AiChatTurn> history, String userMessage) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== VERIFIED USER FINANCIAL SNAPSHOT ===\n");
        sb.append(snapshot.sanitizedPromptContext()).append("\n");

        if (history != null && !history.isEmpty()) {
            sb.append("=== RECENT CONVERSATION CONTEXT ===\n");
            int start = Math.max(0, history.size() - 6);
            for (int i = start; i < history.size(); i++) {
                AiChatTurn turn = history.get(i);
                if (turn == null || turn.content() == null || turn.content().isBlank()) continue;
                String role = "assistant".equalsIgnoreCase(turn.role()) ? "Assistant" : "User";
                sb.append(role).append(": ").append(scopeService.sanitizeLabel(turn.content(), 400)).append("\n");
            }
            sb.append("\n");
        }

        sb.append("=== CURRENT USER QUESTION ===\n");
        sb.append(scopeService.sanitizeLabel(userMessage, 1000));
        return sb.toString();
    }

    private boolean isValidStructuredOutput(AiStructuredInsightsDto dto) {
        if (dto == null) return false;
        boolean hasHealth = dto.financialHealthSummary() != null && !dto.financialHealthSummary().isBlank();
        boolean hasBehavior = dto.spendingBehaviorSummary() != null && !dto.spendingBehaviorSummary().isBlank();
        return hasHealth || hasBehavior;
    }

    private AiStructuredInsightsDto mergeWithDeterministicDefaults(
            AiStructuredInsightsDto ai,
            AiStructuredInsightsDto fallback) {
        return new AiStructuredInsightsDto(
                nonBlankOrDefault(ai.financialHealthSummary(), fallback.financialHealthSummary()),
                nonBlankOrDefault(ai.spendingBehaviorSummary(), fallback.spendingBehaviorSummary()),
                nonEmptyOrDefault(ai.moneyWastingHabits(), fallback.moneyWastingHabits()),
                nonEmptyOrDefault(ai.reductionOpportunities(), fallback.reductionOpportunities()),
                nonEmptyOrDefault(ai.practicalSavingTips(), fallback.practicalSavingTips()),
                nonEmptyOrDefault(ai.budgetWarnings(), fallback.budgetWarnings())
        );
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }

    private List<String> nonEmptyOrDefault(List<String> list, List<String> fallback) {
        if (list == null) return fallback;
        List<String> cleaned = list.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim())
                .limit(6)
                .toList();
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private void cacheNarrative(String key, AiStructuredInsightsDto insights, boolean aiPowered, String status) {
        if (insightsCache.size() >= MAX_CACHE_ENTRIES) {
            insightsCache.clear();
        }
        insightsCache.put(key, new CachedAiNarrative(insights, aiPowered, status));
    }

    private List<String> buildSuggestedFollowUps(FinancialSnapshot snapshot) {
        List<String> prompts = new ArrayList<>();
        prompts.add("Where am I wasting the most money?");
        if (snapshot.biggestCategory() != null) {
            prompts.add("How much did I spend on " + snapshot.biggestCategory().category() + " this month?");
        } else {
            prompts.add("Which category has the highest expenses?");
        }
        prompts.add("How can I save " + snapshot.currencySymbol() + "2,000 next month?");
        prompts.add("Compare my spending this month with last month.");
        return prompts;
    }

    private AiInsightsDashboardResponse buildDashboardResponse(
            FinancialSnapshot snapshot,
            AiStructuredInsightsDto insights,
            boolean aiPowered,
            String aiStatus) {
        return new AiInsightsDashboardResponse(
                snapshot.hasData(),
                aiPowered,
                aiStatus,
                snapshot.currency(),
                snapshot.totalTransactions(),
                snapshot.totalIncome(),
                snapshot.totalExpenses(),
                snapshot.netBalance(),
                snapshot.savingsRatePercent(),
                snapshot.healthScoreLabel(),
                snapshot.healthScore(),
                snapshot.biggestCategory(),
                snapshot.topCategories(),
                snapshot.monthlyTrend(),
                snapshot.monthlyComparison(),
                snapshot.unnecessaryExpenses(),
                snapshot.budgetRecommendations(),
                snapshot.anomalyAlerts(),
                snapshot.estimatedMonthlySavingsPotential(),
                insights.financialHealthSummary(),
                insights.spendingBehaviorSummary(),
                insights.moneyWastingHabits(),
                insights.reductionOpportunities(),
                insights.practicalSavingTips(),
                insights.budgetWarnings(),
                Instant.now().toString()
        );
    }

    private record CachedAiNarrative(AiStructuredInsightsDto insights, boolean aiPowered, String aiStatus) {
    }
}
