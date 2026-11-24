import React, { useState, useRef, useEffect } from 'react';
import { MessageCircle, X, Send, Bot, User, Sparkles, RefreshCw } from 'lucide-react';
import { Button } from 'antd';
import { useAppSelector } from '../../store/hooks';
import { sendChatMessage } from './chatApi';
import type { ChatMessage } from './chatTypes';
import { asBook } from '../../api/contracts';
import BookCard from '../../components/book/BookCard';
import { apiError } from '../../api/axiosClient';

const INITIAL_MESSAGE: ChatMessage = {
  id: 'welcome',
  sender: 'assistant',
  text: 'Xin chào! Tôi là trợ lý AI của EcoBook. Bạn đang tìm cuốn sách thuộc chủ đề gì hoặc ngân sách khoảng bao nhiêu để tôi hỗ trợ nhé?',
  timestamp: Date.now(),
};

/**
 * Widget AI Chat tư vấn sách EcoBook:
 * - Nút nổi tròn ở góc dưới bên phải màn hình
 * - Hộp chat nổi (desktop) / toàn màn hình (mobile)
 * - Tự động xóa lịch sử giao diện khi đổi tài khoản / đăng xuất
 * - Hỗ trợ gõ Enter để gửi, Shift+Enter xuống dòng
 * - Hiển thị card sách thật qua component BookCard
 */
