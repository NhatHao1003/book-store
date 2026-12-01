// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import PromotionsPage from './PromotionsPage';
import { vietnamInput, vietnamInstant } from './PromotionEditor';
import type { PromotionRow } from './adminTypes';

const api = vi.hoisted(() => ({ getAdminPromotions: vi.fn(), getAdminPromotion: vi.fn(), createAdminPromotion: vi.fn(), updateAdminPromotion: vi.fn(), setPromotionStatus: vi.fn(), deleteAdminPromotion: vi.fn() }));
vi.mock('./adminApi', () => api);
const promotion: PromotionRow = { id: 8, code: 'READ10', name: 'Đọc mỗi ngày', discountType: 'PERCENT', discountValue: 10, minOrderValue: 200000, maxDiscountAmount: 50000, usageLimit: 100, usedCount: 9, startAt: '2026-12-01T02:00:00Z', endAt: '2026-12-31T02:00:00Z', active: true, status: 'UPCOMING' };
let client: QueryClient;
beforeEach(() => { vi.resetAllMocks(); const getStyle = window.getComputedStyle; vi.spyOn(window, 'getComputedStyle').mockImplementation(element => getStyle(element)); api.getAdminPromotions.mockResolvedValue({ items: [promotion], page: 0, size: 15, totalItems: 1, totalPages: 1 }); api.getAdminPromotion.mockResolvedValue(promotion); api.createAdminPromotion.mockResolvedValue(promotion); api.updateAdminPromotion.mockResolvedValue(promotion); api.setPromotionStatus.mockResolvedValue(promotion); client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }); });
afterEach(() => { cleanup(); client.clear(); vi.restoreAllMocks(); });
function page(path = '/admin/promotions') { render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[path]}><PromotionsPage /></MemoryRouter></QueryClientProvider>); }
function fill(label: string, value: string) { fireEvent.change(screen.getByLabelText(label), { target: { value } }); }

it('creates a capped percentage voucher with Vietnam timestamps and only permitted fields', async () => {
  const invalidate = vi.spyOn(client, 'invalidateQueries');
  page(); fireEvent.click(screen.getByRole('button', { name: 'Thêm khuyến mãi' }));
  fill('Mã voucher', 'read20'); fill('Tên khuyến mãi', 'Đọc sách');
  fill('Mức giảm (%)', '20'); fill('Đơn tối thiểu (đồng)', '200000');
  fill('Bắt đầu (giờ Việt Nam)', '2026-12-01T09:00'); fill('Kết thúc (giờ Việt Nam)', '2026-12-31T09:00');
  expect((screen.getByLabelText('Giảm tối đa (đồng)') as HTMLInputElement).required).toBe(true);
  fireEvent.submit(screen.getByRole('button', { name: 'Lưu khuyến mãi' }).closest('form')!);
  expect(api.createAdminPromotion).not.toHaveBeenCalled();
  fill('Giảm tối đa (đồng)', '50000');
  fireEvent.click(screen.getByRole('button', { name: 'Lưu khuyến mãi' }));
  await waitFor(() => expect(api.createAdminPromotion).toHaveBeenCalledWith({ code: 'READ20', name: 'Đọc sách', discountValue: 20, minOrderValue: 200000, maxDiscountAmount: 50000, usageLimit: 100, startAt: '2026-12-01T02:00:00.000Z', endAt: '2026-12-31T02:00:00.000Z', active: true }));
  await waitFor(() => expect(invalidate).toHaveBeenCalledWith({ queryKey: ['available-vouchers'] }));
  expect(invalidate).toHaveBeenCalledWith({ queryKey: ['cart'] });
  expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'promotions'] });
});

it('edits conditions without sending code or usedCount and keeps the form on failure', async () => {
  api.updateAdminPromotion.mockRejectedValue(new Error('Giới hạn không được nhỏ hơn số lượt đã dùng'));
  page(); fireEvent.click(await screen.findByRole('button', { name: 'Chi tiết READ10' }));
  expect((await screen.findByLabelText('Mã voucher') as HTMLInputElement).readOnly).toBe(true);
  expect((screen.getByLabelText('Bắt đầu (giờ Việt Nam)') as HTMLInputElement).value).toBe('2026-12-01T09:00');
  expect(screen.queryByLabelText('Đã sử dụng')).toBeNull();
  fill('Tên khuyến mãi', 'Tên mới');
  fireEvent.click(screen.getByRole('button', { name: 'Lưu khuyến mãi' }));
  await screen.findByRole('alert');
  const [id, body] = api.updateAdminPromotion.mock.calls[0];
  expect(id).toBe(8); expect(body.name).toBe('Tên mới');
  expect(body).not.toHaveProperty('code'); expect(body).not.toHaveProperty('usedCount'); expect(body).not.toHaveProperty('discountType');
  expect((screen.getByLabelText('Tên khuyến mãi') as HTMLInputElement).value).toBe('Tên mới');
});

