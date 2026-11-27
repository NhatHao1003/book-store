// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { StrictMode } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider, useNavigate } from 'react-router-dom';
import AccountPage from './AccountPage';
import type { OrderReceipt } from '../../api/contracts';

const authState = {
  token: 'mock-token',
  user: {
    id: 1,
    fullName: 'Nguyen Van A',
    email: 'nguyenvana@example.test',
    phone: '0912345678',
    address: '123 Tran Hung Dao',
    role: 'CUSTOMER' as const,
  },
};

const mockDispatch = vi.fn();

vi.mock('../../store/hooks', () => ({
  useAppSelector: (selector: (s: { auth: typeof authState }) => unknown) =>
    selector({ auth: authState }),
  useAppDispatch: () => mockDispatch,
}));

const mockOrders: OrderReceipt[] = [
  {
    id: 101,
    code: 'ORD-20261124-ABC123XYZ',
    receiverName: 'Nguyen Van A',
    receiverPhone: '0912345678',
    shippingAddress: '123 Tran Hung Dao',
    note: 'Giao giờ hành chính',
    count: 2,
    subtotal: 150000,
    discountAmount: 0,
    shippingFee: 20000,
    total: 170000,
    status: 'PENDING',
    paymentStatus: 'UNPAID',
    paymentMethod: 'COD',
    createdAt: '2026-11-24T10:00:00Z',
    items: [
      {
        bookId: 1,
        bookTitle: 'Sách Đắc Nhân Tâm',
        quantity: 2,
        unitPrice: 75000,
        lineTotal: 150000,
      },
    ],
  },
];

const apiGet = vi.fn();
const apiPut = vi.fn();
const apiPost = vi.fn();

vi.mock('../../api/axiosClient', () => ({
  axiosClient: {
    get: (...args: unknown[]) => apiGet(...args),
    put: (...args: unknown[]) => apiPut(...args),
    post: (...args: unknown[]) => apiPost(...args),
  },
  apiError: (err: unknown) => String(err),
}));

let client: QueryClient;

