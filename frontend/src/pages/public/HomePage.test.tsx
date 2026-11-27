// @vitest-environment jsdom
import { cleanup, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation, useNavigationType } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import HomePage from './HomePage';

const state = vi.hoisted(() => ({
  message: 'Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả.',
  status: 'READY',
  totalItems: 0,
  totalPages: 0,
  totalRelation: 'CANDIDATE_WINDOW',
  effectiveSort: undefined as string | undefined,
  pending: false,
  refetch: vi.fn(),
  error: false,
  categorySuccess: true,
  categoryFetching: false,
  categoryError: false,
}));

vi.mock('../../hooks/useCatalog', () => ({
  useCategories: () => ({
    data: [
      { id: 1, name: 'Kinh Doanh & Khởi Nghiệp', slug: 'kinh-doanh' },
      { id: 2, name: 'Công Nghệ & Lập Trình', slug: 'cong-nghe' },
    ],
    isError: state.categoryError,
    isSuccess: state.categorySuccess,
    isFetching: state.categoryFetching,
    refetch: vi.fn(),
  }),
  useBooks: () => ({
    data: {
      items: [],
      totalItems: state.totalItems,
      totalPages: state.totalPages,
      search: { status: state.status, message: state.message, effectiveSort: state.effectiveSort, totalRelation: state.totalRelation, candidateLimit: 100, truncated: true },
    },
    isPending: state.pending,
    isError: state.error,
    error: new Error('AI unavailable'),
    refetch: state.refetch,
  }),
}));
vi.mock('../../api/axiosClient', () => ({ apiError: () => 'Lỗi kết nối' }));
vi.mock('../../components/book/BookCard', () => ({ default: () => null }));
vi.mock('../../features/recommendations/ForYouSection', () => ({
  default: () => <section aria-labelledby="for-you-title"><h2 id="for-you-title">Gợi ý cho bạn</h2></section>,
}));

function Location() {
  const location = useLocation();
  const navigationType = useNavigationType();
  return <output aria-label="Đường dẫn hiện tại" data-navigation={navigationType}>{location.search}</output>;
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
  state.categorySuccess = true;
  state.categoryFetching = false;
  state.categoryError = false;
  state.status = 'READY';
  state.totalItems = 0; state.totalPages = 0; state.pending = false;
  state.totalRelation = 'CANDIDATE_WINDOW'; state.effectiveSort = undefined;
  state.refetch.mockClear();
  state.message =
    'Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả.';
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Hybrid catalog search', () => {
  it('clears only an invalid category after a successful idle categories load', () => {
    page('/?category=Tên+cũ&q=Java&mode=semantic&sort=price_asc&inStock=true&page=2&custom=keep');
    const params = new URLSearchParams(screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '');
    expect(params.has('category')).toBe(false);
    expect(Object.fromEntries(params)).toEqual({ q: 'Java', sort: 'price_asc', inStock: 'true', page: '2', custom: 'keep' });
    expect(screen.getByText(/Đã bỏ lọc thể loại/)).toBeTruthy();
  });
  it.each(['loading', 'error', 'refetching'])('keeps the category URL during %s', stateName => {
    state.categorySuccess = stateName === 'refetching';
    state.categoryFetching = stateName !== 'error';
    state.categoryError = stateName === 'error';
    page('/?category=Tên+cũ&q=Java&custom=keep');
    const params = new URLSearchParams(screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '');
    expect(params.get('category')).toBe('Tên cũ');
    expect(params.get('custom')).toBe('keep');
    expect(screen.queryByText(/Đã bỏ lọc thể loại/)).toBeNull();
  });
  it('keeps recommendations after the full catalog and before the reading banner', () => {
    page('/?q=Java&minPrice=100000&page=2');
    const catalog = document.getElementById('catalog');
    const recommendations = document.getElementById('for-you-title');
    const banner = document.querySelector('.reading-banner');
    if (!catalog || !recommendations || !banner) throw new Error('Home sections are missing');
    expect(catalog.compareDocumentPosition(recommendations) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(recommendations.compareDocumentPosition(banner) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('applies price and stock filters while preserving the query without mode', async () => {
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
    expect(params.has('mode')).toBe(false);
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
    expect(params.has('mode')).toBe(false);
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
    expect(params.has('mode')).toBe(false);
    expect(params.has('page')).toBe(false);
  }, 15000);

  it('defaults search to relevance and displays the response message', () => {
    page('/?q=bớt%20trì%20hoãn');
    expect(
      (screen.getByLabelText('Sắp xếp sách') as HTMLSelectElement).value,
    ).toBe('relevance');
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

  it('keeps sorting and pagination for hybrid results', async () => {
    state.totalItems = 100; state.totalPages = 7;
    page('/?mode=semantic&q=Java');
    expect(screen.getByLabelText('Sắp xếp sách')).toBeTruthy();
    expect(screen.getByText(/Hiển thị 100 sách phù hợp/)).toBeTruthy();
    await userEvent.setup().click(screen.getByText('Trang sau'));
    expect(screen.getByLabelText('Đường dẫn hiện tại').textContent).toContain('page=1');
    expect(screen.getByLabelText('Đường dẫn hiện tại').textContent).not.toContain('mode');
  });

  it('shows degraded search feedback without requiring a mode choice', () => {
    state.status = 'DEGRADED';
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
  it('retries errors without offering search modes', async () => {
    state.error = true;
    page('/?q=Java&maxPrice=150000');
    expect(screen.getByRole('alert').textContent).toBe('Lỗi kết nối');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Thử lại' }));
    expect(state.refetch).toHaveBeenCalledOnce();
    expect(screen.queryByText('Chuyển sang tìm thông thường')).toBeNull();
  });
  it('normalizes legacy mode and featured sort while preserving filters', () => {
    page('/?mode=keyword&q=Java&sort=featured&minPrice=10000&maxPrice=200000&inStock=true');
    const params = new URLSearchParams(screen.getByLabelText('Đường dẫn hiện tại').textContent ?? '');
    expect(params.has('mode')).toBe(false);
    expect(params.get('sort')).toBe('relevance');
    expect(params.get('minPrice')).toBe('10000');
    expect(params.get('maxPrice')).toBe('200000');
    expect(params.get('inStock')).toBe('true');
    expect(screen.getByLabelText('Đường dẫn hiện tại').getAttribute('data-navigation')).toBe('REPLACE');
  });
  it('shows pending search feedback', () => {
    state.pending = true; page('/?q=Java');
    expect(screen.getByText('Đang tải sách…').getAttribute('role')).toBe('status');
  });
  it('shows exact browse totals and uses the server effective sort', () => {
    state.totalRelation = 'EXACT'; state.totalItems = 321;
    state.effectiveSort = 'featured';
    page('/');
    expect(screen.getByText('321 đầu sách')).toBeTruthy();
    expect((screen.getByLabelText('Sắp xếp sách') as HTMLSelectElement).value).toBe('featured');
    expect(screen.queryByText(/Giới hạn tối đa/)).toBeNull();
  });
});
