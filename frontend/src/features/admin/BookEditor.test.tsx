// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import BookEditor from './BookEditor';
import type { CatalogOptions } from './adminTypes';

const api = vi.hoisted(() => ({ saveAdminBook: vi.fn(), createAdminAuthor: vi.fn() }));
vi.mock('./adminApi', () => api);
const options: CatalogOptions = {
  categories: [{ id: 2, name: 'Văn học' }],
  authors: [{ id: 9, name: 'Nguyễn Nhật Ánh' }],
  publishers: [],
};
const computedStyle = window.getComputedStyle.bind(window);
beforeEach(() => {
  vi.resetAllMocks();
  Object.defineProperty(window, 'matchMedia', { writable: true, value: vi.fn(() => ({
    matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {},
  })) });
  vi.stubGlobal('ResizeObserver', class { observe() {} unobserve() {} disconnect() {} });
  vi.spyOn(window, 'getComputedStyle').mockImplementation(element => computedStyle(element));
  api.saveAdminBook.mockResolvedValue({});
});
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.unstubAllGlobals(); });

function setup() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  client.setQueryData(['admin', 'catalog-options'], options);
  const onSaved = vi.fn();
  render(<QueryClientProvider client={client}><BookEditor book={null} options={options} onSaved={onSaved} onCancel={vi.fn()} /></QueryClientProvider>);
  fireEvent.change(screen.getByLabelText('Tên sách'), { target: { value: 'Dữ liệu đang nhập' } });
  fireEvent.change(screen.getByLabelText('Đường dẫn ảnh bìa'), { target: { value: 'https://example.test/book.jpg' } });
  return client;
}
function search(name: string) {
  const combo = screen.getByRole('combobox', { name: /Tác giả/ });
  fireEvent.mouseDown(combo);
  fireEvent.change(combo, { target: { value: name } });
}
function submit() { fireEvent.submit(screen.getByRole('button', { name: 'Lưu sách' }).closest('form')!); }

it('filters existing authors and selects one without creating a duplicate', async () => {
  setup();
  search('nguyen nhat anh');
  fireEvent.click(await screen.findByTitle('Nguyễn Nhật Ánh'));
  submit();
  await waitFor(() => expect(api.saveAdminBook).toHaveBeenCalledWith(null, expect.objectContaining({ authorId: 9 })));
  expect(api.createAdminAuthor).not.toHaveBeenCalled();
});

it('creates an author, selects the returned ID and keeps the book form and catalog cache', async () => {
  api.createAdminAuthor.mockResolvedValue({ id: 42, name: 'Tác giả mới' });
  const client = setup();
  search('Tác giả mới');
  fireEvent.click(await screen.findByText('Thêm tác giả “Tác giả mới”'));
  await waitFor(() => expect(api.createAdminAuthor).toHaveBeenCalledWith('Tác giả mới'));
  await screen.findByText('Tác giả mới', { selector: '.ant-select-selection-item' });
  submit();
  await waitFor(() => expect(api.saveAdminBook).toHaveBeenCalledWith(null, expect.objectContaining({
    authorId: 42, title: 'Dữ liệu đang nhập', coverUrl: 'https://example.test/book.jpg',
  })));
  expect(client.getQueryData<CatalogOptions>(['admin', 'catalog-options'])?.authors).toContainEqual({ id: 42, name: 'Tác giả mới' });
});

it('keeps the typed author and book data after a create error', async () => {
  api.createAdminAuthor.mockRejectedValueOnce(new Error('Không thể thêm tác giả'));
  setup();
  search('Tác giả mới');
  fireEvent.click(await screen.findByText('Thêm tác giả “Tác giả mới”'));
  await screen.findByRole('alert');
  expect((screen.getByLabelText('Tên sách') as HTMLInputElement).value).toBe('Dữ liệu đang nhập');
  expect((screen.getByRole('combobox', { name: /Tác giả/ }) as HTMLInputElement).value).toBe('Tác giả mới');
  expect(api.saveAdminBook).not.toHaveBeenCalled();
  await userEvent.click(screen.getByLabelText('Tên sách'));
  await waitFor(() => expect(screen.getByRole('combobox', { name: /Tác giả/ }).getAttribute('aria-expanded')).toBe('false'));
  expect((screen.getByRole('combobox', { name: /Tác giả/ }) as HTMLInputElement).value).toBe('Tác giả mới');
  expect(screen.getByRole('alert')).toBeTruthy();
  fireEvent.mouseDown(screen.getByRole('combobox', { name: /Tác giả/ }));
  api.createAdminAuthor.mockResolvedValueOnce({ id: 42, name: 'Tác giả mới' });
  fireEvent.click(await screen.findByText('Thêm tác giả “Tác giả mới”'));
  await screen.findByText('Tác giả mới', { selector: '.ant-select-selection-item' });
  expect(api.createAdminAuthor).toHaveBeenCalledTimes(2);
});