it('shows fixed legacy vouchers as money with read-only conditions and a separate status API', async () => {
  const fixed = { ...promotion, code: 'ECO50K', discountType: 'FIXED', discountValue: 50000, minOrderValue: 10000, maxDiscountAmount: null };
  api.getAdminPromotions.mockResolvedValue({ items: [fixed], page: 0, size: 15, totalItems: 1, totalPages: 1 }); api.getAdminPromotion.mockResolvedValue(fixed);
  page(); await screen.findByText('ECO50K');
  expect(screen.queryByText('50000%')).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: 'Tắt ECO50K' }));
  await waitFor(() => expect(api.setPromotionStatus).toHaveBeenCalledWith(8, false));
  fireEvent.click(screen.getByRole('button', { name: 'Chi tiết ECO50K' }));
  await screen.findByText(/Voucher cố định chỉ được xem/);
  expect((screen.getByLabelText('Tên khuyến mãi') as HTMLInputElement).closest('fieldset')?.disabled).toBe(true);
  expect(screen.queryByRole('button', { name: 'Lưu khuyến mãi' })).toBeNull();
  expect(api.updateAdminPromotion).not.toHaveBeenCalled();
});

it('requires a cap when editing a legacy percent voucher and filters by server status', async () => {
  api.getAdminPromotion.mockResolvedValue({ ...promotion, maxDiscountAmount: null });
  page(); await screen.findByText('READ10');
  fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'EXHAUSTED' } });
  await waitFor(() => expect(api.getAdminPromotions).toHaveBeenLastCalledWith(expect.objectContaining({ status: 'EXHAUSTED', page: 0 }), expect.anything()));
  fireEvent.click(await screen.findByRole('button', { name: 'Chi tiết READ10' }));
  await screen.findByLabelText('Giảm tối đa (đồng)');
  fireEvent.submit(screen.getByRole('button', { name: 'Lưu khuyến mãi' }).closest('form')!);
  expect(api.updateAdminPromotion).not.toHaveBeenCalled();
  expect((screen.getByRole('alert')).textContent).toContain('mức giảm tối đa');
});

it('converts Vietnam times with an explicit offset independent of the browser timezone', () => {
  vi.spyOn(Date.prototype, 'getHours').mockImplementation(() => { throw new Error('Browser local time must not be used'); });
  vi.spyOn(Date.prototype, 'getTimezoneOffset').mockReturnValue(480);
  expect(vietnamInstant('2026-12-01T09:00')).toBe('2026-12-01T02:00:00.000Z');
  expect(vietnamInput('2026-12-01T02:00:00Z')).toBe('2026-12-01T09:00');
  expect(vietnamInput('2026-11-30T17:00:00Z')).toBe('2026-12-01T00:00');
});

it.each([
  ['Mức giảm (%)', '100.01'],
  ['Đơn tối thiểu (đồng)', '1.5'],
  ['Giảm tối đa (đồng)', '0'],
  ['Giới hạn lượt sử dụng', '8'],
  ['Kết thúc (giờ Việt Nam)', '2026-12-01T08:00'],
])('rejects invalid %s before a request', async (label, value) => {
  page(); fireEvent.click(await screen.findByRole('button', { name: 'Chi tiết READ10' }));
  await screen.findByLabelText(label); fill(label, value);
  fireEvent.submit(screen.getByRole('button', { name: 'Lưu khuyến mãi' }).closest('form')!);
  expect(screen.getByRole('alert')).toBeTruthy();
  expect(api.updateAdminPromotion).not.toHaveBeenCalled();
});

it('requires confirmation to delete a promotion, keeps row on conflict, and steps back on final row', async () => {
  api.deleteAdminPromotion.mockRejectedValueOnce(new Error('Không thể xóa khuyến mãi vì còn dữ liệu liên quan: đơn hàng.'));
  page();
  fireEvent.click(await screen.findByRole('button', { name: 'Xóa READ10' }));
  expect(api.deleteAdminPromotion).not.toHaveBeenCalled();
  fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Hủy' }));
  expect(api.deleteAdminPromotion).not.toHaveBeenCalled();

  fireEvent.click(screen.getByRole('button', { name: 'Xóa READ10' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận xóa' }));
  expect((await screen.findByRole('alert')).textContent).toContain('đơn hàng');
  expect(api.deleteAdminPromotion).toHaveBeenCalledWith(8, expect.anything());
  expect(within(screen.getByRole('region', { name: 'Danh sách khuyến mãi' })).getByText('READ10')).toBeTruthy();

  cleanup();
  api.getAdminPromotions.mockImplementation(async ({ page }: { page: number }) => ({ items: page === 1 ? [promotion] : [], page, size: 15, totalItems: 16, totalPages: 2 }));
  api.deleteAdminPromotion.mockResolvedValue(undefined);
  page('/admin/promotions?page=1');
  fireEvent.click(await screen.findByRole('button', { name: 'Xóa READ10' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận xóa' }));
  expect((await screen.findByRole('status')).textContent).toBe('Đã xóa khuyến mãi.');
  await waitFor(() => expect(api.getAdminPromotions).toHaveBeenCalledWith(expect.objectContaining({ page: 0 }), expect.anything()));
});
