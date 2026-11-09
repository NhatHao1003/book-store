// @vitest-environment jsdom
import { StrictMode } from 'react';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import Header from './Header';
import RouteScroll from '../common/RouteScroll';

vi.mock('../../hooks/useCart', () => ({
  useCart: () => ({ count: 0, items: [] }),
}));
vi.mock('../../store/hooks', () => ({
  useAppSelector: () => null,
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

function page(path = '/cart') {
  render(
    <StrictMode>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <RouteScroll />
          <Header />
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
