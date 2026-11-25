// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { StrictMode } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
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
});

describe('AccountPage', () => {
  it('renders personal profile form with user details and allows updating', async () => {
    const user = userEvent.setup();
    render(
      <StrictMode>
        <QueryClientProvider client={client}>
          <MemoryRouter>
            <AccountPage />
          </MemoryRouter>
        </QueryClientProvider>
      </StrictMode>,
    );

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
    render(
      <StrictMode>
        <QueryClientProvider client={client}>
          <MemoryRouter>
            <AccountPage />
          </MemoryRouter>
        </QueryClientProvider>
      </StrictMode>,
    );

    // Click to switch tab to Lịch sử đơn hàng
    const ordersTabBtn = screen.getByRole('button', {
      name: /Lịch sử đơn hàng/i,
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
