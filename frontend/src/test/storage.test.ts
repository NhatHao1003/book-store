// @vitest-environment jsdom
import { expect, it } from 'vitest';

it('provides browser storage before the auth store is imported', async () => {
  localStorage.setItem('ecobook-token', 'test-token');
  try {
    const { store } = await import('../store');
    expect(store.getState().auth.token).toBe('test-token');
    const { signedOut } = await import('../store/authSlice');
    store.dispatch(signedOut());
    expect(localStorage.getItem('ecobook-token')).toBeNull();
  } finally {
    localStorage.clear();
  }
});