beforeEach(() => {
  // Node's Request rejects jsdom's AbortSignal; these routes have no loaders.
  const NativeRequest = globalThis.Request;
  vi.stubGlobal('Request', class extends NativeRequest {
    constructor(input: RequestInfo | URL, init?: RequestInit) {
      const { signal: _signal, ...options } = init ?? {};
      super(input, options);
    }
  });
  client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  apiGet.mockResolvedValue({ data: mockOrders });
  apiPut.mockResolvedValue({
    data: { ...authState.user, fullName: 'Nguyen Van B' },
  });
  apiPost.mockResolvedValue({
    data: { ...mockOrders[0], status: 'CANCELLED' },
  });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('AccountPage', () => {
  function Navigation() {
    const navigate = useNavigate();
    return <button onClick={() => navigate('/')}>Search navigation</button>;
  }
  function page(path = '/account') {
    const router = createMemoryRouter([
      { path: '/account', element: <><AccountPage /><Navigation /></> },
      { path: '/', element: <main>Catalog destination</main> },
    ], { initialEntries: ['/', path] });
    render(<StrictMode><QueryClientProvider client={client}><RouterProvider router={router} /></QueryClientProvider></StrictMode>);
    return router;
  }

  it('opens orders directly from the URL', async () => {
    page('/account?tab=orders');
    expect(await screen.findByText(mockOrders[0].code)).toBeTruthy();
    expect(screen.queryByDisplayValue('0912345678')).toBeNull();
  });

  it('guards programmatic search navigation before discarding edits', async () => {
    const user = userEvent.setup();
    page();
    await user.type(screen.getByDisplayValue('Nguyen Van A'), ' edited');
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    await user.click(screen.getByRole('button', { name: 'Search navigation' }));
    expect(confirm).toHaveBeenCalledTimes(1);
    expect(screen.getByDisplayValue('Nguyen Van A edited')).toBeTruthy();
    confirm.mockReturnValue(true);
    await user.click(screen.getByRole('button', { name: 'Search navigation' }));
    expect(await screen.findByText('Catalog destination')).toBeTruthy();
  });

  it('guards Back navigation when a password draft exists', async () => {
    const user = userEvent.setup();
    const router = page('/account?tab=password');
    await user.type(screen.getByLabelText(/^Mật khẩu hiện tại/), 'draft');
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    await act(async () => { await router.navigate(-1); });
    expect(confirm).toHaveBeenCalledTimes(1);
    expect((screen.getByLabelText(/^Mật khẩu hiện tại/) as HTMLInputElement).value).toBe('draft');
    confirm.mockReturnValue(true);
    await act(async () => { await router.navigate(-1); });
    expect(await screen.findByText('Catalog destination')).toBeTruthy();
  });

  it('disables unchanged saves, resets edits and asks before discarding', async () => {
    const user = userEvent.setup();
    page();
    expect((screen.getByRole('button', { name: /Lưu thông tin cá nhân/i }) as HTMLButtonElement).disabled).toBe(true);
    await user.type(screen.getByDisplayValue('Nguyen Van A'), ' edited');
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    await user.click(screen.getByRole('button', { name: /Đổi mật khẩu/i }));
    expect(confirm).toHaveBeenCalled();
    expect(screen.getByDisplayValue('Nguyen Van A edited')).toBeTruthy();
    await user.click(screen.getByRole('button', { name: 'Hoàn tác' }));
    expect(screen.getByDisplayValue('Nguyen Van A')).toBeTruthy();
    confirm.mockRestore();
  });

  it('opens password separately and submits the existing API contract', async () => {
    const user = userEvent.setup();
    apiPut.mockResolvedValue({ data: { token: 'new-token', user: authState.user } });
    page('/account?tab=password');
    expect(screen.queryByDisplayValue('0912345678')).toBeNull();
    await user.type(screen.getByLabelText(/^Mật khẩu hiện tại/), 'old-password');
    await user.type(screen.getByLabelText(/^Mật khẩu mới/), 'new-password');
    await user.type(screen.getByLabelText(/^Xác nhận mật khẩu mới/), 'new-password');
    await user.click(screen.getByRole('button', { name: 'Cập nhật mật khẩu' }));
    await waitFor(() => expect(apiPut).toHaveBeenCalledWith('/auth/password', {
      currentPassword: 'old-password', newPassword: 'new-password', confirmPassword: 'new-password',
    }));
    await waitFor(() => expect((screen.getByLabelText(/^Mật khẩu hiện tại/) as HTMLInputElement).value).toBe(''));
  });

  it('keeps profile edits on API failure and shows inline validation', async () => {
    const user = userEvent.setup();
    page();
    await user.clear(screen.getByDisplayValue('0912345678'));
    await user.type(screen.getByLabelText(/^Số điện thoại/), '123');
    await user.click(screen.getByRole('button', { name: /Lưu thông tin cá nhân/ }));
    expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Số điện thoại phải gồm 10 chữ số bắt đầu bằng 0.');
    expect(apiPut).not.toHaveBeenCalled();
    await user.clear(screen.getByLabelText(/^Số điện thoại/));
    await user.type(screen.getByLabelText(/^Số điện thoại/), '0987654321');
    apiPut.mockRejectedValue(new Error('Mất kết nối'));
    await user.click(screen.getByRole('button', { name: /Lưu thông tin cá nhân/ }));
    expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Error: Mất kết nối');
    expect(screen.getByDisplayValue('0987654321')).toBeTruthy();
    expect((screen.getByRole('button', { name: /Lưu thông tin cá nhân/ }) as HTMLButtonElement).disabled).toBe(false);
  });

  it('validates password confirmation and preserves input after an API failure', async () => {
    const user = userEvent.setup();
    page('/account?tab=password');
    await user.type(screen.getByLabelText(/^Mật khẩu hiện tại/), 'old-password');
    await user.type(screen.getByLabelText(/^Mật khẩu mới/), 'new-password');
    await user.type(screen.getByLabelText(/^Xác nhận mật khẩu mới/), 'different');
    await user.click(screen.getByRole('button', { name: 'Cập nhật mật khẩu' }));
    expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Xác nhận mật khẩu mới không khớp.');
    expect(apiPut).not.toHaveBeenCalled();
    await user.clear(screen.getByLabelText(/^Xác nhận mật khẩu mới/));
    await user.type(screen.getByLabelText(/^Xác nhận mật khẩu mới/), 'new-password');
    apiPut.mockRejectedValue(new Error('Mật khẩu hiện tại không đúng'));
    await user.click(screen.getByRole('button', { name: 'Cập nhật mật khẩu' }));
    expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Error: Mật khẩu hiện tại không đúng');
    expect((screen.getByLabelText(/^Mật khẩu hiện tại/) as HTMLInputElement).value).toBe('old-password');
  });
  it('renders personal profile form with user details and allows updating', async () => {
    const user = userEvent.setup();
    page();

    expect(screen.getByDisplayValue('Nguyen Van A')).toBeTruthy();
    expect(screen.getByDisplayValue('nguyenvana@example.test')).toBeTruthy();
    expect(screen.getByDisplayValue('0912345678')).toBeTruthy();
    expect(screen.getByDisplayValue('123 Tran Hung Dao')).toBeTruthy();

    const nameInput = screen.getByDisplayValue('Nguyen Van A');
    await user.clear(nameInput);
    await user.type(nameInput, 'Nguyen Van B');

    const saveBtn = screen.getByRole('button', { name: /Lưu thông tin cá nhân/i });
    await user.click(saveBtn);

    await waitFor(() => {
      expect(apiPut).toHaveBeenCalledWith('/auth/profile', {
        fullName: 'Nguyen Van B',
        phone: '0912345678',
        address: '123 Tran Hung Dao',
      });
    });
  });

  it('switches to orders tab, displays order list, and opens order details', async () => {
    const user = userEvent.setup();
    page();

    // Click to switch tab to Lịch sử đơn hàng
    const ordersTabBtn = screen.getByRole('button', {
      name: /Đơn hàng của tôi/i,
    });
    await user.click(ordersTabBtn);

    // Expect order code and status
    await waitFor(() => {
      expect(screen.getByText('ORD-20261124-ABC123XYZ')).toBeTruthy();
      expect(screen.getAllByText('Chờ xác nhận').length).toBeGreaterThanOrEqual(1);
      expect(screen.getByText(/Sách Đắc Nhân Tâm/i)).toBeTruthy();
    });

    // Click detail button
    const detailBtn = screen.getByRole('button', { name: /Chi tiết đơn/i });
    await user.click(detailBtn);

    // Detail modal opens
    expect(screen.getByText('Tiến trình đơn hàng')).toBeTruthy();
    expect(screen.getByText('Thông tin người nhận')).toBeTruthy();
  });
});
