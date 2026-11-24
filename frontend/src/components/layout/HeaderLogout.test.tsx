// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import Header from './Header';

const state = vi.hoisted(() => ({
  auth: {
    user: {
      id: 8,
      fullName: 'Người đọc',
      role: 'CUSTOMER',
    },
  },
}));
const client = vi.hoisted(() => ({
  cancelQueries: vi.fn().mockResolvedValue(undefined),
  removeQueries: vi.fn(),
  resetQueries: vi.fn(),
  post: vi.fn(),
}));

vi.mock('../../store/hooks', () => ({
  useAppSelector: (selector: (value: typeof state) => unknown) => selector(state),
  useAppDispatch: () => vi.fn(),
}));
vi.mock('../../store/authSlice', () => ({
  signedOut: () => ({ type: 'auth/signedOut' }),
}));
vi.mock('../../hooks/useCart', () => ({
  useCart: () => ({ count: 0, items: [] }),
}));
vi.mock('../../features/tracking/trackEvent', () => ({
  trackEvent: vi.fn(),
}));
vi.mock('@tanstack/react-query', () => ({
  useQueryClient: () => client,
}));
vi.mock('../../api/axiosClient', () => ({
  axiosClient: { post: client.post },
  apiError: () => 'Không thể đăng xuất',
}));

beforeEach(() => {
  vi.clearAllMocks();
  client.cancelQueries.mockResolvedValue(undefined);
  client.post.mockResolvedValue({});
});
afterEach(cleanup);

it('clears recommendation queries after a successful logout', async () => {
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <Header />
    </MemoryRouter>,
  );
  await user.click(screen.getByRole('button', { name: /Đăng xuất/ }));

  await waitFor(() =>
    expect(client.removeQueries).toHaveBeenCalledWith({
      queryKey: ['recommendations'],
    }),
  );
  expect(client.cancelQueries).toHaveBeenCalledWith({
    queryKey: ['recommendations'],
  });
});