export default function ChatWidget() {
  const [isOpen, setIsOpen] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>([INITIAL_MESSAGE]);
  const [inputValue, setInputValue] = useState('');
  const [isPending, setIsPending] = useState(false);
  const [errorText, setErrorText] = useState<string | null>(null);

  const userId = useAppSelector((state) => state.auth.user?.id);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);

  // Cuộn xuống tin nhắn mới nhất
  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  };

  useEffect(() => {
    if (isOpen) {
      scrollToBottom();
      textareaRef.current?.focus();
    }
  }, [isOpen, messages, isPending]);

  // Xóa lịch sử hiển thị khi đổi tài khoản hoặc đăng xuất để khớp với server session
  useEffect(() => {
    setMessages([INITIAL_MESSAGE]);
    setErrorText(null);
  }, [userId]);

  const handleSend = async () => {
    const trimmed = inputValue.trim();
    if (!trimmed || isPending) return;

    if (trimmed.length > 500) {
      setErrorText('Tin nhắn không được vượt quá 500 ký tự.');
      return;
    }

    const userMsg: ChatMessage = {
      id: `user-${Date.now()}`,
      sender: 'user',
      text: trimmed,
      timestamp: Date.now(),
    };

    setMessages((prev) => [...prev, userMsg]);
    setInputValue('');
    setErrorText(null);
    setIsPending(true);

    try {
      const response = await sendChatMessage({ message: trimmed });
      const assistantMsg: ChatMessage = {
        id: response.messageId || `ai-${Date.now()}`,
        sender: 'assistant',
        text: response.message,
        books: response.books,
        timestamp: Date.now(),
      };
      setMessages((prev) => [...prev, assistantMsg]);
    } catch (err: unknown) {
      const msg = apiError(err);
      setErrorText(msg);
    } finally {
      setIsPending(false);
    }
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSend();
    }
  };

  const handleReset = () => {
    setMessages([INITIAL_MESSAGE]);
    setErrorText(null);
  };

  return (
    <div className="ecobook-ai-chat-root">
      {/* Nút launcher góc dưới bên phải */}
      {!isOpen && (
        <button
          className="chat-launcher-btn"
          onClick={() => setIsOpen(true)}
          aria-label="Mở cửa sổ tư vấn sách bằng AI"
          title="Tư vấn sách cùng EcoBook AI"
        >
          <Sparkles className="sparkle-icon" size={16} />
          <MessageCircle size={24} />
          <span className="launcher-badge">AI</span>
        </button>
      )}

      {/* Cửa sổ chat */}
      {isOpen && (
        <div className="chat-window-container" role="dialog" aria-modal="true" aria-label="Hộp thoại trợ lý AI">
          {/* Header */}
          <div className="chat-header">
            <div className="chat-header-info">
              <div className="bot-avatar">
                <Bot size={20} />
              </div>
              <div>
                <h4 className="chat-title">Trợ lý AI EcoBook</h4>
                <p className="chat-subtitle">Tư vấn chọn sách theo nhu cầu & ngân sách</p>
              </div>
            </div>
            <div className="chat-header-actions">
              <button
                className="icon-action-btn"
                onClick={handleReset}
                title="Bắt đầu lại hội thoại"
                aria-label="Bắt đầu lại hội thoại"
              >
                <RefreshCw size={16} />
              </button>
              <button
                className="icon-action-btn"
                onClick={() => setIsOpen(false)}
                title="Đóng cửa sổ chat"
                aria-label="Đóng cửa sổ chat"
              >
                <X size={18} />
              </button>
            </div>
          </div>

          {/* Khu vực hiển thị tin nhắn */}
          <div className="chat-body">
            {messages.map((msg) => (
              <div
                key={msg.id}
                className={`chat-message-row ${msg.sender === 'user' ? 'user-row' : 'assistant-row'}`}
              >
                {msg.sender === 'assistant' && (
                  <div className="sender-avatar bot">
                    <Bot size={15} />
                  </div>
                )}
                <div className="message-content-wrapper">
                  <div className={`message-bubble ${msg.sender === 'user' ? 'user-bubble' : 'assistant-bubble'}`}>
                    <p className="message-text">{msg.text}</p>
                  </div>

                  {/* Sách được đề xuất từ catalog thật */}
                  {msg.books && msg.books.length > 0 && (
                    <div className="suggested-books-section">
                      <div className="suggested-books-header">
                        <Sparkles size={14} className="text-amber-500" />
                        <span>Sách tham khảo từ cửa hàng:</span>
                      </div>
                      <div className="suggested-books-grid">
                        {msg.books.map((book) => (
                          <div key={book.id} className="suggested-book-item">
                            <BookCard book={asBook(book)} recommendation />
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                </div>

                {msg.sender === 'user' && (
                  <div className="sender-avatar user">
                    <User size={15} />
                  </div>
                )}
              </div>
            ))}

            {/* Trạng thái đang xử lý (Pending) */}
            {isPending && (
              <div className="chat-message-row assistant-row">
                <div className="sender-avatar bot">
                  <Bot size={15} />
                </div>
                <div className="message-bubble assistant-bubble typing-indicator">
                  <span className="dot"></span>
                  <span className="dot"></span>
                  <span className="dot"></span>
                  <span className="typing-text">EcoBook AI đang tìm sách phù hợp...</span>
                </div>
              </div>
            )}

            {/* Thông báo lỗi nếu có */}
            {errorText && (
              <div className="chat-error-banner" role="alert">
                <span>{errorText}</span>
              </div>
            )}

            <div ref={messagesEndRef} />
          </div>

          {/* Khu vực nhập tin nhắn */}
          <div className="chat-footer">
            <div className="input-wrap">
              <textarea
                ref={textareaRef}
                className="chat-textarea"
                placeholder="Nhập câu hỏi (VD: Sách khởi nghiệp dưới 200k)..."
                value={inputValue}
                onChange={(e) => setInputValue(e.target.value)}
                onKeyDown={handleKeyDown}
                rows={1}
                maxLength={500}
                disabled={isPending}
              />
              <button
                className="send-btn"
                onClick={handleSend}
                disabled={isPending || !inputValue.trim()}
                aria-label="Gửi tin nhắn"
                title="Gửi (Enter)"
              >
                <Send size={16} />
              </button>
            </div>
            <div className="chat-footer-hint">
              <span>{inputValue.length}/500</span>
              <span>Nhấn Enter để gửi, Shift+Enter xuống dòng</span>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
