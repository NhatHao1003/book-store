// @vitest-environment jsdom
import { StrictMode } from 'react';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import Header from './Header';
import RouteScroll from '../common/RouteScroll';
import type { Account } from '../../store/authSlice';
const auth = vi.hoisted(() => ({ user: null as Account | null }));
const tracking = vi.hoisted(() => ({ track: vi.fn() }));
vi.mock('../../features/tracking/trackEvent', () => ({ trackEvent: tracking.track }));

vi.mock('../../hooks/useCart', () => ({
  useCart: () => ({ count: 0, items: [] }),
}));
vi.mock('../../store/hooks', () => ({
  useAppSelector: (select: (state: { auth: { user: Account | null } }) => unknown) => select({ auth }),
  useAppDispatch: () => vi.fn(),
}));
vi.mock('../../store/authSlice', () => ({
  signedOut: () => ({ type: 'logout' }),
}));
vi.mock('../../api/axiosClient', () => ({
  axiosClient: {},
  apiError: () => '',
}));

const scrollIntoView = vi.fn();
const originalScroll = Object.getOwnPropertyDescriptor(
  HTMLElement.prototype,
  'scrollIntoView',
);
let client: QueryClient;

function Location() {
  const location = useLocation();
  return <output aria-label="URL hiện tại">{location.search}</output>;
}

function page(path = '/cart') {
  render(
    <StrictMode>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <RouteScroll />
          <Header />
          <Location />
          <Routes>
            <Route
              path="/"
              element={<section id="catalog">Danh sách sách</section>}
            />
            <Route
              path="/cart"
              element={<main>Giỏ sách</main>}
            />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </StrictMode>,
  );
}

beforeEach(() => {
  auth.user = null;
  tracking.track.mockClear();
  client = new QueryClient();
  scrollIntoView.mockClear();
  Object.defineProperty(HTMLElement.prototype, 'scrollIntoView', {
    configurable: true,
    value: scrollIntoView,
  });
  vi.spyOn(window, 'scrollTo').mockImplementation(() => {});
  vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) =>
    window.setTimeout(() => callback(performance.now()), 0),
  );
  vi.stubGlobal('cancelAnimationFrame', (frame: number) =>
    window.clearTimeout(frame),
  );
  vi.stubGlobal('matchMedia', () => ({ matches: false }));
});

afterEach(() => {
  cleanup();
  client.clear();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  if (originalScroll) {
    Object.defineProperty(
      HTMLElement.prototype,
      'scrollIntoView',
      originalScroll,
    );
  } else {
    Reflect.deleteProperty(HTMLElement.prototype, 'scrollIntoView');
  }
});

