import React, { useState, useRef, useEffect, useId } from 'react';
import {
  Sparkles,
  Send,
  X,
  RotateCcw,
  Bot,
  User,
  BrainCircuit,
  ArrowUpRight,
} from 'lucide-react';
import aiService from '../../services/aiService';
import { getCurrencySymbol } from '../../utils/currency';
import { buildOfflineAiChatReply } from '../../utils/aiFallback';
import './AiAssistantChatbot.css';

function createMessageId(prefix) {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Math.random().toString(36).slice(2, 10)}`;
}

/**
 * Safely renders simple markdown (**bold** and bullet lines) as React nodes without innerHTML.
 */
function FormattedReply({ text }) {
  const lines = String(text || '').split('\n');

  const renderInlineBold = (line, lineKey) => {
    const parts = line.split(/(\*\*[^*]+\*\*)/g);
    return parts.map((part, idx) => {
      if (part.startsWith('**') && part.endsWith('**') && part.length > 4) {
        return <strong key={`${lineKey}-${idx}`}>{part.slice(2, -2)}</strong>;
      }
      return <React.Fragment key={`${lineKey}-${idx}`}>{part}</React.Fragment>;
    });
  };

  return (
    <div className="ai-formatted-reply">
      {lines.map((line, i) => {
        const trimmed = line.trim();
        if (!trimmed) return <div key={i} className="ai-reply-spacer" />;
        if (trimmed.startsWith('- ') || trimmed.startsWith('• ')) {
          return (
            <div key={i} className="ai-reply-bullet">
              <span aria-hidden="true">•</span>
              <span>{renderInlineBold(trimmed.slice(2), i)}</span>
            </div>
          );
        }
        return <p key={i}>{renderInlineBold(trimmed, i)}</p>;
      })}
    </div>
  );
}

export function AiAssistantChatbot({
  isOpen,
  onToggle,
  onClose,
  currency = 'INR',
  transactions = [],
  summary = {},
  isDemoMode = false,
  onNavigateInsights,
}) {
  const symbol = getCurrencySymbol(currency);
  const inputId = useId();
  const [sessionId, setSessionId] = useState(() => createMessageId('sess'));
  const [input, setInput] = useState('');
  const [sending, setSending] = useState(false);
  const [messages, setMessages] = useState(() => [
    {
      id: 'welcome',
      role: 'assistant',
      content:
        'Hi! I am **Spendl AI**, your personal finance assistant. Ask me anything about your real transactions, spending habits, monthly comparisons, or how to save more!',
      aiPowered: false,
      suggestedFollowUps: [],
    },
  ]);

  const messagesEndRef = useRef(null);
  const inputRef = useRef(null);

  const quickPrompts = [
    'Where am I wasting the most money?',
    'How much did I spend on food this month?',
    'Which category has the highest expenses?',
    `How can I save ${symbol}2,000 next month?`,
    'Compare my spending this month with last month.',
    'What are my unnecessary expenses?',
  ];

  useEffect(() => {
    if (isOpen && messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages, isOpen, sending]);

  useEffect(() => {
    if (isOpen) {
      const timer = setTimeout(() => {
        inputRef.current?.focus();
      }, 80);
      return () => clearTimeout(timer);
    }
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, onClose]);

  const handleReset = () => {
    setSessionId(createMessageId('sess'));
    setMessages([
      {
        id: createMessageId('welcome'),
        role: 'assistant',
        content:
          'Started a fresh conversation. Ask me anything about your expenses, budgets, or savings goals!',
        aiPowered: false,
        suggestedFollowUps: [],
      },
    ]);
  };

  const sendQuestion = async (questionText) => {
    const trimmed = questionText.trim();
    if (!trimmed || sending) return;

    const userMsg = {
      id: createMessageId('user'),
      role: 'user',
      content: trimmed,
    };

    const recentHistory = messages
      .filter((m) => m.id !== 'welcome' && !String(m.id).startsWith('welcome-'))
      .slice(-8)
      .map((m) => ({ role: m.role, content: m.content }));

    setMessages((prev) => [...prev, userMsg]);
    setInput('');
    setSending(true);

    try {
      if (isDemoMode) {
        const offline = buildOfflineAiChatReply(trimmed, transactions, summary, currency);
        setMessages((prev) => [
          ...prev,
          {
            id: createMessageId('bot'),
            role: 'assistant',
            content: offline.reply,
            aiPowered: false,
          },
        ]);
        return;
      }

      const res = await aiService.chat({
        message: trimmed,
        currency,
        sessionId,
        history: recentHistory,
      });

      setMessages((prev) => [
        ...prev,
        {
          id: createMessageId('bot'),
          role: 'assistant',
          content: res?.reply || 'I could not generate a response right now.',
          aiPowered: Boolean(res?.aiPowered),
          suggestedFollowUps: Array.isArray(res?.suggestedFollowUps) ? res.suggestedFollowUps : [],
        },
      ]);
    } catch (err) {
      // Seamless fallback to local transaction analysis if backend is unreachable (status 0 or 404 SPA fallback)
      if (err?.status === 0 || err?.status === 404) {
        const offline = buildOfflineAiChatReply(trimmed, transactions, summary, currency);
        setMessages((prev) => [
          ...prev,
          {
            id: createMessageId('bot'),
            role: 'assistant',
            content: offline.reply,
            aiPowered: false,
          },
        ]);
      } else {
        setMessages((prev) => [
          ...prev,
          {
            id: createMessageId('err'),
            role: 'assistant',
            isError: true,
            content:
              err?.message ||
              'Could not reach Spendl AI right now. Please verify your Spring Boot server is running.',
          },
        ]);
      }
    } finally {
      setSending(false);
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    sendQuestion(input);
  };

  return (
    <>
      {/* Floating Chat Launcher */}
      {!isOpen && (
        <button
          type="button"
          id="btn-open-ai-chatbot"
          className="ai-chat-launcher"
          onClick={onToggle}
          aria-label="Open Spendl AI Financial Assistant"
        >
          <Sparkles size={20} aria-hidden="true" />
          <span className="ai-launcher-label">Ask AI</span>
        </button>
      )}

      {/* Interactive Chat Drawer */}
      {isOpen && (
        <section
          className="ai-chat-panel card-surface animate-scale-up"
          role="dialog"
          aria-label="Spendl AI Financial Assistant"
        >
          {/* Chat Header */}
          <header className="ai-chat-header">
            <div className="ai-chat-title-group">
              <div className="ai-chat-avatar" aria-hidden="true">
                <BrainCircuit size={20} />
              </div>
              <div>
                <h3 className="ai-chat-title font-serif">Spendl AI Assistant</h3>
                <span className="ai-chat-subtitle">Grounded in your live database</span>
              </div>
            </div>

            <div className="ai-chat-header-actions">
              {onNavigateInsights && (
                <button
                  type="button"
                  className="ai-chat-icon-btn"
                  onClick={() => {
                    onNavigateInsights();
                    onClose();
                  }}
                  title="Open AI Insights Dashboard"
                  aria-label="Open AI Insights Dashboard"
                >
                  <ArrowUpRight size={17} />
                </button>
              )}
              <button
                type="button"
                className="ai-chat-icon-btn"
                onClick={handleReset}
                title="Reset conversation"
                aria-label="Reset conversation"
              >
                <RotateCcw size={16} />
              </button>
              <button
                type="button"
                className="ai-chat-icon-btn"
                onClick={onClose}
                title="Close chat"
                aria-label="Close AI Assistant"
              >
                <X size={18} />
              </button>
            </div>
          </header>

          {/* Suggested Quick Prompts */}
          <div className="ai-quick-prompts" aria-label="Suggested financial questions">
            {quickPrompts.map((prompt) => (
              <button
                key={prompt}
                type="button"
                className="ai-prompt-chip"
                onClick={() => sendQuestion(prompt)}
                disabled={sending}
              >
                {prompt}
              </button>
            ))}
          </div>

          {/* Conversation Messages */}
          <div className="ai-chat-messages" aria-live="polite" aria-atomic="false">
            {messages.map((msg) => (
              <div
                key={msg.id}
                className={`ai-chat-bubble-row ${msg.role === 'user' ? 'user' : 'assistant'}`}
              >
                <div className="ai-msg-avatar" aria-hidden="true">
                  {msg.role === 'user' ? <User size={14} /> : <Bot size={15} />}
                </div>
                <div className={`ai-chat-bubble ${msg.role} ${msg.isError ? 'error' : ''}`}>
                  {msg.role === 'assistant' ? (
                    <FormattedReply text={msg.content} />
                  ) : (
                    <span>{msg.content}</span>
                  )}
                </div>
              </div>
            ))}

            {sending && (
              <div className="ai-chat-bubble-row assistant">
                <div className="ai-msg-avatar" aria-hidden="true">
                  <Bot size={15} />
                </div>
                <div className="ai-chat-bubble assistant typing" role="status">
                  <progress aria-label="Thinking" className="ai-chat-spinner" />
                  <span>Analyzing your transactions...</span>
                </div>
              </div>
            )}

            <div ref={messagesEndRef} />
          </div>

          {/* Chat Input Form */}
          <form className="ai-chat-form" onSubmit={handleSubmit}>
            <label htmlFor={inputId} className="visually-hidden">
              Ask a question about your finances
            </label>
            <input
              id={inputId}
              ref={inputRef}
              type="text"
              className="ai-chat-input"
              placeholder="Ask about spending, budgets, or savings..."
              value={input}
              onChange={(e) => setInput(e.target.value)}
              maxLength={1000}
              disabled={sending}
            />
            <button
              type="submit"
              className="ai-chat-send-btn"
              disabled={!input.trim() || sending}
              aria-label="Send message"
            >
              <Send size={17} />
            </button>
          </form>
        </section>
      )}
    </>
  );
}

export default AiAssistantChatbot;
