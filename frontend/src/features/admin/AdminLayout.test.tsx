// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import AdminLayout from './AdminLayout';
import AdminRoute from '../tracking/AdminRoute';
const state = vi.hoisted(() => ({ auth: { token: 'test', user: { role: 'ADMIN', fullName: 'Quản trị' }, bootstrapError: false } }));
vi.mock('../../store/hooks', () => ({ useAppSelector: (fn: (s: typeof state) => unknown) => fn(state), useAppDispatch: () => vi.fn() }));
vi.mock('../../components/layout/Header', () => ({ Logo: () => <span>EcoBook</span> }));
vi.mock('@tanstack/react-query', () => ({ useQueryClient: () => ({ removeQueries: vi.fn(), resetQueries: vi.fn() }) }));
afterEach(cleanup);
it('shows admin navigation and preserves route guard', () => {
  const view = render(<MemoryRouter initialEntries={['/admin/books']}><Routes><Route path="/admin" element={<AdminRoute><AdminLayout /></AdminRoute>}><Route path="books" element={<p>Nội dung sách</p>} /></Route></Routes></MemoryRouter>);
  expect(screen.getByRole('link', { name: /Tích hợp AI/ })).toBeTruthy();
  expect(screen.getByText('Nội dung sách')).toBeTruthy(); view.unmount();
  state.auth.user.role = 'CUSTOMER';
  render(<MemoryRouter><AdminRoute><AdminLayout /></AdminRoute></MemoryRouter>);
  expect(screen.getByRole('alert').textContent).toContain('chỉ dành cho Admin');
  expect(screen.queryByRole('link', { name: /Tích hợp AI/ })).toBeNull(); state.auth.user.role = 'ADMIN';
});
