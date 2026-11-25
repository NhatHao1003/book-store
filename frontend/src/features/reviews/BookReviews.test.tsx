// @vitest-environment jsdom
import { beforeEach, afterEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import BookReviews from './BookReviews';
import AdminReviewsPage from './AdminReviewsPage';
import type { MyReview, ReviewPage } from './reviewTypes';

const state = vi.hoisted(() => ({
  auth: { token: null as string | null, user: null as { id: number; role: string } | null },
  api: { list: vi.fn(), mine: vi.fn(), create: vi.fn(), update: vi.fn(), remove: vi.fn(), queue: vi.fn(), moderate: vi.fn() },
}));
vi.mock('../../store/hooks', () => ({ useAppSelector: (select: (s: { auth: typeof state.auth }) => unknown) => select({ auth: state.auth }) }));
vi.mock('../../api/axiosClient', () => ({ apiError: (e: Error) => e.message }));
vi.mock('./reviewApi', () => ({ reviewApi: state.api }));
const initial: MyReview = { id: 1, displayName: 'Độc giả thử', rating: 4, comment: 'Một góc nhìn thực tế', verifiedPurchase: false,
  createdAt: '2026-11-20T03:00:00Z', updatedAt: '2026-11-20T03:00:00Z', status: 'VISIBLE', version: 0 };
const empty: ReviewPage = { items: [], page: 0, size: 5, totalElements: 0, totalPages: 0,
  summary: { averageRating: null, reviewCount: 0, starCounts: { 1: 0, 2: 0, 3: 0, 4: 0, 5: 0 } } };
let client: QueryClient;
beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } } });
  state.auth = { token: null, user: null };
  Object.values(state.api).forEach(fn => fn.mockReset());
  state.api.list.mockResolvedValue(empty);
  state.api.mine.mockResolvedValue(null);
});
afterEach(() => { cleanup(); client.clear(); });
function tree(admin = false) {
  return <QueryClientProvider client={client}><MemoryRouter>{admin ? <AdminReviewsPage /> : <BookReviews bookId={7} />}</MemoryRouter></QueryClientProvider>;
}
function login(id = 42) { state.auth = { token: 'token', user: { id, role: 'CUSTOMER' } }; }
it('lets guests read purchase labels and text safely and offers a return-to-book login link', async () => {
  state.api.list.mockResolvedValue({ ...empty, items: [{ ...initial, comment: '<script>danger()</script>' }, { ...initial, id: 2, verifiedPurchase: true }],
    summary: { ...empty.summary, averageRating: 4, reviewCount: 2 } });
  const view = render(tree());
  await screen.findByText('Chưa xác minh mua tại cửa hàng');
  expect(screen.getByText('Đã mua tại cửa hàng')).toBeTruthy();
  expect(screen.getByText('<script>danger()</script>')).toBeTruthy();
  expect(view.container.querySelector('script')).toBeNull();
  expect(state.api.mine).not.toHaveBeenCalled();
  expect(screen.getByRole('link', { name: 'Đăng nhập để đánh giá' }).getAttribute('href')).toBe('/login?redirect=%2Fbooks%2F7%23book-reviews');
});
it('allows a logged-in non-buyer to submit and refreshes summary and book/catalog caches', async () => {
  login(); let own: MyReview | null = null;
  state.api.mine.mockImplementation(async () => own);
  state.api.create.mockImplementation(async (_id, input) => {
    own = { ...initial, ...input }; return own;
  });
  state.api.list.mockImplementation(async () => own ? { ...empty, items: [own], summary: { ...empty.summary, averageRating: own.rating, reviewCount: 1 } } : empty);
  client.setQueryDefaults(['book'], { gcTime: Infinity }); client.setQueryDefaults(['books'], { gcTime: Infinity });
  client.setQueryData(['book', '7'], {}); client.setQueryData(['books', {}], {});
  render(tree());
  await screen.findByText('Chia sẻ cảm nhận của bạn');
  const user = userEvent.setup();
  await user.click(within(screen.getByRole('radiogroup')).getAllByRole('radio')[4]);
  await user.type(screen.getByLabelText('Bình luận'), '  Dễ đọc và có ích.  ');
  await user.click(screen.getByRole('button', { name: 'Gửi đánh giá' }));
  await screen.findByRole('button', { name: 'Sửa đánh giá' });
  expect(state.api.create).toHaveBeenCalledWith(7, { rating: 5, comment: 'Dễ đọc và có ích.' });
  expect(client.getQueryState(['book', '7'])?.isInvalidated).toBe(true);
  expect(client.getQueryState(['books', {}])?.isInvalidated).toBe(true);
  expect(screen.getByText('1 đánh giá của độc giả')).toBeTruthy();
});
it('validates empty drafts and retains text when save fails', async () => {
  login(); state.api.create.mockRejectedValue(new Error('Đánh giá đã tồn tại. Vui lòng tải lại.'));
  render(tree());
  const user = userEvent.setup();
  await user.click(await screen.findByRole('button', { name: 'Gửi đánh giá' }));
  expect(screen.getByRole('alert').textContent).toContain('Chọn từ 1 đến 5 sao');
  expect(state.api.create).not.toHaveBeenCalled();
  await user.click(within(screen.getByRole('radiogroup')).getAllByRole('radio')[3]);
  await user.type(screen.getByLabelText('Bình luận'), 'Bản nháp cần giữ lại');
  await user.click(screen.getByRole('button', { name: 'Gửi đánh giá' }));
  await screen.findByText(/Đánh giá đã tồn tại/);
  expect((screen.getByLabelText('Bình luận') as HTMLTextAreaElement).value).toBe('Bản nháp cần giữ lại');
});
it('edits with the server version, keeps hidden status visible to the author, and deletes own review', async () => {
  login(); let own: MyReview | null = { ...initial, status: 'HIDDEN' };
  state.api.mine.mockImplementation(async () => own);
  state.api.update.mockImplementation(async (_id, input) => { own = { ...own!, ...input, version: 1 }; return own; });
  state.api.remove.mockImplementation(async () => { own = null; });
  render(tree());
  const user = userEvent.setup();
  await user.click(await screen.findByRole('button', { name: 'Sửa đánh giá' }));
  expect(screen.getByText(/Đánh giá đang bị ẩn/)).toBeTruthy();
  await user.clear(screen.getByLabelText('Bình luận'));
  await user.type(screen.getByLabelText('Bình luận'), 'Đã chỉnh nội dung');
  await user.click(screen.getByRole('button', { name: 'Lưu thay đổi' }));
  await waitFor(() => expect(state.api.update).toHaveBeenCalledWith(7, { rating: 4, comment: 'Đã chỉnh nội dung', version: 0 }));
  await user.click(await screen.findByRole('button', { name: 'Xóa đánh giá' }));
  await user.click(await screen.findByRole('button', { name: /^Xóa$/ }));
  await screen.findByText('Chia sẻ cảm nhận của bạn');
  expect(state.api.remove).toHaveBeenCalledWith(7);
});
it('does not carry a draft or own review across account changes', async () => {
  login(); render(tree());
  const user = userEvent.setup();
  await screen.findByLabelText('Bình luận');
  await user.type(screen.getByLabelText('Bình luận'), 'Nội dung riêng tài khoản A');
  cleanup(); login(99);
  render(tree());
  await screen.findByLabelText('Bình luận');
  expect((screen.getByLabelText('Bình luận') as HTMLTextAreaElement).value).toBe('');
  expect(client.getQueryData(['my-review', 99, 7])).toBeNull();
});
it('shows list failure and retries without hiding the login option', async () => {
  state.api.list.mockRejectedValueOnce(new Error('Không kết nối được')).mockResolvedValue(empty);
  render(tree());
  await screen.findByRole('alert');
  await userEvent.setup().click(screen.getByRole('button', { name: 'Thử lại' }));
  await screen.findByText('Chưa có đánh giá');
  expect(screen.getByRole('link', { name: 'Đăng nhập để đánh giá' })).toBeTruthy();
});
it('lets an administrator moderate with a reason and current version', async () => {
  login(); state.auth.user!.role = 'ADMIN';
  state.api.queue.mockResolvedValue({ items: [{ ...initial, bookId: 7, bookTitle: 'Sách thử', moderationReason: null }], page: 0, size: 10, totalElements: 1, totalPages: 1 });
  state.api.moderate.mockResolvedValue(undefined);
  render(tree(true));
  const user = userEvent.setup();
  await screen.findByText('Sách thử');
  fireEvent.change(screen.getByLabelText('Lý do kiểm duyệt'), { target: { value: 'Có nội dung quảng cáo' } });
  await user.click(screen.getByRole('button', { name: 'Ẩn đánh giá' }));
  await waitFor(() => expect(state.api.moderate).toHaveBeenCalledWith(1, 'HIDDEN', 'Có nội dung quảng cáo', 0));
});
