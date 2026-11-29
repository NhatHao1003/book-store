// @vitest-environment jsdom
import { afterEach, expect, it } from 'vitest';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import SalesChart from './SalesChart';

afterEach(cleanup);
it('paginates the daily table in groups of 15 without truncating the chart', () => {
  const daily = Array.from({ length: 31 }, (_, index) => ({
    day: new Date(Date.UTC(2026, 10, index + 1)).toISOString().slice(0, 10), revenue: index * 10000, completedOrders: index,
  }));
  render(<SalesChart daily={daily} />);
  fireEvent.click(screen.getByText('Xem bảng số liệu theo ngày'));
  let table = screen.getByRole('table', { name: 'Doanh thu và đơn hoàn tất theo ngày' });
  expect(within(table).getAllByRole('row').length).toBe(16);
  expect(within(table).queryByText('2026-11-16')).toBeNull();
  expect(document.querySelectorAll('.store-chart-point').length).toBe(31);
  fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }));
  table = screen.getByRole('table', { name: 'Doanh thu và đơn hoàn tất theo ngày' });
  expect(within(table).getByText('2026-11-16')).toBeTruthy();
  expect(within(table).queryByText('2026-11-01')).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }));
  table = screen.getByRole('table', { name: 'Doanh thu và đơn hoàn tất theo ngày' });
  expect(within(table).getAllByRole('row').length).toBe(2);
  expect(screen.getByRole('button', { name: 'Trang sau' }).hasAttribute('disabled')).toBe(true);
});
