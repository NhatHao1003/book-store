// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import BookCard from './BookCard';
import type { Book } from '../../types/book';
vi.mock('../../store/hooks', () => ({ useAppSelector: () => undefined }));

const state = vi.hoisted(() => ({ track: vi.fn(), add: vi.fn() }));
vi.mock('../../features/tracking/trackEvent', () => ({ trackEvent: state.track }));
vi.mock('../../hooks/useCart', () => ({ useCart: () => ({ add: state.add, items: [], busy: false }) }));
vi.mock('./BookCover', () => ({ default: () => <span>Cover</span> }));
const book = { id: 7, title: 'Sách thử', author: 'Tác giả', stock: 5, price: 100, originalPrice: 120, rating: '4' } as Book;
function Location() {
  const location = useLocation();
  return <output>{location.pathname}:{location.state?.trackingSource}</output>;
}
function card(recommendation = false) {
  render(<MemoryRouter initialEntries={['/?q=tiền']}><BookCard book={book} recommendation={recommendation} /><Location /></MemoryRouter>);
}
beforeEach(() => { state.track.mockReset(); state.add.mockReset(); });
afterEach(cleanup);
it('tracks a recommendation once for cover or keyboard-activated title and passes CHAT to detail', () => {
  card(true);
  fireEvent.click(screen.getByRole('link', { name: 'Xem chi tiết Sách thử' }));
  expect(state.track).toHaveBeenCalledTimes(1);
  expect(state.track).toHaveBeenLastCalledWith({ eventId: expect.any(String), eventType: 'RECOMMENDATION_CLICK', bookId: 7, source: 'CHAT' });
  expect(screen.getByRole('status').textContent).toBe('/books/7:CHAT');
  // Keyboard activation of a native link dispatches click.
  fireEvent.click(screen.getByRole('link', { name: 'Sách thử' }), { detail: 0 });
  expect(state.track).toHaveBeenCalledTimes(2);
  expect(state.track.mock.calls[0][0].eventId).not.toBe(state.track.mock.calls[1][0].eventId);
});
it('does not treat add-to-cart or a catalog link as recommendation clicks', () => {
  card(true);
  fireEvent.click(screen.getByRole('button', { name: 'Thêm vào giỏ' }));
  expect(state.add).toHaveBeenCalled();
  expect(state.track).not.toHaveBeenCalled();
  cleanup();
  card();
  fireEvent.click(screen.getByRole('link', { name: 'Sách thử' }));
  expect(state.track).not.toHaveBeenCalled();
  expect(screen.getByRole('status').textContent).toBe('/books/7:SEARCH');
});
it('tracks middle-click once without counting right-click', () => {
  card(true);
  const link = screen.getByRole('link', { name: 'Sách thử' });
  fireEvent(link, new MouseEvent('auxclick', { bubbles: true, button: 1 }));
  fireEvent(link, new MouseEvent('auxclick', { bubbles: true, button: 2 }));
  expect(state.track).toHaveBeenCalledTimes(1);
});
