package com.rudra.expense_tracker.controller;

import com.rudra.expense_tracker.dto.ai.*;
import com.rudra.expense_tracker.exception.GlobalExceptionHandler;
import com.rudra.expense_tracker.service.AiFinancialService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AiFinancialControllerTest {

    @Mock
    private AiFinancialService aiFinancialService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AiFinancialController controller = new AiFinancialController(aiFinancialService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/ai/status returns provider status")
    void testGetStatus() throws Exception {
        when(aiFinancialService.getStatus()).thenReturn(new AiStatusResponse(false, "OpenAI", "gpt-4o-mini"));

        mockMvc.perform(get("/api/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.provider").value("OpenAI"))
                .andExpect(jsonPath("$.model").value("gpt-4o-mini"));
    }

    @Test
    @DisplayName("GET /api/ai/insights returns insights dashboard JSON")
    void testGetInsights() throws Exception {
        AiInsightsDashboardResponse stub = new AiInsightsDashboardResponse(
                true, true, "LIVE_AI", "INR", 4,
                new BigDecimal("10000.00"), new BigDecimal("2500.00"), new BigDecimal("7500.00"),
                75.0, "Excellent", 88,
                new AiCategoryStatDto("Food", new BigDecimal("1500.00"), 60.0, 2, new BigDecimal("1500.00"), BigDecimal.ZERO, null),
                List.of(), List.of(),
                new AiMonthlyComparisonDto("December 2026", "November 2026", new BigDecimal("2500.00"), BigDecimal.ZERO, new BigDecimal("10000.00"), BigDecimal.ZERO, null, "NEW_ACTIVITY"),
                List.of(), List.of(), List.of(), new BigDecimal("300.00"),
                "Healthy finances.", "Food leads your spending.",
                List.of(), List.of(), List.of("Save 20%."), List.of(), "2026-12-06T12:00:00Z"
        );
        when(aiFinancialService.getInsightsDashboard(any(), eq("INR"), eq(false))).thenReturn(stub);

        mockMvc.perform(get("/api/ai/insights?currency=INR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasData").value(true))
                .andExpect(jsonPath("$.aiPowered").value(true))
                .andExpect(jsonPath("$.biggestCategory.category").value("Food"));
    }

    @Test
    @DisplayName("POST /api/ai/chat validates blank message with 400 Bad Request")
    void testChatValidation() throws Exception {
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \",\"currency\":\"INR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"));
    }

    @Test
    @DisplayName("POST /api/ai/chat returns assistant reply")
    void testChatSuccess() throws Exception {
        when(aiFinancialService.chat(any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResponse("You spent ₹1,500 on Food.", true, "LIVE_AI", List.of(), "2026-12-06T12:00:00Z"));

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"How much on food?\",\"currency\":\"INR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("You spent ₹1,500 on Food."))
                .andExpect(jsonPath("$.aiPowered").value(true));
    }
}
