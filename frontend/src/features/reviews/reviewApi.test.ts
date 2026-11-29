import { expect, it, vi } from 'vitest';
import { reviewApi } from './reviewApi';
const get = vi.hoisted(() => vi.fn().mockResolvedValue({ data: {} }));
vi.mock('../../api/axiosClient', () => ({ axiosClient: { get } }));

it('requests 15 moderation records per page while preserving the public review page size', async () => {
  await reviewApi.queue('VISIBLE', 2);
  expect(get).toHaveBeenLastCalledWith('/admin/reviews', { params: { status: 'VISIBLE', page: 2, size: 15 }, signal: undefined });
  await reviewApi.list(7, 0);
  expect(get).toHaveBeenLastCalledWith('/books/7/reviews', { params: { page: 0, size: 5 }, signal: undefined });
});
