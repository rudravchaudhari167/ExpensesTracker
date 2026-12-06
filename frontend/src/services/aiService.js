import api from './api';

/**
 * Spring AI Financial Intelligence Service
 * Communicates with /api/ai/* REST endpoints on the Spring Boot backend.
 */
export const aiService = {
  getStatus: async () => {
    return api.get('/ai/status');
  },

  getInsights: async (currency = 'INR', refresh = false) => {
    const params = new URLSearchParams({
      currency,
      refresh: refresh ? 'true' : 'false',
    });
    return api.get(`/ai/insights?${params.toString()}`);
  },

  analyzeExpenses: async (currency = 'INR') => {
    const params = new URLSearchParams({ currency });
    return api.post(`/ai/analyze?${params.toString()}`, {});
  },

  getSmartBudgets: async (currency = 'INR') => {
    const params = new URLSearchParams({ currency });
    return api.get(`/ai/budgets?${params.toString()}`);
  },

  chat: async ({ message, currency = 'INR', sessionId = '', history = [] }) => {
    return api.post('/ai/chat', {
      message,
      currency,
      sessionId,
      history,
    });
  },
};

export default aiService;
