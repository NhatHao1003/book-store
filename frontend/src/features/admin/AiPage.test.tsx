// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import AiPage from './AiPage';

const api = vi.hoisted(() => ({ getAiOverview: vi.fn(), getVectorSyncState: vi.fn(), startVectorSync: vi.fn() }));
vi.mock('./adminApi', () => api);
afterEach(cleanup);
beforeEach(() => vi.clearAllMocks());
const idle = { status: 'IDLE', queuedBooks: 0, processedBooks: 0, changedBooks: 0, errorCode: null };
function overview(stale = 1) {
  return { features: [{ id: 'SEMANTIC', provider: 'Google Gemini', model: 'gemini-embedding-001', dimensions: 768, enabled: true, configured: true, initialized: true, lastOperation: { status: 'NEVER', at: null, errorCode: null } }], vectors: { available: true, checkedAt: '2026-11-20T00:00:00Z', activeBooks: 2, totalVectors: 2, activeVectors: 2, matchedBooks: 2 - stale, missingBooks: 0, staleBooks: stale, extraVectors: 0, errorCode: null }, synchronization: idle };
}
it('allows sync when counts match but content is stale without auto starting a job', async () => {
  api.getAiOverview.mockResolvedValue(overview()); api.getVectorSyncState.mockResolvedValue(idle);
  api.startVectorSync.mockResolvedValue({ ...idle, status: 'RUNNING' });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const view = render(<QueryClientProvider client={client}><AiPage /></QueryClientProvider>);
  const sync = await screen.findByRole('button', { name: 'Đồng bộ lại' });
  expect((sync as HTMLButtonElement).disabled).toBe(false);
  expect(api.startVectorSync).not.toHaveBeenCalled();
  expect(screen.getByText('Chưa có kết quả trong phiên này')).toBeTruthy();
  fireEvent.click(sync);
  await waitFor(() => expect(api.startVectorSync).toHaveBeenCalledTimes(1));
  view.unmount(); client.clear();
});
it('disables synchronization when vectors match and no error exists', async () => {
  api.getAiOverview.mockResolvedValue(overview(0)); api.getVectorSyncState.mockResolvedValue(idle);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><AiPage /></QueryClientProvider>);
  const button = await screen.findByRole('button', { name: 'Đã đồng bộ đầy đủ' });
  expect((button as HTMLButtonElement).disabled).toBe(true); client.clear();
});
it('polls only lightweight progress while busy and stops when leaving the page', async () => {
  api.getAiOverview.mockResolvedValue(overview());
  api.getVectorSyncState.mockResolvedValue({ ...idle, status: 'RUNNING', queuedBooks: 1 });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const view = render(<QueryClientProvider client={client}><AiPage /></QueryClientProvider>);
  await screen.findByRole('button', { name: 'Đang đồng bộ…' });
  await waitFor(() => expect(api.getVectorSyncState.mock.calls.length).toBeGreaterThanOrEqual(2), { timeout: 2500 });
  expect(api.getAiOverview).toHaveBeenCalledTimes(1);
  view.unmount(); client.clear();
  const calls = api.getVectorSyncState.mock.calls.length;
  await new Promise(resolve => setTimeout(resolve, 1200));
  expect(api.getVectorSyncState).toHaveBeenCalledTimes(calls);
});
