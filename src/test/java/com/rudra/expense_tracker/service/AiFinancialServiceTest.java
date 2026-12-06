package com.rudra.expense_tracker.service;

import com.rudra.expense_tracker.dto.ai.*;
import com.rudra.expense_tracker.entity.Transaction;
import com.rudra.expense_tracker.entity.TransactionType;
import com.rudra.expense_tracker.repository.AllowanceCycleRepository;
import com.rudra.expense_tracker.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiFinancialServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private AllowanceCycleRepository allowanceCycleRepository;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    private FinancialDataScopeService scopeService;
    private AiFinancialAnalyticsService analyticsService;
    private List<Transaction> sampleTransactions;

    @BeforeEach
    void setUp() {
        scopeService = new FinancialDataScopeService(transactionRepository, allowanceCycleRepository);
        analyticsService = new AiFinancialAnalyticsService(scopeService);
        sampleTransactions = List.of(
                new Transaction(1L, "Stipend", new BigDecimal("15000.00"), TransactionType.INCOME, "Salary", LocalDate.of(2026, 12, 1)),
                new Transaction(2L, "Cafe Coffee", new BigDecimal("400.00"), TransactionType.EXPENSE, "Coffee", LocalDate.of(2026, 12, 2)),
                new Transaction(3L, "Cafe Coffee", new BigDecimal("400.00"), TransactionType.EXPENSE, "Coffee", LocalDate.of(2026, 12, 3)),
                new Transaction(4L, "Groceries", new BigDecimal("2200.00"), TransactionType.EXPENSE, "Groceries", LocalDate.of(2026, 12, 4))
        );
    }

    @Test
    @DisplayName("getInsightsDashboard() uses Spring AI structured output when API key is configured")
    void testGetInsightsDashboard_LiveAi() {
        when(transactionRepository.findAll()).thenReturn(sampleTransactions);
        when(allowanceCycleRepository.findFirstByActiveTrueOrderByStartDateDesc()).thenReturn(Optional.empty());

        AiStructuredInsightsDto aiOutput = new AiStructuredInsightsDto(
                "Strong savings discipline with 80.0% retention.",
                "Groceries leads overall spending while frequent coffee visits add up.",
                List.of("Repeated Cafe Coffee visits (₹800.00)"),
                List.of("Cut Coffee outings by 20% to save ₹160.00/month"),
                List.of("Brew coffee at home three days a week."),
                List.of()
        );

        when(chatClient.prompt()
                .system(anyString())
                .user(anyString())
                .call()
                .entity(AiStructuredInsightsDto.class))
                .thenReturn(aiOutput);

        AiFinancialService service = new AiFinancialService(
                scopeService, analyticsService, chatClient, "sk-test-valid-key", "https://api.openai.com", "gpt-4o-mini"
        );

        Principal principal = () -> "rudra";
        AiInsightsDashboardResponse response = service.getInsightsDashboard(principal, "INR", false);

        assertTrue(response.hasData());
        assertTrue(response.aiPowered());
        assertEquals("LIVE_AI", response.aiStatus());
        assertEquals("Strong savings discipline with 80.0% retention.", response.financialHealthSummary());
        assertEquals("Groceries", response.biggestCategory().category());
    }

    @Test
    @DisplayName("getInsightsDashboard() falls back gracefully when API key is not configured")
    void testGetInsightsDashboard_NoApiKey() {
        when(transactionRepository.findAll()).thenReturn(sampleTransactions);
        when(allowanceCycleRepository.findFirstByActiveTrueOrderByStartDateDesc()).thenReturn(Optional.empty());

        AiFinancialService service = new AiFinancialService(
                scopeService, analyticsService, chatClient, "not-configured", "https://api.openai.com", "gpt-4o-mini"
        );

        AiInsightsDashboardResponse response = service.getInsightsDashboard(null, "INR", false);

        assertTrue(response.hasData());
        assertFalse(response.aiPowered());
        assertEquals("FALLBACK_NO_API_KEY", response.aiStatus());
        assertNotNull(response.financialHealthSummary());
        assertFalse(response.budgetRecommendations().isEmpty());
        verifyNoInteractions(chatClient);
    }

    @Test
    @DisplayName("getInsightsDashboard() falls back gracefully when Spring AI throws an exception")
    void testGetInsightsDashboard_ApiErrorFallback() {
        when(transactionRepository.findAll()).thenReturn(sampleTransactions);
        when(allowanceCycleRepository.findFirstByActiveTrueOrderByStartDateDesc()).thenReturn(Optional.empty());

        when(chatClient.prompt()
                .system(anyString())
                .user(anyString())
                .call()
                .entity(AiStructuredInsightsDto.class))
                .thenThrow(new RuntimeException("429 Too Many Requests"));

        AiFinancialService service = new AiFinancialService(
                scopeService, analyticsService, chatClient, "sk-test-valid-key", "https://api.openai.com", "gpt-4o-mini"
        );

        AiInsightsDashboardResponse response = service.getInsightsDashboard(null, "INR", true);

        assertTrue(response.hasData());
        assertFalse(response.aiPowered());
        assertEquals("FALLBACK_ERROR", response.aiStatus());
        assertFalse(response.practicalSavingTips().isEmpty());
    }

    @Test
    @DisplayName("chat() handles empty transaction history without calling LLM")
    void testChat_EmptyTransactions() {
        when(transactionRepository.findAll()).thenReturn(List.of());
        when(allowanceCycleRepository.findFirstByActiveTrueOrderByStartDateDesc()).thenReturn(Optional.empty());

        AiFinancialService service = new AiFinancialService(
                scopeService, analyticsService, chatClient, "sk-test-valid-key", "https://api.openai.com", "gpt-4o-mini"
        );

        AiChatResponse reply = service.chat(null, new AiChatRequest("Where am I wasting money?", "INR", "sess-1", List.of()));

        assertFalse(reply.aiPowered());
        assertEquals("EMPTY_DATA", reply.aiStatus());
        assertTrue(reply.reply().toLowerCase().contains("don't have any recorded transactions"));
        verifyNoInteractions(chatClient);
    }

    @Test
    @DisplayName("chat() returns live Spring AI reply when configured")
    void testChat_LiveAi() {
        when(transactionRepository.findAll()).thenReturn(sampleTransactions);
        when(allowanceCycleRepository.findFirstByActiveTrueOrderByStartDateDesc()).thenReturn(Optional.empty());

        when(chatClient.prompt()
                .system(anyString())
                .user(anyString())
                .call()
                .content())
                .thenReturn("You spent ₹800.00 on Coffee across 2 visits.");

        AiFinancialService service = new AiFinancialService(
                scopeService, analyticsService, chatClient, "sk-test-valid-key", "https://api.openai.com", "gpt-4o-mini"
        );

        AiChatResponse reply = service.chat(
                () -> "rudra",
                new AiChatRequest("How much did I spend on coffee?", "INR", "sess-1", List.of())
        );

        assertTrue(reply.aiPowered());
        assertEquals("LIVE_AI", reply.aiStatus());
        assertEquals("You spent ₹800.00 on Coffee across 2 visits.", reply.reply());
        assertFalse(reply.suggestedFollowUps().isEmpty());
    }

    @Test
    @DisplayName("getStatus() reports configured status without exposing API key")
    void testStatus_NeverExposesKey() {
        AiFinancialService configured = new AiFinancialService(
                scopeService, analyticsService, chatClient, "sk-secret-value-123", "https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-2.5-flash"
        );
        AiStatusResponse status = configured.getStatus();

        assertTrue(status.configured());
        assertEquals("Google Gemini (OpenAI-compat)", status.provider());
        assertEquals("gemini-2.5-flash", status.model());
    }
}
