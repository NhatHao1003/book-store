// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import HomePage from './HomePage';

const state = vi.hoisted(() => ({
  message: 'Tìm theo ý nghĩa và từ khóa.',
  mode: 'hybrid',
}));

vi.mock('../../hooks/useCatalog', () => ({
  useCategories: () => ({ data: [], isError: false }),
  useBooks: () => ({
    data: {
      items: [],
      totalItems: 0,
      totalPages: 0,
      search: { mode: state.mode, message: state.message },
    },
    isPending: false,
    isError: false,
  }),
}));
vi.mock('../../api/axiosClient', () => ({ apiError: () => 'Lỗi kết nối' }));
vi.mock('../../components/book/BookCard', () => ({ default: () => null }));

function Location() {
  const location = useLocation();
  return <output aria-label="Đường dẫn hiện tại">{location.search}</output>;
}

function page(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <HomePage />
      <Location />
    </MemoryRouter>,
  );
}

beforeEach(() => {
  state.mode = 'hybrid';
  state.message = 'Tìm theo ý nghĩa và từ khóa.';
});
afterEach(cleanup);

describe('Semantic catalog search', () => {
  it('defaults a search phrase to relevance and displays the actual search mode', () => {
    page('/?q=bớt%20trì%20hoãn');
    expect(
      (screen.getByLabelText('Sắp xếp sách') as HTMLSelectElement).value,
    ).toBe('relevance');
    expect(screen.getByText('Tìm theo ý nghĩa và từ khóa.')).toBeTruthy();
  });

  it('keeps the phrase and resets pagination when a price sort is selected', async () => {
    const user = userEvent.setup();
    page('/?q=thói%20quen&page=2');
    await user.selectOptions(
      screen.getByLabelText('Sắp xếp sách'),
      'price_asc',
    );
    const params = new URLSearchParams(
      screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '',
    );
    expect(params.get('q')).toBe('thói quen');
    expect(params.get('sort')).toBe('price_asc');
    expect(params.has('page')).toBe(false);
  });

  it('shows keyword fallback without claiming that semantic search succeeded', () => {
    state.mode = 'keyword';
    state.message =
      'Tìm kiếm theo ý nghĩa tạm chưa sẵn sàng. Hiện hiển thị kết quả theo từ khóa.';
    page('/?q=thói%20quen');
    expect(screen.getByText(state.message)).toBeTruthy();
    expect(screen.queryByText('Tìm theo ý nghĩa và từ khóa.')).toBeNull();
  });
});
