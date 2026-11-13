import { beforeEach, describe, expect, it, vi } from 'vitest';

const api = vi.hoisted(() => ({ visitor: vi.fn(), event: vi.fn() }));
vi.mock('./trackingApi', () => ({ trackingApi: api }));
beforeEach(() => { vi.resetModules(); api.visitor.mockReset(); api.event.mockReset(); });
const event = { eventId: 'event-1', eventType: 'SEARCH_SUBMITTED', query: 'sách', searchMode: 'keyword', source: 'SEARCH' } as const;
describe('best effort tracking', () => {
  it('shares visitor initialization between simultaneous events and preserves supplied IDs', async () => {
    let resolve!: () => void;
    api.visitor.mockReturnValue(new Promise<void>(r => { resolve = r; }));
    const { trackEvent } = await import('./trackEvent');
    const a = trackEvent(event); const b = trackEvent({ ...event, eventId: 'event-2' });
    expect(api.visitor).toHaveBeenCalledTimes(1);
    expect(api.event).not.toHaveBeenCalled();
    resolve(); await Promise.all([a, b]);
    expect(api.event).toHaveBeenNthCalledWith(1, event);
    expect(api.event).toHaveBeenNthCalledWith(2, { ...event, eventId: 'event-2' });
  });
  it('swallows network failure and permits a later initialization attempt', async () => {
    api.visitor.mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(undefined);
    api.event.mockRejectedValue(new Error('offline'));
    const { trackEvent } = await import('./trackEvent');
    await expect(trackEvent(event)).resolves.toBeUndefined();
    expect(api.event).not.toHaveBeenCalled();
    await expect(trackEvent(event)).resolves.toBeUndefined();
    expect(api.visitor).toHaveBeenCalledTimes(2);
    expect(api.event).toHaveBeenCalledTimes(1);
  });
});
