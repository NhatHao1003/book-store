// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { StrictMode } from 'react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import BookDetailPage from './BookDetailPage';
import BookCard from '../../components/book/BookCard';
import { asBook, type BookResponse } from '../../api/contracts';
vi.mock('../../store/hooks', () => ({ useAppSelector: () => undefined }));
vi.mock('../../features/reviews/BookReviews', () => ({ default: () => <section>Reviews</section> }));

const state = vi.hoisted(() => ({
  pending: false,
  failed: false,
  existing: 0,
  add: vi.fn(),
  refetch: vi.fn(),
  track: vi.fn(),
}));
vi.mock('../../features/tracking/trackEvent', () => ({ trackEvent: state.track }));

const fixture: BookResponse = {
  id: 1,
  title: 'Cuốn sách kiểm thử',
  author: 'Tác giả thử nghiệm',
  publisher: 'NXB Trẻ',
  category: 'Văn học',
  categoryId: 2,
  price: 68000,
  originalPrice: 105000,
  stock: 3,
  coverUrl: '',
  rating: 4.8,
  reviewCount: 3,
  description: 'Giới thiệu cuốn sách từ API.',
  bestseller: false,
  newRelease: true,
};

vi.mock('../../hooks/useCatalog', () => ({
  useBookDetail: () => ({
    isPending: state.pending,
    isError: state.failed,
    error: new Error('Sách không khả dụng.'),
    data: state.pending || state.failed ? undefined : fixture,
    refetch: state.refetch,
  }),
}));

vi.mock('../../hooks/useCart', () => ({
  useCart: () => ({
    items: state.existing
      ? [{ book: asBook(fixture), quantity: state.existing }]
      : [],
    busy: false,
    add: state.add,
    cart: { freeShippingThreshold: 300000 },
  }),
}));

vi.mock('../../api/axiosClient', () => ({
  apiError: (error: unknown) =>
    error instanceof Error ? error.message : 'Lỗi kết nối.',
}));

function detail(path = '/books/1') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route
          path="/books/:id"
          element={<BookDetailPage />}
        />
      </Routes>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  state.pending = false;
  state.failed = false;
  state.existing = 0;
  state.add.mockReset();
  state.add.mockResolvedValue(undefined);
  state.refetch.mockReset();
  state.track.mockClear();
});

afterEach(cleanup);

describe('Book detail purchase flow', () => {
  it('records one view under StrictMode and does not count data refetch as another view', () => {
    const tree = () => <StrictMode><MemoryRouter initialEntries={['/books/1']}><Routes><Route path="/books/:id" element={<BookDetailPage />} /></Routes></MemoryRouter></StrictMode>;
    state.pending = true;
    const page = render(tree());
    expect(state.track).not.toHaveBeenCalled();
    state.pending = false;
    page.rerender(tree());
    expect(state.track).toHaveBeenCalledTimes(1);
    expect(state.track).toHaveBeenCalledWith(expect.objectContaining({ eventType: 'BOOK_VIEW', bookId: 1, source: 'CATALOG' }));
    page.rerender(tree());
    expect(state.track).toHaveBeenCalledTimes(1);
  });
  it('opens a book from its card image and displays API information', async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <Routes>
          <Route
            path="/"
            element={<BookCard book={asBook(fixture)} />}
          />
          <Route
            path="/books/:id"
            element={<BookDetailPage />}
          />
        </Routes>
      </MemoryRouter>,
    );
    await user.click(
      screen.getByRole('link', { name: `Xem chi tiết ${fixture.title}` }),
    );
    expect(
      screen.getByRole('heading', { level: 1, name: fixture.title }),
    ).toBeTruthy();
    expect(screen.getByText(fixture.description)).toBeTruthy();
    expect(screen.getByText('NXB Trẻ', { selector: 'dd' })).toBeTruthy();
    expect(state.add).not.toHaveBeenCalled();
  });

  it('submits the chosen quantity and limits it by remaining stock including the cart', async () => {
    state.existing = 1;
    const user = userEvent.setup();
    detail();
    await user.click(screen.getByRole('button', { name: 'Tăng số lượng' }));
    expect((screen.getByLabelText('Số lượng') as HTMLInputElement).value).toBe(
      '2',
    );
    expect(
      (
        screen.getByRole('button', {
          name: 'Tăng số lượng',
        }) as HTMLButtonElement
      ).disabled,
    ).toBe(true);
    await user.click(screen.getByRole('button', { name: 'Thêm vào giỏ hàng' }));
    expect(state.add).toHaveBeenCalledWith(
      expect.objectContaining({ id: 1 }),
      2,
    );
    expect(
      await screen.findByText('Đã thêm sách vào giỏ hàng của bạn.'),
    ).toBeTruthy();
  });

  it('keeps the add button on a card independent from navigation', async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <Routes>
          <Route
            path="/"
            element={<BookCard book={asBook(fixture)} />}
          />
          <Route
            path="/books/:id"
            element={<h1>Trang khác</h1>}
          />
        </Routes>
      </MemoryRouter>,
    );
    await user.click(screen.getByRole('button', { name: 'Thêm vào giỏ' }));
    expect(state.add).toHaveBeenCalledOnce();
    expect(screen.queryByRole('heading', { name: 'Trang khác' })).toBeNull();
  });

  it('handles invalid URLs, loading and unavailable books without showing purchase controls', () => {
    const invalid = detail('/books/abc');
    expect(screen.getByRole('alert').textContent).toContain(
      'Đường dẫn sách không hợp lệ',
    );
    invalid.unmount();
    state.pending = true;
    const loading = detail();
    expect(screen.getByRole('status').textContent).toContain(
      'Đang tải thông tin',
    );
    loading.unmount();
    state.pending = false;
    state.failed = true;
    detail();
    expect(screen.getByRole('alert').textContent).toContain(
      'Sách không khả dụng',
    );
    expect(
      screen.queryByRole('button', { name: 'Thêm vào giỏ hàng' }),
    ).toBeNull();
  });
});