describe('Header search scrolling', () => {
  it('opens account menu with direct links to each section', async () => {
    auth.user = { id: 7, fullName: 'Người đọc sách', email: 'reader@example.test', phone: '0912345678', address: null, role: 'CUSTOMER' };
    page('/account');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Tài khoản' }));
    expect((await screen.findByRole('link', { name: 'Thông tin cá nhân' })).getAttribute('href')).toBe('/account?tab=profile');
    expect(screen.getByRole('link', { name: 'Đơn hàng của tôi' }).getAttribute('href')).toBe('/account?tab=orders');
    expect(screen.getByRole('link', { name: 'Đổi mật khẩu' }).getAttribute('href')).toBe('/account?tab=password');
  });
  it('places favorites, cart and account in that order in the header actions', () => {
    page();
    const actions = screen.getByRole('group', { name: 'Tiện ích cá nhân' });
    expect(Array.from(actions.querySelectorAll('a, button')).map(el => el.getAttribute('aria-label')))
      .toEqual(['Yêu thích', 'Giỏ hàng: 0 cuốn sách', 'Tài khoản']);
  });
  it('tracks only submitted non-empty searches, including repeating the same query', async () => {
    const user = userEvent.setup();
    page('/?q=Java&category=Kỹ+năng&page=2#catalog');
    expect(tracking.track).not.toHaveBeenCalled();
    expect(screen.queryByRole('switch')).toBeNull();
    expect(tracking.track).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Tìm kiếm' }));
    await user.click(screen.getByRole('button', { name: 'Tìm kiếm' }));
    expect(tracking.track).toHaveBeenCalledTimes(2);
    const [first, second] = tracking.track.mock.calls.map(call => call[0]);
    expect(first).toMatchObject({ eventType: 'SEARCH_SUBMITTED', query: 'Java', source: 'SEARCH' });
    expect(first).not.toHaveProperty('searchMode');
    expect(first.eventId).not.toBe(second.eventId);
  });
  it('submits without a mode and preserves sorting and filters', async () => {
    const user = userEvent.setup();
    page('/?q=Java&category=Kỹ+năng&sort=price_asc&page=2#catalog');
    expect(screen.queryByRole('switch')).toBeNull();
    await user.type(screen.getByRole('textbox', { name: 'Tìm kiếm sách' }), ' mới');
    expect(screen.getByLabelText('URL hiện tại').textContent).toContain('q=Java&');
    await user.click(screen.getByRole('button', { name: 'Tìm kiếm' }));
    const params = new URLSearchParams(screen.getByLabelText('URL hiện tại').textContent ?? '');
    expect(params.has('mode')).toBe(false);
    expect(params.get('q')).toBe('Java mới');
    expect(params.get('category')).toBe('Kỹ năng');
    expect(params.has('page')).toBe(false);
    expect(params.get('sort')).toBe('price_asc');
  });
  it('does not track an empty submitted search', async () => {
    page('/');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Tìm kiếm' }));
    expect(tracking.track).not.toHaveBeenCalled();
  });

  it('does not scroll when focusing or editing a search before submitting', async () => {
    const user = userEvent.setup();
    page('/?q=sách#catalog');
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledTimes(1));
    const input = screen.getByRole('textbox', { name: 'Tìm kiếm sách' });
    await user.click(input);
    await user.type(input, ' mới');
    await user.clear(input);
    expect(scrollIntoView).toHaveBeenCalledTimes(1);
    expect(screen.getByLabelText('URL hiện tại').textContent).toBe('?q=sách');
  });

  it('clears the applied search and page while keeping filters and input focus', async () => {
    const user = userEvent.setup();
    page('/?q=sách&category=Kỹ+năng&sort=price_asc&page=2#catalog');
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledTimes(1));
    await user.click(screen.getByRole('button', { name: 'Xóa tìm kiếm' }));
    const input = screen.getByRole('textbox', {
      name: 'Tìm kiếm sách',
    }) as HTMLInputElement;
    expect(input.value).toBe('');
    expect(document.activeElement).toBe(input);
    const params = new URLSearchParams(
      screen.getByLabelText('URL hiện tại').textContent ?? '',
    );
    expect(params.has('q')).toBe(false);
    expect(params.has('page')).toBe(false);
    expect(params.get('category')).toBe('Kỹ năng');
    expect(params.get('sort')).toBe('price_asc');
    expect(screen.queryByRole('button', { name: 'Xóa tìm kiếm' })).toBeNull();
    expect(scrollIntoView).toHaveBeenCalledTimes(1);
  });

  it('clears an unsubmitted draft without leaving the current page', async () => {
    const user = userEvent.setup();
    page();
    await user.type(
      screen.getByRole('textbox', { name: 'Tìm kiếm sách' }),
      'sách',
    );
    await user.click(screen.getByRole('button', { name: 'Xóa tìm kiếm' }));
    expect(screen.getByText('Giỏ sách')).toBeTruthy();
    expect(scrollIntoView).not.toHaveBeenCalled();
  });

  it('scrolls to the catalog from another page and on repeated or changed searches', async () => {
    const user = userEvent.setup();
    page();
    const input = screen.getByRole('textbox', { name: 'Tìm kiếm sách' });
    await user.type(input, 'thói quen');
    await user.click(screen.getByRole('button', { name: 'Tìm kiếm' }));
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledTimes(1));
    expect(screen.getByText('Danh sách sách')).toBeTruthy();
    expect(scrollIntoView).toHaveBeenLastCalledWith({
      block: 'start',
      behavior: 'smooth',
    });

    await user.click(input);
    await user.keyboard('{Enter}');
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledTimes(2));

    await user.clear(input);
    await user.type(input, 'lập trình{Enter}');
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledTimes(3));
  });

  it('respects reduced-motion preferences when submitting a search', async () => {
    vi.stubGlobal('matchMedia', () => ({ matches: true }));
    const user = userEvent.setup();
    page();
    await user.type(
      screen.getByRole('textbox', { name: 'Tìm kiếm sách' }),
      'thói quen{Enter}',
    );
    await waitFor(() =>
      expect(scrollIntoView).toHaveBeenCalledWith({
        block: 'start',
        behavior: 'auto',
      }),
    );
  });

  it('opens a catalog anchor correctly under StrictMode', async () => {
    page('/?q=sách#catalog');
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledTimes(1));
    expect(scrollIntoView).toHaveBeenCalledWith({
      block: 'start',
      behavior: 'auto',
    });
  });
});
