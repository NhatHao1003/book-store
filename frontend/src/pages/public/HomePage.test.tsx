// @vitest-environment jsdom
import { cleanup, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import HomePage from './HomePage';

const state = vi.hoisted(() => ({
  message: 'Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả.',
  mode: 'keyword',
  error: false,
}));

vi.mock('../../hooks/useCatalog', () => ({
  useCategories: () => ({
    data: [
      { id: 1, name: 'Kinh Doanh & Khởi Nghiệp', slug: 'kinh-doanh' },
      { id: 2, name: 'Công Nghệ & Lập Trình', slug: 'cong-nghe' },
    ],
    isError: false,
  }),
  useBooks: () => ({
    data: {
      items: [],
      totalItems: 0,
      totalPages: 0,
      search: { mode: state.mode, message: state.message },
    },
    isPending: false,
    isError: state.error,
    error: new Error('AI unavailable'),
    refetch: vi.fn(),
  }),
}));
vi.mock('../../api/axiosClient', () => ({ apiError: () => 'Lỗi kết nối' }));
vi.mock('../../components/book/BookCard', () => ({ default: () => null }));
vi.mock('../../features/recommendations/ForYouSection', () => ({
  default: () => <section aria-labelledby="for-you-title"><h2 id="for-you-title">Gợi ý cho bạn</h2></section>,
}));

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
  const getStyle = window.getComputedStyle;
  vi.spyOn(window, 'getComputedStyle').mockImplementation((element) =>
    getStyle(element),
  );
  state.error = false;
  state.mode = 'keyword';
  state.message =
    'Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả.';
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Semantic catalog search', () => {
  it('keeps recommendations after the full catalog and before the reading banner', () => {
    page('/?q=Java&minPrice=100000&page=2');
    const catalog = document.getElementById('catalog');
    const recommendations = document.getElementById('for-you-title');
    const banner = document.querySelector('.reading-banner');
    if (!catalog || !recommendations || !banner) throw new Error('Home sections are missing');
    expect(catalog.compareDocumentPosition(recommendations) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(recommendations.compareDocumentPosition(banner) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('applies price and stock filters without changing semantic mode or query', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page('/?mode=semantic&q=học+Java');
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    await user.type(screen.getByLabelText('Giá từ (đ)'), '50000');
    await user.type(screen.getByLabelText('Đến (đ)'), '200000');
    await user.click(
      screen.getByRole('checkbox', { name: 'Chỉ sách còn hàng' }),
    );
    expect(
      screen.getByLabelText('Đường dẫn hiện tại').textContent,
    ).not.toContain('minPrice');
    await user.click(screen.getByRole('button', { name: 'Xem kết quả' }));
    const params = new URLSearchParams(
      screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '',
    );
    expect(params.get('mode')).toBe('semantic');
    expect(params.get('q')).toBe('học Java');
    expect(params.get('minPrice')).toBe('50000');
    expect(params.get('maxPrice')).toBe('200000');
    expect(params.get('inStock')).toBe('true');
  }, 15000);

  it('discards draft filters when closing and restores the applied values on reopen', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page('/?q=Java&minPrice=50000');
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    await user.click(screen.getByRole('button', { name: 'Trên 300.000đ' }));
    await user.click(screen.getByRole('button', { name: 'Close' }));
    expect(screen.getByLabelText('Đường dẫn hiện tại').textContent).toContain(
      'minPrice=50000',
    );
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    expect(
      (screen.getByLabelText('Giá từ (đ)') as HTMLInputElement).value,
    ).toBe('50.000');
  }, 30000);

  it('applies a price preset while keeping the search', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page(
      '/?mode=semantic&q=sách+hay&category=Công+Nghệ+%26+Lập+Trình&inStock=true',
    );
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    await user.click(
      screen.getByRole('button', { name: '100.000 – 200.000đ' }),
    );
    await user.click(screen.getByRole('button', { name: 'Xem kết quả' }));
    expect(screen.getByLabelText('Đường dẫn hiện tại').textContent).toContain(
      'maxPrice=200000',
    );
  }, 15000);

  it('clears all filters while keeping the search', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page(
      '/?mode=semantic&q=sách+hay&category=Công+Nghệ+%26+Lập+Trình&inStock=true&minPrice=100000&maxPrice=200000',
    );
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    await user.click(screen.getByRole('button', { name: 'Xóa tất cả' }));
    await user.click(screen.getByRole('button', { name: 'Xem kết quả' }));
    const params = new URLSearchParams(
      screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '',
    );
    expect(params.get('mode')).toBe('semantic');
    expect(params.get('q')).toBe('sách hay');
    expect(params.has('category')).toBe(false);
    expect(params.has('minPrice')).toBe(false);
    expect(params.has('maxPrice')).toBe(false);
    expect(params.has('inStock')).toBe(false);
  }, 15000);

  it('rejects a reversed price range before submitting', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page('/?q=Java');
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    await user.type(screen.getByLabelText('Giá từ (đ)'), '200000');
    await user.type(screen.getByLabelText('Đến (đ)'), '100000');
    expect(screen.getByRole('alert').textContent).toContain(
      'Giá từ không được lớn hơn',
    );
    expect(
      (screen.getByRole('button', { name: 'Xem kết quả' }) as HTMLButtonElement)
        .disabled,
    ).toBe(true);
  }, 15000);

  it('removes duplicate category pills and applies category from the drawer', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page('/?mode=semantic&q=sách+hay&maxPrice=200000&page=2');
    expect(screen.queryByLabelText('Lọc nhanh theo thể loại')).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Bộ lọc' }));
    await user.click(
      within(screen.getByRole('dialog')).getByRole('combobox', {
        name: 'Thể loại trong bộ lọc',
      }),
    );
    await user.click(await screen.findByTitle('Kinh Doanh & Khởi Nghiệp'));
    expect(
      new URLSearchParams(
        screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '',
      ).has('category'),
    ).toBe(false);
    await user.click(screen.getByRole('button', { name: 'Xem kết quả' }));
    const params = new URLSearchParams(
      screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '',
    );
    expect(params.get('category')).toBe('Kinh Doanh & Khởi Nghiệp');
    expect(params.get('maxPrice')).toBe('200000');
    expect(params.get('mode')).toBe('semantic');
    expect(params.has('page')).toBe(false);
  }, 15000);

  it('defaults keyword search to newest and displays the actual search mode', () => {
    page('/?q=bớt%20trì%20hoãn');
    expect(
      (screen.getByLabelText('Sắp xếp sách') as HTMLSelectElement).value,
    ).toBe('newest');
    expect(
      screen.getByText(
        'Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả.',
      ),
    ).toBeTruthy();
  });

  it('keeps the phrase and resets pagination when a price sort is selected', async () => {
    const user = userEvent.setup({ pointerEventsCheck: 0 });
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

  it('semantic mode hides sort and pagination', () => {
    state.mode = 'semantic';
    state.message = 'Hiển thị tối đa 20 sách phù hợp nhất với nhu cầu.';
    page('/?mode=semantic&q=thói%20quen');
    expect(screen.queryByLabelText('Sắp xếp sách')).toBeNull();
    expect(screen.queryByText('Trang trước')).toBeNull();
    expect(screen.getByText(state.message)).toBeTruthy();
  });

  it('shows the keyword response without claiming semantic search', () => {
    state.mode = 'keyword';
    state.message =
      'Tìm kiếm theo ý nghĩa tạm chưa sẵn sàng. Hiện hiển thị kết quả theo từ khóa.';
    page('/?q=thói%20quen');
    expect(screen.getByText(state.message)).toBeTruthy();
    expect(
      screen.queryByText(
        'Tối đa 20 sách phù hợp nhất · Sắp xếp theo mức độ phù hợp.',
      ),
    ).toBeNull();
  });
  it('lets the user explicitly switch from a failed semantic search to keyword and keeps filters', async () => {
    state.error = true;
    state.mode = 'semantic';
    const user = userEvent.setup({ pointerEventsCheck: 0 });
    page('/?mode=semantic&q=thói%20quen&maxPrice=150000');
    await user.click(
      screen.getByRole('button', { name: 'Chuyển sang tìm thông thường' }),
    );
    const params = new URLSearchParams(
      screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '',
    );
    expect(params.get('mode')).toBe('keyword');
    expect(params.get('q')).toBe('thói quen');
    expect(params.get('maxPrice')).toBe('150000');
    expect(screen.getByLabelText('Sắp xếp sách')).toBeTruthy();
  });
});