it('blocks saving or closing while author creation is pending', async () => {
  let resolve!: (author: { id: number; name: string }) => void;
  api.createAdminAuthor.mockReturnValue(new Promise(result => { resolve = result; }));
  setup();
  search('Tác giả mới');
  fireEvent.click(await screen.findByText('Thêm tác giả “Tác giả mới”'));
  await waitFor(() => expect((screen.getByRole('button', { name: 'Lưu sách' }) as HTMLButtonElement).disabled).toBe(true));
  expect((screen.getByRole('button', { name: 'Để sau' }) as HTMLButtonElement).disabled).toBe(true);
  submit();
  expect(api.saveAdminBook).not.toHaveBeenCalled();
  resolve({ id: 42, name: 'Tác giả mới' });
  await screen.findByText('Tác giả mới', { selector: '.ant-select-selection-item' });
});

it('does not silently discard an author name that has not been selected or added', async () => {
  setup();
  search('Tác giả mới');
  submit();
  await screen.findByRole('alert');
  expect(api.saveAdminBook).not.toHaveBeenCalled();
});

it('preserves an unselected author after leaving the dropdown and blocks saving it away', async () => {
  setup();
  search('Tác giả mới');
  await userEvent.click(screen.getByLabelText('Tên sách'));
  await waitFor(() => expect(screen.getByRole('combobox', { name: /Tác giả/ }).getAttribute('aria-expanded')).toBe('false'));
  expect((screen.getByRole('combobox', { name: /Tác giả/ }) as HTMLInputElement).value).toBe('Tác giả mới');
  submit();
  await screen.findByRole('alert');
  expect(api.saveAdminBook).not.toHaveBeenCalled();
});

it('allows explicitly selecting the same author again after searching for a replacement', async () => {
  setup();
  search('nhật ánh');
  fireEvent.click(await screen.findByTitle('Nguyễn Nhật Ánh'));
  search('Tác giả mới');
  search('nhật ánh');
  fireEvent.click(await screen.findByText('Nguyễn Nhật Ánh', { selector: '.ant-select-item-option-content' }));
  submit();
  await waitFor(() => expect(api.saveAdminBook).toHaveBeenCalledWith(null, expect.objectContaining({ authorId: 9 })));
});

it('allows intentionally erasing an unselected name', async () => {
  setup();
  search('Tác giả mới');
  await userEvent.click(screen.getByLabelText('Tên sách'));
  await userEvent.clear(screen.getByRole('combobox', { name: /Tác giả/ }));
  submit();
  await waitFor(() => expect(api.saveAdminBook).toHaveBeenCalledWith(null, expect.objectContaining({ authorId: null })));
});

it('keeps the new author in the catalog when an older options request finishes later', async () => {
  api.createAdminAuthor.mockResolvedValue({ id: 42, name: 'Tác giả mới' });
  const client = setup();
  let finishOptions!: (data: CatalogOptions) => void;
  const pending = client.fetchQuery({ queryKey: ['admin', 'catalog-options'],
    queryFn: () => new Promise<CatalogOptions>(resolve => { finishOptions = resolve; }),
  }).catch(() => undefined);
  search('Tác giả mới');
  fireEvent.click(await screen.findByText('Thêm tác giả “Tác giả mới”'));
  await screen.findByText('Tác giả mới', { selector: '.ant-select-selection-item' });
  finishOptions(options);
  await pending;
  expect(client.getQueryData<CatalogOptions>(['admin', 'catalog-options'])?.authors).toContainEqual({ id: 42, name: 'Tác giả mới' });
});
